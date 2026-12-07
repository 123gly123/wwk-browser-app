
package com.wanweiju.browser;

import android.app.Activity;

/**
 * 0.28：按版本需求调整（注释已中性化，不收录对话原文）
 *
 * 两个触发点：
 *   ① WwkBrowserView 自研通道 4 秒没出完整帧 / 抛异常 → 当场切
 *   ② 全局未捕获异常 → CrashLog 记标志，下次启动默认就是系统 WebView
 *
 * 切换只做一次：把当前标签的旧视图移出、换成 SafeWebView、重新加载同一个 URL。
 * 绝不来回 detach/attach（0.7 修卡退时定下的规矩）。
 */
public final class Fallback {
    private Fallback() {}
    public static void now(Activity a, String url) {
        if (a == null || url == null) return;
        try {
            if (a instanceof MainActivity) {
                ((MainActivity) a).fallbackToSystem(url);
            } else {
                java.lang.reflect.Method m = a.getClass().getMethod("fallbackToSystem", String.class);
                m.invoke(a, url);
            }
        } catch (Throwable e) {
            try { CrashLog.appendStatic(e); } catch (Throwable ignore) {}
        }
    }
}

