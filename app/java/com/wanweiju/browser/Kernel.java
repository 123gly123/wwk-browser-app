
package com.wanweiju.browser;

import android.app.Activity;
import android.content.Context;
import android.view.View;

/**
 * 可插拔浏览器内核层 —— 上层 UI 只依赖 BrowserView 接口。
 *
 * 0.26：唯一自研内核 = WwkBrowserView。
 * 内部用 WwkViewRenderer 把 HTML/CSS/JS 渲染成 Android 原生 View 树（真 UI），
 * 既不是 TXT 字符帧，也不是系统 WebView。双通道 / 承载层折中已撤销。
 * 没有 WebGL / WebGPU 支持（0.25 已按要求移除）。
 * 每个标签的视图只 addView 一次，之后只切 visibility，绝不 detach/attach。
 */
public final class Kernel {
    private Kernel() {}
    public static final String SYSTEM = "system";
    public static final String X5     = "x5";
    public static final String CUSTOM = "custom";
    /** 自研槽位留空时的默认实现：WWK 五段渲染管线（TXT 帧） */
    public static final String WWK_CLASS = "com.wanweiju.browser.WwkBrowserView";

    /** 完整渲染通道标识（不是自研内核，只是网页承载层） */
    public static final String WEB = "web";

    /** 0.28：先认错，再改。
     * 0.24~0.27 把主渲染全压在自研 WWK 上，B 站变成大段纯文本 +
     * 「占位等待文字」。自研 HTML/CSS 子集做不到 Chromium 级动态站点，
     * 继续硬扛就是继续给用户看文本。这版默认交给系统 WebView 把真网页画出来。 */
    public static final String NOTE_028 =
        "0.28：网页默认由系统 WebView 承接（真 HTML/CSS/JS，不再全文本）；"
      + "自研 WWK 保留可切，作者自己的内核填类名可整体接管；"
      + "自研通道崩溃 / 卡死 4 秒自动切回系统 WebView。";

    public static final String NOTE_026 =
        "0.26：主渲染改为自研原生 View（HTML/CSS/JS → 真 UI，不再是 TXT 字符画）；"
      + "0.28 起它退为可选模式，默认不启用。";

    public static final String NOTE_024 =
        "0.24 曾停用系统 WebView；0.28 恢复为默认承接层，完整交互画面由它绘制。";

    public static final String NOTE_025 =
        "0.25：只保留 WWK 一个内核继续优化；未添加 WebGL / WebGPU 支持。";

    public static String label(String id) {
        return Kernel.CUSTOM.equals(id) ? "WWK 自研内核（可选模式）" : "系统 WebView（默认承接）";
    }
    public static String[] ids() { return new String[] { SYSTEM, CUSTOM }; }
    public static boolean isFallback(String id) { return false; }

    /** 唯一入口：默认系统 WebView 承接；选了自研或填了自定义类名则切过去 */
    public static BrowserView createBrowser(Activity a, String id) {
        // 0.31：WWK 连续渲染失败过 → 即使配置里还选着自研，也强制系统 WebView。
        // 设置里「渲染状态 / 清除记录」后才允许再切回去，不再反复坏。
        try { if (RenderHealth.forceSystem(a)) return new SafeWebView(a); }
        catch (Throwable ignore) {}
        String cls = Prefs.customKernelClass(a);
        if (cls.length() > 0) {
            BrowserView bv = instantiate(a, CUSTOM, cls);
            if (bv != null) return bv;
            try { CrashLog.appendStatic(new IllegalStateException("自研内核 " + cls + " 加载失败，回落内置")); }
            catch (Throwable ignore) {}
        }
        if (Kernel.CUSTOM.equals(id)) {
            String own = WWK_CLASS.equals(cls) ? "" : cls;
            if (own.length() == 0) return new WwkBrowserView(a);
        }
        return new SafeWebView(a);
    }

    /** 兼容旧调用 */
    public static BrowserView createWeb(Activity a)  { return createBrowser(a, Prefs.kernel(a)); }
    public static BrowserView createWwk(Activity a)  { return createBrowser(a, CUSTOM); }
    public static boolean useWwk(android.content.Context c, String url) {
        try { return Kernel.CUSTOM.equals(Prefs.kernel(c)); }
        catch (Throwable e) { return false; }
    }

    public static String note(Context c, String id) {
        String cls = Prefs.customKernelClass(c);
        if (cls.length() > 0 && !WWK_CLASS.equals(cls))
            return "自研内核（已接管主渲染）：" + cls + " · " + NOTE_026;
        return (Kernel.CUSTOM.equals(id) ? "WWK 自研内核（可选）· 原生 View 渲染" : "系统 WebView · 默认主渲染")
             + " · " + NOTE_028;
    }

    private static BrowserView instantiate(Activity a, String id, String cls) {
        try {
            Class<?> c = Class.forName(cls);
            Object o;
            try { o = c.getConstructor(Activity.class).newInstance(a); }
            catch (NoSuchMethodException e) {
                try { o = c.getConstructor(Context.class).newInstance((Context) a); }
                catch (NoSuchMethodException e2) { o = c.getConstructor().newInstance(); }
            }
            if (o instanceof BrowserView) return (BrowserView) o;
            if (o instanceof View) return new ReflectBrowserView((View) o, id);
            CrashLog.appendStatic(new IllegalStateException(cls + " 既不是 BrowserView 也不是 View"));
        } catch (Throwable e) { CrashLog.appendStatic(e); }
        return null;
    }
}

