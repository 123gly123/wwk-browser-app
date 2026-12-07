
package com.wanweiju.browser;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 纯本地拦截 + 页面内广告清除，不联网拉规则库。
 *
 * 0.8 修正「部分网页打不开」的根因：
 * 旧版用 url.contains("adview"/"adclick"/"/ad/") 这类裸子串匹配整个 URL，
 * 连主文档都拦。目标网页路径只要带这些词，主 HTML 就被替换成空白 → 白屏。
 * 现在：主文档与同站资源一律放行；广告域名按 host 后缀精确匹配；
 * 广告路径按 URL path 的「完整分段」匹配，不再用 contains。
 */
public final class Guard {
    private Guard() {}

    /** 完整广告域名：host 相等或以 .xxx 结尾才算命中，不再用 contains */
    private static final String[] AD_HOST = {
        // Google 广告系
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "googletagmanager.com", "adservice.google.com", "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com", "securepubads.g.doubleclick.net", "ad.doubleclick.net",
        // 国内联盟
        "union.baidu.com", "pos.baidu.com", "cpro.baidu.com", "dsp.baidu.com",
        "wangmeng.baidu.com", "cpro.baidustatic.com", "dup.baidustatic.com",
        "e.qq.com", "gdt.qq.com", "afp.qq.com", "ads.sohu.com", "ad.163.com", "g.163.com",
        "ad.sina.com.cn", "sax.sina.com.cn", "saxn.sina.com.cn", "admaster.com.cn",
        "adpush.cn", "adchina.com", "ipinyou.com", "widesky.cn", "allyes.com",
        "mediav.com", "adsame.com", "adsame.com", "youmi.net", "domob.cn", "guomob.com",
        // 海外联盟 / 弹窗
        "adnxs.com", "adsystem.com", "popads.net", "adcolony.com", "unityads.unity3d.com",
        "applovin.com", "taboola.com", "outbrain.com", "mgid.com", "exoclick.com",
        "juicyads.com", "trafficjunky.com", "admob.com", "adtrack.com", "adsrv.com",
        "zedo.com", "adblade.com", "adition.com", "criteo.com", "rubiconproject.com",
        "pubmatic.com", "openx.net", "smartadserver.com", "revcontent.com", "contentad.net",
        "adsupply.com", "propellerads.com", "adcash.com", "hilltopads.com", "clickadu.com",
        // 追踪 / 统计（不显示广告但拖慢首屏，默认一起拦）
        "google-analytics.com", "analytics.google.com", "hm.baidu.com", "cnzz.com",
        "51.la", "umeng.com", "umengcloud.com", "sentry.io", "hotjar.com", "mixpanel.com",
        "scorecardresearch.com", "quantserve.com", "newrelic.com", "branch.io", "appsflyer.com"
    };
    /**
     * 路径「段」全等才命中。
     * 故意不放 banner / popup / gg / union 这类通用词：第三方 CDN 上
     * /banner/hero.jpg 很可能是正常配图，拦了会让页面缺图，看起来也像「打不开」。
     */
    private static final String[] AD_SEG = {
        "ads", "advert", "advertisement", "adslot", "adview", "adclick",
        "popunder", "interstitial", "adserver", "adserving", "adx", "adpos",
        "adunit", "adzone", "adcode", "adimg", "adframe", "adbox", "adbanner",
        "ad-banner", "adcontainer", "ad-wrapper", "advertise", "advertising",
        "sponsor", "sponsored", "promotion", "cpm", "cpc", "popads", "prebid"
    };
    /** 搜索结果里出现这些词的条目直接丢掉（标题/URL/摘要都查，不碰网页正文） */
    private static final String[] RESULT_AD_WORD = {
        "赞助", "广告投放", "推广链接", "点击下载app", "立即下载app", "打开app查看更多",
        "sponsored", "sponsered", "promoted", "advertisement", "ad choices", "adchoices",
        "投放平台", "广告联盟", "竞价排名", "商务合作请联系"
    };
    private static final String[] WHITE_HOST = {
        "github.com", "mozilla.org", "w3school.com.cn", "runoob.com", "stackoverflow.com",
        "wikipedia.org", "feijipan.com", "localhost", "windy.com", "windy.app"
    };
    /** 这些是唤起外部 App 的 scheme，不是网页；拦掉它们不影响「打开任何网页」 */
    private static final String[] BAD_SCHEME = {
        "intent:", "market:", "tel:", "sms:", "smsto:", "mailto:", "weixin:", "alipays:",
        "mqq:", "mqqapi:", "tbopen:", "taobao:", "jdlinking:", "baiduboxapp:",
        "android-app:", "vnd.youtube:", "fb:", "twitter:", "line:", "whatsapp:",
        "bilibili://", "zhihu://", "douyin://", "snssdk", "openapp.jdmobile:"
    };

    public static final AtomicInteger blockedAds = new AtomicInteger(0);      // 资源层拦截数
    public static final AtomicInteger removedAds = new AtomicInteger(0);      // 页面内清除容器数

    /** 只用于判断唤起第三方 App；http/https 永远返回 false */
    public static boolean isBadScheme(String url) {
        if (url == null) return false;
        String t = url.toLowerCase(Locale.US);
        if (t.startsWith("http://") || t.startsWith("https://") || t.startsWith("file://")
                || t.startsWith("about:") || t.startsWith("data:") || t.startsWith("javascript:")
                || t.startsWith("content://")) return false;
        for (String s : BAD_SCHEME) if (t.startsWith(s)) return true;
        return true;
    }

    public static boolean isAd(String url) { return isAd(url, null, false); }

    /** 兼容旧调用 */
    public static boolean isAutoJump(String from, String to, boolean userGesture) {
        return isBadScheme(to);
    }

    /**
     * @param mainHost   当前主页面 host
     * @param mainFrame  这个请求是不是主文档本身 —— 主文档永远放行
     */
    public static boolean isAd(String url, String mainHost, boolean mainFrame) {
        if (url == null) return false;
        // ① 主文档 / 非 http 资源，一律不拦。这是「部分网页打不开」的关键修复。
        if (mainFrame) return false;
        String u = url.toLowerCase(Locale.US);
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false;

        String h = host(url);
        if (h.length() == 0) return false;
        for (String w : WHITE_HOST) if (h.equals(w) || h.endsWith("." + w)) return false;

        // ② 同站资源：只按「强广告段」拦，弱词（ads / advert）不碰，
        //    避免把站点自己的 JS/CSS/配图杀掉造成缺图、白屏。
        //    0.8 那版是「同站一律放行」，结果站内自带的广告位全都漏了过来。
        boolean same = mainHost != null && mainHost.length() > 0
                && (h.equals(mainHost) || h.endsWith("." + mainHost));
        if (same) {
            for (String seg : pathSegments(url)) if (inList(STRONG_AD_SEG, seg)) return true;
            return false;
        }

        // ③ 第三方广告域名：host 精确后缀
        for (String a : AD_HOST) if (h.equals(a) || h.endsWith("." + a)) return true;

        // ④ 第三方路径：只认 path 的完整分段，不再用 contains
        for (String seg : pathSegments(url)) if (inList(AD_SEG, seg)) return true;
        return false;
    }

    /** 同站也敢拦的强特征段：这些词出现在路径里几乎不可能是正常内容 */
    private static final String[] STRONG_AD_SEG = {
        "adslot", "adview", "adclick", "popunder", "interstitial", "adserver",
        "adserving", "adx", "adbanner", "ad-banner", "adcontainer", "ad-wrapper",
        "adunit", "adframe", "adbox", "prebid", "adchoices"
    };

    private static boolean inList(String[] a, String v) {
        for (String x : a) if (x.equals(v)) return true;
        return false;
    }

    /** 搜索结果里的推广条目：标题 / URL / 摘要任一命中就丢，不读网页正文 */
    public static boolean isAdResult(String title, String url, String snippet) {
        String t = ((title == null ? "" : title) + " " + (url == null ? "" : url)
                + " " + (snippet == null ? "" : snippet)).toLowerCase(Locale.US);
        for (String w : RESULT_AD_WORD) if (t.contains(w)) return true;
        // 域名本身就是广告联盟
        String h = host(url).toLowerCase(Locale.US);
        if (h.length() == 0) return false;
        for (String a : AD_HOST) if (h.equals(a) || h.endsWith("." + a)) return true;
        return false;
    }
    private static String path(String u) {
        try { String p = URI.create(u).getPath(); return p == null ? "" : p; }
        catch (Exception e) { return ""; }
    }
    private static String[] pathSegments(String u) {
        String p = path(u).toLowerCase(Locale.US);
        if (p.length() == 0) return new String[0];
        String[] raw = p.split("/");
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (String x : raw) {
            if (x.length() == 0) continue;
            int q = x.indexOf('?'); if (q >= 0) x = x.substring(0, q);
            // 去掉常见扩展名再比，避免 ad.js 被当成段 ad
            int d = x.lastIndexOf('.'); if (d > 0) x = x.substring(0, d);
            if (x.length() > 0) out.add(x);
        }
        return out.toArray(new String[0]);
    }
    private static String host(String u) {
        try { String h = URI.create(u).getHost(); return h == null ? "" : h.toLowerCase(Locale.US); }
        catch (Exception e) { return ""; }
    }

    /**
     * 拦掉的资源返回 1 字节空白。
     * 0 字节 body 在部分 Chromium 版本上会让 <script>/<iframe> 请求触发 native 崩溃。
     */
    public static android.webkit.WebResourceResponse empty() {
        return new android.webkit.WebResourceResponse("text/plain", "utf-8",
                new ByteArrayInputStream(new byte[] { ' ' }));
    }

    /* ==================== 页面内：只清明确广告容器，不看正文文字 ==================== */

    /**
     * 0.9 修正「一旦检测到页面上有广告两字，就自动将广告全部清除」：
     * 旧版扫描 body 全文，只要出现『广告 / 推广 / 赞助』就触发全页扫描，把短文本节点
     * 向上找整块卡片 remove。结果：科普文、评测文、行业文章里只要写了「广告」两个字，
     * 正文段落会被成片删掉，看起来像页面坏了。
     *
     * 现在：
     *  - 完全不读页面文本，不做文字触发，不删任何文本节点
     *  - 只按「明确广告容器」选择器移除：广告平台 iframe / ins.adsbygoogle / data-ad-* 等
     *  - CSS 兜底也只针对这些明确容器，不再用 [class*="sponsor"] 这类宽泛匹配
     *  - MutationObserver 只重跑同一套容器选择器，懒加载广告仍会被清
     *  - 这个开关默认关闭（Prefs.textAdClean），要用户主动开
     * 不再覆盖 window.open —— 旧版覆盖它会导致登录/支付等正常弹窗点了没反应。
     */
    /**
     * 0.47：委托 ClickSafe。旧版这里真的 removeChild 删节点，
     * 会破坏 React 的 DOM 引用；且选择器含 [class*=] 宽泛子串、
     * CSS 带 pointer-events:none，是「点击某些按钮没反应」的主因。
     * 现在只隐藏明确广告平台容器，不删、不禁用交互、不压扁布局。
     */
    public static String adCleanJs() {
        return ClickSafe.hideJs("__wwj_ad_style");
    }

    /** 0.47：默认强力拦截改用安全白名单（保留 Observer 但只看 childList / 1200ms） */
    public static String strongHideJs() {
        return ClickSafe.hideJs("__wwj_hide_style");
    }

    /** 0.47：交互站一次性版本，连 Observer 都不装、CSS 不含 pointer-events */
    public static String strongHideOnce() {
        return ClickSafe.hideOnceJs();
    }


    /** 兼容旧调用名 */
    public static String hideJs() { return adCleanJs(); }
}

