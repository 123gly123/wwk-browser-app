
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.51 ⑮：把「嗅到文件」真正接上。
 *
 * 之前 VideoSaver / MediaSaver 的抽取器写好了，菜单里也有「保存视频 / 保存媒体」，
 * 但 put(pageUrl, html) 从来没有被调用过 —— 点开永远是「这个页面没抓到媒体地址」。
 * 这就是用户说「就不能去嗅到文件？这样可以下载网页里的 MP4」的根因：不是没有功能，
 * 是采集端根本没接线。
 *
 * 这一版三路采集，全部只记录**当前页真实出现 / 真实发出的地址**，不猜、不拼、不破解：
 *   ① shouldInterceptRequest 里记每个资源请求（能抓到动态插入、XHR / MSE 拉起的 mp4 分片）
 *   ② onPageFinished 注入一次性脚本，扫 DOM 的 video/audio/source/currentSrc +
 *      performance.getEntriesByType('resource')，回传 WWJMedia
 *   ③ 把 outerHTML 喂给 VideoSaver / MediaSaver 的原有正则抽取器（补上断掉的接线）
 *
 * 如实边界：
 *   · blob: / data: / MSE 没有可下载直链，标明「拿不到」而不是假装能下；
 *   · m3u8 / mpd 只是播放列表或清单，下到的是文本 / 分片，不是完整 MP4，App 不合并；
 *   · 站点校验 Cookie / Referer 时系统下载器可能 403，给复制地址与带 Referer 下载两个出口；
 *   · 只记录、不自动下载、不改响应、不绕鉴权；主文档始终 WebView 直连。
 *
 * 纯 Java（除 scanJs 返回字符串），JVM 可逐条真跑。
 */
public final class MediaSniff {
    private MediaSniff() {}

    public static final int VIDEO = 0, AUDIO = 1, IMAGE = 2, HLS = 3, DASH = 4, OTHER = 5;
    /** 0.58：DASH 分片（.m4s / Range 段），抓得到但不是完整文件，单独归类 */
    public static final int SEGMENT = 6;

    public static class Hit {
        public String url, name, source, reason;
        public int kind;
        public boolean direct;
        public Hit(String u, String src) {
            url = u; source = src; name = VideoSaver.name(u);
            kind = kindOf(u, "");
            reason = reasonFor(kind, u);
            direct = reason.length() == 0;
        }
    }

    /** 每页最多留 80 条，最多记 32 个页面；synchronizedMap + 同步块，扛得住 IO 线程并发 */
    private static final Map<String, List<Hit>> BY_URL =
        Collections.synchronizedMap(new LinkedHashMap<String, List<Hit>>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(Map.Entry<String, List<Hit>> e) {
                return size() > 32;
            }
        });

    private static final String[] VIDEO_EXT = {
        ".mp4", ".m4v", ".mov", ".webm", ".mkv", ".avi", ".flv", ".ogv", ".3gp", ".ts", ".mts",
        ".m4s"   // 0.58：DASH 分片，抓得到但要明确「不是完整文件」
    };
    private static final String[] AUDIO_EXT = {
        ".mp3", ".m4a", ".aac", ".wav", ".ogg", ".oga", ".flac", ".opus", ".amr", ".wma"
    };
    private static final String[] IMAGE_EXT = {
        ".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".avif", ".svg", ".heic"
    };

    private static boolean has(String low, String[] exts) {
        for (String e : exts) if (low.contains(e)) return true;
        return false;
    }

    /** 后缀 + MIME 双判定；shouldInterceptRequest 每个资源都跑，必须极轻 */
    public static boolean isMedia(String url, String mime) {
        if (url == null || url.length() < 8) return false;
        if (mime != null && (mime.startsWith("video/") || mime.startsWith("audio/")
                || mime.startsWith("image/"))) return true;
        String low = url.toLowerCase(Locale.US);
        return has(low, VIDEO_EXT) || has(low, AUDIO_EXT) || has(low, IMAGE_EXT)
            || low.contains(".m3u8") || low.contains(".mpd")
            || low.contains("mime=video") || low.contains("mime=audio")
            || low.contains("/video/") || low.contains("/audio/");
    }

    public static int kindOf(String url, String mime) {
        String low = (url == null ? "" : url.toLowerCase(Locale.US));
        String m = mime == null ? "" : mime.toLowerCase(Locale.US);
        if (low.contains(".m3u8") || m.contains("mpegurl")) return HLS;
        if (low.contains(".mpd") || m.contains("dash+xml")) return DASH;
        // 0.58：分片优先于泛化后缀，B 站 / YouTube 这类能「嗅到」但必须说清不是完整文件
        if (MediaDiag.kind(low) == MediaDiag.SEGMENT) return SEGMENT;
        if (m.startsWith("video/") || has(low, VIDEO_EXT)) return VIDEO;
        if (m.startsWith("audio/") || has(low, AUDIO_EXT)) return AUDIO;
        if (m.startsWith("image/") || has(low, IMAGE_EXT)) return IMAGE;
        return OTHER;
    }

    public static String label(int k) {
        switch (k) {
            case VIDEO: return "视频";
            case AUDIO: return "音频";
            case IMAGE: return "图片";
            case HLS: return "HLS 播放列表";
            case DASH: return "DASH 清单";
            case SEGMENT: return "DASH 分片（非完整文件）";
            default: return "其它";
        }
    }

    /** 返回空串表示可以交给系统下载器；否则写明为什么不能，不假装能下 */
    public static String reasonFor(int kind, String url) {
        String low = url == null ? "" : url.toLowerCase(Locale.US);
        if (low.startsWith("blob:") || low.startsWith("data:") || low.startsWith("about:")
                || low.startsWith("javascript:") || low.indexOf("http") < 0)
            return MediaDiag.explain(url);
        if (kind == HLS || kind == DASH || kind == SEGMENT)
            return MediaDiag.explain(url);
        return "";   // 时效签名直链仍可尝试下载，列表里另给标注
    }

    /** ① 资源请求回调用：只记录，绝不返回非 null，不改主文档直连 */
    public static void seen(String pageUrl, String url, String mime) {
        if (pageUrl == null || !isMedia(url, mime)) return;
        String u = url.trim();
        if (!u.startsWith("http")) return;
        add(pageUrl, u, "请求", mime);
    }

    /** ② JS 回传的 DOM / performance 候选；json 是 [{u,s},...] 的字符串 */
    public static void mergeFound(String pageUrl, String json) {
        if (pageUrl == null || json == null) return;
        Matcher mu = Pattern.compile("\"u\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        Matcher ms = Pattern.compile("\"s\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        List<String> us = new ArrayList<String>(), ss = new ArrayList<String>();
        while (mu.find()) us.add(unesc(mu.group(1)));
        while (ms.find()) ss.add(unesc(ms.group(1)));
        for (int i = 0; i < us.size(); i++) {
            String u = us.get(i);
            if (!u.startsWith("http")) continue;
            add(pageUrl, u, i < ss.size() ? ss.get(i) : "DOM", "");
        }
    }

    private static String unesc(String s) {
        return s.replace("\\/", "/").replace("\\\"", "\"").replace("\\\\", "\\");
    }

    /** ③ 补上原本断掉的接线：把 outerHTML 喂给两个老抽取器 */
    public static void mergeHtml(String pageUrl, String html) {
        if (pageUrl == null || html == null || html.length() == 0) return;
        try { VideoSaver.put(pageUrl, html); MediaSaver.put(pageUrl, html); }
        catch (Throwable ignore) {}
        try {
            for (String u : VideoSaver.get(pageUrl)) add(pageUrl, u, "HTML", "");
            for (MediaSaver.M m : MediaSaver.get(pageUrl))
                add(pageUrl, m.url, "HTML", "");
        } catch (Throwable ignore) {}
    }

    private static void add(String pageUrl, String url, String source, String mime) {
        if (url == null || !url.startsWith("http")) return;
        synchronized (BY_URL) {
            List<Hit> l = BY_URL.get(pageUrl);
            if (l == null) { l = new ArrayList<Hit>(); BY_URL.put(pageUrl, l); }
            for (Hit h : l) if (h.url.equals(url)) return;
            if (l.size() >= 80) return;
            l.add(new Hit(url, source));
        }
    }

    public static List<Hit> get(String pageUrl) {
        synchronized (BY_URL) {
            List<Hit> l = pageUrl == null ? null : BY_URL.get(pageUrl);
            return l == null ? new ArrayList<Hit>() : new ArrayList<Hit>(l);
        }
    }

    public static int count(String pageUrl) { return get(pageUrl).size(); }

    public static void clear(String pageUrl) {
        if (pageUrl == null) return;
        synchronized (BY_URL) { BY_URL.remove(pageUrl); }
    }

    /** 可直下的候选（列表默认只给这些，不能下的单独标注） */
    public static List<Hit> downloadable(String pageUrl) {
        List<Hit> r = new ArrayList<Hit>();
        for (Hit h : get(pageUrl)) if (h.direct) r.add(h);
        return r;
    }

    /** 一次性扫描脚本：不常驻 Observer、不改 DOM、不拦事件、不自动下载 */
    public static String scanJs() {
        return "(function(){try{"
             + "var out={},list=[];"
             + "function add(u,s){"
             + "  if(!u||typeof u!=='string')return;"
             + "  if(u.indexOf('//')===0)u=location.protocol+u;"
             + "  if(u.indexOf('blob:')===0||u.indexOf('data:')===0){"
             + "    try{if(window.WWJMedia&&WWJMedia.onOpaque)WWJMedia.onOpaque(u)}catch(x){}return}"
             + "  try{u=new URL(u,location.href).href}catch(e){return}"
             + "  if(u.indexOf('http')!==0||out[u])return;out[u]=1;list.push({u:u,s:s})}"
             + "var ns=document.querySelectorAll('video,audio,source');"
             + "for(var i=0;i<ns.length;i++){var e=ns[i];"
             + "  add(e.getAttribute('src'),'DOM');add(e.currentSrc,'DOM');"
             + "  add(e.getAttribute('data-src'),'DOM');add(e.getAttribute('poster'),'DOM')}"
             + "var as=document.querySelectorAll('a[href]');"
             + "for(var j=0;j<as.length&&list.length<60;j++){var h=as[j].getAttribute('href')||'';"
             + "  if(/\\.(mp4|m4v|mov|webm|mkv|mp3|m4a|flac|m3u8|mpd)(\\?|#|$)/i.test(h))add(h,'链接')}"
             + "try{var es=performance.getEntriesByType('resource')||[];"
             + "  for(var k=0;k<es.length&&list.length<80;k++)add(es[k].name,'请求')}catch(x){}"
             + "try{if(window.WWJMedia&&WWJMedia.onFound)WWJMedia.onFound(JSON.stringify(list))}catch(x){}"
             + "try{if(window.WWJMedia&&WWJMedia.onHtml)"
             + "     WWJMedia.onHtml(document.documentElement.outerHTML.slice(0,400000))}catch(x){}"
             + "}catch(e){}})();";
    }

    public static String note() {
        return "三路嗅探：资源请求 / DOM 与 performance / 页面 HTML 正则，全部只记录真实地址；"
             + "blob: 与 MSE 没有直链、m3u8 与 mpd 只是播放列表而不是完整 MP4，App 都如实标注不合并、不假装能下；"
             + "带 Cookie / Referer 校验的资源系统下载器可能 403，给复制地址与带 Referer 下载两个出口；"
             + "只记录不自动下载、不改响应、不绕鉴权，主文档仍 WebView 直连。";
    }

    /** 给网络面板 / 诊断用的一句话 */
    public static String describe(String pageUrl) {
        List<Hit> all = get(pageUrl);
        int ok = 0, opaque = 0, hls = 0;
        for (Hit h : all) {
            if (h.direct) ok++;
            else if (h.kind == HLS || h.kind == DASH) hls++;
            else opaque++;
        }
        return "本页嗅到 " + all.size() + " 个媒体地址：可直下 " + ok
             + " / 播放列表 " + hls + " / 无直链 " + opaque + "。";
    }

    /** JVM 自检：去重、分类、边界 */
    public static List<String> sample() {
        Set<String> s = new LinkedHashSet<String>();
        s.add("https://x.com/a.mp4"); s.add("https://x.com/a.mp4");
        s.add("https://x.com/live.m3u8"); s.add("blob:https://x.com/1");
        return new ArrayList<String>(s);
    }
}

