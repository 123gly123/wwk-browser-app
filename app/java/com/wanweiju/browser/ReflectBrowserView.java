
package com.wanweiju.browser;

import android.view.View;
import android.webkit.WebView;
import java.lang.reflect.Method;

/**
 * 给「自研内核是个 View 子类」用的适配器。
 * 只要它有 loadUrl/stopLoading/reload/goBack/canGoBack/getUrl/destroy 这些同名方法就能接，
 * 不需要依赖本 App 的任何接口。找不到的方法静默降级为空操作，绝不抛异常。
 */
public class ReflectBrowserView implements BrowserView {
    private final View view;
    private final String tag, note;

    public ReflectBrowserView(View v, String id) {
        view = v;
        tag = id;
        note = "自研内核 " + v.getClass().getName() + " 已接管渲染";
    }

    @Override public View asView() { return view; }
    @Override public WebView webView() { return null; }   // 自研内核不走 WebView 专属配置
    @Override public String id() { return tag; }
    @Override public String note() { return note; }

    private Object call(String name, Object... args) {
        try {
            Class<?>[] types = new Class<?>[args.length];
            for (int i = 0; i < args.length; i++) types[i] = args[i] == null ? Object.class : args[i].getClass();
            Method m = null;
            for (Method x : view.getClass().getMethods()) {
                if (!x.getName().equals(name) || x.getParameterTypes().length != args.length) continue;
                boolean ok = true;
                for (int i = 0; i < args.length; i++) {
                    Class<?> p = x.getParameterTypes()[i];
                    if (args[i] != null && !p.isAssignableFrom(args[i].getClass()) && p != Object.class) { ok = false; break; }
                }
                if (ok) { m = x; break; }
            }
            if (m == null) return null;
            m.setAccessible(true);
            return m.invoke(view, args);
        } catch (Throwable e) { CrashLog.appendStatic(e); return null; }
    }

    @Override public void load(String url) { call("loadUrl", url); }
    @Override public void stop() { call("stopLoading"); }
    @Override public void reload() { call("reload"); }
    @Override public boolean canGoBack() {
        Object o = call("canGoBack");
        return o instanceof Boolean && (Boolean) o;
    }
    @Override public void goBack() { call("goBack"); }
    @Override public String url() {
        Object o = call("getUrl");
        return o == null ? "" : String.valueOf(o);
    }
    @Override public void destroy() { call("destroy"); }
}

