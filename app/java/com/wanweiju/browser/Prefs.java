
package com.wanweiju.browser;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;

/** 全部本地 SharedPreferences，不联网、不读第三方数据 */
public final class Prefs {
    private Prefs() {}
    private static final String P = "wwj_prefs";

    /** 用户自己的作品：只在「关于」里展示，首页不再放卡片，避免误点 */
    public static final String MY_WORK = "https://share.feijipan.com/s/XcyGO4fr";

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(P, Context.MODE_PRIVATE);
    }

    /** 0.48：通用字符串读写，给主题模式 / GitHub 助手表单用 */
    public static String raw(Context c, String k, String def) {
        try { return p(c).getString(k, def); } catch (Throwable e) { return def; }
    }
    public static void setRaw(Context c, String k, String v) {
        try { p(c).edit().putString(k, v == null ? "" : v).commit(); } catch (Throwable ignore) {}
    }
    public static boolean rawBool(Context c, String k, boolean def) {
        try { return p(c).getBoolean(k, def); } catch (Throwable e) { return def; }
    }
    public static void setRawBool(Context c, String k, boolean v) {
        try { p(c).edit().putBoolean(k, v).commit(); } catch (Throwable ignore) {}
    }

    /**
     * 0.26：全站强制 WWK 纯文本帧（实验）。默认关 —— 开着就是截图里那种
     * [ 首页 ][ 番剧 ] 方括号堆，B 站/视频/图片全没。只在用户主动要纯自研 TXT 时开。
     */

    /** 0.24 半全屏：打开网页时底栏完全移出视图树（隐藏且不可点），顶栏压成细条 */
    public static boolean semiFullscreen(Context c) { return p(c).getBoolean("semiFullscreen", true); }
    public static void setSemiFullscreen(Context c, boolean v) { p(c).edit().putBoolean("semiFullscreen", v).commit(); }

    public static boolean blockAds(Context c)      { return p(c).getBoolean("blockAds", true); }
    /**
     * 页面内清理广告容器：默认关。
     * 旧版默认开且「只要正文出现『广告』二字就触发全页扫描删块」，会把正常文章
     * （评测、科普、讨论广告行业的内容）误删到只剩标题，必须用户主动开。
     */
    public static boolean textAdClean(Context c)   { return p(c).getBoolean("textAdClean", false); }
    /** 只拦唤起第三方 App 的 scheme，普通网页导航永不拦；默认关，保证任何网页都能打开 */
    public static boolean blockJump(Context c)     { return p(c).getBoolean("blockJump", false); }
    public static boolean protectFiles(Context c)  { return p(c).getBoolean("protectFiles", true); }
    /** 0.127：自研加速下载完成后，同步一份到系统「下载」（传输仍走自研，落点归系统目录） */
    public static boolean selfDlPublish(Context c) { return p(c).getBoolean("selfDlPublish", true); }
    /** 0.129：APK 允许以 HEX 查看原始字节（调试用，默认关；开了仍不吐 dex / .so / arsc） */
    public static boolean apkHexDebug(Context c)   { return p(c).getBoolean("apkHexDebug", ApkGuard.DEFAULT_HEX_DEBUG); }
    public static boolean renderBoost(Context c)   { return p(c).getBoolean("renderBoost", true); }
    public static boolean desktopUA(Context c)     { return p(c).getBoolean("desktopUA", false); }
    /**
     * 0.11 默认关：搜「QQ」不再直接跳 qq.com，而是进搜索结果页，
     * 顶部给「QQ 官网」卡，下面挂文章 / 视频 / 问答，全部标来源。
     */
    public static boolean wordDirect(Context c)    { return p(c).getBoolean("wordDirect", false); }
    public static boolean discover(Context c)      { return p(c).getBoolean("discover", true); }
    /** 0.96 曾停用系统下载器；0.119 按用户实测重新交回系统并做成可切后端。
     *  保留这个旧读取名只为兼容旧调用点，真实档位以 DownloadBackend.mode() 为准。 */
    public static boolean sysDownload(Context c)   {
        return DownloadBackend.SYSTEM.equals(DownloadBackend.mode(c));
    }
    /** 自研引擎每轮最多抓几个内容站，越大越全但越慢 */
    public static int ownCrawlSites(Context c)      { return p(c).getInt("ownCrawlSites", 12); }
    /** 图片加速：缓存 + 懒加载 + 占位，绝不拦图片请求 */
    public static boolean imgBoost(Context c)      { return p(c).getBoolean("imgBoost", true); }
    /** 视频优先交给系统播放器 / 全屏，并预取元信息 */
    public static boolean videoBoost(Context c)    { return p(c).getBoolean("videoBoost", true); }
    /**
     * 0.18：永远选该站提供的最高清晰度档，不按窗口尺寸降质、不锁低码率。
     * 不能把 360p 源变成 4K —— 只保证不主动掉档。
     */
    public static boolean maxQuality(Context c)     { return p(c).getBoolean("maxQuality", true); }
    public static void setMaxQuality(Context c, boolean v) { p(c).edit().putBoolean("maxQuality", v).commit(); }
    /** 全屏视频：接管 custom view，隐藏状态栏与底栏 */
    public static boolean fullscreenVideo(Context c) { return p(c).getBoolean("fullscreenVideo", true); }
    public static void setFullscreenVideo(Context c, boolean v) { p(c).edit().putBoolean("fullscreenVideo", v).commit(); }
    /** GPU：硬件层 + 离屏预栅格 + 不拖 WebGL/WebGPU 后腿；WebGPU 是否可用由系统 WebView 决定 */
    // 0.25：按版本需求调整（注释已中性化，不收录对话原文）
    /**
     * 0.18：AI / WebGL 重站纯净模式（默认开）。
     * 命中 SiteProfile 的域名时跳过全部注入、放行 API/SSE，避免「服务器繁忙」与 Windy 卡顿。
     */
    public static boolean pureAi(Context c)         { return p(c).getBoolean("pureAi", true); }
    public static void setPureAi(Context c, boolean v) { p(c).edit().putBoolean("pureAi", v).commit(); }
    /**
     * 0.20：智能启用「能连上的」海外源（默认开）。后台探测，通的才进并发；
     * 关掉就回到纯国内 42 源。用户实测 Chrome/Edge 在国内也能打开，不再一刀切。
     */
    public static boolean autoOverseas(Context c)   { return p(c).getBoolean("autoOverseas", true); }
    public static void setAutoOverseas(Context c, boolean v) { p(c).edit().putBoolean("autoOverseas", v).commit(); }
    /** 0.21：启用 112 个长尾源（轮转取样 + 后台全量跑写缓存），默认开 */
    public static boolean moreSources(Context c)    { return p(c).getBoolean("moreSources", true); }
    public static void setMoreSources(Context c, boolean v) { p(c).edit().putBoolean("moreSources", v).commit(); }
    /** 0.21：结果页一次显示多少条（默认 300，可设 60 / 120 / 300 / 600） */
    public static int resultCap(Context c)          { return p(c).getInt("resultCap", 300); }
    public static void setResultCap(Context c, int v) { p(c).edit().putInt("resultCap", Math.max(30, Math.min(600, v))).commit(); }
    /** 打不开时自动换协议 / 桌面 UA 再试一次 */
    public static boolean autoRetry(Context c)     { return p(c).getBoolean("autoRetry", true); }
    /** 0.12 自研 DNS 修复：多上游 DoH 并发 + 缓存 + 失败换 IP（证书仍按 SAN 校验） */
    /** 0.27：自研 DoH 主路径（默认开）；关掉才退回系统解析优先 */
    public static boolean selfDns(Context c)        { return p(c).getBoolean("selfDns", true); }
    public static void setSelfDns(Context c, boolean v) { p(c).edit().putBoolean("selfDns", v).commit(); }
    public static boolean dnsBoost(Context c)      { return p(c).getBoolean("dnsBoost", true); }
    /**
     * 0.17 快导航（默认开）：正常网页由 WebView 自己加载，不代发主文档、不每页跑一次 DoH；
     * 只在真的失败后才对该域名启用自研 DNS 代理重试。关掉则回到 0.13 的「全程代发」。
     */
    public static boolean fastNav(Context c)       { return p(c).getBoolean("fastNav", true); }
    public static void setFastNav(Context c, boolean v) { p(c).edit().putBoolean("fastNav", v).commit(); }
    /** DNS 修复范围：0 仅主文档(推荐) 1 主文档+小资源 2 关闭 */
    public static int dnsScope(Context c)           { return p(c).getInt("dnsScope", 0); }
    /** 强力广告隐藏：只 display:none 明确广告容器，不删节点、不读正文文字。默认开 */
    public static boolean strongAd(Context c)       { return p(c).getBoolean("strongAd", true); }
    // 0.17：维基百科独立查询已移除，相关开关一并删除。
    /**
     * 0.13「全网直达」：默认关，用户主动开才生效。
     * 明确**非自研** —— 自研引擎结果不足时，给一个按钮把词交给用户指定的
     * 搜索服务 / 系统浏览器，立刻获得 Chrome / Edge / QQ 浏览器那个级别的覆盖。
     * 不打开就不会偷偷把查询词送出去。
     */
    public static boolean webFallback(Context c)    { return p(c).getBoolean("webFallback", false); }
    public static String webFallbackTpl(Context c)  {
        return p(c).getString("webFallbackTpl", "https://www.google.com/search?q={q}");
    }
    /** 开放 URL 清单源，每行一个 {q} 模板；留空用内置 */
    public static String discoverSourcesText(Context c) {
        return p(c).getString("discoverSources", "");
    }
    public static List<String> discoverSources(Context c) {
        List<String> out = new ArrayList<String>();
        for (String s : discoverSourcesText(c).split("\\n")) {
            String x = s.trim(); if (x.length() > 0) out.add(x);
        }
        return out;
    }

    public static void setWebFallback(Context c, boolean v)  { p(c).edit().putBoolean("webFallback", v).commit(); }
    public static void setWebFallbackTpl(Context c, String s){ p(c).edit().putString("webFallbackTpl", s == null ? "" : s.trim()).commit(); }
    public static void setDiscoverSources(Context c, String s){ p(c).edit().putString("discoverSources", s == null ? "" : s).commit(); }

    public static void setBlockAds(Context c, boolean v)     { p(c).edit().putBoolean("blockAds", v).commit(); }
    public static void setTextAdClean(Context c, boolean v)  { p(c).edit().putBoolean("textAdClean", v).commit(); }
    public static void setBlockJump(Context c, boolean v)    { p(c).edit().putBoolean("blockJump", v).commit(); }
    public static void setProtectFiles(Context c, boolean v) { p(c).edit().putBoolean("protectFiles", v).commit(); }
    public static void setSelfDlPublish(Context c, boolean v) { p(c).edit().putBoolean("selfDlPublish", v).commit(); }
    public static void setApkHexDebug(Context c, boolean v)   { p(c).edit().putBoolean("apkHexDebug", v).commit(); }
    public static void setRenderBoost(Context c, boolean v)  { p(c).edit().putBoolean("renderBoost", v).commit(); }
    public static void setDesktopUA(Context c, boolean v)    { p(c).edit().putBoolean("desktopUA", v).commit(); }
    public static void setWordDirect(Context c, boolean v)   { p(c).edit().putBoolean("wordDirect", v).commit(); }
    public static void setDiscover(Context c, boolean v)     { p(c).edit().putBoolean("discover", v).commit(); }
    /** 0.96：此开关已废弃，写入也不再生效（避免旧代码把下载交回系统）。 */
    public static void setSysDownload(Context c, boolean v)  { }
    public static void setOwnCrawlSites(Context c, int v)    { p(c).edit().putInt("ownCrawlSites", Math.max(1, Math.min(OwnSearch.SITES.length, v))).commit(); }
    public static void setImgBoost(Context c, boolean v)     { p(c).edit().putBoolean("imgBoost", v).commit(); }
    public static void setVideoBoost(Context c, boolean v)   { p(c).edit().putBoolean("videoBoost", v).commit(); }
    public static void setAutoRetry(Context c, boolean v)    { p(c).edit().putBoolean("autoRetry", v).commit(); }
    public static void setDnsBoost(Context c, boolean v)     { p(c).edit().putBoolean("dnsBoost", v).commit(); }
    public static void setDnsScope(Context c, int v)         { p(c).edit().putInt("dnsScope", Math.max(0, Math.min(2, v))).commit(); }
    public static void setStrongAd(Context c, boolean v)     { p(c).edit().putBoolean("strongAd", v).commit(); }

    public static String myWork(Context c) { return p(c).getString("myWork", MY_WORK); }
    public static void setMyWork(Context c, String u) { p(c).edit().putString("myWork", u).commit(); }

    /** 留空 = 用内置离线逐词对照；填了就走作者自己的翻译服务 */
    public static String translateEndpoint(Context c) { return p(c).getString("translateEndpoint", ""); }
    public static void setTranslateEndpoint(Context c, String u) { p(c).edit().putString("translateEndpoint", u).commit(); }
    /* ---- 0.30 晚高峰自适应 ---- */
    public static boolean peakBoost(Context c)   { return p(c).getBoolean("peakBoost", true); }
    public static void setPeakBoost(Context c, boolean v) { p(c).edit().putBoolean("peakBoost", v).commit(); }
    public static boolean peakForced(Context c)  { return p(c).getBoolean("peakForced", false); }
    public static void setPeakForced(Context c, boolean v) { p(c).edit().putBoolean("peakForced", v).commit(); }
    public static int peakStart(Context c)       { return p(c).getInt("peakStart", 19); }
    public static int peakEnd(Context c)         { return p(c).getInt("peakEnd", 24); }
    public static void setPeakWindow(Context c, int s, int e) {
        p(c).edit().putInt("peakStart", s).putInt("peakEnd", e).commit();
    }

    /** 0.29 网页翻译：默认关（用户主动点才注入脚本，避免 0.28 之前注入拖慢重站） */
    /* ---- 0.42：主文档绝不代发 / 全天加速（都是默认，用户明确要求） ---- */
    /**
     * 按版本需求调整（注释已中性化，不收录对话原文）
     * 连 GitHub 不通就永远不返回，进度卡在 10% 且 WebView 不报错。
     * 这个开关默认 false，且不再提供 UI 打开，彻底掐掉那条老路。
     */
    public static boolean mainProxyEnabled(Context c) { return p(c).getBoolean("mainProxyEnabled", false); }
    /** 保留 setter 仅供开发者模式实验，普通设置里没有入口 */
    public static void setMainProxyEnabled(Context c, boolean v) {
        p(c).edit().putBoolean("mainProxyEnabled", v).commit();
    }
    /** 「连白天也必须要加速」：默认 true，白天也跑全套无损加速 */
    public static boolean alwaysFast(Context c) { return p(c).getBoolean("alwaysFast", true); }
    public static void setAlwaysFast(Context c, boolean v) {
        p(c).edit().putBoolean("alwaysFast", v).commit();
    }

    /* ---- 0.44：按站点规则（禁 APK 下载 / 禁弹到另一个网页） ---- */
    public static String perSiteRules(Context c) { return p(c).getString("perSiteRules", ""); }
    public static void setPerSiteRules(Context c, String v) {
        p(c).edit().putString("perSiteRules", v == null ? "" : v).commit();
    }

    /* ---- 0.40：开发者模式（关于里连点版本号 8 次开启，默认关） ---- */
    public static boolean devMode(Context c) { return p(c).getBoolean("devMode", false); }
    public static void setDevMode(Context c, boolean v) { p(c).edit().putBoolean("devMode", v).commit(); }
    /** 0.69 DNS 调试（仅开发者面板可改）：缓存清除时间 ms，最少 1，无上限 */
    public static long dnsTtlMs(Context c) { return p(c).getLong("dnsTtlMs", 0L); }
    public static void setDnsTtlMs(Context c, long v) { p(c).edit().putLong("dnsTtlMs", Math.max(0L, v)).commit(); }
    public static String dnsPreferredUp(Context c) { return p(c).getString("dnsPreferredUp", ""); }
    public static void setDnsPreferredUp(Context c, String v) { p(c).edit().putString("dnsPreferredUp", v == null ? "" : v).commit(); }
    /** 危险：清空全部本地设置，恢复出厂。开发者模式专用。 */
    public static void clearAll(Context c) { p(c).edit().clear().commit(); }

    /* ---- 0.39：交互站保护 + 进度看门狗（默认开） ---- */
    public static boolean interactiveGuard(Context c) { return p(c).getBoolean("interactiveGuard", true); }
    public static void setInteractiveGuard(Context c, boolean v) {
        p(c).edit().putBoolean("interactiveGuard", v).commit();
    }

    /* ---- 0.37：懒加载 / 关键子域预热（默认开，可关） ---- */
    public static boolean lazyMedia(Context c) { return p(c).getBoolean("lazyMedia", true); }
    public static void setLazyMedia(Context c, boolean v) { p(c).edit().putBoolean("lazyMedia", v).commit(); }
    public static boolean warmPreload(Context c) { return p(c).getBoolean("warmPreload", true); }
    public static void setWarmPreload(Context c, boolean v) { p(c).edit().putBoolean("warmPreload", v).commit(); }

    /* ---- 0.37：持续翻译（用户点过一次就一直翻，跨页面 / SPA 都保持，直到主动关）----
     * 与「本页有没有译文」分开：pageTranslated 是 UI 标记，每页可清；
     * translateSticky 是用户意愿，写进 Prefs，重启也记得。 */
    public static boolean translateSticky(Context c) { return p(c).getBoolean("translateSticky", false); }
    public static void setTranslateSticky(Context c, boolean v) {
        p(c).edit().putBoolean("translateSticky", v).commit();
    }

    /* ---- 0.36：内置公共翻译引擎池（全网搜到并内置，默认开，可关成零联网） ---- */
    public static boolean publicEngines(Context c) { return p(c).getBoolean("publicEngines", true); }
    public static void setPublicEngines(Context c, boolean v) {
        p(c).edit().putBoolean("publicEngines", v).commit();
    }

    /* ---- 0.35：网页翻译双向 / 手动触发 / 开源源 ----
     * autoProbe 默认 false：用户明确「不再有弹窗」，翻译只在设置 / 菜单里主动点才注入。 */
    public static boolean autoProbe(Context c) { return p(c).getBoolean("autoProbe", false); }
    public static void setAutoProbe(Context c, boolean v) {
        p(c).edit().putBoolean("autoProbe", v).commit();
    }
    public static String translateDir(Context c) { return p(c).getString("translateDir", "en2zh"); }
    public static void setTranslateDir(Context c, String v) {
        p(c).edit().putString("translateDir", v == null ? "en2zh" : v).commit();
    }
    public static boolean translateStrict(Context c) { return p(c).getBoolean("translateStrict", false); }
    public static void setTranslateStrict(Context c, boolean v) {
        p(c).edit().putBoolean("translateStrict", v).commit();
    }
    public static String openTranslateMode(Context c) { return p(c).getString("openTranslateMode", "builtin"); }
    public static void setOpenTranslateMode(Context c, String v) {
        p(c).edit().putString("openTranslateMode", v == null ? "builtin" : v).commit();
    }
    public static String openTranslateEndpoint(Context c) { return p(c).getString("openTranslateEndpoint", ""); }
    public static void setOpenTranslateEndpoint(Context c, String v) {
        p(c).edit().putString("openTranslateEndpoint", v == null ? "" : v).commit();
    }
    public static String openTranslateLexicon(Context c) { return p(c).getString("openTranslateLexicon", ""); }
    public static void setOpenTranslateLexicon(Context c, String v) {
        p(c).edit().putString("openTranslateLexicon", v == null ? "" : v).commit();
    }
    public static String openTranslateLexiconCache(Context c) {
        return p(c).getString("openTranslateLexiconCache", "");
    }
    public static void setOpenTranslateLexiconCache(Context c, String v) {
        p(c).edit().putString("openTranslateLexiconCache", v == null ? "" : v).commit();
    }

    /* ---- 0.34：国外的时候用 Chrome(Google) / Edge(Bing) 搜索引擎 ----
     * auto（默认）= 判为国外场景才追加；always = 总开；off = 关（纯国内源）。 */
    public static String foreignSearchKey(Context c) { return p(c).getString("foreignSearchKey", "auto"); }
    public static void setForeignSearchKey(Context c, String v) {
        p(c).edit().putString("foreignSearchKey", v == null ? "auto" : v).commit();
    }
    public static int foreignSearchMode(Context c) { return ForeignSearch.modeOf(foreignSearchKey(c)); }

    /* ---- 0.33：国外兼容 / 语言随系统 ----
     * followSystemLang 默认 true：Accept-Language 由系统 locale 生成，不再写死中文。
     * foreignUa 默认 auto：国外站自动 Chromium 桌面 UA，国内站保持移动 UA。 */
    public static boolean followSystemLang(Context c) { return p(c).getBoolean("followSystemLang", true); }
    public static void setFollowSystemLang(Context c, boolean v) {
        p(c).edit().putBoolean("followSystemLang", v).commit();
    }
    public static String foreignUa(Context c) { return p(c).getString("foreignUa", "auto"); }
    public static void setForeignUa(Context c, String v) {
        p(c).edit().putString("foreignUa", v == null ? "auto" : v).commit();
    }

    /* ---- 0.32：右上角英文提示 / GitHub 轻加载，默认都开，可关 ---- */
    public static boolean autoTranslateHint(Context c) { return p(c).getBoolean("autoTranslateHint", true); }
    public static void setAutoTranslateHint(Context c, boolean v) {
        p(c).edit().putBoolean("autoTranslateHint", v).commit();
    }
    public static boolean githubLite(Context c)       { return p(c).getBoolean("githubLite", true); }
    public static void setGithubLite(Context c, boolean v) {
        p(c).edit().putBoolean("githubLite", v).commit();
    }

    public static boolean webTranslate(Context c)   { return p(c).getBoolean("webTranslate", false); }
    public static void setWebTranslate(Context c, boolean v) { p(c).edit().putBoolean("webTranslate", v).commit(); }

    /** 0.107：打开网页就默认翻成中文（英→中），不用先点「翻译网页」。
     *  默认 true，用户可在「翻译设置」里关；关掉后回到 0.37「点一次才翻」的老行为。 */
    public static boolean autoTranslateZh(Context c) { return p(c).getBoolean("autoTranslateZh", true); }
    public static void setAutoTranslateZh(Context c, boolean v) {
        p(c).edit().putBoolean("autoTranslateZh", v).commit();
    }
    /** 0.97：全量翻译默认开（用户要「全部都得翻译」），设置里可关回常规模式 */
    public static boolean fullTranslate(Context c)   { return p(c).getBoolean("fullTranslate", true); }
    public static void setFullTranslate(Context c, boolean v) { p(c).edit().putBoolean("fullTranslate", v).commit(); }
    /** bilingual = 原文下方灰色译文；replace = 直接替换 */
    /** 0.41：默认「直接替换原文」，不再留灰色双语条；老用户存的双语一次性迁移 */
    public static String translateMode(Context c) {
        SharedPreferences sp = p(c);
        String v = sp.getString("translateMode", null);
        if (v == null || ("bilingual".equals(v) && !sp.getBoolean("mode41", false))) {
            sp.edit().putString("translateMode", "replace").putBoolean("mode41", true).commit();
            return "replace";
        }
        return v;
    }
    public static void setTranslateMode(Context c, String v) {
        p(c).edit().putString("translateMode", v).putBoolean("mode41", true).commit();
    }
    /** 用户导入的 en=zh 词库文本，启动时重新载入 */
    public static String userDict(Context c)        { return p(c).getString("userDict", ""); }
    public static void setUserDict(Context c, String v) { p(c).edit().putString("userDict", v == null ? "" : v).commit(); }

    /**
     * 0.28：主渲染默认回到系统 WebView 承接。
     * 0.24~0.27 强制自研 WWK，结果 B 站是纯文本；用户本轮明确要「崩了自动切回系统 WebView」。
     * 老配置里存着 custom 的做一次性迁移（v028 标记），之后用户主动选自研不会被覆盖。
     */
    public static String kernel(Context c) {
        SharedPreferences sp = p(c);
        if (!sp.getBoolean("v028", false)) {
            sp.edit().putBoolean("v028", true)
                     .putString("kernel", Kernel.SYSTEM).putBoolean("crashed", false).commit();
            return Kernel.SYSTEM;
        }
        String k = sp.getString("kernel", null);
        if (k == null || k.length() == 0) return Kernel.SYSTEM;
        return k;
    }
    public static void setKernel(Context c, String k) { p(c).edit().putString("kernel", k).commit(); }
    public static boolean isSystem(Context c) { return !Kernel.CUSTOM.equals(kernel(c)); }

    /** 崩溃后下次启动强制安全模式；正常启动不消费 */
    public static void markCrashed(Context c) { p(c).edit().putBoolean("crashed", true).commit(); }
    public static boolean consumeCrashed(Context c) {
        SharedPreferences sp = p(c);
        boolean v = sp.getBoolean("crashed", false);
        if (v) sp.edit().putBoolean("crashed", false).commit();
        return v;
    }
    /** 自研通道崩溃/超时自动切回系统 WebView，默认开 */
    public static boolean autoFallback(Context c) { return p(c).getBoolean("autoFallback", true); }
    public static void setAutoFallback(Context c, boolean v) { p(c).edit().putBoolean("autoFallback", v).commit(); }

    /** 自研内核实现类完整类名，填了就由 Kernel 反射接管 */
    public static String customKernelClass(Context c) { return p(c).getString("kernelClass", "").trim(); }
    public static void setCustomKernelClass(Context c, String s) { p(c).edit().putString("kernelClass", s == null ? "" : s.trim()).commit(); }

    /**
     * 一次性配置迁移。
     * 0.16：旧版把 6 个源持久化了，新默认列表只在「从未存过」时才用；
     *       旧 mode=2 语义变化导致「自建索引 0 篇」。
     * 0.18：源扩到 42 并持久化，但里面混了 google / yandex / startpage 等国内
     *       访问不了的站 —— 截图「第三方 12/42 源可用」正是这个值在生效。
     * 0.19：**必须强制重置**，否则光改 DEFAULT_SOURCES 对用户设备毫无作用。
     *       判断依据：已存列表里出现任一海外源模板就清掉，让它回落到新的
     *       国内可达默认表；用户自己填的纯国内源不受影响。
     */
    public static void migrate(Context c) {
        android.content.SharedPreferences sp = p(c);
        if (sp.getInt("cfgVer", 0) >= 19) return;
        try {
            String s = sp.getString(WS_KEY, "");
            // 0.18/0.19：源从 16 → 24 → 42，旧版把当时的默认表持久化了，
            // 新默认只在「从未存过」时才生效。这里把「全是内置旧源且数量偏少」的值重置。
            if (s.length() > 0 && !s.equals(" ")) {
                List<String> cur = new ArrayList<String>();
                for (String line : s.split(WS_JOIN)) {
                    try { String x = URLDecoder.decode(line, "UTF-8").trim();
                          if (x.length() > 0) cur.add(x); } catch (Exception ignore) {}
                }
                java.util.Set<String> defaults = new java.util.HashSet<String>(
                        java.util.Arrays.asList(WebSearch.DEFAULT_SOURCES));
                boolean allBuiltin = true;
                for (String x : cur) if (!defaults.contains(x)) { allBuiltin = false; break; }
                if (allBuiltin && cur.size() < WebSearch.DEFAULT_SOURCES.length)
                    sp.edit().remove(WS_KEY).commit();
                // 0.19 关键：0.18 把含 google 等海外站的 42 源写进了设备，
                // 数量与新版默认表相同，上面的 size 判断抓不到。按「含海外模板」清。
                boolean hasOverseas = false;
                for (String x : cur) if (WebSearch.isOverseas(x)) { hasOverseas = true; break; }
                if (hasOverseas) sp.edit().remove(WS_KEY).commit();
            }
            if (s.length() > 0 && !s.equals(" ")) {
                List<String> old = new ArrayList<String>();
                for (String line : s.split(WS_JOIN)) {
                    try { String x = URLDecoder.decode(line, "UTF-8").trim();
                          if (x.length() > 0) old.add(x); } catch (Exception ignore) {}
                }
                boolean allOld = true;
                for (String x : old) {
                    String h = Index.hostOfCompat(x);
                    if (!(h.endsWith("bing.com") || h.endsWith("baidu.com") || h.endsWith("sogou.com")
                        || h.endsWith("so.com") || h.endsWith("duckduckgo.com")
                        || h.endsWith("mojeek.com"))) { allOld = false; break; }
                }
                if (old.size() <= 6 && allOld) sp.edit().remove(WS_KEY).commit();
            }
            if (sp.getInt("searchMode", 3) == 2) sp.edit().putInt("searchMode", 3).commit();
            sp.edit().putInt("cfgVer", 19).commit();
        } catch (Throwable ignore) {}
    }

    /* ---------------------- 检索模式 / 全网素材源 ---------------------- */
    /** 0 混合（默认） 1 仅本地 2 仅全网 */
    // 0.14：按版本需求调整（注释已中性化，不收录对话原文）
    public static int searchMode(Context c) { return p(c).getInt("searchMode", 3); }
    public static void setSearchMode(Context c, int m) { p(c).edit().putInt("searchMode", Math.max(0, Math.min(3, m))).commit(); }

    private static final String WS_KEY = "webSources";
    private static final String WS_JOIN = "\n";

    /** 留空表示「还没设置过」，用内置默认源；用户明确清空后存一个空格标记 */
    public static List<String> webSources(Context c) {
        String s = p(c).getString(WS_KEY, "");
        List<String> r = new ArrayList<String>();
        if (s.length() == 0) {
            for (String x : WebSearch.DEFAULT_SOURCES) r.add(x);
            return r;
        }
        if (s.equals(" ")) return r;      // 用户主动清空 = 不启用全网素材
        for (String line : s.split(WS_JOIN)) {
            try { String x = URLDecoder.decode(line, "UTF-8"); if (x.trim().length() > 0) r.add(x.trim()); }
            catch (Exception e) {}
        }
        return r;
    }
    public static void setWebSources(Context c, List<String> l) {
        StringBuilder b = new StringBuilder();
        if (l == null || l.isEmpty()) { b.append(" "); }
        else {
            for (String x : l) {
                if (x == null || x.trim().length() == 0) continue;
                try { if (b.length() > 0) b.append(WS_JOIN); b.append(URLEncoder.encode(x.trim(), "UTF-8")); }
                catch (Exception e) {}
            }
            if (b.length() == 0) b.append(" ");
        }
        p(c).edit().putString(WS_KEY, b.toString()).commit();
    }
    public static void resetWebSources(Context c) { p(c).edit().remove(WS_KEY).commit(); }
    public static String webSourcesText(Context c) {
        List<String> l = webSources(c);
        StringBuilder b = new StringBuilder();
        for (String x : l) { if (b.length() > 0) b.append('\n'); b.append(x); }
        return b.toString();
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); }
        catch (Exception e) { return ""; }
    }
    private static String dec(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); }
        catch (Exception e) { return s; }
    }

    public static class Entry { public String title, url; public Entry(String t, String u) { title = t; url = u; } }

    private static List<Entry> read(Context c, String key, int limit) {
        List<Entry> r = new ArrayList<Entry>();
        String s = p(c).getString(key, "");
        if (s.length() == 0) return r;
        String[] lines = s.split("\n");
        int from = Math.max(0, lines.length - limit);
        for (int i = lines.length - 1; i >= from; i--) {
            String[] x = lines[i].split("\t", -1);
            if (x.length >= 2) r.add(new Entry(dec(x[0]), dec(x[1])));
        }
        return r;
    }
    private static void append(Context c, String key, String title, String url, int limit) {
        List<Entry> old = read(c, key, limit);
        List<Entry> keep = new ArrayList<Entry>();
        for (Entry e : old) if (!e.url.equals(url)) keep.add(e);
        StringBuilder b = new StringBuilder();
        for (int i = keep.size() - 1; i >= 0; i--)
            b.append(enc(keep.get(i).title)).append('\t').append(enc(keep.get(i).url)).append('\n');
        b.append(enc(title)).append('\t').append(enc(url)).append('\n');
        p(c).edit().putString(key, b.toString()).commit();
    }
    private static void clearKey(Context c, String key) { p(c).edit().remove(key).commit(); }

    public static List<Entry> bookmarks(Context c) { return read(c, "bookmarks", 200); }
    public static void addBookmark(Context c, String t, String u) { append(c, "bookmarks", t, u, 200); }

    public static List<Entry> history(Context c) { return read(c, "history", 300); }
    public static void addHistory(Context c, String t, String u) { append(c, "history", t, u, 300); }
    public static void clearHistory(Context c) { clearKey(c, "history"); }

    /** 用户自己加的站点 / 清单源，抓取器每次都会带上 */
    public static List<Entry> sources(Context c) { return read(c, "sources", 300); }
    public static void addSource(Context c, String t, String u) { append(c, "sources", t, u, 300); }
    public static void clearSources(Context c) { clearKey(c, "sources"); }

    /** 0.94：大文件（≥16 MiB）自动多连接分段加速，默认开。
     *  这是浏览器的基础下载能力，不受 Pro 总闸限制；Pro 页里只管更细的开关。 */
    /** 0.109：MIUI / 部分 ROM 在 WebView 密码框上强制「安全键盘」，
     *  DOM 里改 type 不够 —— IME 看的是 EditorInfo.inputType。默认开，设置里可关。 */
    public static boolean forcePlainIme(Context c) { return p(c).getBoolean("forcePlainIme", true); }
    public static void setForcePlainIme(Context c, boolean v) {
        p(c).edit().putBoolean("forcePlainIme", v).commit();
    }

    /** 0.109：导出备份时是否顺带导出各网站登录（Cookie），默认开 */
    public static boolean backupWithLogin(Context c) { return p(c).getBoolean("backupWithLogin", true); }
    public static void setBackupWithLogin(Context c, boolean v) {
        p(c).edit().putBoolean("backupWithLogin", v).commit();
    }

    public static boolean bigDlAccel(Context c) { return p(c).getBoolean("bigDlAccel", true); }
    public static void setBigDlAccel(Context c, boolean v) {
        p(c).edit().putBoolean("bigDlAccel", v).commit();
    }

    /** 开启「禁止第三方修改文件」时，把私有目录已有文件也设为只读 */
    public static void makeFilesReadOnly(Context c) {
        File d = Store.sharedDir(c);
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) if (f.isFile()) {
            // 0.131：给系统安装器读的共享副本不设只读，否则二次「直接安装」覆盖写直接 EACCES
            if (NovaShare.keepWritable(f.getName())) continue;
            f.setReadOnly();
        }
    }
}

