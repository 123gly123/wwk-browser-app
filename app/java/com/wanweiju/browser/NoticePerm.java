
package com.wanweiju.browser;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

/**
 * 0.105：回到之前 —— 不再申请通知权限，也不再弹「去开启」引导。
 *
 * 0.100 加的运行时 requestPermissions + 没开就弹对话框引导系统设置，实测在国产 ROM 上
 * 基本不起作用：权限被默认拒、引导页用户不点、点了也不保证后台通知放行；
 * 0.101 修掉后台线程弹窗与前台服务杀 App 之后，主通道仍押在系统通知栏上，
 * 于是用户看到的就是「申请了、还是一条都没弹」。这条路本身没用，整条撤掉。
 *
 * 现在：只保留 areNotificationsEnabled() 供报告里如实写「系统通知开没开」，
 * attach() / ensure() 是主线程上的空操作（保留挂点，MainActivity 不用改），
 * 不再 requestPermissions、不再 Ui.dialog、不再 Toast 催用户去设置。
 * 完成消息改由 DlBanner 在 App 自己界面里常驻显示，不依赖这个权限。
 *
 * 主线程纪律仍保留：任何入口都经 Ui.post，不在下载线程碰 UI。
 */
public final class NoticePerm {
    private NoticePerm() {}

    public static final int REQ = 9101;
    private static final String PERM = "android.permission.POST_NOTIFICATIONS";

    /** 只查系统通知开关，不申请、不引导；查不到就如实当「不确定」返回 true */
    public static boolean enabled(Context c) {
        if (Build.VERSION.SDK_INT < 24) return true;
        try {
            Object nm = c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            return ((Boolean) Class.forName("android.app.NotificationManager")
                    .getMethod("areNotificationsEnabled").invoke(nm)).booleanValue();
        } catch (Throwable e) { return true; }
    }

    /**
     * MainActivity.onResume 仍调用（挂点保留），但 0.105 起**不再申请权限、不再弹引导**。
     * 留在主线程投递里只是为了与 Ui 的主线程纪律一致，避免后台线程碰任何 UI。
     */
    public static void attach(final Activity a) {
        if (a == null) return;
        Ui.post(new Runnable() { public void run() {
            // 空操作：状态由 DlBanner 显示在界面里，不依赖通知权限
            enabled(a);
        }});
    }

    /** 下载链路调用：0.105 起只做主线程投递，不申请、不 Toast、不弹窗 */
    public static void ensure(final Context c) {
        Ui.post(new Runnable() { public void run() {
            if (c != null) enabled(c);
        }});
    }

    public static void onResult(Activity a, int req, int[] grants) {
        // 0.105：不再有运行时申请，这个回调不会被触发；留着兼容旧调用点，不做任何提示
        if (req != REQ || grants == null) return;
        boolean ok = grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED;
        LAST_RESULT = ok;
    }
    private static volatile boolean LAST_RESULT = false;

    /** 保留给将来手动跳转用；App 自身不再主动打开 */
    public static void openSettings(Activity a) {
        try {
            Intent i = new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
            i.putExtra("app_package", a.getPackageName());
            a.startActivity(i);
            return;
        } catch (Throwable ignore) {}
        try {
            Intent i = new Intent("android.settings.APPLICATION_DETAILS_SETTINGS");
            i.setData(Uri.parse("package:" + a.getPackageName()));
            a.startActivity(i);
        } catch (Throwable ignore) {}
    }

    public static String note() {
        return "0.105 起不再申请通知权限、不弹引导对话框；只在主线程查询 "
             + "areNotificationsEnabled 供报告如实说明，完成消息改由 DlBanner 在应用内常驻显示，"
             + "不依赖系统通知栏。Manifest 里的声明保留但不发起运行时申请，主线程纪律不变。";
    }
}

