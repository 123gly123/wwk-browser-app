
package com.wanweiju.browser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * 0.104：「某些 ZIP 解压不了」的兜底解析器。
 *
 * 物证（JVM 真跑）：中文 Windows 压的 ZIP 文件名是 GBK 字节且**没有 UTF-8 位标记**，
 * `new ZipFile(f)` 默认按 UTF-8 解码 CEN，直接抛
 *   java.util.zip.ZipException: invalid CEN header (bad entry name)
 * —— 整包一条都列不出来，看着就像「这个 ZIP 坏了」。换成 GB18030 就 2 条全好。
 * `ZipFile(File, Charset)` 只有 API 24+ 才有，minSdk 16 上反射也拿不到，
 * 所以这里不依赖它：自己读 EOCD → central directory，名字按标记位选 UTF-8 / GB18030 / Big5，
 * 数据按 CD 里的真实 csize 与 local header 偏移逐条读。
 *
 * 顺带覆盖：自解压 SFX 前面挂了 stub / CD 偏移写错时用 EOCD 位置回推；
 * 加密、分卷、不支持的压缩方法逐条给可读原因，不整包崩、不假装成功；
 * STORED + data descriptor（0.103 修过）在这里同样不挑。
 *
 * 如实边界：ZIP64、加密条目、非 0/8 的压缩方法不解压，明确标注原因。
 */
public final class ZipCompat {
    private ZipCompat() {}

    public static final class Item {
        public String name;
        public long csize, usize, localOff;
        public int method, flags, localNameLen, localExtraLen, disk;
        public boolean directory, encrypted;
        /** 非空 = 这条读不了，原因写清楚；其余条目照常列 */
        public String skip = "";
        public String charsetUsed = "UTF-8";
    }

    public static final class Result {
        public final List<Item> items = new ArrayList<Item>();
        public final List<String> notes = new ArrayList<String>();
        public String charsetUsed = "UTF-8";
        public boolean cdOffsetFixed = false;
        /** 自解压包：CD 里的 localOff 需要整体加这个差值 */
        public long localOffDelta = 0;
    }

    private static int u16(byte[] b, int p) { return (b[p] & 0xff) | ((b[p + 1] & 0xff) << 8); }
    private static long u32(byte[] b, int p) {
        return (b[p] & 0xffL) | ((b[p + 1] & 0xffL) << 8) | ((b[p + 2] & 0xffL) << 16) | ((b[p + 3] & 0xffL) << 24);
    }

    /** 从尾部找 EOCD，允许前面有任意数据（自解压 stub / 被追加过字节） */
    private static long findEocd(RandomAccessFile r) throws IOException {
        long len = r.length();
        long from = Math.max(0, len - 65557);
        byte[] tail = new byte[(int) (len - from)];
        r.seek(from); r.readFully(tail);
        for (int i = tail.length - 22; i >= 0; i--) {
            if (u32(tail, i) == 0x06054b50L) {
                int comment = u16(tail, i + 20);
                if (i + 22 + comment == tail.length) return from + i;
            }
        }
        throw new IOException("找不到 ZIP 结束记录（不是 ZIP、被截断，或分卷 .z01 不是最后一卷）");
    }

    public static Result list(File f) throws IOException {
        Result out = new Result();
        RandomAccessFile r = new RandomAccessFile(f, "r");
        try {
            long eocd = findEocd(r);
            r.seek(eocd);
            byte[] h = new byte[22]; r.readFully(h);
            long total = u16(h, 10);
            long cdSize = u32(h, 12) & 0xffffffffL;
            long cdOff = u32(h, 16) & 0xffffffffL;
            int disk = u16(h, 4);
            if (total == 0 && cdSize == 0) {          // 合法空 ZIP：只有 EOCD，没有条目
                out.notes.add("这是一个空 ZIP（只有结束记录，没有文件条目）");
                return out;
            }
            if (disk != 0) out.notes.add("这是分卷 ZIP 的第 " + (disk + 1) + " 卷，缺前卷时只能读到本卷条目");
            if (total == 0xffff || cdOff == 0xffffffffL || cdSize == 0xffffffffL)
                throw new IOException("ZIP64 格式（>4 GB / >65535 条目），本解析器暂不支持；不是文件坏了");

            // 偏移修正：自解压 stub 的 CD 偏移常写成「相对 ZIP 段」，回推到 EOCD 前面
            if (cdOff + cdSize > eocd || cdOff + 4 > r.length() || sigAt(r, cdOff) != 0x02014b50L) {
                long guess = eocd - cdSize;
                if (guess >= 0 && sigAt(r, guess) == 0x02014b50L) {
                    out.notes.add("CD 偏移写成了相对 ZIP 段（自解压包常见），已按 EOCD 回推修正 "
                            + cdOff + " → " + guess);
                    // 目录里每条的 local header 偏移同样是相对段起点，一并加上差值
                    out.localOffDelta = guess - cdOff;
                    cdOff = guess; out.cdOffsetFixed = true;
                } else {
                    throw new IOException("中央目录偏移无效（" + cdOff + "），文件可能被截断或加了非标准前缀");
                }
            }
            if (cdOff + cdSize > r.length()) throw new IOException("中央目录区越界");
            byte[] cd = new byte[(int) cdSize];
            r.seek(cdOff); r.readFully(cd);

            int p = 0, seen = 0;
            while (p + 46 <= cd.length && u32(cd, p) == 0x02014b50L) {
                seen++;
                Item it = new Item();
                it.flags = u16(cd, p + 8);
                it.method = u16(cd, p + 10);
                it.csize = u32(cd, p + 20) & 0xffffffffL;
                it.usize = u32(cd, p + 24) & 0xffffffffL;
                int nl = u16(cd, p + 28), xl = u16(cd, p + 30), cl = u16(cd, p + 32);
                it.disk = u16(cd, p + 34);
                it.localOff = (u32(cd, p + 42) & 0xffffffffL) + out.localOffDelta;
                byte[] nb = new byte[nl];
                System.arraycopy(cd, p + 46, nb, 0, nl);
                boolean utf8 = (it.flags & 0x800) != 0;
                it.name = decodeName(nb, utf8);
                it.charsetUsed = utf8 ? "UTF-8" : guessCharset(nb);
                if (!utf8) out.charsetUsed = it.charsetUsed;
                it.directory = it.name.endsWith("/") || it.name.endsWith("\\");
                it.encrypted = (it.flags & 1) != 0;
                if (it.encrypted) it.skip = "条目已加密，没有密码，不假装能解";
                else if (it.method != 0 && it.method != 8)
                    it.skip = "压缩方式 method=" + it.method + "（BZIP2/LZMA/PPMd 等）暂不支持，只列不解压";
                else if (it.disk != 0) it.skip = "条目在别的分卷上（disk " + it.disk + "），本卷没有数据";
                else if (it.csize > Integer.MAX_VALUE) it.skip = "单条超过 2 GB，暂不读";
                p += 46 + nl + xl + cl;
                if (!it.directory) out.items.add(it);
            }
            if (seen == 0 && total > 0) throw new IOException("中央目录里没解析出条目（结构损坏）");
            if (seen != total && total < 0xffff)
                out.notes.add("EOCD 记 " + total + " 条，目录里读到 " + seen + " 条，按实际读到为准");

            // local header 的 nameLen / extraLen 可能与 CD 不同（zipalign / SFX），逐个读真值
            for (Item it : out.items) {
                // 0.104：SFX 修正把 CD 偏移整体加了个 delta，但有的包只写错 CD 偏移、
                // localOff 本身是对的。两处都试一下，谁的签名对就用谁，不误判成坏条目。
                long[] tries = out.localOffDelta != 0
                        ? new long[] { it.localOff, it.localOff - out.localOffDelta }
                        : new long[] { it.localOff };
                boolean found = false;
                for (long off : tries) {
                    if (off < 0 || off + 30 > r.length()) continue;
                    r.seek(off);
                    byte[] lh = new byte[30]; r.readFully(lh);
                    if (u32(lh, 0) != 0x04034b50L) continue;
                    it.localOff = off;
                    it.localNameLen = u16(lh, 26);
                    it.localExtraLen = u16(lh, 28);
                    found = true; break;
                }
                if (!found) it.skip = "local header 签名不对（CD 偏移与 localOff 都不匹配）";
            }
            Collections.sort(out.items, new Comparator<Item>() {
                public int compare(Item a, Item b) {
                    return a.localOff < b.localOff ? -1 : (a.localOff == b.localOff ? 0 : 1);
                }
            });
            return out;
        } finally { try { r.close(); } catch (Throwable ignore) {} }
    }

    private static long sigAt(RandomAccessFile r, long off) throws IOException {
        if (off < 0 || off + 4 > r.length()) return -1;
        r.seek(off); byte[] b = new byte[4]; r.readFully(b); return u32(b, 0);
    }

    /** 条目名解码：有 UTF-8 位就严格 UTF-8；没有就 GB18030 → Big5 → 乱码最少的 */
    private static String decodeName(byte[] nb, boolean utf8) {
        if (utf8) {
            try { return new String(nb, "UTF-8"); } catch (Throwable e) { return new String(nb); }
        }
        String g = dec(nb, "GB18030"), b = dec(nb, "Big5");
        return score(b) < score(g) ? b : g;
    }
    private static String guessCharset(byte[] nb) {
        String g = dec(nb, "GB18030"), b = dec(nb, "Big5");
        if (score(b) < score(g)) return "Big5";
        return "GB18030";
    }
    private static String dec(byte[] b, String cs) {
        try { return new String(b, cs); } catch (Throwable e) { return new String(b); }
    }
    /** 重罚替换符、私用区、兼容表意文字 —— 与 TextCodec 同一套「乱码打分」思路 */
    private static int score(String s) {
        int bad = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\uFFFD' || c == '\uFFFE' || c == '\uFFFF') bad += 12;
            else if (c >= '\uE000' && c <= '\uF8FF') bad += 8;
            else if (c >= '\uF900' && c <= '\uFAFF') bad += 4;
            else if (c < 0x20 && c != '\t') bad += 6;
        }
        return bad;
    }

    /** 读出单条：STORED 原样、DEFLATED nowrap 解；长度取 CD 真值，不看 data descriptor */
    public static byte[] read(File f, Item it) throws IOException {
        if (it.skip.length() > 0) throw new IOException(it.skip);
        if (it.csize > Integer.MAX_VALUE) throw new IOException("单条超过 2 GB");
        RandomAccessFile r = new RandomAccessFile(f, "r");
        try {
            long start = it.localOff + 30 + it.localNameLen + it.localExtraLen;
            if (start + it.csize > r.length()) throw new IOException("条目数据越界：" + it.name);
            byte[] comp = new byte[(int) it.csize];
            r.seek(start); r.readFully(comp);
            if (it.method == 0) return comp;
            InflaterInputStream in = new InflaterInputStream(
                    new ByteArrayInputStream(comp), new Inflater(true));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            in.close();
            return o.toByteArray();
        } finally { try { r.close(); } catch (Throwable ignore) {} }
    }

    /** 给 UI 的一段可读诊断，不把原始异常直接甩给用户 */
    public static String report(Result r) {
        StringBuilder s = new StringBuilder();
        if (r.cdOffsetFixed) s.append("已修正自解压包的目录偏移；");
        if (!"UTF-8".equals(r.charsetUsed))
            s.append("文件名按 ").append(r.charsetUsed).append(" 解码（不是 UTF-8，旧版在这里会整包失败）；");
        int skipped = 0;
        for (Item it : r.items) if (it.skip.length() > 0) skipped++;
        if (skipped > 0) s.append(skipped).append(" 条不解压并写明原因；");
        for (String n : r.notes) s.append(n).append("；");
        return s.length() == 0 ? "" : "（" + s + "）";
    }

    public static String note() {
        return "兜底解析读中央目录：GB18030 / Big5 文件名、自解压偏移修正、加密与分卷逐条诊断；"
             + "STORED + 数据描述符照样解；ZIP64 与加密条目如实不解压。";
    }
}

