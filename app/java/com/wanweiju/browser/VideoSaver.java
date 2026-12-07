
package com.wanweiju.browser;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.24「还可以保存视频」：从抓到的网页里抽视频 / 流媒体地址。
 *
 * 抽的是页面里真实出现的 URL，不猜、不拼、不生成。命中后交给 Dl（系统
 * DownloadManager）落到手机 Download，APK 完成后也能在「下载文件」里看。
 *
 * 支持：<video src> / <source src> / poster 排除 / 直链 mp4 m3u8 mpd webm mov mkv /
 * JS 里的 file:"..." / src:"..." / "playUrl":"..." 常见写法。HLS master 也保留。
 */
public final class VideoSaver {
    private VideoSaver() {}

    private static final Pattern SRC = Pattern.compile(
        "(?is)<(?:video|source|audio)\\b[^>]*?\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern DATA = Pattern.compile(
        "(?is)\\b(?:file|src|url|playUrl|play_url|videoUrl|video_url|stream)\\s*[:=]\\s*[\"']([^\"']+)[\"']");
    private static final Pattern DIRECT = Pattern.compile(
        "(?i)https?://[^\\s\"'<>\\\\]+?\\.(?:mp4|m4v|mov|webm|mkv|m3u8|mpd|ts)(?:\\?[^\\s\"'<>\\\\]*)?");
    private static final String[] EXT = {
        ".mp4", ".m4v", ".mov", ".webm", ".mkv", ".m3u8", ".mpd", ".ts",
        "video/", "playurl", "play_url", "m3u8", "mp4?", "stream"
    };

    /** 最近一次加载按 URL 存下的候选，供 MainActivity 的「保存视频」读 */
    private static final Map<String, List<String>> BY_URL =
        java.util.Collections.synchronizedMap(new LinkedHashMap<String, List<String>>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(Map.Entry<String, List<String>> e) {
                return size() > 32;
            }
        });

    public static void put(String pageUrl, String html) {
        if (pageUrl == null) return;
        BY_URL.put(pageUrl, extract(html, pageUrl));
    }

    public static List<String> get(String pageUrl) {
        List<String> v = pageUrl == null ? null : BY_URL.get(pageUrl);
        return v == null ? new ArrayList<String>() : new ArrayList<String>(v);
    }

    /** 抽候选并绝对化、去重、去掉明显的图片/图标 */
    public static List<String> extract(String html, String base) {
        Set<String> out = new LinkedHashSet<String>();
        if (html == null || html.length() == 0) return new ArrayList<String>(out);
        addAll(out, SRC, html, base);
        addAll(out, DATA, html, base);
        addAll(out, DIRECT, html, base);
        List<String> r = new ArrayList<String>();
        for (String u : out) {
            String low = u.toLowerCase(Locale.US);
            if (low.contains(".jpg") || low.contains(".png") || low.contains(".gif")
                || low.contains(".webp") || low.contains(".svg") || low.contains("favicon")) continue;
            boolean hit = false;
            for (String e : EXT) if (low.contains(e)) { hit = true; break; }
            if (hit && u.startsWith("http")) r.add(u);
        }
        return r;
    }

    private static void addAll(Set<String> out, Pattern p, String html, String base) {
        Matcher m = p.matcher(html);
        while (m.find()) {
            // 0.24：DIRECT 是整串匹配（无捕获组），SRC/DATA 用 group(1)
            String s = (m.groupCount() >= 1 ? m.group(1) : m.group()).trim();
            if (s.startsWith("//")) s = "https:" + s;
            else if (s.startsWith("/") || (!s.startsWith("http") && s.indexOf('.') > 0)) {
                try { s = new URL(new URL(base == null ? "https://x.com/" : base), s).toString(); }
                catch (Throwable ignore) { continue; }
            }
            if (s.startsWith("http")) out.add(s);
            if (out.size() >= 24) break;
        }
    }

    /** 给列表显示用的短名 */
    public static String name(String u) {
        String s = u;
        int q = s.indexOf('?'); if (q > 0) s = s.substring(0, q);
        int slash = s.lastIndexOf('/');
        String n = slash >= 0 ? s.substring(slash + 1) : s;
        if (n.length() == 0) n = "视频流";
        return n.length() > 52 ? n.substring(0, 52) + "…" : n;
    }

    /** 推断一个默认保存名（用户在下载对话框里仍可改） */
    public static String fileName(String u) {
        String n = name(u);
        int dot = n.lastIndexOf('.');
        if (dot > 0) {
            String ext = n.substring(dot).toLowerCase(Locale.US);
            if (ext.equals(".m3u8") || ext.equals(".mpd") || ext.equals(".ts")) return n + ".mp4";
            return n;
        }
        return n + ".mp4";
    }
}

