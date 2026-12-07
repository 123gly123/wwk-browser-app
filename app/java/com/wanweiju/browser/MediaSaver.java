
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
 * 0.25「还可以保存音乐、保存视频、保存图片」。
 *
 * 0.24 只有 VideoSaver（视频）。这版统一成三类媒体抽取，全部从**页面里真实出现的 URL**
 * 拿，不猜、不拼、不生成。抽出来交给 Dl（系统下载器）落到手机 Download，
 * 可改文件名与后缀；APK / ZIP 等二进制保存能力不变。
 *
 * 视频复用 VideoSaver（保持 0.24 的行为与测试），音乐 / 图片在这里补：
 *   音乐：mp3 m4a aac flac wav ogg opus wma amr + <audio>/<source> + JS audioUrl
 *   图片：jpg png gif webp bmp avif svg + <img src>/data-src/srcset/poster/og:image
 * 去重、绝对化、排除 data: 超长 base64（下载器不支持 data URL，不假装有）。
 */
public final class MediaSaver {
    private MediaSaver() {}

    public static final int VIDEO = 0, AUDIO = 1, IMAGE = 2;

    public static String label(int kind) {
        return kind == VIDEO ? "视频" : kind == AUDIO ? "音乐" : "图片";
    }

    public static class M {
        public String url, name;
        public int kind;
        public M(String u, int k) { url = u; kind = k; name = VideoSaver.name(u); }
    }

    private static final Pattern AUDIO_TAG = Pattern.compile(
        "(?is)<(?:audio|source)\\b[^>]*?\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern IMG_TAG = Pattern.compile(
        "(?is)<(?:img|source)\\b[^>]*?\\b(?:src|data-src|data-original)\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern SRCSET = Pattern.compile(
        "(?is)\\bsrcset\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern POSTER = Pattern.compile(
        "(?is)\\bposter\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern OGIMG = Pattern.compile(
        "(?is)<meta[^>]+(?:property|name)=[\"'](?:og:image|twitter:image)[\"'][^>]+content=[\"']([^\"']+)[\"']");
    private static final Pattern JS_AUDIO = Pattern.compile(
        "(?is)\\b(?:audioUrl|audio_url|musicUrl|music_url|mp3|songUrl|playUrl|file|src)\\s*[:=]\\s*[\"']([^\"']+\\.(?:mp3|m4a|aac|flac|wav|ogg|opus)(?:\\?[^\"']*)?)[\"']");
    private static final Pattern DIRECT_AUDIO = Pattern.compile(
        "(?i)https?://[^\\s\"'<>\\\\]+?\\.(?:mp3|m4a|aac|flac|wav|ogg|opus|wma|amr)(?:\\?[^\\s\"'<>\\\\]*)?");
    private static final Pattern DIRECT_IMAGE = Pattern.compile(
        "(?i)https?://[^\\s\"'<>\\\\]+?\\.(?:jpe?g|png|gif|webp|bmp|avif|svg)(?:\\?[^\\s\"'<>\\\\]*)?");

    /** 最近一次加载按 URL 存下的候选 */
    private static final Map<String, List<M>> BY_URL =
        java.util.Collections.synchronizedMap(new LinkedHashMap<String, List<M>>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(Map.Entry<String, List<M>> e) { return size() > 32; }
        });

    public static void put(String pageUrl, String html) {
        if (pageUrl == null) return;
        BY_URL.put(pageUrl, extract(html, pageUrl));
    }
    public static List<M> get(String pageUrl) {
        List<M> v = pageUrl == null ? null : BY_URL.get(pageUrl);
        return v == null ? new ArrayList<M>() : new ArrayList<M>(v);
    }
    public static List<M> get(String pageUrl, int kind) {
        List<M> r = new ArrayList<M>();
        for (M m : get(pageUrl)) if (m.kind == kind) r.add(m);
        return r;
    }

    /** 抽三类候选，绝对化、去重、按 视频→音乐→图片 顺序 */
    public static List<M> extract(String html, String base) {
        Set<String> seen = new LinkedHashSet<String>();
        List<M> out = new ArrayList<M>();
        if (html == null || html.length() == 0) return out;

        // 视频：复用 0.24 的抽取器，行为与测试保持一致
        for (String u : VideoSaver.extract(html, base)) {
            if (seen.add(u)) out.add(new M(u, VIDEO));
        }
        // 音乐
        List<String> au = new ArrayList<String>();
        addAll(au, AUDIO_TAG, html, base);
        addAll(au, JS_AUDIO, html, base);
        addAll(au, DIRECT_AUDIO, html, base);
        for (String u : au) {
            String low = u.toLowerCase(Locale.US);
            if (isImage(low) || low.contains(".m3u8")) continue;
            if (seen.add(u)) out.add(new M(u, AUDIO));
        }
        // 图片
        List<String> im = new ArrayList<String>();
        addAll(im, IMG_TAG, html, base);
        addAll(im, POSTER, html, base);
        addAll(im, OGIMG, html, base);
        for (String s : srcsets(html, base)) im.add(s);
        addAll(im, DIRECT_IMAGE, html, base);
        for (String u : im) {
            String low = u.toLowerCase(Locale.US);
            if (low.startsWith("data:")) continue;          // data: 下载器不支持，不假装有
            if (low.contains("favicon") || low.contains("1x1") || low.contains("pixel")
                || low.contains("spacer") || low.contains("tracking")) continue;
            if (seen.add(u)) out.add(new M(u, IMAGE));
        }
        return out;
    }

    private static List<String> srcsets(String html, String base) {
        List<String> r = new ArrayList<String>();
        Matcher m = SRCSET.matcher(html);
        while (m.find() && r.size() < 16) {
            for (String part : m.group(1).split(",")) {
                String u = part.trim().split("\\s+")[0];
                if (u.length() == 0) continue;
                if (u.startsWith("//")) u = "https:" + u;
                else if (!u.startsWith("http")) {
                    try { u = new URL(new URL(base == null ? "https://x.com/" : base), u).toString(); }
                    catch (Throwable ignore) { continue; }
                }
                r.add(u);
            }
        }
        return r;
    }

    private static void addAll(List<String> out, Pattern p, String html, String base) {
        Matcher m = p.matcher(html);
        while (m.find() && out.size() < 40) {
            String s = (m.groupCount() >= 1 ? m.group(1) : m.group()).trim();
            if (s.length() == 0) continue;
            if (s.startsWith("//")) s = "https:" + s;
            else if (s.startsWith("data:")) continue;
            else if (!s.startsWith("http")) {
                try { s = new URL(new URL(base == null ? "https://x.com/" : base), s).toString(); }
                catch (Throwable ignore) { continue; }
            }
            if (s.startsWith("http")) out.add(s);
        }
    }

    private static boolean isImage(String low) {
        return low.contains(".jpg") || low.contains(".jpeg") || low.contains(".png")
            || low.contains(".gif") || low.contains(".webp") || low.contains(".svg");
    }

    /** 默认保存名：按类型补正确后缀，m3u8/mpd 给 .mp4（流需外部工具合并，如实命名） */
    public static String fileName(M m) {
        String n = m.name;
        int q = n.indexOf('?'); if (q > 0) n = n.substring(0, q);
        int dot = n.lastIndexOf('.');
        if (dot > 0) {
            String ext = n.substring(dot).toLowerCase(Locale.US);
            if (ext.equals(".m3u8") || ext.equals(".mpd") || ext.equals(".ts")) return n + ".mp4";
            return n;
        }
        return n + (m.kind == AUDIO ? ".mp3" : m.kind == IMAGE ? ".jpg" : ".mp4");
    }
}

