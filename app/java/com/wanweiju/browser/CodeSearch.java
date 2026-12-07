
package com.wanweiju.browser;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 0.125：贴一段代码 / 文本，在文件里把它「搜寻」出来。
 *
 * 用户原话：「搜索打开文件的时候，里面就有一个搜索，把一段代码或者文本放进去，
 * 然后它就会给作者搜寻」。
 *
 * 纯 Java：字面匹配（不把查询当正则，贴代码里的 . * ( ) 不会被当成元字符炸掉），
 * 多行查询优先找**整段连续匹配**，找不到再按其中任意一行找单行命中；
 * 逐行给行号与原文，扫目录时跳过二进制与大文件并如实写明跳了多少。
 * JVM / ART 都能真跑，不联网、不引第三方库。
 */
public final class CodeSearch {
    private CodeSearch() {}

    public static final int MAX_HITS = 200;
    public static final int MAX_FILES = 200;
    public static final long MAX_FILE_BYTES = 2L * 1024 * 1024;

    public static final class Hit {
        public String file;          // 绝对路径；searchText 时为 "(当前文本)"
        public int line;             // 1 起
        public String text;          // 命中行 / 命中块首行
        public boolean wholeBlock;   // 是否整段连续命中
        public Hit(String f, int l, String t, boolean b) { file = f; line = l; text = t; wholeBlock = b; }
    }

    public static final class Result {
        public String query = "";
        public boolean ignoreCase;
        public final List<Hit> hits = new ArrayList<Hit>();
        public int filesScanned, skippedLarge, skippedBinary, skippedDeep;
        public boolean fileLimitHit, hitLimitHit;
        public String text() {
            StringBuilder b = new StringBuilder();
            String q = query.length() > 80 ? query.substring(0, 80) + "…" : query;
            b.append("【搜寻】「").append(q.replace("\n", " ⏎ ")).append("」\n")
             .append("字面匹配 · ").append(ignoreCase ? "不区分大小写" : "区分大小写").append('\n');
            if (filesScanned > 0 || skippedLarge > 0 || skippedBinary > 0 || skippedDeep > 0)
                b.append("扫描 ").append(filesScanned).append(" 个文件 · 跳过 ")
                 .append(skippedLarge).append(" 个超大 / ").append(skippedBinary)
                 .append(" 个二进制 / ").append(skippedDeep).append(" 个深层目录\n");
            if (fileLimitHit) b.append("· 只扫前 ").append(MAX_FILES).append(" 个文件（到上限，后面没扫）\n");
            if (hits.isEmpty()) {
                b.append("没找到。可以换短一点的词、关掉「区分大小写」，或改用「全部文件」范围。\n");
            } else {
                b.append("命中 ").append(hits.size()).append(" 处：\n");
                int n = 0;
                for (Hit h : hits) {
                    b.append(h.wholeBlock ? "▪ 整段 " : "· 单行 ").append("第 ").append(h.line).append(" 行 · ")
                     .append(h.file).append('\n');
                    b.append("    ").append(shorten(h.text)).append('\n');
                    if (++n >= 60) { b.append("…（只列前 60 处，其余 ").append(hits.size() - 60).append(" 处未列）\n"); break; }
                }
                if (hitLimitHit) b.append("· 命中数到 ").append(MAX_HITS).append(" 上限，后面没继续找\n");
            }
            b.append("如实边界：字面匹配不是模糊搜索 / 正则；只扫公共下载、App 私有目录及两层子目录，"
                   + "二进制与超 ").append(MAX_FILE_BYTES / 1048576).append(" MiB 的文件不搜。");
            return b.toString();
        }
    }

    private static String shorten(String s) {
        String t = s.replace('\r', ' ').replace('\n', ' ').trim();
        return t.length() > 160 ? t.substring(0, 160) + "…" : t;
    }

    /** 查询按行拆好；去掉首尾空行、行尾 \r，块匹配时按 trim 比较（容忍缩进差异）。 */
    private static String[] qLines(String query, boolean ignoreCase) {
        String[] raw = query.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<String> keep = new ArrayList<String>();
        for (String r : raw) keep.add(r);
        int a = 0, z = keep.size();
        while (a < z && keep.get(a).trim().length() == 0) a++;
        while (z > a && keep.get(z - 1).trim().length() == 0) z--;
        String[] out = new String[z - a];
        for (int i = a; i < z; i++) {
            String v = keep.get(i).trim();
            out[i - a] = ignoreCase ? v.toLowerCase(Locale.US) : v;
        }
        return out;
    }

    /** 在一段文本里搜；返回逐条命中（不写文件名，file 由调用方补）。 */
    public static List<Hit> searchText(String content, String query, boolean ignoreCase) {
        List<Hit> hits = new ArrayList<Hit>();
        if (content == null || query == null) return hits;
        String q = query.trim();
        if (q.length() == 0) return hits;
        String[] c = content.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        String[] ql = qLines(query, ignoreCase);
        if (ql.length == 0) return hits;

        if (ql.length > 1) {
            // 整段连续匹配：逐行 trim 后相等，容忍前后缩进差异
            for (int i = 0; i + ql.length <= c.length && hits.size() < MAX_HITS; i++) {
                boolean ok = true;
                for (int j = 0; j < ql.length; j++) {
                    String line = c[i + j].trim();
                    if (ignoreCase) line = line.toLowerCase(Locale.US);
                    if (!line.equals(ql[j])) { ok = false; break; }
                }
                if (ok) {
                    StringBuilder first = new StringBuilder();
                    first.append(c[i].trim());
                    if (ql.length > 1) first.append(" …（连续 ").append(ql.length).append(" 行整段命中）");
                    hits.add(new Hit("(当前文本)", i + 1, first.toString(), true));
                }
            }
            if (!hits.isEmpty()) return hits;
            // 整段没命中：退回按其中任意非空行找单行命中
            for (String one : ql) {
                if (one.length() == 0) continue;
                for (int i = 0; i < c.length && hits.size() < MAX_HITS; i++) {
                    String line = ignoreCase ? c[i].toLowerCase(Locale.US) : c[i];
                    if (line.contains(one)) hits.add(new Hit("(当前文本)", i + 1, c[i], false));
                }
                if (!hits.isEmpty()) break;
            }
            return hits;
        }

        String one = ql[0];
        for (int i = 0; i < c.length && hits.size() < MAX_HITS; i++) {
            String line = ignoreCase ? c[i].toLowerCase(Locale.US) : c[i];
            if (line.contains(one)) hits.add(new Hit("(当前文本)", i + 1, c[i], false));
        }
        return hits;
    }

    /** 扫多个根目录（深度 2），把命中写进 Result，跳过规则与上限如实统计。 */
    public static Result searchFiles(List<File> roots, String query, boolean ignoreCase) {
        Result r = new Result();
        r.query = query == null ? "" : query;
        r.ignoreCase = ignoreCase;
        if (query == null || query.trim().length() == 0) return r;
        List<File> all = new ArrayList<File>();
        for (File root : roots) if (root != null) collect(root, 0, all, r);
        for (int k = 0; k < all.size() && r.filesScanned < MAX_FILES; k++) {
            File f = all.get(k);
            if (f.length() > MAX_FILE_BYTES) { r.skippedLarge++; continue; }
            byte[] data;
            try { data = readAll(f); } catch (Exception e) { continue; }
            if (!isText(data)) { r.skippedBinary++; continue; }
            r.filesScanned++;
            String txt = new String(data, StandardCharsets.UTF_8);
            List<Hit> hs = searchText(txt, query, ignoreCase);
            for (Hit h : hs) {
                if (r.hits.size() >= MAX_HITS) { r.hitLimitHit = true; break; }
                h.file = f.getAbsolutePath();
                r.hits.add(h);
            }
            if (r.hitLimitHit) break;
        }
        if (all.size() > MAX_FILES) r.fileLimitHit = true;
        return r;
    }

    private static void collect(File dir, int depth, List<File> out, Result r) {
        if (dir == null || !dir.isDirectory()) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) {
                if (depth >= 1) { r.skippedDeep++; continue; }   // 只扫根目录 + 一层子目录
                collect(f, depth + 1, out, r);
            } else if (f.isFile()) out.add(f);
        }
    }

    private static byte[] readAll(File f) throws Exception {
        long n = f.length();
        if (n > MAX_FILE_BYTES) throw new Exception("too large");
        FileInputStream in = new FileInputStream(f);
        byte[] b = new byte[(int) n];
        int off = 0, got;
        try { while (off < b.length && (got = in.read(b, off, b.length - off)) > 0) off += got; }
        finally { in.close(); }
        return b;
    }

    /** 控制字符 / NUL 占比 > 5% 判二进制，不当文本搜。 */
    public static boolean isText(byte[] d) {
        if (d.length == 0) return true;
        int bad = 0, n = Math.min(d.length, 8192);
        for (int i = 0; i < n; i++) {
            int c = d[i] & 255;
            if (c == 0 || (c < 32 && c != 9 && c != 10 && c != 13) || c == 127) bad++;
        }
        return bad * 20 < n;
    }

    public static String note() {
        return "0.125：贴一段代码 / 文本就在文件里逐行搜寻，给文件名、第几行和原文；"
             + "多行优先找整段连续命中，找不到再按任意一行找；"
             + "字面匹配，不是模糊搜索、也不把查询当正则。"
             + "如实：只扫下载 / 私有目录两层，二进制与超大文件跳过并写明数量。";
    }
}

