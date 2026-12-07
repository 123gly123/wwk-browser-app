
package com.wanweiju.browser;

import android.content.Context;
import android.content.res.Configuration;

/**
 * 0.48：深色模式。
 *
 * App 全部 UI 是代码构建的（没有 XML 主题），600+ 处颜色都读 Util 的六个静态字段。
 * 最稳的做法不是逐个改调用点，而是把 Util 的颜色从 final 改为可写静态字段，
 * 由这里一次性重设，再让 Activity recreate() 重建界面 —— 所有控件自动跟随。
 *
 * 三态：跟随系统 / 强制浅色 / 强制深色。
 * 网页深色另走可选开关：反射调用 API 29+ 的 WebSettings.setForceDark，
 * 系统不支持或开关关闭时**只改 App 界面**，不硬改网页配色（避免 GitHub / Windy 错版）。
 */
public final class Theme {
    private Theme() {}

    public static final int FOLLOW = 0, LIGHT = 1, DARK = 2;

    // 索引：0 ACCENT 1 LINE 2 CARD 3 BG 4 TEXT 5 SUB 6 OK 7 WARN 8 ERR
    private static final int[] L = {
        0xFF3B6CF6, 0xFFE3E6EB, 0xFFFFFFFF, 0xFFF5F7FA, 0xFF1F2329, 0xFF8A9099,
        0xFF2E7D32, 0xFFB26A00, 0xFFB42318
    };
    /** 深色下蓝要提亮，正文/卡片对比度按 WCAG AA 拉开；语义色同步提亮保证深色底可读 */
    private static final int[] D = {
        0xFF7FA6FF, 0xFF333A44, 0xFF1E242D, 0xFF11151B, 0xFFE9EDF3, 0xFF98A1AD,
        0xFF66BB6A, 0xFFFFA726, 0xFFEF5350
    };

    private static volatile int currentMode = FOLLOW;
    private static volatile boolean lastDark = false;

    public static int mode(Context c) {
        try {
            String s = Prefs.raw(c, "themeMode", "0");
            return "2".equals(s) ? DARK : "1".equals(s) ? LIGHT : FOLLOW;
        } catch (Throwable ignore) { return FOLLOW; }
    }

    public static void setMode(Context c, int m) {
        if (m != FOLLOW && m != LIGHT && m != DARK) m = FOLLOW;
        try { Prefs.setRaw(c, "themeMode", String.valueOf(m)); } catch (Throwable ignore) {}
        apply(c, m);
    }

    /** 跟随系统时按 uiMode 判；老平台没有夜间位就回落浅色 */
    public static boolean systemDark(Context c) {
        try {
            int mask = c.getResources().getConfiguration().uiMode
                     & Configuration.UI_MODE_NIGHT_MASK;
            return mask == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable e) { return false; }
    }

    /** 在 Activity.onCreate 最前面调用；返回本次是否为深色 */
    public static boolean apply(Context c) { return apply(c, mode(c)); }

    public static boolean apply(Context c, int m) {
        currentMode = m;
        boolean dark = m == DARK || (m == FOLLOW && systemDark(c));
        lastDark = dark;
        int[] a = dark ? D : L;
        Util.ACCENT = a[0]; Util.LINE = a[1]; Util.CARD = a[2];
        Util.BG     = a[3]; Util.TEXT = a[4]; Util.SUB  = a[5];
        Util.OK     = a[6]; Util.WARN  = a[7]; Util.ERR  = a[8];
        return dark;
    }

    public static boolean isDark() { return lastDark; }
    public static int currentMode() { return currentMode; }

    public static String label(Context c) {
        int m = mode(c);
        return (m == FOLLOW ? "跟随系统" : m == DARK ? "深色" : "浅色")
             + (m == FOLLOW ? (systemDark(c) ? "（当前深色）" : "（当前浅色）") : "");
    }

    public static String[] choices() {
        return new String[] { "跟随系统（推荐）", "始终浅色", "始终深色" };
    }

    /**
     * 可选：让网页也跟随深色。反射 API 29+ setForceDark(2=ON / 0=OFF)。
     * 返回是否真的设置成功；失败时调用方应如实告知「只改了 App 界面」。
     */
    public static boolean applyWeb(Object webSettings, boolean dark) {
        if (webSettings == null) return false;
        try {
            webSettings.getClass().getMethod("setForceDark", int.class)
                    .invoke(webSettings, dark ? 2 : 0);
            return true;
        } catch (Throwable e) { return false; }
    }

    public static String note() {
        return "App 界面跟随系统 / 浅色 / 深色三态，切换后重建界面（当前页会刷新）；"
             + "网页深色为可选开关，走 API 29+ 反射，设备不支持就只改 App 界面。"
             + " UI 0.133：成功/警告/失败三种语义色随主题一起切换，深色底自动提亮。";
    }
}

