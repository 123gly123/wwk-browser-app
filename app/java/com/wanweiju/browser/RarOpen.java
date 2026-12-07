
package com.wanweiju.browser;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.104：RAR 不再「打不开」。
 *
 * 旧版 Fmt 其实认得出 "RAR 压缩包"，但 editMode 返回 HEX、content 走 stringsFromBinary，
 * 打开就是一屏从二进制里捞出来的乱码 —— 等于没打开。
 * 这版自己解析 RAR4 / RAR5 的块头，把条目（名字 / 大小 / 方式 / 是否加密）逐条列出来；
 * **STORED（method 0x30 / RAR5 method 0）条目真取出原字节**，可以点开、另存、加进解压列表。
 *
 * 如实边界：RAR 的压缩算法（LZSS + PPMd / AES）是专有格式，App 内没有解码器，
 * 压缩条目和加密条目**只列不解压**，明确写原因，不拿假数据冒充解出来了。
 * 分卷 RAR（.part2.rar 等）也如实标注缺前卷。
 */
public final class RarOpen {
    private RarOpen() {}

    public static final class Entry {
        public String name;
        public long unpacked, packed;
        public int version, method;
        public boolean stored, encrypted, directory;
        public long dataOff;
        public int dataLen;
        public String note = "";
    }

    public static final class Result {
        public final List<Entry> entries = new ArrayList<Entry>();
        public final List<String> notes = new ArrayList<String>();
        public int version;
        public boolean volume;
    }

    public static boolean isRar(File f) { return version(f) != 0; }

    public static int version(File f) {
        byte[] h = Util.head(f, 8);
        if (h.length < 8 || h[0] != 'R' || h[1] != 'a' || h[2] != 'r' || h[3] != '!'
                || h[4] != 0x1a || h[5] != 0x07) return 0;
        if (h[6] == 0x00) return 4;
        if (h[6] == 0x01 && h[7] == 0x00) return 5;
        return 0;
    }

    public static Result list(File f) throws IOException {
        int v = version(f);
        if (v == 0) throw new IOException("不是 RAR 文件（魔数不匹配）");
        return v == 4 ? list4(f) : list5(f);
    }

    /* ================================ RAR4 ================================ */
    private static Result list4(File f) throws IOException {
        Result out = new Result(); out.version = 4;
        RandomAccessFile r = new RandomAccessFile(f, "r");
        try {
            long p = 7;   // marker: Rar!\x1a\x07\x00
            long len = r.length();
            int guard = 0;
            while (p + 7 <= len && guard++ < 200000) {
                byte[] h = readAt(r, p, 7);
                int type = h[2] & 0xff;
                int flags = u16(h, 3);
                int headSize = u16(h, 5);
                if (headSize < 7 || p + headSize > len) {
                    out.notes.add("块头长度异常（" + headSize + "），已停在第 " + guard + " 块，前面读到的条目仍保留");
                    break;
                }
                boolean longBlock = (flags & 0x8000) != 0;
                long addSize = 0;
                int base = 7;
                if (longBlock && headSize >= 11) {
                    byte[] a = readAt(r, p + 7, 4);
                    addSize = u32(a, 0) & 0xffffffffL;
                    base = 11;
                }
                if (type == 0x74) {   // FILE_HEAD
                    Entry e = new Entry(); e.version = 4;
                    long fp = p + base;
                    byte[] fx = readAt(r, fp, 25);
                    e.packed = u32(fx, 0) & 0xffffffffL;
                    e.unpacked = u32(fx, 4) & 0xffffffffL;
                    // fx[8]=hostOS, [9..12]=crc, [13..16]=ftime, [17]=unpVer
                    e.method = fx[18] & 0xff;
                    int nameSize = u16(fx, 19);
                    int nameOff = 25;
                    if ((flags & 0x100) != 0) {   // LARGE: high pack / high unp size
                        if (headSize >= base + 25 + 8) {
                            byte[] hi = readAt(r, fp + 25, 8);
                            e.packed |= (u32(hi, 0) & 0xffffffffL) << 32;
                            e.unpacked |= (u32(hi, 4) & 0xffffffffL) << 32;
                            nameOff = 33;
                        } else { e.note = "LARGE 标志但头太短，大小可能不准"; }
                    }
                    if (base + nameOff + nameSize <= headSize) {
                        byte[] nb = readAt(r, fp + nameOff, nameSize);
                        e.name = decodeRar4Name(nb, flags);
                    } else {
                        e.name = "(名字越界，无法读出)";
                        e.note = "文件名字段越界，按原始字节跳过";
                    }
                    e.encrypted = (flags & 0x04) != 0;
                    e.stored = e.method == 0x30 && !e.encrypted;
                    e.directory = (flags & 0xe0) == 0xe0 || e.name.endsWith("/") || e.name.endsWith("\\");
                    e.dataOff = p + headSize;
                    long dl = longBlock ? addSize : e.packed;
                    e.dataLen = (int) Math.min(Math.max(dl, 0), Integer.MAX_VALUE);
                    if (e.name.length() == 0) e.name = "(无名条目 " + out.entries.size() + ")";
                    if (e.encrypted) e.note = "已加密，没有密码，不解压";
                    else if (!e.stored) e.note = "RAR4 压缩方式 0x" + Integer.toHexString(e.method)
                            + "（LZSS/PPMd 专有算法），App 内没有解码器，只列不解压";
                    else if (e.dataOff + e.dataLen > len)
                        e.note = "数据区越界（可能是分卷 RAR，缺后续卷）";
                    if ((flags & 0x01) != 0) out.volume = true;
                    if (!e.directory) out.entries.add(e);
                } else if (type == 0x7b || type == 0x7c) {   // ENDARC / NEWSUB
                    break;
                }
                long dataLen = longBlock ? addSize : 0;
                if (type == 0x74 && !longBlock) {   // 无 LONG_BLOCK 时数据长度取 PACK_SIZE
                    byte[] fx = readAt(r, p + base, 4);
                    dataLen = u32(fx, 0) & 0xffffffffL;
                }
                p += headSize + dataLen;
                if (dataLen < 0 || p <= 0) break;
            }
            if (out.volume) out.notes.add("检测到分卷标志：这是多卷 RAR，缺前卷时部分条目拿不到数据");
            return out;
        } finally { try { r.close(); } catch (Throwable ignore) {} }
    }

    /* ================================ RAR5 ================================ */
    private static Result list5(File f) throws IOException {
        Result out = new Result(); out.version = 5;
        RandomAccessFile r = new RandomAccessFile(f, "r");
        try {
            long p = 8;   // signature 8 bytes
            long len = r.length();
            int guard = 0;
            while (p + 8 <= len && guard++ < 200000) {
                long hsStart = p + 4;          // CRC32 之后
                long[] hv = vintAt(r, hsStart);
                if (hv == null || hv[0] < 1 || p + 4 + hv[0] > len) {
                    out.notes.add("RAR5 块头长度异常，已停在第 " + guard + " 块");
                    break;
                }
                long headEnd = hsStart + hv[0];
                long q = hsStart + hv[1];      // 跳过 HEAD_SIZE 自身的 vint
                long[] tv = vintAt(r, q); if (tv == null) break;
                int type = (int) tv[0]; q += tv[1];
                long[] fl = vintAt(r, q); if (fl == null) break;
                long flags = fl[0]; q += fl[1];
                long extraSize = 0, dataSize = 0;
                if ((flags & 0x0001) != 0) { long[] x = vintAt(r, q); if (x == null) break; extraSize = x[0]; q += x[1]; }
                if ((flags & 0x0002) != 0) { long[] x = vintAt(r, q); if (x == null) break; dataSize = x[0]; q += x[1]; }

                if (type == 3) {   // HEAD_TYPE=File
                    Entry e = new Entry(); e.version = 5;
                    long[] ff = vintAt(r, q); if (ff == null) break; long fileFlags = ff[0]; q += ff[1];
                    long[] us = vintAt(r, q); if (us == null) break; e.unpacked = us[0]; q += us[1];
                    long[] at = vintAt(r, q); if (at == null) break; q += at[1];           // ATTRIBUTES
                    if ((fileFlags & 0x0002) != 0) q += 4;                                  // MTIME
                    if ((fileFlags & 0x0004) != 0) q += 4;                                  // DATA_CRC32
                    long[] ci = vintAt(r, q); if (ci == null) break; q += ci[1];
                    long compInfo = ci[0];
                    int method = (int) ((compInfo >> 7) & 0x7);
                    e.method = method;
                    long[] ho = vintAt(r, q); if (ho == null) break; q += ho[1];           // HOST_OS
                    long[] nl = vintAt(r, q); if (nl == null) break; q += nl[1];
                    int nameLen = (int) nl[0];
                    if (nameLen >= 0 && nameLen <= 4096 && q + nameLen <= headEnd) {
                        byte[] nb = readAt(r, q, nameLen);
                        e.name = dec(nb, "UTF-8");
                    } else { e.name = "(RAR5 名字字段异常)"; e.note = "名字字段越界"; }
                    e.encrypted = (fileFlags & 0x0400) != 0;   // RAR5 加密由 extra area 的加密记录标记，保守
                    e.stored = method == 0;
                    e.directory = (fileFlags & 0x0001) != 0 || e.name.endsWith("/");
                    e.packed = dataSize;
                    e.dataOff = headEnd + extraSize;
                    e.dataLen = (int) Math.min(Math.max(dataSize, 0), Integer.MAX_VALUE);
                    if (e.encrypted) e.note = "可能已加密（RAR5 加密记录），不解压";
                    else if (!e.stored) e.note = "RAR5 压缩方法 " + method
                            + "（专有算法），App 内没有解码器，只列不解压";
                    else if (e.dataOff + e.dataLen > len)
                        e.note = "数据区越界（可能是分卷 RAR，缺后续卷）";
                    if (!e.directory) out.entries.add(e);
                } else if (type == 5) {   // end of archive
                    break;
                }
                p = headEnd + extraSize + dataSize;
                if (p <= 0) break;
            }
            if (out.entries.isEmpty() && out.notes.isEmpty())
                out.notes.add("RAR5 结构已识别，但没解析出文件条目（可能是新版扩展头，未假装能解）");
            return out;
        } finally { try { r.close(); } catch (Throwable ignore) {} }
    }

    /** 只读 STORED 条目；压缩 / 加密 / 越界一律抛可读原因 */
    public static byte[] read(File f, Entry e) throws IOException {
        if (e.note.startsWith("已加密") || e.note.startsWith("可能已加密"))
            throw new IOException(e.note);
        if (!e.stored) throw new IOException(e.note.length() > 0 ? e.note : "该条目不是存储型，App 内不解压");
        if (e.dataLen > 64 * 1024 * 1024) throw new IOException("单条超过 64 MiB，先另存再处理");
        RandomAccessFile r = new RandomAccessFile(f, "r");
        try {
            if (e.dataOff + e.dataLen > r.length()) throw new IOException("数据区越界（分卷缺后续卷）");
            byte[] b = new byte[e.dataLen];
            r.seek(e.dataOff); r.readFully(b);
            return b;
        } finally { try { r.close(); } catch (Throwable ignore) {} }
    }

    /** 给「容器条目」页用的可读清单 */
    public static String listing(File f) {
        StringBuilder s = new StringBuilder();
        try {
            Result r = list(f);
            s.append("RAR").append(r.version).append(" 压缩包 · 共 ").append(r.entries.size())
             .append(" 个文件条目（按包内块顺序）\n\n");
            int i = 0;
            for (Entry e : r.entries) {
                i++;
                s.append(String.format("%-4d %-9s %s  [%s]\n", i, Util.size(e.unpacked), e.name,
                        e.stored ? "存储·可取出" : (e.encrypted ? "加密" : "压缩·不解压")));
                if (e.note.length() > 0) s.append("      ⚠ ").append(e.note).append('\n');
            }
            for (String n : r.notes) s.append("⚠ ").append(n).append('\n');
            s.append("\n—— 完整清单，未截断\n")
             .append("说明：STORED（不压缩）条目能原样取出；RAR 压缩算法是专有格式，")
             .append("App 内没有解码器，压缩 / 加密条目只列名字和大小，不假装解出来了。");
        } catch (Throwable t) {
            s.append("RAR 结构解析失败：").append(String.valueOf(t.getMessage()));
        }
        return s.toString();
    }

    public static String note() {
        return "RAR4 / RAR5 块头解析：逐条列名字、大小、方式；STORED 条目原样取出，"
             + "压缩（LZSS/PPMd）、加密、分卷只列不解压并写明原因。";
    }

    /* ------------------------------ 小工具 ------------------------------ */
    private static byte[] readAt(RandomAccessFile r, long off, int n) throws IOException {
        if (off < 0 || off + n > r.length()) throw new IOException("读取越界");
        byte[] b = new byte[n]; r.seek(off); r.readFully(b); return b;
    }
    private static int u16(byte[] b, int p) { return (b[p] & 0xff) | ((b[p + 1] & 0xff) << 8); }
    private static long u32(byte[] b, int p) {
        return (b[p] & 0xffL) | ((b[p + 1] & 0xffL) << 8) | ((b[p + 2] & 0xffL) << 16) | ((b[p + 3] & 0xffL) << 24);
    }
    /** 返回 [值, 占用字节数]；RAR5 vint 是 7 位一组、最高位表示还有后续 */
    private static long[] vintAt(RandomAccessFile r, long off) throws IOException {
        if (off < 0 || off >= r.length()) return null;
        long val = 0; int shift = 0, used = 0;
        for (int i = 0; i < 10 && off + used < r.length(); i++) {
            r.seek(off + used);
            int b = r.read();
            if (b < 0) return null;
            used++;
            val |= ((long) (b & 0x7f)) << shift;
            if ((b & 0x80) == 0) return new long[] { val, used };
            shift += 7;
        }
        return null;
    }
    private static String decodeRar4Name(byte[] nb, int flags) {
        String u = dec(nb, "UTF-8"), g = dec(nb, "GB18030");
        return score(g) < score(u) ? g : u;
    }
    private static String dec(byte[] b, String cs) {
        try { return new String(b, cs); } catch (Throwable e) { return new String(b); }
    }
    private static int score(String s) {
        int bad = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\uFFFD') bad += 12;
            else if (c >= '\uE000' && c <= '\uF8FF') bad += 8;
            else if (c < 0x20 && c != '\t') bad += 6;
        }
        return bad;
    }
}

