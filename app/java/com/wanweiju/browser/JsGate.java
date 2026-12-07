
package com.wanweiju.browser;

/**
 * 0.113：有些网盘 / Vue 单页在预览器里只回一句「需要 JavaScript」，
 * 用户看到的就是白屏。这里给一条本机可判定的提示，不假装能替页面把 JS 跑起来。
 */
public final class JsGate {
    private JsGate() {}
    private static final String[] MARKS = {
        "doesn't work properly without JavaScript enabled",
        "does not work properly without JavaScript enabled",
        "Please enable JavaScript to continue",
        "请启用 JavaScript"
    };
    public static boolean needsJs(String pageText) {
        if (pageText == null) return false;
        String s = pageText.toLowerCase(java.util.Locale.ROOT);
        for (String m : MARKS) if (s.contains(m.toLowerCase(java.util.Locale.ROOT))) return true;
        return false;
    }
    public static String hint(String host) {
        return "该页面（" + (host == null || host.length() == 0 ? "当前站点" : host)
             + "）依赖 JavaScript，预览器可能没开 JS，所以只显示一行提示。"
             + "请到系统浏览器打开，或在本 App 设置里确认「启用 JavaScript」已开；"
             + "App 不能替远程页面补跑它的前端框架。";
    }
    public static String note() { return "识别「需要 JavaScript」占位页并给可读提示，不假装页面已加载"; }
}

