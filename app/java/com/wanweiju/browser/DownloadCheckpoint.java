
package com.wanweiju.browser;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.95：段级检查点。轻量手写 JSON（不引第三方库），记录资源身份与每段完成状态。
 * 资源身份不符（URL / 总长 / ETag 任一变化）直接拒绝续传 —— 宁可全量重下，也不带病拼包。
 */
public final class DownloadCheckpoint {
    public DownloadCheckpoint() {}

    public String url = "", etag = "";
    public long total, savedAt;
    public int segments;
    public final List<Integer> done = new ArrayList<Integer>();

    public String toJson() {
        StringBuilder b = new StringBuilder();
        b.append("{\"v\":1,\"url\":\"").append(esc(url)).append("\"")
         .append(",\"etag\":\"").append(esc(etag)).append("\"")
         .append(",\"total\":").append(total)
         .append(",\"segments\":").append(segments)
         .append(",\"savedAt\":").append(savedAt)
         .append(",\"done\":[");
        for (int i = 0; i < done.size(); i++) {
            if (i > 0) b.append(',');
            b.append(done.get(i));
        }
        return b.append("]}").toString();
    }

    public static DownloadCheckpoint parse(String s) {
        DownloadCheckpoint c = new DownloadCheckpoint();
        if (s == null) return c;
        c.url = str(s, "url"); c.etag = str(s, "etag");
        c.total = num(s, "total"); c.segments = (int) num(s, "segments");
        c.savedAt = num(s, "savedAt");
        String arr = between(s, "\"done\":[", "]");
        if (arr != null && arr.length() > 0)
            for (String x : arr.split(",")) {
                try { c.done.add(Integer.parseInt(x.trim())); } catch (Exception ignore) {}
            }
        return c;
    }

    /** 与当前源比对，返回是否允许续传；拒绝原因写进 reason */
    public static class Verdict { public boolean ok; public String reason = ""; }
    public static Verdict check(DownloadCheckpoint c, String url, long total, String etag, int segments) {
        Verdict v = new Verdict();
        if (c == null || c.segments != segments || c.done.size() != segments) {
            v.reason = "检查点段数不符"; return v;
        }
        if (c.total != total) { v.reason = "文件总长变了"; return v; }
        if (!c.url.equals(url)) { v.reason = "下载地址变了"; return v; }
        if (etag != null && etag.length() > 0 && c.etag.length() > 0 && !c.etag.equals(etag)) {
            v.reason = "资源身份 ETag 变了"; return v;
        }
        v.ok = true; return v;
    }

    public static void save(File f, DownloadCheckpoint c) throws Exception {
        c.savedAt = System.currentTimeMillis();
        FileOutputStream fo = new FileOutputStream(f);
        try { fo.write(c.toJson().getBytes(Charset.forName("UTF-8"))); fo.flush(); }
        finally { fo.close(); }
    }
    public static DownloadCheckpoint load(File f) throws Exception {
        if (!f.exists()) return null;
        byte[] b = new byte[(int) f.length()];
        java.io.FileInputStream fi = new java.io.FileInputStream(f);
        try { int off = 0; while (off < b.length) { int n = fi.read(b, off, b.length - off); if (n <= 0) break; off += n; } }
        finally { fi.close(); }
        return parse(new String(b, 0, b.length, Charset.forName("UTF-8")));
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }
    /** 扫描到未转义的收尾引号为止，避免 ETag 里的 \" 提前截断 */
    private static String str(String s, String key) {
        String tag = "\"" + key + "\":\"";
        int i = s.indexOf(tag);
        if (i < 0) return "";
        int j = i + tag.length();
        StringBuilder b = new StringBuilder();
        while (j < s.length()) {
            char ch = s.charAt(j);
            if (ch == '\\' && j + 1 < s.length()) {
                char nx = s.charAt(j + 1);
                if (nx == '"' || nx == '\\' || nx == 'n' || nx == 'r') {
                    b.append(nx == 'n' ? '\n' : nx == 'r' ? '\r' : nx);
                    j += 2; continue;
                }
            }
            if (ch == '"') break;
            b.append(ch); j++;
        }
        return b.toString();
    }
    private static long num(String s, String key) {
        String v = between(s, "\"" + key + "\":", ",");
        if (v == null) v = between(s, "\"" + key + "\":", "}");
        if (v == null) return 0;
        try { return Long.parseLong(v.trim()); } catch (Exception e) { return 0; }
    }
    private static String between(String s, String a, String b) {
        int i = s.indexOf(a);
        if (i < 0) return null;
        int j = s.indexOf(b, i + a.length());
        if (j < 0) return null;
        return s.substring(i + a.length(), j);
    }
}

