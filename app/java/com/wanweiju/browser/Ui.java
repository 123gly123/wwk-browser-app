
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;

/**
 * 0.101：所有「发消息」统一走主线程。
 *
 * 上版卡退真因：AppDownload.finish() / DlBridge 的下载线程里直接调 DownloadNotice.done()，
 * 而 done → show → fallback 会在**非主线程**做 Toast、new AlertDialog().show()、
 * requestPermissions —— 轻则「消息压根不出现」，重则 ViewRootImpl 抛异常 / Looper 未准备直接闪退。
 *
 * 这里只做一件事：不管谁在什么线程调用，全部 post 到 main looper 再执行；
 * 同时记住当前在前台的 Activity，让 ApplicationContext 也能找到可弹窗的界面。
 */
public final class Ui {
    private Ui() {}

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile WeakReference<Activity> CUR =
            new WeakReference<Activity>(null);

    public static boolean isMain() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    /** 不管调用方在哪个线程，r 一定在主线程跑；已在主线程就直接跑，不多一次切换 */
    public static void post(Runnable r) {
        if (r == null) return;
        if (isMain()) {
            try { r.run(); } catch (Throwable ignore) {}
        } else {
            MAIN.post(r);
        }
    }

    public static void attach(Activity a) {
        if (a != null) CUR = new WeakReference<Activity>(a);
    }

    public static void detach(Activity a) {
        Activity c = CUR.get();
        if (c == null || c == a) CUR = new WeakReference<Activity>(null);
    }

    /** 当前在前台的 Activity；没有就返回 null（App 在后台） */
    public static Activity current() { return CUR.get(); }

    /** 优先用前台 Activity 的 Context，拿不到再用调用方给的（可能是 ApplicationContext） */
    public static Context context(Context c) {
        Activity a = current();
        return a != null ? a : c;
    }

    public static void toast(final Context c, final String msg) {
        post(new Runnable() { public void run() {
            try { Util.toast(context(c), msg); } catch (Throwable ignore) {}
        }});
    }

    /** 可见消息：通知被系统吞掉时，至少把内容摆到屏幕中间 */
    public static void dialog(final Context c, final String title, final String msg,
                              final String copyText) {
        post(new Runnable() { public void run() {
            final Context x = context(c);
            if (!(x instanceof Activity)) {
                try { Util.toast(x, title + "\n" + msg); } catch (Throwable ignore) {}
                return;
            }
            Activity a = (Activity) x;
            if (a.isFinishing()) return;
            try {
                AlertDialog.Builder b = new AlertDialog.Builder(a)
                        .setTitle(title).setMessage(msg)
                        .setPositiveButton("好", null);
                if (copyText != null && copyText.length() > 0) {
                    b.setNeutralButton("复制", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            try {
                                android.content.ClipboardManager cm =
                                        (android.content.ClipboardManager)
                                                a.getSystemService(Context.CLIPBOARD_SERVICE);
                                cm.setPrimaryClip(android.content.ClipData
                                        .newPlainText("万维局", copyText));
                                Util.toast(a, "已复制");
                            } catch (Throwable ignore) {}
                        }
                    });
                }
                b.show();
            } catch (Throwable ignore) {}
        }});
    }

    public static String note() {
        return "0.101 起所有 Toast / 对话框 / 权限申请 / notify 一律 post 到主线程；"
             + "下载线程只负责给数据，不再碰 UI，杜绝后台线程弹窗导致的卡退与静默。";
    }
}

