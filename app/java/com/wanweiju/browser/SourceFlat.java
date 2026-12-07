
package com.wanweiju.browser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 0.122：ZIP / TXT 源码导入 → **平铺正文，不建目录**。
 *
 * 用户原话：「作者这个里面可以放进去 ZIP 文件就是源码支持 TXT 源码，
 * 把这些导入进去之后，不要有目录，目录太麻烦只写正文」。
 *
 * 所以这里只做一件事：把 ZIP 里的条目、或单 TXT 源码包里的文件块，
 * 按原始顺序取出**正文**，每段只用「文件名」当分隔，**不写任何路径、不建任何子目录**；
 * 目录节点、二进制条目逐条跳过并写明原因。落盘也只写一个「源码正文.txt」。
 *
 * 0.124：撤回 0.123 的「图片转小点色号」分支 —— 用户要的是**每一个像素**，
 * 不是降采样小网格；做错的半吊子整体下线，本类回到 0.122 的纯文本平铺口径。
 *
 * 纯 Java，JVM 可真跑；不依赖 Android，不执行源码、不联网。
 */
public final class SourceFlat {
    private SourceFlat() {}

    public static final String OUT_NAME = "源码正文.txt";
    public static final String SEP = "===== ";

    public static final class Result {
        public String body = "";
        public int files, skipped, entries;
        public long bytes;
        public String kind = "纯文本";
        public final List<String> skips = new ArrayList<String>();
        public String summary() {
            StringBuilder b = new StringBuilder();
            b.append(kind).append(" · 收录 ").append(files).append(" 个文件 · ")
             .append(bytes).append(" 字节正文 · 条目 ").append(entries)
             .append(" 条 · 跳过 ").append(skipped).append(" 条\n");
            b.append("不写路径、不建目录、只保留文件名当分隔；目录节点与二进制逐条写明原因。\n");
            for (String s : skips) b.append("· ").append(s).append('\n');
            return b.toString();
        }
    }

    /** 自动识别：ZIP / 单 TXT 源码包（BEGIN NOVA FILE 标记）/ 纯文本。 */
    public static Result flatten(byte[] data, String name) throws Exception {
        if (data == null || data.length == 0) throw new Exception("文件是空的");
        if (isZip(data)) return fromZip(data);
        String txt = new String(data, "UTF-8");
        if (txt.contains(NovaPlugin.BEGIN)) return fromNovaTxt(txt);
        Result r = new Result();
        r.kind = "纯 TXT";
        r.entries = 1;
        if (isText(data)) {
            r.files = 1;
            r.bytes = data.length;
            r.body = txt;
        } else {
            r.skipped = 1;
            r.skips.add("整份是二进制，不是文本源码");
        }
        return r;
    }

    private static boolean isZip(byte[] d) {
        return d.length >= 4 && d[0] == 'P' && d[1] == 'K'
                && ((d[2] == 3 && d[3] == 4) || (d[2] == 5 && d[3] == 6)
                    || (d[2] == 7 && d[3] == 8));
    }

    /** ZIP：目录节点不进正文，只取文件名，按 ZIP 内原始顺序平铺。 */
    private static Result fromZip(byte[] data) throws Exception {
        Result r = new Result();
        r.kind = "ZIP 源码包";
        ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(data));
        Map<String, Integer> used = new LinkedHashMap<String, Integer>();
        StringBuilder all = new StringBuilder();
        ZipEntry e;
        while ((e = in.getNextEntry()) != null) {
            r.entries++;
            if (e.isDirectory() || e.getName().endsWith("/")) {
                r.skipped++; r.skips.add("目录节点 " + e.getName() + "（不进正文）");
                continue;
            }
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n, total = 0;
            while (total < 8 * 1024 * 1024 && (n = in.read(buf)) > 0) { o.write(buf, 0, n); total += n; }
            byte[] raw = o.toByteArray();
            if (!isText(raw)) {
                r.skipped++; r.skips.add(base(e.getName()) + " 是二进制，只写正文故跳过");
                continue;
            }
            String fn = unique(base(e.getName()), used);
            String body = new String(raw, "UTF-8");
            append(all, fn, body);
            r.files++; r.bytes += raw.length;
            in.closeEntry();
        }
        in.close();
        r.body = all.toString();
        return r;
    }

    /** 单 TXT 源码包：复用 NovaPlugin 的 BEGIN/END 精确切块，只取文件名不取路径。 */
    private static Result fromNovaTxt(String txt) throws Exception {
        Result r = new Result();
        r.kind = "单 TXT 源码包";
        List<NovaPlugin.Entry> es = NovaPlugin.parse(txt);
        r.entries = es.size();
        Map<String, Integer> used = new LinkedHashMap<String, Integer>();
        StringBuilder all = new StringBuilder();
        for (NovaPlugin.Entry e : es) {
            byte[] raw;
            if ("BASE64".equals(e.kind)) raw = decode(e.body);
            else raw = e.body.getBytes("UTF-8");
            if (!isText(raw)) {
                r.skipped++; r.skips.add(base(e.rel) + " 解码后是二进制，只写正文故跳过");
                continue;
            }
            String fn = unique(base(e.rel), used);
            String body = new String(raw, "UTF-8");
            append(all, fn, body);
            r.files++; r.bytes += raw.length;
        }
        r.body = all.toString();
        return r;
    }

    private static void append(StringBuilder all, String fn, String body) {
        if (all.length() > 0) all.append('\n');
        all.append(SEP).append(fn).append(" =====\n");
        all.append(body);
        if (body.length() > 0 && body.charAt(body.length() - 1) != '\n') all.append('\n');
    }

    /** 只取文件名，丢掉全部目录层级；重名加 -2 / -3，仍不写路径。 */
    public static String base(String rel) {
        String s = rel.replace('\\', '/');
        int i = s.lastIndexOf('/');
        String n = i >= 0 ? s.substring(i + 1) : s;
        return n.length() == 0 ? "未命名" : n;
    }
    private static String unique(String n, Map<String, Integer> used) {
        Integer c = used.get(n);
        if (c == null) { used.put(n, 1); return n; }
        c = c + 1; used.put(n, c);
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) + "-" + c + n.substring(dot) : n + "-" + c;
    }

    /** 文本判定：含 NUL 或不可打印控制字符占比过高就算二进制。 */
    public static boolean isText(byte[] d) {
        if (d.length == 0) return true;
        int bad = 0;
        for (byte b : d) {
            int c = b & 255;
            if (c == 0 || (c < 32 && c != 9 && c != 10 && c != 13) || c == 127) bad++;
        }
        return bad * 20 < d.length;   // 超过 5% 判二进制
    }

    /** 只写一个文件，不建任何子目录。 */
    public static File writeOne(File dir, Result r) throws Exception {
        if (dir == null) throw new Exception("没有可写目录");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("建不了目录 " + dir);
        File f = new File(dir, OUT_NAME);
        FileOutputStream o = new FileOutputStream(f);
        try { o.write(r.body.getBytes("UTF-8")); } finally { o.close(); }
        return f;
    }

    /** 把平铺结果重新打成一个「无目录」ZIP：条目只有文件名，重名自动加序号。 */
    public static byte[] toFlatZip(String novaTxt) throws Exception {
        List<NovaPlugin.Entry> es = NovaPlugin.parse(novaTxt);
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(bo);
        Map<String, Integer> used = new LinkedHashMap<String, Integer>();
        for (NovaPlugin.Entry e : es) {
            byte[] raw = "BASE64".equals(e.kind) ? decode(e.body) : e.body.getBytes("UTF-8");
            String fn = unique(base(e.rel), used);
            zo.putNextEntry(new ZipEntry(fn));
            zo.write(raw);
            zo.closeEntry();
        }
        zo.close();
        return bo.toByteArray();
    }

    /** 自带 Base64 解码（不依赖 java.util.Base64，与 NovaPlugin 同款，JVM / ART 都能跑）。 */
    private static byte[] decode(String s) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int acc = 0, bits = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i); int v;
            if (c >= 'A' && c <= 'Z') v = c - 'A';
            else if (c >= 'a' && c <= 'z') v = c - 'a' + 26;
            else if (c >= '0' && c <= '9') v = c - '0' + 52;
            else if (c == '+') v = 62;
            else if (c == '/') v = 63;
            else if (c == '=') break;
            else continue;
            acc = (acc << 6) | v; bits += 6;
            if (bits >= 8) { bits -= 8; o.write((acc >> bits) & 0xff); }
        }
        return o.toByteArray();
    }

    public static String note() {
        return "0.122：ZIP / TXT 源码导入后只写正文、一律平铺 —— 目录节点不进列表、"
             + "只取文件名当分隔、不写路径、不建任何子目录，落盘也只写一份「源码正文.txt」；"
             + "二进制条目逐条写明原因跳过，重名文件加 -2 / -3 仍不带路径。"
             + "0.124 已撤回 0.123 的图片色号分支，图片等二进制仍如实跳过。";
    }
}

