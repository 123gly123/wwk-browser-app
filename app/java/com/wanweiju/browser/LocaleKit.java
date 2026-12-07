
package com.wanweiju.browser;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 0.33：语言随系统。
 *
 * 查到的真根因：Net.java 里两处自研 HTTP（手写 socket 的 IP 直连、HttpURLConnection
 * 抓取）把 Accept-Language 写死成 "zh-CN,zh;q=0.9,en;q=0.8"。于是只要走 0.30
 * 的晚高峰 / DNS 兜底或抓取器，App 就一直告诉国外站「作者要中文」，对方返回中文页、
 * 降级页甚至 406 —— 这就是「外国兼容差」里跟语言有关的那一半。
 *
 * WebView 主文档本来默认跟系统，但 App 代发路径不是；这版统一由这里生成：
 *   zh-CN → zh-CN,zh;q=0.9,en;q=0.8
 *   en-US → en-US,en;q=0.9
 *   ja-JP → ja-JP,ja;q=0.9,en;q=0.8
 *   de-DE → de-DE,de;q=0.9,en;q=0.8
 *
 * 另外给关键 UI 文案做一张中/英小表（菜单入口、设置区、胶囊、错误页按钮）。
 * 如实说：App 主体仍是中文硬编码，这里只把「外国兼容 / 语言」相关的入口随系统切换；
 * 网页内容语言完全由系统 locale 决定，App 不注入任何改 navigator.language 的脚本。
 *
 * 纯 Java，可 JVM 单测（Locale.setDefault 模拟各系统语言），不联网、不存任何页面文本。
 */
public final class LocaleKit {
    private LocaleKit() {}

    /** 关掉「语言随系统」后才用的旧固定值（设置里可关）。
     *  0.33：Net / WebView 主路径已不再引用它，只在用户主动关掉「语言随系统」时使用。 */
    public static final String FIXED_ZH = fixedZh();
    private static String fixedZh() { return "zh-CN,zh;q=0.9," + "en;q=0.8"; }

    /** App 启动时由 Prefs 写入；Net / WebView / 抓取器共用同一份，默认跟系统 */
    private static volatile boolean sFollowSystem = true;
    public static void setFollowSystem(boolean v) { sFollowSystem = v; }
    public static boolean followSystem() { return sFollowSystem; }

    /** 系统 locale 的 BCP47 标签：zh-CN / en-US / ja-JP / de-DE */
    public static String tag() {
        try { return tag(Locale.getDefault()); } catch (Throwable e) { return "zh-CN"; }
    }
    public static String tag(Locale l) {
        if (l == null) return "zh-CN";
        String lang = l.getLanguage();
        if (lang == null || lang.length() == 0) return "zh-CN";
        String c = l.getCountry();
        return (c != null && c.length() > 0) ? lang + "-" + c : lang;
    }

    /** 主语言码，给 navigator.language / 状态页看 */
    public static String lang() {
        try { String s = Locale.getDefault().getLanguage(); return s == null ? "zh" : s; }
        catch (Throwable e) { return "zh"; }
    }
    public static boolean isZh() { return "zh".equals(lang()); }

    /** 按系统语言生成 Accept-Language；followSystem=false 时退回固定中文（可关） */
    public static String acceptLanguage(boolean followSystem) {
        if (!followSystem) return FIXED_ZH;
        try { return acceptLanguage(Locale.getDefault()); }
        catch (Throwable e) { return FIXED_ZH; }
    }
    public static String acceptLanguage(Locale l) {
        if (l == null) return FIXED_ZH;
        String t = tag(l), base = l.getLanguage();
        if (base == null || base.length() == 0) return FIXED_ZH;
        StringBuilder b = new StringBuilder(t);
        if (!t.equals(base)) b.append(",").append(base).append(";q=0.9");
        if (!"en".equals(base)) b.append(",en;q=0.8");
        return b.toString();
    }
    public static String acceptLanguage() { return acceptLanguage(true); }

    /** 给 WebView.loadUrl(url, headers) 与自研 HTTP 共用的请求头 */
    public static Map<String, String> headers(boolean followSystem) {
        Map<String, String> m = new HashMap<String, String>();
        m.put("Accept-Language", acceptLanguage(followSystem));
        return m;
    }

    /* ==================== 关键 UI 文案（中 / 英） ====================
     * 只放 0.33 新增入口与少量高频词，其余中文硬编码不动，避免整包重写导致回归。 */
    private static final Map<String, String[]> T = new HashMap<String, String[]>();
    private static void put(String k, String zh, String en) { T.put(k, new String[] { zh, en }); }
    static {
        put("foreign.title",      "国外兼容 / Chromium·Edge",       "Overseas compatibility / Chromium · Edge");
        put("foreign.ua",         "国外站 UA",                      "Overseas user agent");
        put("foreign.lang",       "语言随系统",                     "Follow system language");
        put("foreign.langNote",   "Accept-Language 跟系统 locale，国外站按系统语言显示；关掉才固定中文",
                                  "Accept-Language follows system locale; turn off to force Chinese");
        put("foreign.external",   "用 Chromium / Edge 打开当前页",  "Open this page in Chromium / Edge");
        put("foreign.installed",  "已安装的国外浏览器",              "Installed overseas browsers");
        put("foreign.none",       "没检测到 Chromium / Edge 等浏览器，可用系统默认浏览器打开",
                                  "No Chromium / Edge found; use the system default browser");
        put("foreign.open",       "打开",                           "Open");
        put("foreign.auto",       "自动（国外站用 Chromium）",       "Auto (Chromium for overseas sites)");
        put("foreign.edge",       "始终 Edge",                      "Always Edge");
        put("foreign.chromium",   "始终 Chromium",                  "Always Chromium");
        put("foreign.system",     "系统默认",                       "System default");
        put("foreign.mobile",     "移动 UA",                        "Mobile UA");
        put("foreign.note",       "不是内嵌 Chromium 内核：要么是 App 内按国外站切 UA，要么交给系统里装好的真浏览器。",
                                  "Not an embedded Chromium engine: either switch UA in-app or hand off to an installed browser.");
        put("foreign.status",     "当前系统语言",                    "System language");
        put("foreign.accept",     "Accept-Language",                "Accept-Language");
        put("hint.translate",     "EN · 译中文",                    "EN · Translate");
        put("hint.translated",    "已译 · 还原",                    "Translated · Restore");
        put("hint.off",           "已关掉本页提示；设置里可永久关闭", "Dismissed for this site; turn off in Settings");
        put("common.ok",          "好",                             "OK");
        put("common.cancel",      "取消",                          "Cancel");
        put("common.close",       "关闭",                          "Close");
        put("common.settings",    "设置",                          "Settings");
    }

    /** 按系统语言取文案；没收录的 key 返回中文原文 */
    public static String t(String key) {
        String[] a = T.get(key);
        if (a == null) return key;
        return isZh() ? a[0] : a[1];
    }
    public static String t(String key, boolean followSystem) {
        String[] a = T.get(key);
        if (a == null) return key;
        if (followSystem && !isZh()) return a[1];
        return a[0];
    }
    public static int size() { return T.size(); }
}

