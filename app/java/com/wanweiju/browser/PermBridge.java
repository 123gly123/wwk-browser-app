
package com.wanweiju.browser;

import android.content.ClipboardManager;
import android.content.Context;
import android.os.Vibrator;
import android.webkit.JavascriptInterface;

/**
 * 0.108：网页权限代理的原生桥。同步查询 / 弹申请框 / 剪贴板 / 震动 / 应用内通知。
 * 剪贴板只在网页**用户手势触发**的 readText / 菜单「粘贴」里读一次；
 * 不落盘、不写日志、不进备份。密码类文本不打印、不回传。
 */
public final class PermBridge {
    public interface Url { String current(); }

    private final Context c;
    private final Url url;

    public PermBridge(Context c, Url url) {
        this.c = c.getApplicationContext();
        this.url = url;
    }

    private String host() { return SitePerms.host(url == null ? "" : url.current()); }

    /** 三态里 OFF 才拦；WHILE 在本站前台期间有效 */
    @JavascriptInterface public int can(String id) {
        try { return SitePerms.get(c, host(), id) == SitePerms.OFF ? 0 : 1; }
        catch (Throwable e) { return 0; }
    }

    /** 网页申请：复用 0.103 的逐项三态弹窗；确认后网页再调用一次即生效 */
    @JavascriptInterface public void ask(final String idsJoined) {
        final String h = host();
        if (h.length() == 0) return;
        final String[] ids = (idsJoined == null ? "" : idsJoined).split(",");
        Ui.post(new Runnable() { public void run() {
            try {
                android.app.Activity a = Ui.current();
                if (a == null) return;
                SitePerms.ask(a, "https://" + h, ids, new SitePerms.Decide() {
                    public void onAllow(java.util.List<String> allow) {
                        try { Util.toast(c, "已保存站点权限，网页再调用一次即生效"); }
                        catch (Throwable ignore) {}
                    }
                });
            } catch (Throwable ignore) {}
        }});
    }

    @JavascriptInterface public String clipRead() {
        try {
            ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (m == null || m.getPrimaryClip() == null) return "";
            android.content.ClipData.Item it = m.getPrimaryClip().getItemAt(0);
            CharSequence s = it == null ? null : it.getText();
            return s == null ? "" : s.toString();
        } catch (Throwable e) { return ""; }
    }

    @JavascriptInterface public void clipWrite(String text) {
        try {
            ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (m != null) m.setPrimaryClip(android.content.ClipData.newPlainText("web", text == null ? "" : text));
        } catch (Throwable ignore) {}
    }

    @JavascriptInterface public int vibrate(String pattern) {
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return 0;
            long ms = 120;
            try { ms = Math.max(0, Math.min(2000, Long.parseLong(pattern.replaceAll("[^0-9].*$", "")))); }
            catch (Throwable ignore) {}
            if (ms == 0) ms = 120;
            v.vibrate(ms);
            return 1;
        } catch (Throwable e) { return 0; }
    }

    @JavascriptInterface public void wakeOn() {
        try { android.app.Activity a = Ui.current();
            if (a != null && a.getWindow() != null)
                a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
        catch (Throwable ignore) {}
    }
    @JavascriptInterface public void wakeOff() {
        try { android.app.Activity a = Ui.current();
            if (a != null && a.getWindow() != null)
                a.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
        catch (Throwable ignore) {}
    }

    /** 网页通知 = App 内消息，不是系统通知栏（0.105 起不再申请通知权限） */
    @JavascriptInterface public void notify(String title, String body) {
        final String t = title == null ? "" : title, b = body == null ? "" : body;
        Ui.post(new Runnable() { public void run() {
            try { Util.toast(c, "🌐 网页通知 · " + host() + " · " + t
                    + (b.length() > 0 ? " — " + b : "")); }
            catch (Throwable ignore) {}
        }});
    }

    @JavascriptInterface public void unsupported(String id) {
        final String s = id;
        Ui.post(new Runnable() { public void run() {
            try { Util.toast(c, "此内核没有原生「" + SitePerms.label(s) + "」能力，已如实拒绝"); }
            catch (Throwable ignore) {}
        }});
    }
    @JavascriptInterface public void toast(String s) {
        final String m = s;
        Ui.post(new Runnable() { public void run() {
            try { Util.toast(c, m); } catch (Throwable ignore) {}
        }});
    }
}

