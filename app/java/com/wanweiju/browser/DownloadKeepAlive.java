
package com.wanweiju.browser;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.PowerManager;

/**
 * 0.95 Plus：下载期间的防休眠封装。
 *
 * 不假装有「前台服务」：这里只做官方支持的 PARTIAL_WAKE_LOCK（带超时）与 WifiLock，
 * 让息屏后 CPU / Wi-Fi 射频不被系统省电策略收走；国产 ROM 的后台冻结仍需用户手动加白名单。
 * Android 13+ 若要显示持续通知还需 POST_NOTIFICATIONS，界面会给出引导。
 */
public final class DownloadKeepAlive {
    private DownloadKeepAlive() {}

    private static PowerManager.WakeLock wl;
    private static WifiManager.WifiLock wfl;
    private static volatile long acquiredAt;

    public static final long MAX_HOLD_MS = 2 * 60 * 60 * 1000L;   // 最长 2 小时，硬超时兜底

    /** 返回人类可读的结果，失败也如实说，不假装持锁成功 */
    public static String acquire(Context c, long timeoutMs) {
        StringBuilder b = new StringBuilder();
        long t = Math.max(60 * 1000L, Math.min(timeoutMs <= 0 ? MAX_HOLD_MS : timeoutMs, MAX_HOLD_MS));
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wanweiju:BigDownload");
                wl.setReferenceCounted(false);
                wl.acquire(t);
                b.append("WakeLock ✓ ");
            } else b.append("WakeLock 不可用 ");
        } catch (Throwable e) { b.append("WakeLock 失败(").append(e.getClass().getSimpleName()).append(") "); }
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                wfl = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "wanweiju:BigDownload");
                wfl.setReferenceCounted(false);
                wfl.acquire();
                b.append("WifiLock ✓");
            } else b.append("WifiLock 不可用");
        } catch (Throwable e) { b.append("WifiLock 失败(").append(e.getClass().getSimpleName()).append(")"); }
        acquiredAt = System.currentTimeMillis();
        return b.toString().trim();
    }

    public static void release() {
        try { if (wl != null && wl.isHeld()) wl.release(); } catch (Throwable ignore) {}
        try { if (wfl != null && wfl.isHeld()) wfl.release(); } catch (Throwable ignore) {}
        wl = null; wfl = null; acquiredAt = 0;
    }
    public static boolean held() {
        return (wl != null && wl.isHeld()) || (wfl != null && wfl.isHeld());
    }
    public static long heldMs() { return acquiredAt == 0 ? 0 : System.currentTimeMillis() - acquiredAt; }

    /** 给界面看的一段如实说明，JVM 也能直接读 */
    public static String note() {
        return "仅下载期间持有 PARTIAL_WAKE_LOCK（带超时）与 WifiLock，防息屏后 Doze 冻结；"
             + "国产 ROM 的后台冻结需用户自行把本 App 加入电池优化白名单。"
             + "Android 13+ 显示持续通知还需 POST_NOTIFICATIONS 权限，未授予时不弹通知、不影响下载。";
    }
}

