
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.18：按域名给站点分「需要小心伺候」的两类。
 *
 * 症状：豆包这类 AI 站点频繁弹「服务器繁忙 / 请稍后再试」，Windy 这类
 * WebGL 重站打开明显慢。根因不是对方服务器真忙，而是 App 自己：
 *   - onPageFinished 注入了 strongHideJs（MutationObserver 常驻遍历 DOM）、
 *     mediaBoostJs、viewportJs、画质脚本 —— 重 SPA 上这些会持续抢主线程
 *   - shouldInterceptRequest 里广告规则 / DNS 代发把 /api/、SSE、长连接
 *     也过了一遍，流式回答被截断或超时，前端就报「服务器繁忙」
 *   - Windy 每帧都在画 WebGL，注入脚本和额外请求判定都是纯负担
 *
 * 做法：命中这些域名时进「纯净模式」——
 *   ① 一个注入脚本都不打（连广告隐藏都不打）
 *   ② API / SSE / WebSocket / 流式请求一律 return null 交还 WebView
 *   ③ 主文档不代发，走 0.17 的快导航直连
 *
 * 只是「不添乱」，不改写页面内容、不拦截对方请求、不假装能修对方服务器。
 */
public final class SiteProfile {
    private SiteProfile() {}

    /** AI / 对话类：XHR 与 SSE 极多，任何注入都可能触发「服务器繁忙」 */
    private static final String[] AI_HOSTS = {
        "doubao.com", "volcengineapi.com", "bytedance.net", "chatgpt.com", "openai.com",
        "claude.ai", "anthropic.com", "gemini.google.com", "bard.google.com",
        "so.qq.com", "yuanbao.tencent.com", "kimi.moonshot.cn", "moonshot.cn",
        "tongyi.aliyun.com", "yiyan.baidu.com", "deepseek.com", "perplexity.ai",
        "copilot.microsoft.com", "poe.com", "character.ai", "huggingface.co",
        "chatglm.cn", "bigmodel.cn", "baichuan-ai.com", "minimaxi.com", "lingyiwanwu.com"
    };

    /** WebGL / 地图 / 实时渲染重站：注入脚本和额外请求判定都是纯负担 */
    private static final String[] HEAVY_HOSTS = {
        "windy.com", "ventusky.com", "zoom.earth", "earth.google.com",
        "maps.google.com", "google.com/maps", "meteologix.com", "windytv.com",
        "figma.com", "sketchfab.com", "threejs.org", "webglfundamentals.org",
        "cesium.com", "mapbox.com", "arcgis.com", "earth.nullschool.net",
        "spline.design", "codepen.io", "shadertoy.com", "blender.org",
        "geforce.now", "stadia.google.com", "xbox.com/play", "play.geforcenow.com"
    };

    private static String norm(String u) {
        return u == null ? "" : u.toLowerCase(Locale.US).trim();
    }

    private static boolean match(String u, String[] hosts) {
        for (String h : hosts) {
            String k = h.trim();
            if (k.length() == 0) continue;
            if (u.contains(k)) return true;
        }
        return false;
    }

    /** 0.19：国内网络经常连不上的域名（不是 DNS 解析问题，别再拿 DoH 硬扛） */
    private static final String[] OFTEN_BLOCKED = {
        "google.com", "youtube.com", "facebook.com", "twitter.com", "instagram.com",
        "wikipedia.org", "startpage.com", "ecosia.org", "duckduckgo.com", "yandex.com",
        "qwant.com", "brave.com", "mojeek.com", "search.yahoo.com", "tiktok.com",
        "reddit.com", "telegram.org", "discord.com"
    };

    public static boolean isAi(String url)    { return match(norm(url), AI_HOSTS); }
    public static boolean isHeavy(String url) { return match(norm(url), HEAVY_HOSTS); }
    /**
     * 0.43：「Windy 打开太慢」。
     * WebGL 重站一次几百个瓦片 / 纹理 / 接口请求，shouldInterceptRequest 是
     * **同步 JNI 回调**，旧版每个请求都要跑 cleanUrl → 纯净判定 → 广告规则 →
     * DNS 判定 → HLS 判定，几百次累积就是肉眼可见的慢。
     * isFastLane 不依赖任何开关：命中即整页所有子资源请求第一行短路，
     * 连 URL 解析都不做。主文档本来 0.42 就直连，不代发。
     */
    public static boolean isFastLane(String url) { return isHeavy(url); }
    public static String fastLaneNote() {
        return "Windy / 画布站快车道：命中后整页子资源请求在 shouldInterceptRequest "
             + "第一行直接交还 WebView，零字符串判定、零注入、零代发。";
    }
    public static boolean isOftenBlocked(String url) { return match(norm(url), OFTEN_BLOCKED); }

    /* ==================== 0.24：四类站点画像 ====================
     * 按版本需求调整（注释已中性化，不收录对话原文）
     * 国内软件做优化」。WWK 是 TXT 内核，优化方向不是硬画像素，而是
     * 「按站干最少的活」：画布站只抽静态文本、代码站只留代码、国外走 DNS/直连、
     * 国内直连零注入。
     */
    public static final int NORMAL = 0, CANVAS = 1, CODE = 2, OVERSEAS = 3, DOMESTIC = 4;

    private static final String[] CODE_HOSTS = {
        "github.com", "gist.github.com", "raw.githubusercontent.com", "gitee.com",
        "gitcode.com", "gitlab.com", "bitbucket.org", "sourceforge.net",
        "stackoverflow.com", "stackexchange.com", "codepen.io", "jsfiddle.net",
        "developer.mozilla.org", "docs.oracle.com", "learn.microsoft.com",
        "readthedocs.io", "pkg.go.dev", "crates.io", "npmjs.com", "pypi.org"
    };
    private static final String[] DOMESTIC_HOSTS = {
        "baidu.com", "qq.com", "weixin.qq.com", "sogou.com", "so.com", "sm.cn",
        "taobao.com", "jd.com", "bilibili.com", "zhihu.com", "csdn.net", "juejin.cn",
        "weibo.com", "douyin.com", "toutiao.com", "163.com", "sina.com.cn", "sohu.com",
        "cnki.net", "wanfangdata.com.cn", "gov.cn", "people.com.cn", "cctv.com",
        "mi.com", "huawei.com", "oppo.com", "vivo.com", "dxy.cn", "guokr.com",
        "share.feijipan.com", "myquark.cn", "uc.cn", "windy.com.cn"
    };

    /** 站点的 0.24 处理画像。画布站优先级最高（Windy 既在国外又是画布） */
    public static int profile(String url) {
        String u = norm(url);
        if (isHeavy(u)) return CANVAS;
        if (match(u, CODE_HOSTS)) return CODE;
        if (match(u, DOMESTIC_HOSTS)) return DOMESTIC;
        if (isOftenBlocked(u) || u.contains(".com") || u.contains(".org") || u.contains(".io")) return OVERSEAS;
        return NORMAL;
    }

    public static String profileName(String url) {
        switch (profile(url)) {
            case CANVAS:   return "WebGL 画布站（Windy 类）";
            case CODE:     return "代码 / 文档站（GitHub 类）";
            case OVERSEAS: return "国外站（DNS 四路 + 直连 + 桌面 UA）";
            case DOMESTIC: return "国内站（直连 + 移动 UA + 零注入）";
            default:       return "普通站（标准五段管线）";
        }
    }

    /** 0.24 策略说明，给状态栏看；不编造「已加速 90%」这种未实测的话 */
    public static String strategy(String url) {
        switch (profile(url)) {
            case CANVAS:
                return "画布站特殊处理：不跑 WebGL、不跑完整管线，只抽静态文本（原生 View 说明卡不画像素）"
                     + "；要看画面用顶部「外部浏览器打开」";
            case CODE:
                return "代码站优化：跳过脚本 / 头像 / 动图，只留 README 与代码块，等宽呈现";
            case OVERSEAS:
                return "国外站优化：DNS 四路并发 + 失败 IP 直连（证书仍校验）+ 桌面 UA + 资源不代发";
            case DOMESTIC:
                return "国内站优化：直连 + 移动 UA + 零脚本注入，少一次判定少一次等待";
            default:
                return "减负预处理 + 样式表并发 + 帧缓存 + 固定渲染线程";
        }
    }

    /** 0.24：是否该用轻量路径（不走完整五段管线） */
    public static boolean light(String url) {
        int p = profile(url);
        return p == CANVAS || p == CODE;
    }

    public static int codeCount()     { return CODE_HOSTS.length; }
    public static int domesticCount() { return DOMESTIC_HOSTS.length; }

    /** 是否该进纯净模式（由设置开关控制，默认开） */
    public static boolean pure(String url, boolean enabled) {
        if (!enabled) return false;
        // 0.31：夸克 / UC 分享页 + 16 款常用应用网页版都是 SPA / 登录态重站。
        // 注入脚本或代发一次就容易「打不开 / 白屏」，一律纯净模式零注入零代发。
        if (isAi(url) || isHeavy(url)) return true;
        try { if (AppHub.pure(url)) return true; } catch (Throwable ignore) {}
        return false;
    }
    public static boolean isQuark(String url) {
        try { return AppHub.isQuark(url); } catch (Throwable e) { return false; }
    }

    /** 给 UI 用的一句原因说明，不编造对方状态 */
    public static String why(String url) {
        if (isAi(url)) return "AI 站点 · 已跳过全部注入与 API 拦截（防「服务器繁忙」）";
        if (isHeavy(url)) return "WebGL 画布站 · 0.24 走 WWK 文本代理，不跑管线、不画像素";
        String s = strategy(url);
        return s.length() > 0 ? "0.24 " + profileName(url) + " · " + s : "";
    }

    /**
     * 流式 / 接口类请求：一律不许被广告规则、DNS 代发、HLS 改写碰。
     * 这些请求被拦或重发一次，前端就会显示「服务器繁忙 / 网络异常」。
     */
    public static boolean isApiRequest(String low) {
        if (low == null) return false;
        String u = low.toLowerCase(Locale.US);
        int q = u.indexOf('?');
        String path = q > 0 ? u.substring(0, q) : u;
        String[] marks = {
            "/api/", "/v1/", "/v2/", "/v3/", "/chat/", "/completion", "/conversation",
            "/message/", "/sse", "/stream", "/event-stream", "/socket", "/ws/",
            "/graphql", "/rpc/", "/upload", "/push", "/longpoll", "/poll",
            "/generate", "/inference", "/session/", "/events", "/subscribe",
            ".sse", "text/event-stream", "websocket"
        };
        for (String m : marks) if (path.contains(m) || u.contains(m)) return true;
        return false;
    }

    /** 单测用 */
    public static int aiCount()    { return AI_HOSTS.length; }
    public static int heavyCount() { return HEAVY_HOSTS.length; }
}

