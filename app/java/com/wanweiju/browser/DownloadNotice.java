
package com.wanweiju.browser;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * 0.101：下载完成「发消息」重做。
 *
 * 上版两个硬伤：
 * ① AppDownload.finish() / DlBridge 在**下载线程**直接调 done()，
 *    Toast / AlertDialog / requestPermissions 全在非主线程 → 轻则一条消息看不到，重则闪退。
 * ② startForegroundService 启动后，渠道没建成功时 onStartCommand 的 startForeground 抛异常，
 *    服务 5 秒内没进前台 → 系统抛 ForegroundServiceDidNotStartInTimeException 把 App 杀掉，
 *    正好表现成「下载成功后卡退」。
 *
 * 这版：所有发消息统一 Ui.post 到主线程；撤掉前台服务，改「通知 + 应用内弹窗」双保险；
 * 完成消息必定在应用内弹一次（通知被 ROM 吞也看得见）；App 在后台完成则存 pending，
 * 回到前台 onResume 补弹，不丢消息。
 *
 * 0.105「回到之前」：运行时申请 POST_NOTIFICATIONS + 引导去系统设置那条路实测没用，
 * 整条撤掉。系统通知改成「能发就发、发不出去不解释不引导」；主通道换成
 * DlBanner —— 下载一开始就钉在 App 自己界面上的自绘常驻横幅，进度原地更新，
 * 完成直接给「打开/安装 + 复制路径 + 关闭」。不依赖通知权限、通知栏、前台服务。
 */
public final class DownloadNotice {
    private DownloadNotice() {}

    private static final String CH_ID = "wwj_download";
    private static final String CH_NAME = "下载完成";
    private static final Map<String, Long> LAST = new HashMap<String, Long>();
    /** 0.115：按保存路径各挂一个滑动窗口测速器，横幅 / 通知 / 进度框共用同一份数字 */
    private static final Map<String, SpeedMeter> METERS = new HashMap<String, SpeedMeter>();
    private static final Map<String, String> SPEED_LINE = new HashMap<String, String>();
    /** 0.105：系统通知发不出去的原因只记不弹（供报告如实说明） */
    private static volatile String LAST_WHY = "";

    /** App 在后台下载完成时留着，回前台补弹一次 */
    private static volatile String[] PENDING = null;   // { title, msg, copyText }

    private static int id(String path) {
        int h = path == null ? 1 : path.hashCode();
        return (h & 0x7fffffff) == 0 ? 1 : (h & 0x7fffffff);
    }

    /**
     * 建渠道（API 26+ 反射）。
     * 上版用 mgr.getClass().getMethod(...)：部分 ROM 的 NotificationManager 是代理子类，
     * getMethod 找不到 createNotificationChannel → 渠道没建 → Android 8+ 直接丢弃通知且不报错，
     * 这正是「压根没有消息」的另一条真因。改从 NotificationManager.class 取方法。
     */
    private static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Context app = c.getApplicationContext();
            Object mgr = app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (mgr == null) return;
            Class<?> cls = Class.forName("android.app.NotificationChannel");
            Object ch = cls.getConstructor(String.class, CharSequence.class, int.class)
                    .newInstance(CH_ID, CH_NAME, 4);
            try { cls.getMethod("setDescription", String.class)
                    .invoke(ch, "下载进度与完成消息，点通知直接打开或安装文件"); }
            catch (Throwable ignore) {}
            Class.forName("android.app.NotificationManager")
                    .getMethod("createNotificationChannel", cls).invoke(mgr, ch);
        } catch (Throwable ignore) {}
    }

    private static Notification.Builder base(Context c, String title, String text, int icon) {
        Notification.Builder b = new Notification.Builder(c)
                .setSmallIcon(icon)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setOngoing(false)
                .setWhen(System.currentTimeMillis());
        if (Build.VERSION.SDK_INT >= 26) {
            channel(c);
            try {
                Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, CH_ID);
            } catch (Throwable ignore) {}
        }
        return b;
    }

    /**
     * 统一发消息入口：无论调用方在下载线程还是 UI 线程，都只在主线程执行。
     * terminal=true（完成 / 失败 / 导出）时，除通知外**必定**弹一次应用内对话框。
     */
    private static void show(final Context c, final String path,
                             final Notification.Builder b, final boolean terminal) {
        Ui.post(new Runnable() { public void run() {
            Context ctx = Ui.context(c);
            if (ctx == null) return;
            Notification n;
            try { n = b.build(); }
            catch (Throwable e) {
                // 0.105：通知构建失败不再弹解释框；横幅与完成对话框不依赖它
                LAST_WHY = "通知构建失败：" + e;
                return;
            }

            channel(ctx);                       // 再建一次，确保 notify 之前渠道一定在
            boolean permitted = NoticePerm.enabled(ctx);
            if (permitted) {
                try {
                    NotificationManager nm = (NotificationManager)
                            ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                    if (nm != null) nm.notify(id(path), n);
                    else LAST_WHY = "拿不到 NotificationManager";
                } catch (Throwable e) { LAST_WHY = "notify 被系统拒绝：" + e; }
            } else {
                LAST_WHY = "系统没给本 App 通知权限";
            }
            // 0.105：通知发不出去不再弹「通知没发出去」的解释框、不再引导去设置页。
            // 完成 / 失败消息由 DlBanner 常驻横幅 + done() 的应用内对话框负责；
            // 这里只把原因记下来供报告如实说明，不打断用户。
        }});
    }

    private static Uri contentUri(File f) {
        File pub = Store.publicDir();
        boolean isPub = pub != null && f != null
                && f.getAbsolutePath().startsWith(pub.getAbsolutePath());
        return new Uri.Builder().scheme("content").authority(Store.AUTHORITY)
                .path((isPub ? "/download/" : "/") + (f == null ? "" : f.getName())).build();
    }

    private static String mime(File f) {
        if (f == null) return "application/octet-stream";
        String n = f.getName().toLowerCase();
        if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
        return Store.mime(n);
    }

    /** 下载开始：只发通知，不打断用户 */
    public static void start(Context c, String name, String path) {
        if (c == null || path == null) return;
        Notification.Builder b = base(c, "正在下载 · " + name,
                "保存位置：" + path + "\n完成后这条通知会变成「点一下直接打开 / 安装」。",
                android.R.drawable.stat_sys_download)
                .setProgress(100, 0, true);
        try {
            Intent i = new Intent(c, Class.forName("com.wanweiju.browser.MainActivity"));
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            b.setContentIntent(PendingIntent.getActivity(c, id(path), i,
                    PendingIntent.FLAG_UPDATE_CURRENT));
        } catch (Throwable ignore) {}
        DlBanner.start(c, name, path);          // 0.105：主通道是 App 内常驻横幅
        show(c, path, b, false);                 // 系统通知尽力而为，发不出不解释
        synchronized (LAST) { LAST.put(path, 0L); }
    }

    /** 进度更新：节流到 400ms */
    public static void progress(Context c, String name, String path, long done, long total) {
        if (c == null || path == null) return;
        long now = System.currentTimeMillis();
        synchronized (LAST) {
            Long last = LAST.get(path);
            if (last == null) { start(c, name, path); last = 0L; }
            if (now - last < 400L) return;
            LAST.put(path, now);
        }
        int pct = total > 0 ? (int) Math.min(100, done * 100 / total) : 0;
        // 0.115：窗口内首尾差算瞬时速度，再按剩余字节给 ETA；速度未知就写「计算中…」
        SpeedMeter m;
        synchronized (METERS) {
            m = METERS.get(path);
            if (m == null) { m = new SpeedMeter(); m.reset(now, done); METERS.put(path, m); }
        }
        double bps = m.on(now, done);
        long eta = SpeedMeter.etaSeconds(Math.max(0, total - done), bps);
        String line = SpeedMeter.line(bps, eta);
        synchronized (SPEED_LINE) { SPEED_LINE.put(path, line); }
        DlBanner.progress(c, name, path, done, total, bps, eta);
        Notification.Builder b = base(c, "正在下载 · " + name,
                pct + "%  ·  " + Util.size(done) + " / " + Util.size(total)
                        + "\n" + line
                        + "\n保存位置：" + path,
                android.R.drawable.stat_sys_download)
                .setProgress(100, pct, false);
        show(c, path, b, false);
    }

    /** 0.116：给公平带宽控制器喂实测吞吐，与界面显示的是同一个滑动窗口值。 */
    public static double currentBps(String path) {
        if (path == null) return 0;
        synchronized (METERS) {
            SpeedMeter m = METERS.get(path);
            return m == null ? 0 : m.bps();
        }
    }

    /** 给 AppDownload 的进度对话框复用同一行数字，不另算一套。 */
    public static String speedLine(String path) {
        if (path == null) return "";
        synchronized (SPEED_LINE) {
            String s = SPEED_LINE.get(path);
            return s == null ? "" : s;
        }
    }

    /** 完成：通知 + 必定可见的应用内消息；后台完成则留到回前台补弹 */
    public static void done(final Context c, final File f, long size, final String url) {
        if (c == null || f == null) return;
        final String path = f.getAbsolutePath();
        final String text = "✔ 下载完成 · " + Util.size(size)
                + "\n文件：" + f.getName()
                + "\n位置：" + path
                + "\n点通知直接打开 / 安装；找不到就点「复制路径」。";
        Notification.Builder b = base(c, "下载完成 · " + f.getName(), text,
                android.R.drawable.stat_sys_download_done);
        try {
            Intent open = new Intent(Intent.ACTION_VIEW);
            open.setDataAndType(contentUri(f), mime(f));
            open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            b.setContentIntent(PendingIntent.getActivity(c, id(path), open,
                    PendingIntent.FLAG_UPDATE_CURRENT));
        } catch (Throwable ignore) {}
        try {
            Intent cp = new Intent(c, NoticeActionActivity.class);
            cp.putExtra("act", "copy").putExtra("path", path);
            b.addAction(android.R.drawable.ic_menu_save, "复制路径",
                    PendingIntent.getActivity(c, id(path) + 1, cp,
                            PendingIntent.FLAG_UPDATE_CURRENT));
        } catch (Throwable ignore) {}
        if (url != null && url.startsWith("http")) {
            try {
                Intent re = new Intent(c, NoticeActionActivity.class);
                re.putExtra("act", "redl").putExtra("url", url)
                  .putExtra("name", f.getName());
                b.addAction(android.R.drawable.ic_menu_rotate, "再下载一次",
                        PendingIntent.getActivity(c, id(path) + 2, re,
                                PendingIntent.FLAG_UPDATE_CURRENT));
            } catch (Throwable ignore) {}
        }
        DlBanner.done(c, f, size, url);
        show(c, path, b, true);

        // 无论通知是否被系统吞掉，完成消息都在应用内可见；App 在后台就存起来回前台补弹
        final String title = "下载完成 · " + f.getName();
        final String visibleMsg = text + "\n\n（这条消息同时留在应用内常驻横幅里，不依赖通知权限）";
        PENDING = new String[] { title, visibleMsg, path };
        Ui.post(new Runnable() { public void run() {
            Activity a = Ui.current();
            if (a != null) {
                Ui.dialog(a, title, visibleMsg, path);
                PENDING = null;
            }
        }});
        synchronized (LAST) { LAST.remove(path); }
        synchronized (METERS) { METERS.remove(path); }
        synchronized (SPEED_LINE) { SPEED_LINE.remove(path); }
    }

    /** 回前台时补弹后台期间攒下的完成消息，只弹一次 */
    public static void showPending(Activity a) {
        if (a == null) return;
        final String[] p = PENDING;
        if (p == null) return;
        PENDING = null;
        DlBanner.showPending(a);
        Ui.post(new Runnable() { public void run() {
            Ui.dialog(a, p[0], p[1], p[2]);
        }});
    }

    /** 失败也留消息 */
    public static void fail(Context c, String name, String path, String url, String why) {
        if (c == null || path == null) return;
        Notification.Builder b = base(c, "下载失败 · " + name,
                (why == null ? "未知原因" : why) + "\n原定位置：" + path,
                android.R.drawable.stat_notify_error);
        if (url != null && url.startsWith("http")) {
            try {
                Intent re = new Intent(c, NoticeActionActivity.class);
                re.putExtra("act", "redl").putExtra("url", url).putExtra("name", name);
                b.setContentIntent(PendingIntent.getActivity(c, id(path), re,
                        PendingIntent.FLAG_UPDATE_CURRENT));
            } catch (Throwable ignore) {}
        }
        DlBanner.fail(c, name, path, url, why);
        show(c, path, b, true);
        synchronized (LAST) { LAST.remove(path); }
        synchronized (METERS) { METERS.remove(path); }
        synchronized (SPEED_LINE) { SPEED_LINE.remove(path); }
    }

    /** 导出 / 导入完成的消息 */
    public static void message(Context c, String title, String text) {
        if (c == null) return;
        DlBanner.message(c, title, text);
        Notification.Builder b = base(c, title, text,
                android.R.drawable.stat_sys_download_done);
        show(c, title, b, true);
    }

    public static String note() {
        return "0.101：所有发消息统一 post 到主线程，下载线程不再碰 UI，修掉下载完成卡退；"
             + "撤掉会触发 5 秒超时杀应用的前台服务，渠道改用 NotificationManager.class 建。"
             + "0.105 回到之前：不再申请通知权限、不弹引导，系统通知能发就发、发不出不解释；"
             + "主通道是 DlBanner 应用内常驻横幅（进度→完成→打开/安装/复制路径），"
             + "完成仍弹一次应用内对话框，后台完成回前台补弹，主线程纪律不变。";
    }
}

