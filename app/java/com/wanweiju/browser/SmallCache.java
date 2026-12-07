
package com.wanweiju.browser;

import java.io.*;
import java.nio.charset.Charset;
import java.util.*;

/**
 * 0.96：小文件本地复用索引。
 *
 * 重复下载同一 URL 且本地文件仍完整时，直接返回（毫秒级），**不联网、不发请求**。
 * 报告必须写明「本地复用，未走网络」——10 MB 在 1 ms 内「下载完成」物理上做不到，
 * 能做到的只是「已经下过的文件再点一次秒回」。
 *
 * 索引是手写轻 JSON，放 App 私有目录；不记正文、不上传。ETag 只在命中时做本地比对，
 * 不为了校验再发一次请求（那会破坏「秒回」）。要拿新版就点「重新下载」清掉这一条。
 */
public final class SmallCache {
    private SmallCache() {}

    public static final long TTL_MS = 30L * 60 * 1000;   // 30 分钟内复用，过期重新下
    private static final String IDX = "dlcache/index.txt";

    public static final class Hit {
        public boolean ok;
        public File file;
        public long len, savedAt;
        public String etag = "", reason = "";
    }

    private static File idx(android.content.Context c) {
        File d = new File(c.getFilesDir(), "dlcache");
        if (!d.exists()) d.mkdirs();
        return new File(d, "index.txt");
    }

    public static String key(String url) {
        try {
            byte[] b = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(url.getBytes("UTF-8"));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 8; i++) s.append(String.format("%02x", b[i] & 0xff));
            return s.toString();
        } catch (Throwable e) { return Integer.toHexString(url.hashCode()); }
    }

    /** 命中：本地文件存在、长度一致、未过期。不联网校验 ETag。 */
    public static Hit hit(android.content.Context c, String url, File out, File fallback) {
        Hit h = new Hit();
        Map<String, String> m = load(c);
        String k = key(url), rec = m.get(k);
        if (rec == null) { h.reason = "无缓存记录"; return h; }
        String[] p = rec.split("\\|", 4);
        if (p.length < 3) { h.reason = "缓存记录损坏"; return h; }
        long len, ts;
        try { len = Long.parseLong(p[1]); ts = Long.parseLong(p[2]); }
        catch (Exception e) { h.reason = "缓存记录损坏"; return h; }
        if (System.currentTimeMillis() - ts > TTL_MS) { h.reason = "缓存已过期"; return h; }
        File f = out.exists() ? out : fallback;
        if (f == null || !f.exists() || f.length() != len) { h.reason = "本地文件缺失或长度不符"; return h; }
        h.ok = true; h.file = f; h.len = len; h.savedAt = ts;
        h.etag = p.length > 3 ? p[3] : "";
        return h;
    }

    public static void put(android.content.Context c, String url, File f, String etag) {
        Map<String, String> m = load(c);
        m.put(key(url), f.getName() + "|" + f.length() + "|" + System.currentTimeMillis()
                + "|" + (etag == null ? "" : etag.replace("|", "")));
        save(c, m);
    }
    public static void invalidate(android.content.Context c, String url) {
        Map<String, String> m = load(c); m.remove(key(url)); save(c, m);
    }
    public static int size(android.content.Context c) { return load(c).size(); }
    public static void clear(android.content.Context c) { save(c, new LinkedHashMap<String, String>()); }

    private static Map<String, String> load(android.content.Context c) {
        LinkedHashMap<String, String> m = new LinkedHashMap<String, String>();
        File f = idx(c);
        if (!f.exists()) return m;
        try {
            byte[] b = new byte[(int) f.length()];
            FileInputStream fi = new FileInputStream(f);
            try { int off = 0; while (off < b.length) { int n = fi.read(b, off, b.length - off); if (n <= 0) break; off += n; } }
            finally { fi.close(); }
            for (String line : new String(b, 0, b.length, Charset.forName("UTF-8")).split("\n")) {
                int i = line.indexOf('=');
                if (i > 0) m.put(line.substring(0, i), line.substring(i + 1));
            }
        } catch (Throwable ignore) {}
        return m;
    }
    private static void save(android.content.Context c, Map<String, String> m) {
        try {
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, String> e : m.entrySet())
                b.append(e.getKey()).append('=').append(e.getValue()).append('\n');
            FileOutputStream fo = new FileOutputStream(idx(c));
            try { fo.write(b.toString().getBytes(Charset.forName("UTF-8"))); fo.flush(); }
            finally { fo.close(); }
        } catch (Throwable ignore) {}
    }
}

