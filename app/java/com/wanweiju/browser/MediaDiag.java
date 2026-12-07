
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.58：把「为什么某些站嗅探不到」讲清楚，而不是只说「没抓到地址」。
 *
 * 以 B 站为例的机制（公开资料与播放器脚本可印证）：
 *   视频页 → window.__playinfo__ / x/player/wbi/playurl（WBI 签名 + Cookie + Referer）
 *   → 返回 dash.video[] / dash.audio[] 两组**分离的**轨道直链
 *   → 播放器按 Range 拉 .m4s 分片 → MediaSource / SourceBuffer 追加
 *   → video.src = URL.createObjectURL(mediaSource)，即 blob: 内存书签。
 * 所以：网络里从头到尾**不存在一个完整 MP4**；DOM 里只有 blob:；
 * 就算抓到某条 m4s，也只是某一档清晰度的一小段画面或音频。
 *
 * App 的立场（0.51 立过，本版不松）：只记录真实请求 / DOM 地址，
 * 不合并分片、不绕登录态、不破解签名、不冒充拿到了完整文件。
 * 本类只负责把「抓到了什么 / 为什么不能直接下」如实分类给人看。
 *
 * 纯 Java，无 SDK 依赖，JVM 可逐条真跑。
 */
public final class MediaDiag {
    private MediaDiag() {}

    public static final int DIRECT = 0, BLOB = 1, HLS = 2, DASH_LIST = 3,
                             SEGMENT = 4, SIGNED = 5, OTHER = 6;

    public static int kind(String url) {
        if (url == null || url.length() == 0) return OTHER;
        String l = url.toLowerCase(Locale.US);
        if (l.startsWith("blob:") || l.startsWith("data:") || l.startsWith("about:")) return BLOB;
        if (l.contains(".m3u8") || l.contains("mpegurl")) return HLS;
        if (l.contains(".mpd") || l.contains("dash+xml")) return DASH_LIST;
        int q = l.indexOf('?');
        String path = q > 0 ? l.substring(0, q) : l;
        if (path.endsWith(".m4s") || path.endsWith(".m4a") || path.endsWith(".m4v")
                || path.contains("/segment/") || path.contains("/seg-")
                || l.contains("range=") || l.contains("segmentbase"))
            return SEGMENT;
        return DIRECT;
    }

    /** 直链带时效签名：能访问但过一会儿就 403，不该说成「已保存到本地」 */
    public static boolean signed(String url) {
        if (url == null) return false;
        String l = url.toLowerCase(Locale.US);
        return l.contains("deadline=") || l.contains("&gen=") || l.contains("&oi=")
            || l.contains("trid=") || l.contains("w_rid=") || l.contains("&sign=")
            || l.contains("expires=") || l.contains("x-amz-signature")
            || l.contains("token=") || l.contains("auth_key=");
    }

    public static String label(int k) {
        switch (k) {
            case DIRECT: return "可直接下载";
            case BLOB: return "blob 内存地址";
            case HLS: return "HLS 清单";
            case DASH_LIST: return "DASH 清单";
            case SEGMENT: return "DASH 分片";
            case SIGNED: return "时效签名直链";
            default: return "其它";
        }
    }

    /** 单条地址的如实解释 */
    public static String explain(String url) {
        int k = kind(url);
        switch (k) {
            case BLOB:
                return "blob: / data: 是浏览器内存里的书签，不指向服务器文件；"
                     + "离开当前页就失效，没有可下载的直链（MSE 播放器就是这样喂画面的）。";
            case HLS:
                return "m3u8 只是播放列表，下到的是文本或一堆 .ts 碎片；App 不合并成 MP4。";
            case DASH_LIST:
                return "mpd 只是分片清单，下到的是文本；App 不解析合并。";
            case SEGMENT:
                return "m4s 是 DASH 的一小段，而且画面与声音常常分成两条独立轨道；"
                     + "单独下一段不是完整视频，App 不合并、不假装能下。";
            default:
                if (signed(url))
                    return "这条是带时效签名的直链：现在能取，过期就 403；"
                         + "需要带当前页 Referer / Cookie，App 不绕鉴权。";
                return "看起来是可直接下载的完整资源地址。";
        }
    }

    /** 按站点给机制说明；只对已知分片站说细节，其余站不编造 */
    public static String siteNote(String pageUrl) {
        String h = htmlHost(pageUrl);
        if (h.contains("bilibili") || h.contains("b23.tv"))
            return "哔哩哔哩用的是 DASH + MSE：页面先从 playurl 接口（WBI 签名 + Cookie + Referer）"
                 + "取回分离的 video / audio 轨道，再按 Range 拉 .m4s 分片，"
                 + "经 MediaSource 拼成 blob: 塞给 <video>。\n"
                 + "所以网络里压根没有一个完整 MP4，DOM 里也只有 blob 地址。\n"
                 + "App 能记到分片请求，但不会把它们合并成一个视频，也不绕登录态 / 签名。\n"
                 + "要离线保存请用站点官方的缓存 / 下载入口。";
        if (h.contains("youtube") || h.contains("youtu.be"))
            return "YouTube 同样是 DASH / HLS 分片 + 分离音轨，页面里没有完整文件直链。";
        if (h.contains("iqiyi") || h.contains("v.qq.com") || h.contains("youku")
                || h.contains("mgtv") || h.contains("douyin"))
            return "这类长视频 / 短视频站点普遍用分片流 + 时效签名，"
                 + "有时还带加密或 DRM；能播放不等于能导出完整文件。";
        if (h.length() == 0) return "当前不是 http(s) 页面，或页面还没加载完成。";
        return "这个站点没有命中已知分片机制。若仍没抓到，多半是："
             + "① 媒体要点了播放才发请求；② 地址是 blob: / MSE 内存流；"
             + "③ 资源在跨域 iframe 里；④ 站点要求登录或校验 Referer。";
    }

    /** 嗅探列表为空时给的完整解释，不再只说「没抓到」 */
    public static String whyEmpty(String pageUrl) {
        return "本页还没记录到媒体地址。按机制最常见四种原因：\n\n"
             + "① 还没点播放 —— 流媒体要等用户点了播放才发分片请求；\n"
             + "② 是 blob: / MSE 内存流 —— DOM 里只有 blob 书签，没有 http 直链；\n"
             + "③ 音视频分离 + 分片（B 站这类）—— 网络里只有 .m4s 小段，不存在完整 MP4；\n"
             + "④ 资源在跨域 iframe / 需要登录 / 校验 Referer。\n\n"
             + siteNote(pageUrl)
             + "\n\nApp 只记录真实出现或真实发出的地址，不猜、不拼、不破解、不合并分片。";
    }

    public static String honestNote() {
        return "如实边界：blob: / MSE 没有可下载直链；m3u8 / mpd 只是清单；"
             + "m4s 是分离轨道的分片，App 不合并成完整 MP4；"
             + "时效签名直链过期即失效，校验严格的站仍可能 403。"
             + "能播放 ≠ 能导出文件，这不是嗅探功能坏了。";
    }

    private static String htmlHost(String url) {
        if (url == null) return "";
        String s = url.toLowerCase(Locale.US);
        int p = s.indexOf("://");
        if (p >= 0) s = s.substring(p + 3);
        int cut = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '/' || c == '?' || c == '#') { cut = i; break; }
        }
        if (cut >= 0) s = s.substring(0, cut);
        return s;
    }
}

