
package com.wanweiju.browser;

import android.app.Activity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.text.InputType;
import android.webkit.WebView;

/**
 * 0.28：网页主渲染的默认承接层 —— 系统 WebView。
 *
 * 0.24~0.27 一直把主渲染压在自研 WWK 上，结果 B 站变成大段纯文本 +
 * 按版本需求调整（注释已中性化，不收录对话原文）
 * 自研 HTML/CSS 子集做不到 Chromium 级的动态站点，继续硬扛就是继续给用户看文本。
 *
 * 这层老老实实用系统 WebView 把真网页画出来（HTML/CSS/JS/图片/视频/交互全有），
 * 不再伪装成「自研内核」。MainActivity 的 configureWeb 会配 JS、viewport、
 * 进度、全屏视频等；热路径在安全模式下短路一切拦截与注入，WebView 直连最快。
 *
 * 自研 WWK 没删：设置里选「自研 WWK」仍可切；用户自己的内核填类名可整体接管。
 */
public class SafeWebView implements BrowserView {
    private final WebView w;
    private String cur = "";

    public SafeWebView(Activity a) { w = new ImeWebView(a); }

    /**
     * 0.109：小米 / 部分国产 ROM 的「安全键盘」不是网页给的，是**系统 IME
     * 看 EditorInfo.inputType 的 password 变体**自己弹的。0.108 只改了 DOM
     * （type=password → text），输入框已经获得焦点时 InputConnection 早建好了，
     * 而且 MIUI 还会按 EditorInfo 再判一次 —— 所以「改不成默认输入法」。
     *
     * 这里在 WebView 真正建立输入连接时把 password / web-password 变体清成
     * TYPE_TEXT_VARIATION_NORMAL，IME 就按普通文本框对待，弹出用户自己选的
     * 默认输入法。DOM 侧仍由 InputFree 保持圆点遮蔽，视觉上还是密码框。
     * 只在开关开着、且确实是密码变体时才动，其它输入类型原样保留。
     */
    private static final class ImeWebView extends WebView {
        ImeWebView(Activity a) { super(a); }

        @Override public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
            InputConnection ic = super.onCreateInputConnection(outAttrs);
            try {
                if (Prefs.forcePlainIme(getContext()) && outAttrs != null) {
                    int type = outAttrs.inputType;
                    int variation = type & InputType.TYPE_MASK_VARIATION;
                    boolean pw = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                            || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                            || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
                    if (pw) {
                        outAttrs.inputType = (type & InputType.TYPE_MASK_FLAGS)
                                | InputType.TYPE_CLASS_TEXT
                                | InputType.TYPE_TEXT_VARIATION_NORMAL;
                    }
                }
            } catch (Throwable ignore) {}
            return ic;
        }
    }

    @Override public View asView() { return w; }
    @Override public WebView webView() { return w; }
    @Override public void load(String u) {
        if (u == null) return;
        cur = u;
        // 0.33：主文档显式带系统 locale 的 Accept-Language（子资源由 WebView 自带跟随系统）。
        // 以前 App 代发路径写死 zh-CN，国外站会返回中文/降级页。这里也带一份，
        // 保证 WebView 直连与 0.30 自研线路两条路径语言一致。
        try { w.loadUrl(u, LocaleKit.headers(LocaleKit.followSystem())); }
        catch (Throwable e) { try { w.loadUrl(u); } catch (Throwable e2) { CrashLog.appendStatic(e); } }
    }
    @Override public void stop() { try { w.stopLoading(); } catch (Throwable ignore) {} }
    @Override public void reload() { try { w.reload(); } catch (Throwable ignore) {} }
    @Override public boolean canGoBack() { try { return w.canGoBack(); } catch (Throwable e) { return false; } }
    @Override public void goBack() { try { w.goBack(); } catch (Throwable ignore) {} }
    @Override public String url() {
        try { String u = w.getUrl(); return u == null ? cur : u; }
        catch (Throwable e) { return cur; }
    }
    @Override public void destroy() { try { w.destroy(); } catch (Throwable ignore) {} }
    @Override public String id() { return Kernel.SYSTEM; }
    @Override public String note() {
        return "系统 WebView 承接主渲染（真网页，非 TXT）· 自研 WWK 可在设置里切换 · "
             + "自研通道崩溃/超时会自动切回这里";
    }
}

