
package com.wanweiju.browser;

import android.content.Context;

/**
 * 0.31：按版本需求调整（注释已中性化，不收录对话原文）
 *
 * 0.28 只在「4 秒没出帧 / 抛异常」时切一次系统 WebView，但切完不改配置，
 * 用户下次在设置里切回 WWK、或文件查看器里开 HTML，又坏一次 —— 体感就是
 * 「经常坏」。这版把每次坏都记下来，按域名和场景统计：
 *
 *   ① 单页：超时 / 异常 / inflate 抛错 / 空节点 → 记一次并当场切回系统 WebView
 *   ② 累计：连续 2 次坏 → 自动把主内核永久回落到系统 WebView，
 *      并关掉文件查看器的 WWK 预览，不再让用户反复踩
 *   ③ 可恢复：设置 /「渲染状态」里一键清除记录并手动切回，不偷偷改回来
 *
 * 原因写进 SharedPreferences，状态页能看「上次为什么切」。
 * 不联网、不采集、不影响系统 WebView 主渲染（0.28 起默认就是它）。
 */
public final class RenderHealth {
    private RenderHealth() {}

    public static final int THRESHOLD = 2;
    private static final String PREF = "wwj_render_health";
    private static final String K_FAIL = "fail";
    private static final String K_LAST = "last";
    private static final String K_WHEN = "when";
    private static final String K_PREVIEW = "wwkPreview";

    private static android.content.SharedPreferences p(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 记一次 WWK 渲染失败；返回累计连续失败次数 */
    public static synchronized int fail(Context c, String url, String reason) {
        if (c == null) return 0;
        try {
            android.content.SharedPreferences sp = p(c);
            int n = sp.getInt(K_FAIL, 0) + 1;
            android.content.SharedPreferences.Editor e = sp.edit()
                    .putInt(K_FAIL, n)
                    .putString(K_LAST, shortWhy(url, reason))
                    .putLong(K_WHEN, System.currentTimeMillis());
            if (n >= THRESHOLD) e.putBoolean(K_PREVIEW, false);   // 文件预览也别再坏
            e.commit();
            if (n >= THRESHOLD) {
                try { Prefs.setKernel(c, Kernel.SYSTEM); } catch (Throwable ignore) {}
            }
            return n;
        } catch (Throwable e) { return 0; }
    }

    /** 一帧成功渲染：把连续失败清零（但保留 last 供状态页看） */
    public static synchronized void success(Context c) {
        if (c == null) return;
        try { p(c).edit().putInt(K_FAIL, 0).commit(); } catch (Throwable ignore) {}
    }

    public static int fails(Context c) {
        try { return p(c).getInt(K_FAIL, 0); } catch (Throwable e) { return 0; }
    }
    public static String last(Context c) {
        try { return p(c).getString(K_LAST, "无"); } catch (Throwable e) { return "无"; }
    }
    public static long when(Context c) {
        try { return p(c).getLong(K_WHEN, 0); } catch (Throwable e) { return 0; }
    }
    /** 连续坏到阈值 → 内核强制回落系统 WebView（Kernel.createBrowser 读它） */
    public static boolean forceSystem(Context c) { return fails(c) >= THRESHOLD; }
    /** 文件查看器还该不该用 WWK 真 UI 预览 */
    public static boolean wwkPreview(Context c) {
        try { return p(c).getBoolean(K_PREVIEW, true); } catch (Throwable e) { return true; }
    }
    public static void setWwkPreview(Context c, boolean v) {
        try { p(c).edit().putBoolean(K_PREVIEW, v).commit(); } catch (Throwable ignore) {}
    }
    /** 一键恢复：清失败计数 + 恢复文件预览（不自动切内核，用户自己切） */
    public static void reset(Context c) {
        if (c == null) return;
        try { p(c).edit().putInt(K_FAIL, 0).putBoolean(K_PREVIEW, true)
                .putString(K_LAST, "已手动重置").putLong(K_WHEN, System.currentTimeMillis()).commit(); }
        catch (Throwable ignore) {}
    }

    private static String shortWhy(String url, String reason) {
        String h = "";
        try { h = Index.hostOfCompat(url); } catch (Throwable ignore) {}
        if (h.length() == 0) h = "本地文件";
        String r = reason == null ? "未知" : reason;
        if (r.length() > 90) r = r.substring(0, 90);
        return h + " · " + r;
    }

    /** 状态页一句话，不编造数字 */
    public static String describe(Context c) {
        int n = fails(c);
        if (n >= THRESHOLD)
            return "WWK 连续 " + n + " 次渲染失败，已自动回落到系统 WebView；"
                 + "上次原因：" + last(c);
        if (n > 0) return "WWK 连续失败 " + n + " 次（阈值 " + THRESHOLD + "）；上次原因：" + last(c);
        return "WWK 渲染正常（连续失败 0 次）；上次记录：" + last(c);
    }

    /* ---------------- 失败原因分类 ---------------- */
    public static final String TIMEOUT   = "4 秒未出完整帧";
    public static final String EXCEPTION = "渲染线程抛异常";
    public static final String INFLATE   = "原生 View 构建抛异常";
    public static final String EMPTY     = "静态 HTML 几乎没有可渲染节点（SPA）";
    public static final String PREVIEW   = "文件 HTML 预览失败";
}

