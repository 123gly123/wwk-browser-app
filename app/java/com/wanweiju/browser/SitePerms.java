
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 0.103：当前网站权限 —— 网站可以发起申请，用户逐项「开 / 关 / 仅使用时」。
 *
 * 旧版 WebChromeClient 完全没覆盖 onPermissionRequest / onGeolocationPermissionsShowPrompt，
 * 系统默认一律 deny()，网页拿不到摄像头、麦克风、位置，用户连「申请了什么」都看不见。
 * 这版：网站发起的每一类资源都弹窗列出来，逐项可切三态，确认后只放行被允许的那几项；
 * 菜单里也能不等网站申请，直接给当前站一一开关。
 *
 * 三态口径：
 *   OFF   = 关闭，按 host 记住（默认）
 *   WHILE = 仅使用时允许：只存在内存，**不落盘**；App 退到后台或切到别的站即失效，
 *           不写进备份、不跨重启。grant 时 retain=false。
 *   ON    = 开启，按 host 记住，重启仍生效。
 *
 * 0.108：从 6 类扩到 24 类。Android WebView 原生只给 4 个 PermissionRequest 资源
 * + Geolocation + 文件选择；其余没有授权回调的类别，这版不是假装能管，而是由
 * SitePermJs 补一层 JS 代理：网页调用 Notification / clipboard / vibrate /
 * Fullscreen / play / wakeLock / devicemotion / PiP / getDisplayMedia /
 * Web Bluetooth / Web USB / window.open / a[download] 时先查本站三态，没开就打回并弹框。
 * 画中画 / 屏幕捕获 / 蓝牙 / USB 在 WebView 里没有原生能力，即使放行也明确拒绝并写明。
 */
public final class SitePerms {
    private SitePerms() {}

    public static final int OFF = 0, WHILE = 1, ON = 2;

    // —— A 组：WebView 原生回调真接管 ——
    public static final String CAMERA = "camera", MIC = "mic", GEO = "geo",
            MIDI = "midi", DRM = "drm", FILE = "file";
    // —— B 组：JS 代理（设备 / 数据 / 通知） ——
    public static final String NOTIFY = "notify", CLIP_READ = "clip_read",
            CLIP_WRITE = "clip_write", VIBRATE = "vibrate", FULLSCREEN = "fullscreen",
            AUTOPLAY = "autoplay", WAKE = "wake", MOTION = "motion",
            BLUETOOTH = "bluetooth", USB = "usb";
    // —— C 组：窗口 / 媒体 / 下载 ——
    public static final String POPUP = "popup", DOWNLOAD = "download",
            PIP = "pip", DISPLAY = "display";
    // —— D 组：输入与存储 ——
    public static final String PASTE = "paste", IME = "ime",
            STORAGE = "storage", COOKIE = "cookie";

    public static final String[] IDS = {
        CAMERA, MIC, GEO, MIDI, DRM, FILE,
        NOTIFY, CLIP_READ, CLIP_WRITE, VIBRATE, FULLSCREEN, AUTOPLAY, WAKE, MOTION,
        BLUETOOTH, USB,
        POPUP, DOWNLOAD, PIP, DISPLAY,
        PASTE, IME, STORAGE, COOKIE
    };
    /** 24 项分 4 组，权限页按组渲染，不再是一长条看不出分类 */
    public static final String[] GROUP_TITLE = {
        "① 原生接管（WebView 权限回调）", "② 网页代理（设备 / 数据 / 通知）",
        "③ 窗口 · 媒体 · 下载", "④ 输入与存储"
    };
    public static final String[][] GROUPS = {
        { CAMERA, MIC, GEO, MIDI, DRM, FILE },
        { NOTIFY, CLIP_READ, CLIP_WRITE, VIBRATE, FULLSCREEN, AUTOPLAY, WAKE, MOTION,
          BLUETOOTH, USB },
        { POPUP, DOWNLOAD, PIP, DISPLAY },
        { PASTE, IME, STORAGE, COOKIE }
    };

    private static final Map<String, String> LABEL = new LinkedHashMap<String, String>();
    private static final Map<String, String> KIND = new LinkedHashMap<String, String>();
    private static final Map<String, Integer> DEFAULT = new LinkedHashMap<String, Integer>();
    private static final Map<String, String> ANDROID_PERM = new LinkedHashMap<String, String>();
    static {
        LABEL.put(CAMERA, "📷 摄像头（视频通话 / 拍照）");
        LABEL.put(MIC,    "🎤 麦克风（录音 / 语音）");
        LABEL.put(GEO,    "📍 位置（网页定位）");
        LABEL.put(MIDI,   "🎹 MIDI 设备");
        LABEL.put(DRM,    "🔒 受保护媒体（DRM 证书）");
        LABEL.put(FILE,   "📎 选择本机文件（网页上传）");
        LABEL.put(NOTIFY, "🔔 网页通知（App 内消息，非系统通知栏）");
        LABEL.put(CLIP_READ,  "📋 读取剪贴板（navigator.clipboard.readText）");
        LABEL.put(CLIP_WRITE, "📋 写入剪贴板（writeText）");
        LABEL.put(VIBRATE,    "📳 震动（navigator.vibrate）");
        LABEL.put(FULLSCREEN, "🖥 全屏（requestFullscreen）");
        LABEL.put(AUTOPLAY,   "▶ 自动播放有声媒体（无手势时）");
        LABEL.put(WAKE,       "🔆 屏幕常亮（Wake Lock）");
        LABEL.put(MOTION,     "🧭 运动 / 方向传感器（devicemotion）");
        LABEL.put(BLUETOOTH,  "🔵 Web Bluetooth（内核无原生，如实拒绝）");
        LABEL.put(USB,        "🔌 Web USB（内核无原生，如实拒绝）");
        LABEL.put(POPUP,      "🪟 弹窗 / 新窗口（window.open）");
        LABEL.put(DOWNLOAD,   "⬇ 网页发起的下载");
        LABEL.put(PIP,        "🖼 画中画（内核无原生，如实拒绝）");
        LABEL.put(DISPLAY,    "🖥 屏幕捕获 getDisplayMedia（内核无原生，如实拒绝）");
        LABEL.put(PASTE,      "⌨️ 允许密码框粘贴（解除网页封锁）");
        LABEL.put(IME,        "⌨️ 用系统默认输入法接管密码框");
        LABEL.put(STORAGE,    "💾 本地存储（DOM Storage / IndexedDB）");
        LABEL.put(COOKIE,     "🍪 第三方 Cookie");
        for (String id : new String[] { CAMERA, MIC, GEO, MIDI, DRM, FILE })
            KIND.put(id, "原生");
        for (String id : new String[] { PIP, DISPLAY, BLUETOOTH, USB })
            KIND.put(id, "如实拒绝");
        for (String id : new String[] { STORAGE, COOKIE, PASTE, IME })
            KIND.put(id, "按站点应用");
        // 默认 ON 的只有「不回归现状」和「用户明确要」两类，其余一律 OFF
        /* 0.144：FILE 默认放行。旧版默认 OFF，作者去权限页开了也没用
         * （文件选择桥根本没注入），两层叠着才让网页上传一直坏。 */
        for (String id : new String[] { STORAGE, POPUP, DOWNLOAD, FULLSCREEN, MOTION, FILE })
            DEFAULT.put(id, Integer.valueOf(ON));
        for (String id : new String[] { PASTE, IME }) DEFAULT.put(id, Integer.valueOf(ON));
        ANDROID_PERM.put(CAMERA, "android.permission.CAMERA");
        ANDROID_PERM.put(MIC,    "android.permission.RECORD_AUDIO");
        ANDROID_PERM.put(GEO,    "android.permission.ACCESS_FINE_LOCATION");
        ANDROID_PERM.put(VIBRATE, "android.permission.VIBRATE");
    }
    /** 类别小标签；A 组不显示，B/C/D 组在行尾标出 */
    public static String kind(String id) {
        String k = KIND.get(id);
        return k == null ? "" : k;
    }
    public static int defaultOf(String id) {
        Integer v = DEFAULT.get(id);
        return v == null ? OFF : v.intValue();
    }

    private static final String PREF = "wwj_siteperms";
    /** 仅使用时允许：进程内存，不落盘 */
    private static final Map<String, Integer> WHILE_MAP = new LinkedHashMap<String, Integer>();
    private static volatile String foregroundHost = "";
    /** 0.108：权限一改就让宿主重注入 InputFree / SitePermJs，不用等下一页 */
    private static volatile Runnable sOnChange;
    public static void setOnChange(Runnable r) { sOnChange = r; }
    private static void fireChange() {
        Runnable r = sOnChange;
        if (r != null) try { r.run(); } catch (Throwable ignore) {}
    }

    public static String host(String url) {
        try {
            String s = android.net.Uri.parse(url == null ? "" : url).getHost();
            return s == null ? "" : s.toLowerCase(java.util.Locale.US);
        } catch (Throwable e) { return ""; }
    }

    public static String label(String id) {
        String s = LABEL.get(id);
        return s == null ? id : s;
    }
    /** 三态循环：关 → 仅使用时 → 开 → 关（纯函数，JVM 可真跑） */
    public static int next(int cur) { return cur == OFF ? WHILE : (cur == WHILE ? ON : OFF); }
    /** 有效状态：内存的「仅使用时」只在本站前台期间压过持久值（纯函数，JVM 可真跑） */
    public static int effective(int stored, Integer mem, boolean foreground) {
        return (mem != null && mem.intValue() == WHILE && foreground) ? WHILE : stored;
    }

    public static String stateText(int s) {
        return s == ON ? "开（始终允许）" : s == WHILE ? "仅使用时允许" : "关";
    }

    private static String key(String host, String id) { return host + "|" + id; }

    public static int get(Context c, String host, String id) {
        if (host == null || host.length() == 0) return OFF;
        Integer mem;
        synchronized (WHILE_MAP) {
            mem = WHILE_MAP.get(key(host, id));
            if (mem != null && mem.intValue() == WHILE && !host.equals(foregroundHost))
                WHILE_MAP.remove(key(host, id));   // 切站即失效
        }
        int stored = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt(key(host, id), defaultOf(id));
        return effective(stored, mem, host.equals(foregroundHost));
    }

    public static void set(Context c, String host, String id, int v) {
        if (host == null || host.length() == 0) return;
        String k = key(host, id);
        if (v == WHILE) {
            synchronized (WHILE_MAP) { WHILE_MAP.put(k, WHILE); }
            c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(k).commit();
        } else {
            synchronized (WHILE_MAP) { WHILE_MAP.remove(k); }
            c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(k, v).commit();
        }
        if (v != OFF) ensureAndroidPerm(c, id);
    }

    /** 导航 / 切标签时调用：换站就把「仅使用时」全清掉 */
    public static void setForeground(String url) {
        String h = host(url);
        if (!h.equals(foregroundHost)) {
            foregroundHost = h;
            synchronized (WHILE_MAP) { WHILE_MAP.clear(); }
        }
    }

    /** Activity.onStop：退到后台也清 */
    public static void clearWhile() {
        synchronized (WHILE_MAP) { WHILE_MAP.clear(); }
    }

    public static void clearHost(Context c, String host) {
        if (host == null || host.length() == 0) return;
        android.content.SharedPreferences.Editor e =
                c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        for (String id : IDS) e.remove(key(host, id));
        e.commit();
        synchronized (WHILE_MAP) {
            for (String id : IDS) WHILE_MAP.remove(key(host, id));
        }
    }

    /** 真机系统权限：网页允许了，App 自己也得有；主线程反射申请，兼容旧 framework */
    private static void ensureAndroidPerm(final Context c, final String id) {
        final String p = ANDROID_PERM.get(id);
        if (p == null || Build.VERSION.SDK_INT < 23) return;
        Ui.post(new Runnable() { public void run() {
            try {
                // 编译用 framework 没有 Context.checkSelfPermission（API23），反射调用；真机系统类优先
                int granted = (Integer) Context.class.getMethod("checkSelfPermission", String.class)
                        .invoke(c, p);
                if (granted == PackageManager.PERMISSION_GRANTED) return;
                Activity a = Ui.current();
                if (a != null) Activity.class.getMethod("requestPermissions", String[].class, int.class)
                        .invoke(a, (Object) new String[] { p }, Integer.valueOf(9201));
            } catch (Throwable ignore) {}
        }});
    }

    public interface Decide {
        /** 只回调「用户允许」的那几项；其余由调用方 deny */
        void onAllow(List<String> ids);
    }

    /** 网站发起申请时弹窗：逐项列出来，每项独立切三态，默认沿用已存设置 */
    public static void ask(final Activity a, final String url, final String[] asked,
                           final Decide cb) {
        final String host = host(url);
        if (host.length() == 0) { cb.onAllow(new ArrayList<String>()); return; }
        final Map<String, Integer> tmp = new LinkedHashMap<String, Integer>();
        for (String id : asked) if (id != null) tmp.put(id, Integer.valueOf(get(a, host, id)));

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Util.dp(a, 14); box.setPadding(pad, pad, pad, pad);
        box.addView(Util.tv(a, "🔐 网站申请权限 · " + host, 16, Util.ACCENT));
        box.addView(Util.tv(a, "下面每一项都能单独设：关 / 仅使用时允许 / 开。"
                + "「仅使用时」只在当前站前台期间有效，退后台或切站自动失效，不写入设置。", 12, Util.TEXT));

        final List<Button> btns = new ArrayList<Button>();
        final List<String> keys = new ArrayList<String>(tmp.keySet());
        for (final String id : keys) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Util.dp(a, 8), 0, 0);
            TextView t = Util.tv(a, label(id), 13, Util.TEXT);
            t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(t);
            final Button b = Util.tiny(a, stateText(tmp.get(id).intValue()));
            b.setTextSize(11);
            b.setMinWidth(Util.dp(a, 96));
            b.setOnClickListener(new android.view.View.OnClickListener() {
                public void onClick(android.view.View v) {
                    int cur = tmp.get(id).intValue();
                    int next = SitePerms.next(cur);
                    tmp.put(id, Integer.valueOf(next));
                    b.setText(stateText(next));
                }
            });
            row.addView(b); btns.add(b);
            box.addView(row);
        }
        box.addView(Util.tv(a, note(), 10, Util.SUB));

        Ui.post(new Runnable() { public void run() {
            try {
                new AlertDialog.Builder(a).setTitle("权限申请 · " + host)
                    .setView(new ScrollView(a) {{ addView(box); }})
                    .setPositiveButton("按上面设置放行", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            List<String> allow = new ArrayList<String>();
                            for (String id : keys) {
                                int v = tmp.get(id).intValue();
                                set(a, host, id, v);
                                fireChange();
                                if (v != OFF && (v == ON || host.equals(foregroundHost))) allow.add(id);
                            }
                            cb.onAllow(allow);
                        }
                    })
                    .setNegativeButton("全部拒绝", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            for (String id : keys) set(a, host, id, OFF);
                            fireChange();
                            cb.onAllow(new ArrayList<String>());
                        }
                    })
                    .setOnCancelListener(new DialogInterface.OnCancelListener() {
                        public void onCancel(DialogInterface d) { cb.onAllow(new ArrayList<String>()); }
                    }).show();
            } catch (Throwable e) { cb.onAllow(new ArrayList<String>()); }
        }});
    }

    /** 菜单入口：不等网站申请，直接给当前站逐项开 / 关 / 仅使用时 */
    public static void settingsDialog(final Activity a, final String url) {
        final String host = host(url);
        if (host.length() == 0) { Util.toast(a, "先打开一个网页再设权限"); return; }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Util.dp(a, 14); box.setPadding(pad, pad, pad, pad);
        box.addView(Util.tv(a, "🔐 当前网站权限 · " + host, 16, Util.ACCENT));
        box.addView(Util.tv(a, "点右侧按钮循环切换：关 → 仅使用时允许 → 开 → 关。只对这个站生效。",
                12, Util.TEXT));

        box.addView(Util.tv(a, "共 " + IDS.length + " 项 · 分 4 组 · 点右侧按钮循环切换。"
                + "带「如实拒绝」标签的项，内核本来就没那能力，开了也不会假装成功。", 11, Util.SUB));
        final java.util.List<Button> allBtns = new java.util.ArrayList<Button>();
        for (int g = 0; g < GROUPS.length; g++) {
            TextView gt = Util.tv(a, GROUP_TITLE[g], 13, Util.ACCENT);
            gt.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            gt.setPadding(0, Util.dp(a, 12), 0, Util.dp(a, 2));
            box.addView(gt);
            for (final String id : GROUPS[g]) {
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, Util.dp(a, 5), 0, 0);
                String k = kind(id);
                TextView t = Util.tv(a, label(id) + (k.length() > 0 ? "  ·" + k : ""), 12, Util.TEXT);
                t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(t);
                final Button b = Util.tiny(a, stateText(get(a, host, id)));
                b.setTextSize(11); b.setMinWidth(Util.dp(a, 96));
                b.setOnClickListener(new android.view.View.OnClickListener() {
                    public void onClick(android.view.View v) {
                        int next = SitePerms.next(get(a, host, id));
                        set(a, host, id, next);
                        fireChange();
                        b.setText(stateText(next));
                        Util.toast(a, label(id) + " → " + stateText(next));
                    }
                });
                row.addView(b); allBtns.add(b);
                box.addView(row);
            }
        }
        box.addView(Util.tv(a, note(), 10, Util.SUB));
        new AlertDialog.Builder(a).setTitle("当前网站权限 · " + host)
            .setView(new ScrollView(a) {{ addView(box); }})
            .setPositiveButton("完成", null)
            .setNeutralButton("全部关掉", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    clearHost(a, host);
                    // clearHost 只删键，默认 ON 的项会回到默认；这里显式逐项写 OFF 才是真全关
                    for (String id : IDS) set(a, host, id, OFF);
                    fireChange();
                    Util.toast(a, host + " 的 " + IDS.length + " 项权限已全部关闭");
                }
            }).show();
    }

    /* ---------------- WebView 资源常量 ↔ 权限 id ---------------- */
    private static final String R_VIDEO = "android.webkit.resource.VIDEO_CAPTURE";
    private static final String R_AUDIO = "android.webkit.resource.AUDIO_CAPTURE";
    private static final String R_MIDI  = "android.webkit.resource.MIDI_SYSEX";
    private static final String R_DRM   = "android.webkit.resource.PROTECTED_MEDIA_ID";

    public static String idOf(String res) {
        if (R_VIDEO.equals(res)) return CAMERA;
        if (R_AUDIO.equals(res)) return MIC;
        if (R_MIDI.equals(res))  return MIDI;
        if (R_DRM.equals(res))   return DRM;
        return res == null ? "unknown" : res;   // 未知资源原样列出来，不假装认识
    }
    public static String[] idsOf(String[] res) {
        List<String> out = new ArrayList<String>();
        if (res != null) for (String r : res) out.add(idOf(r));
        return out.toArray(new String[0]);
    }
    /** grant 只能传原始资源字符串：按 allow 过滤 original，未知资源也能被正确放行 */
    public static String[] resourcesOf(List<String> allow, String[] original) {
        List<String> out = new ArrayList<String>();
        if (original != null) for (String r : original)
            if (allow != null && allow.contains(idOf(r))) out.add(r);
        return out.toArray(new String[0]);
    }

    public static String note() {
        return "共 " + IDS.length + " 项，按站点分别记住，别的站不受影响；"
             + "「仅使用时允许」不落盘、不进备份、退后台或切站即失效。\n"
             + "① 组走 WebView 原生回调；② 组由注入的 JS 代理，网页通知是 App 内消息、不是系统通知栏；"
             + "画中画 / 屏幕捕获 / 蓝牙 / USB 内核无原生能力，放行也如实拒绝，不假装成功；"
             + "③ 组弹窗与下载在 native 侧还有第二道兜底；"
             + "④ 组密码相关只解除网页封锁、不读取不保存密码。";
    }
}

