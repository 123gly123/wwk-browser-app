
package com.wanweiju.browser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;

/**
 * 自己写的下载器：App 直接用 HttpURLConnection 把字节流写进手机，
 * 不调用系统下载服务、不经过任何第三方中转。
 * 支持：手动重定向、Content-Disposition 取名、实时进度、取消、
 *       自定义文件名与末尾格式、.part 临时文件原子落盘。
 */
public final class Downloader {
    private Downloader() {}

    public static class Job {
        public String url;
        public String name;          // 可自定义，含末尾格式；留空则自动推断
        public File dir;             // 落盘目录
        public volatile boolean cancel;
    }

    public interface Callback {
        void onStart(String name, long total);
        void onProgress(long done, long total);
        void onDone(File file, long size, String contentType, String finalUrl);
        void onError(String msg);
    }

    public static void run(final Job job, final Callback cb) {
        new Thread(new Runnable() {
            public void run() { doRun(job, cb); }
        }).start();
    }

    private static void doRun(Job job, Callback cb) {
        String u = job.url;
        String cdName = null;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = null;
            InputStream in = null;
            OutputStream os = null;
            File part = null;
            try {
                c = (HttpURLConnection) new URL(u).openConnection();
                c.setRequestMethod("GET");
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", Net.UA);
                c.setRequestProperty("Accept", "*/*");
                c.setRequestProperty("Accept-Encoding", "identity");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    Util.close(c.getInputStream());
                    c.disconnect();
                    if (loc == null) throw new Exception("重定向无 Location");
                    if (loc.startsWith("//")) loc = "https:" + loc;
                    else if (loc.startsWith("/")) {
                        URL base = new URL(u);
                        loc = base.getProtocol() + "://" + base.getHost() + loc;
                    }
                    u = loc;
                    continue;
                }
                if (code >= 400) throw new Exception(HttpStatus.message(code));

                String ct = c.getHeaderField("Content-Type");
                String disp = c.getHeaderField("Content-Disposition");
                cdName = nameFromDisp(disp);
                long total = -1;
                try { total = Long.parseLong(c.getHeaderField("Content-Length")); }
                catch (Exception e) { total = -1; }
                String name = pickName(job, cdName, u);
                part = new File(job.dir, "." + name + ".part");
                File out = new File(job.dir, name);
                if (out.exists()) out.delete();

                cb.onStart(name, total);
                in = c.getInputStream();
                os = new FileOutputStream(part);
                byte[] buf = new byte[32768];
                long done = 0;
                int n;
                long lastTick = 0;
                while ((n = in.read(buf)) > 0) {
                    if (job.cancel) { throw new Exception("已取消"); }
                    os.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (now - lastTick > 120) { lastTick = now; cb.onProgress(done, total); }
                }
                os.flush();
                Util.close(os); os = null;
                Util.close(in); in = null;
                cb.onProgress(done, total);
                if (job.cancel) { part.delete(); throw new Exception("已取消"); }

                if (part.renameTo(out)) {
                    cb.onDone(out, done, ct == null ? "" : ct, u);
                } else {
                    // 少数文件系统 rename 失败时回退到复制
                    copy(part, out);
                    part.delete();
                    cb.onDone(out, out.length(), ct == null ? "" : ct, u);
                }
                c.disconnect();
                return;
            } catch (Exception e) {
                if (part != null) part.delete();
                cb.onError(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                if (c != null) c.disconnect();
                return;
            } finally {
                Util.close(os); Util.close(in);
            }
        }
        cb.onError("重定向次数过多");
    }

    private static void copy(File a, File b) throws Exception {
        InputStream i = null; OutputStream o = null;
        try {
            i = new java.io.FileInputStream(a);
            o = new FileOutputStream(b);
            byte[] t = new byte[32768]; int n;
            while ((n = i.read(t)) > 0) o.write(t, 0, n);
        } finally { Util.close(i); Util.close(o); }
    }

    private static String pickName(Job job, String cdName, String url) {
        String n = job.name;
        if (n == null || n.trim().length() == 0) n = cdName;
        if (n == null || n.trim().length() == 0) n = nameFromUrl(url);
        return Store.safeName(n);
    }
    private static String nameFromDisp(String d) {
        if (d == null) return null;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?").matcher(d);
            if (m.find()) return URLDecoder.decode(m.group(1).trim(), "UTF-8");
        } catch (Exception e) {}
        return null;
    }
    public static String nameFromUrl(String u) {
        try {
            String p = new URL(u).getPath();
            int i = p.lastIndexOf('/');
            String n = i >= 0 ? p.substring(i + 1) : p;
            if (n.length() > 0 && n.length() < 120) return n;
        } catch (Exception e) {}
        return "download_" + System.currentTimeMillis();
    }
}

