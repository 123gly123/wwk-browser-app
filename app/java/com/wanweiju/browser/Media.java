
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 0.18 视频 / 画质 / 全屏。
 *
 * 先把话说直（App 内设置里也这么写）：
 * **不能把网站只有 360p 的源凭空变成 4K**。源里没有的像素造不出来，任何 App 都不行。
 * 能做的是「永远选这个站提供的最高那一档，且不再往下掉」：
 *   ① HLS master playlist 自己解析，把 BANDWIDTH/RESOLUTION 最大的 variant 单独返回
 *   ② 注入脚本关掉省流、开硬件解码提示、fullscreen 可用、不锁低清
 *   ③ 视频分片 / manifest 一律不进广告拦截、不进 DNS 代发
 *   ④ 全屏走 WebChromeClient 的 custom view，隐藏状态栏与底栏
 *   ⑤ DASH/Shaka/dash.js 各站私有 API 不统一，只做「尽力提示」，不假装能强制
 *
 * 全部自写解析，不依赖第三方播放器库。
 */
public final class Media {
    private Media() {}

    /** 视频相关资源：广告规则与 DNS 代发都绝不碰（Windy 的瓦片/视频同理） */
    public static boolean isMediaUrl(String low) {
        int q = low.indexOf('?'); if (q > 0) low = low.substring(0, q);
        return low.endsWith(".mp4") || low.endsWith(".m4v") || low.endsWith(".webm")
            || low.endsWith(".m3u8") || low.endsWith(".mpd") || low.endsWith(".ts")
            || low.endsWith(".m4s") || low.endsWith(".m4a") || low.endsWith(".mp3")
            || low.endsWith(".aac") || low.endsWith(".flv") || low.endsWith(".mov")
            || low.endsWith(".m2ts") || low.endsWith(".mkv") || low.endsWith(".ogv")
            || low.endsWith(".wasm") || low.endsWith(".vtt") || low.endsWith(".srt")
            || low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
            || low.endsWith(".gif") || low.endsWith(".webp") || low.endsWith(".avif");
    }

    /** 是否是需要选最高档的 HLS 主列表 */
    public static boolean isMasterPlaylist(String body) {
        return body != null && body.contains("#EXTM3U") && body.contains("#EXT-X-STREAM-INF");
    }

    /**
     * 从 HLS master 里挑 BANDWIDTH 最大（其次 RESOLUTION 面积最大）的那一组，
     * 返回只含这一组的精简 master。播放器照常去拉对应的子列表，流程不变。
     * 已经是 media playlist（含 #EXTINF）或解析不出就返回 null，表示不改。
     */
    public static String highestVariant(String body) {
        if (!isMasterPlaylist(body) || body.contains("#EXTINF")) return null;
        String[] lines = body.split("\\r?\\n");
        String bestTag = null, bestUri = null;
        long bestBw = -1; int bestPixels = -1;
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].trim();
            if (!l.startsWith("#EXT-X-STREAM-INF")) continue;
            long bw = attrLong(l, "BANDWIDTH");
            int px = resolutionPixels(attr(l, "RESOLUTION"));
            // 找这一行之后第一条非注释、非空行当 URI
            String uri = "";
            for (int j = i + 1; j < lines.length; j++) {
                String u = lines[j].trim();
                if (u.length() == 0) continue;
                if (u.startsWith("#")) break;      // 下一组开始了，没 URI
                uri = u; break;
            }
            if (uri.length() == 0) continue;
            if (bw > bestBw || (bw == bestBw && px > bestPixels)) {
                bestBw = bw; bestPixels = px; bestTag = l; bestUri = uri;
            }
        }
        if (bestTag == null || bestUri == null) return null;
        // 保留 #EXTM3U 与独立媒体声明（如 #EXT-X-INDEPENDENT-SEGMENTS），不丢全局头
        StringBuilder b = new StringBuilder("#EXTM3U\n");
        for (String l : lines) {
            String t = l.trim();
            if (t.startsWith("#EXT-X-VERSION") || t.startsWith("#EXT-X-INDEPENDENT-SEGMENTS")
                || t.startsWith("#EXT-X-MEDIA:") && t.contains("TYPE=AUDIO")
                || t.startsWith("#EXT-X-MEDIA:") && t.contains("TYPE=SUBTITLES")) {
                b.append(t).append('\n');
            }
        }
        b.append(bestTag).append('\n').append(bestUri).append('\n');
        return b.toString();
    }

    private static String attr(String tag, String key) {
        int i = tag.indexOf(key + "=");
        if (i < 0) return "";
        int s = i + key.length() + 1;
        if (s >= tag.length()) return "";
        if (tag.charAt(s) == '"') {
            int e = tag.indexOf('"', s + 1);
            return e > s ? tag.substring(s + 1, e) : "";
        }
        int e = s;
        while (e < tag.length() && tag.charAt(e) != ',' && tag.charAt(e) != ' ') e++;
        return tag.substring(s, e);
    }

    private static long attrLong(String tag, String key) {
        try { return Long.parseLong(attr(tag, key).trim()); }
        catch (Exception e) { return 0; }
    }

    /** "1920x1080" → 2073600；解析不了给 0 */
    public static int resolutionPixels(String r) {
        if (r == null) return 0;
        int x = r.toLowerCase(Locale.US).indexOf('x');
        if (x <= 0) return 0;
        try {
            return Integer.parseInt(r.substring(0, x).trim())
                 * Integer.parseInt(r.substring(x + 1).trim());
        } catch (Exception e) { return 0; }
    }

    /**
     * 注入脚本：不降质 + 全屏可用 + 尽力把常见播放器的 ABR 锁到最高档。
     * 只改播放参数，不改页面文字，不删节点。
     * 说明：dash.js / Shaka / hls.js 的 API 各站私有，这里用「存在就调」的方式尽力而为，
     * 调不到不影响页面；真正确定生效的是 HLS master 选档（在 native 层做）。
     */
    public static String maxQualityJs() {
        return "javascript:(function(){try{"
            + "if(window.__wwjHQ)return;window.__wwjHQ=1;"
            + "var vs=document.getElementsByTagName('video');"
            + "for(var i=0;i<vs.length;i++){var v=vs[i];"
            + " try{v.setAttribute('preload','auto');}catch(e){}"
            + " try{v.setAttribute('playsinline','');}catch(e){}"
            + " try{v.controls=true;}catch(e){}"
            + " try{v.webkitEnterFullscreen&&(v.dataset.wwjFull='1');}catch(e){}"
            + " try{if(v.style.objectFit!=='contain')v.style.objectFit='contain';}catch(e){}"
            + " try{if(v.style.maxWidth)v.style.maxWidth='none';}catch(e){}"
            + "}"
            // hls.js：关掉 capLevelToPlayerSize（它会按窗口小尺寸锁低清）
            + "try{if(window.Hls&&Hls.isSupported()){"
            + "  window.__wwjHlsCfg={capLevelToPlayerSize:false,startLevel:-1,autoLevelCapping:-1,"
            + "     maxBufferLength:60,maxMaxBufferLength:120,abrEwmaDefaultEstimate:5e6};"
            + "}}catch(e){}"
            /* 0.39：旧版 for(var k in window) 遍历 window 全部属性并试探调用，
               B 站这类 SPA 上属性成千上万、还会触发 getter 副作用，明显拖慢交互。
               改成只认几个已知播放器全局名，最多 4 次探测。 */
            + "try{var ns=['hls','player','dashPlayer','shakaPlayer','videoPlayer'];"
            + "for(var i=0;i<ns.length;i++){var o=window[ns[i]];if(!o)continue;"
            + "  if(typeof o.nextLevel==='number'&&o.levels){try{o.currentLevel=o.levels.length-1;o.loadLevel=o.levels.length-1;}catch(e){}}"
            + "  if(o.getBitrateInfoListFor&&o.getSettings){try{o.updateSettings({streaming:{abr:{autoSwitchBitrate:{video:false},initialBitrate:{video:1e9}}}});}catch(e){}}"
            + "  if(o.configure&&o.getConfiguration&&o.getConfiguration().abr){try{o.configure({abr:{enabled:false},streaming:{bufferingTime:30}});}catch(e){}}"
            + "}}catch(e){}"
            + "}catch(e){}})()";
    }

    /* 0.25：按版本需求调整（注释已中性化，不收录对话原文）
     * 之前那一层是给系统 WebView 注入的 hook；系统 WebView 已在
     * 0.24 停用，这层既用不上也不是用户要的「单内核优化」，整段删除，不留死代码。
     */
    /**
     * 只有「看起来像 HLS 主列表」的 URL 才值得多花一次请求去改写。
     * 旧版对每一个 .m3u8（包括分片用的 media playlist）都先 fetch 一遍，
     * 分片列表被无谓重发 → 视频起播变慢甚至卡。这里先按路径特征筛掉绝大多数。
     */
    public static boolean mayBeMaster(String low) {
        if (low == null || !low.contains(".m3u8")) return false;
        String u = low.toLowerCase(Locale.US);
        // 明确是分片/子列表的，直接放行
        String[] seg = { "/seg", "/chunk", "/fragment", "/part", "/ts/", "media-", "video-", "audio-", "sub-" };
        for (String s : seg) if (u.contains(s)) return false;
        // 明确是主列表的
        String[] master = { "master", "index.m3u8", "playlist.m3u8", "top.m3u8", "main.m3u8",
                            "manifest.m3u8", "hls.m3u8", "/index/", "m3u8?type=master" };
        for (String s : master) if (u.contains(s)) return true;
        // 兜底：路径里没有明显层级编号的短 m3u8 也试一次（如 /live/abc.m3u8）
        int q = u.indexOf('?');
        String path = q > 0 ? u.substring(0, q) : u;
        int slash = path.lastIndexOf('/');
        String file = slash >= 0 ? path.substring(slash + 1) : path;
        return file.length() > 0 && file.length() <= 28 && !file.matches(".*\\d{4,}.*");
    }

    /** HLS 改写结果缓存：URL → 精简 master；null 表示「不是 master，别再 fetch」 */
    private static final Map<String, String> HLS_CACHE =
        new LinkedHashMap<String, String>(64, 0.75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 128; }
        };
    private static final Object HLS_LOCK = new Object();

    /** 带缓存的选档：命中缓存直接返回，未命中标记 null 的下次不再请求 */
    public static boolean hlsCached(String url) {
        synchronized (HLS_LOCK) { return HLS_CACHE.containsKey(url); }
    }
    public static String hlsGet(String url) {
        synchronized (HLS_LOCK) { return HLS_CACHE.get(url); }
    }
    public static void hlsPut(String url, String body) {
        synchronized (HLS_LOCK) { HLS_CACHE.put(url, body); }
    }
    public static void hlsClear() {
        synchronized (HLS_LOCK) { HLS_CACHE.clear(); }
    }
    public static int hlsSize() {
        synchronized (HLS_LOCK) { return HLS_CACHE.size(); }
    }
}

