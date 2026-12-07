
package com.wanweiju.browser;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 0.105：「回到之前」——不折腾系统通知权限，消息直接摆在自己界面里。
 *
 * 真因复盘：0.100 加了 POST_NOTIFICATIONS 运行时申请 + 引导去设置页，0.101 修掉
 * 后台线程弹窗与前台服务 5 秒超时杀 App 后，仍把「完成消息」押在两件事上：
 *   ① nm.notify() —— ROM 默认拒通知 / 用户没在系统设置里开，就是一条都不出；
 *   ② Ui.dialog() —— onPause 里 Ui.detach() 把前台 Activity 清成 null，
 *      下载在后台完成时 Ui.current() 为 null，只设了 PENDING，回前台才补弹；
 *      而 visible() 里 Ui.context() 拿到 ApplicationContext 时退成 Toast，
 *      部分 ROM 上 ApplicationContext 的 Toast 也不显示。
 * 结果：用户看到的就是「申请了权限、还是啥都没弹」。权限申请这条路本身就没用。
 *
 * 这版把主通道搬回 App 自己界面：一条**自绘常驻横幅**，钉在当前 Activity 的
 * decorView 上，下载一开始就在、进度原地更新、完成变成「路径 + 打开/安装 + 复制 + 关闭」。
 * 不调 NotificationManager、不申请权限、不起前台服务、不依赖 ROM 是否放行后台通知；
 * 状态存在内存里，退后台再回来横幅还在，Activity 重建也能由 showPending() 贴回来。
 * 系统通知仍「能发就发」，但发不出去不再弹解释框、不再引导去设置页。
 *
 * 与 0.102 全屏阅读一样用 GradientDrawable 自绘、字号按密度换算，不随各系统 UI 爆版。
 */
public final class DlBanner {
    private DlBanner() {}

    private static final String TAG = "wwj_dlbanner";

    private static final int M_START = 0, M_DONE = 1, M_FAIL = 2, M_MSG = 3;
    /** 只存最后一次状态，退后台 / 重建界面都能贴回来 */
    private static volatile State STATE = null;

    private static final class State {
        int mode, pct;
        String name = "", path = "", why = "", url = "", title = "", text = "";
        long done, total, size;
        long etaSec = -1;
        double bps;
        boolean hasSpeed;          // 0.115：没测出速度就不显示「0 B/s」
        java.io.File file;
    }

    /* ------------------------------ 对外入口 ------------------------------ */

    public static void start(Context c, String name, String path) {
        State s = new State(); s.mode = M_START; s.name = safe(name); s.path = safe(path);
        publish(s);
    }

    public static void progress(Context c, String name, String path, long done, long total) {
        progress(c, name, path, done, total, 0, -1);
    }

    /** 0.115：带当前速度 / 预计剩余时间的进度更新。bps<=0 时只显示「测速中」。 */
    public static void progress(Context c, String name, String path, long done, long total,
                                double bps, long etaSec) {
        State s = STATE != null ? STATE : new State();
        s.mode = M_START; s.name = safe(name); s.path = safe(path);
        s.done = done; s.total = total;
        s.pct = pct(done, total);
        s.bps = bps; s.etaSec = etaSec; s.hasSpeed = true;
        publish(s);
    }

    public static void done(Context c, java.io.File f, long size, String url) {
        State s = new State(); s.mode = M_DONE; s.file = f; s.size = size;
        if (f != null) { s.name = f.getName(); s.path = f.getAbsolutePath(); }
        s.url = url == null ? "" : url;
        publish(s);
    }

    public static void fail(Context c, String name, String path, String url, String why) {
        State s = new State(); s.mode = M_FAIL;
        s.name = safe(name); s.path = safe(path); s.why = safe(why);
        s.url = url == null ? "" : url;
        publish(s);
    }

    /** 导出 / 导入完成等纯文本消息，也走同一条横幅 */
    public static void message(Context c, String title, String text) {
        State s = new State(); s.mode = M_MSG; s.title = safe(title); s.text = safe(text);
        publish(s);
    }

    /** onResume 调：把后台期间攒下的完成态贴回当前界面，只贴不重复弹对话框 */
    public static void showPending(final Activity a) {
        if (a == null || STATE == null) return;
        Ui.post(new Runnable() { public void run() { attach(a); }});
    }

    /** 用户点「关闭」：清状态并移除横幅 */
    public static void dismiss() {
        STATE = null;
        Ui.post(new Runnable() { public void run() {
            Activity a = Ui.current();
            if (a == null) return;
            try {
                ViewGroup decor = decor(a);
                View old = decor == null ? null : decor.findViewWithTag(TAG);
                if (old != null) decor.removeView(old);
            } catch (Throwable ignore) {}
        }});
    }

    /** 0.116：给「当前下载 / 往日下载」列表用；没有进行中任务返回空串。 */
    public static String snapshot() {
        State s = STATE;
        if (s == null || s.mode != M_START) return "";
        String head = s.total > 0
                ? "⬇ " + s.name + "  ·  " + s.pct + "%  ·  "
                        + Util.size(s.done) + " / " + Util.size(s.total)
                : "⬇ " + s.name + "  ·  连接中…";
        String extra = s.hasSpeed ? "\n    " + SpeedMeter.line(s.bps, s.etaSec) : "";
        return head + extra + "\n    保存到：" + s.path;
    }

    public static String note() {
        return "0.105：主通道回到 App 内自绘常驻横幅（进度→完成→打开/安装/复制路径），"
             + "不申请通知权限、不依赖系统通知栏、不启前台服务；系统通知能发就发，发不出不解释不引导。";
    }

    /* ------------------------------ 内部 ------------------------------ */

    private static String safe(String s) { return s == null ? "" : s; }

    /** 纯函数，JVM 可真跑：进度百分比，total<=0 时返回 0，不会除以 0 */
    public static int pct(long done, long total) {
        if (total <= 0) return 0;
        if (done < 0) return 0;
        return (int) Math.min(100, done * 100 / total);
    }
    /** 纯函数，JVM 可真跑：横幅上的字节数行 */
    public static String progressLine(long done, long total) {
        return total > 0 ? Util.size(done) + " / " + Util.size(total) : "连接中…";
    }

    private static void publish(final State s) {
        STATE = s;
        Ui.post(new Runnable() { public void run() {
            Activity a = Ui.current();
            if (a != null && !a.isFinishing()) attach(a);
            // 没有前台 Activity 时只存状态，回前台由 showPending() 贴回，不弹 Toast、不申请权限
        }});
    }

    private static ViewGroup decor(Activity a) {
        try {
            View d = a.getWindow().getDecorView();
            return d instanceof ViewGroup ? (ViewGroup) d : null;
        } catch (Throwable e) { return null; }
    }

    private static void attach(Activity a) {
        final State s = STATE;
        ViewGroup decor = decor(a);
        if (s == null || decor == null || a.isFinishing()) return;
        View old = decor.findViewWithTag(TAG);
        if (old != null) decor.removeView(old);

        boolean dark = isDark(a);
        int bg = s.mode == M_FAIL ? (dark ? 0xFF5A2326 : 0xFFFFEBEC)
               : s.mode == M_DONE ? (dark ? 0xFF163A2A : 0xFFE8F6EE)
               : (dark ? 0xFF1B2740 : 0xFFEAF0FF);
        int stroke = s.mode == M_FAIL ? 0xFFE05A5A
                   : s.mode == M_DONE ? 0xFF35A26B : 0xFF4A7BE0;
        int fg = dark ? 0xFFF2F5FA : 0xFF18202E;
        int sub = dark ? 0xFF9FB0C8 : 0xFF5A6678;

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setTag(TAG);
        int p = Util.dp(a, 10);
        box.setPadding(p, p + Util.dp(a, 8), p, p);
        box.setBackgroundDrawable(Util.box(bg, stroke, Util.dp(a, 10)));

        String head;
        if (s.mode == M_START) {
            head = s.total > 0
                 ? "⬇ 正在下载 " + s.name + "  ·  " + s.pct + "%"
                 : "⬇ 正在下载 " + s.name + "  ·  连接中…";
        } else if (s.mode == M_DONE) head = "✔ 下载完成 · " + s.name;
        else if (s.mode == M_FAIL) head = "✖ 下载失败 · " + s.name;
        else head = s.title;
        TextView h = Util.tv(a, head, 13, fg);
        box.addView(h);

        String body;
        if (s.mode == M_START)
            body = (s.total > 0 ? Util.size(s.done) + " / " + Util.size(s.total) + "\n" : "")
                 + (s.hasSpeed ? SpeedMeter.line(s.bps, s.etaSec) + "\n" : "")
                 + "保存到：" + s.path;
        else if (s.mode == M_DONE)
            body = Util.size(s.size) + "\n完整路径：" + s.path + "\n（横幅会一直留着，点右边按钮直接打开）";
        else if (s.mode == M_FAIL)
            body = (s.why.length() > 0 ? s.why + "\n" : "") + "原定位置：" + s.path;
        else body = s.text;
        TextView b = Util.tv(a, body, 11, sub);
        b.setPadding(0, Util.dp(a, 4), 0, 0);
        box.addView(b);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Util.dp(a, 6), 0, 0);
        if (s.mode == M_DONE && s.file != null) {
            addBtn(a, row, "打开 / 安装", new View.OnClickListener() {
                public void onClick(View v) {
                    Activity x = Ui.current();
                    if (x != null && s.file != null) {
                        try { Store.systemOpen(x, s.file); } catch (Throwable e) {
                            Util.toast(x, "打开失败：" + e.getMessage());
                        }
                    }
                }
            });
        }
        if (s.mode == M_DONE || s.mode == M_FAIL) {
            addBtn(a, row, "复制路径", new View.OnClickListener() {
                public void onClick(View v) { copy(a, s.path); }
            });
        }
        addBtn(a, row, "关闭", new View.OnClickListener() {
            public void onClick(View v) { dismiss(); }
        });
        box.addView(row);

        try {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP);
            lp.topMargin = Util.dp(a, 6);
            lp.leftMargin = Util.dp(a, 6);
            lp.rightMargin = Util.dp(a, 6);
            decor.addView(box, lp);
        } catch (Throwable e) {
            try { decor.addView(box, new ViewGroup.LayoutParams(-1, -2)); }
            catch (Throwable ignore) {}
        }
    }

    private static void addBtn(Context c, LinearLayout row, String label,
                               View.OnClickListener l) {
        Button b = Util.tiny(c, label);
        b.setTextSize(11);
        b.setMinHeight(Util.dp(c, 34));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1.0f);
        lp.leftMargin = Util.dp(c, 3); lp.rightMargin = Util.dp(c, 3);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        row.addView(b);
    }

    private static void copy(Context c, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("万维局", text));
            Util.toast(c, "已复制完整路径");
        } catch (Throwable e) { Util.toast(c, "复制失败：" + e.getMessage()); }
    }

    private static boolean isDark(Context c) {
        try { return Theme.isDark(); } catch (Throwable e) { return false; }
    }
}

