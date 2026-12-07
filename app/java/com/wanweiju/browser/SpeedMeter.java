
package com.wanweiju.browser;

/**
 * 0.115 下载实时速度 + 预计剩余时间；0.117 修「预计时间半天算不出来」。
 *
 * 真因：旧版窗口 5 秒、且要求样本间隔 ≥500 ms 才给速度，慢速签名直链上
 * 前 1 MiB 要几十秒，横幅就一直挂「计算中…」。用户看到的不是「下载慢」，
 * 是「连个预计时间都算半天」。这版：
 *   · 窗口收到 2 秒，首次 300 ms 就出第一个速度，不再干等 5 秒；
 *   · 仍用窗口首尾差算瞬时速度（不拿总耗时平均，越下越乐观那种假象不留）；
 *   · 指数平滑 α=0.35 压抖刺；样本不足老实返回 0，不编数字；
 *   · ETA 一律「剩余字节 / 当前速度」，速度未知才写「计算中…」。
 *
 * 纯逻辑、不碰 Android，JVM 单测可真跑；计算本身是几次减法，不占下载时间。
 */
public final class SpeedMeter {
    /** 0.117：5 s → 2 s，慢链路也早点给数 */
    private static final long WINDOW_MS = 2000L;
    /** 0.117：500 ms → 300 ms，首个 64 KiB 回来就能测速 */
    private static final long MIN_SAMPLE_MS = 300L;
    private static final double ALPHA = 0.35;

    private static final class S { long t, b; S(long t, long b) { this.t = t; this.b = b; } }

    private final java.util.ArrayDeque<S> w = new java.util.ArrayDeque<S>();
    private double smooth;
    private long lastT = -1, lastB;

    public void reset(long nowMs, long doneBytes) {
        w.clear(); smooth = 0; lastT = nowMs; lastB = doneBytes;
        w.add(new S(nowMs, doneBytes));
    }

    /** 喂一次进度，返回当前速度 B/s；样本不足返回 0（不编数字）。 */
    public double on(long nowMs, long doneBytes) {
        if (lastT < 0) { reset(nowMs, doneBytes); return 0; }
        if (doneBytes < lastB) reset(nowMs, doneBytes);       // 重新计数 / 换任务
        lastT = nowMs; lastB = doneBytes;
        w.add(new S(nowMs, doneBytes));
        while (w.size() > 2 && nowMs - w.peekFirst().t > WINDOW_MS) w.removeFirst();
        S first = w.peekFirst();
        long dt = nowMs - first.t;
        if (dt < MIN_SAMPLE_MS || doneBytes <= first.b) return smooth;
        double inst = (doneBytes - first.b) * 1000.0 / dt;
        smooth = smooth <= 0 ? inst : smooth + ALPHA * (inst - smooth);
        return smooth;
    }

    public double bps() { return smooth; }

    /** 剩余秒数；速度未知 / 已经下完返回 -1 / 0。 */
    public static long etaSeconds(long remaining, double bps) {
        if (remaining <= 0) return 0;
        if (bps <= 0 || Double.isNaN(bps) || Double.isInfinite(bps)) return -1;
        double s = remaining / bps;
        if (s > 365L * 86400L) return -1;
        return (long) Math.ceil(s);
    }

    /** 「24 分钟」「1 小时 12 分」「2 天 3 小时」「计算中…」 */
    public static String etaText(long sec) {
        if (sec < 0) return "计算中…";
        if (sec == 0) return "即将完成";
        if (sec < 60) return sec + " 秒";
        if (sec < 3600) return (sec + 59) / 60 + " 分钟";
        if (sec < 86400) {
            long h = sec / 3600, m = (sec % 3600 + 59) / 60;
            return m >= 60 ? (h + 1) + " 小时" : h + " 小时" + (m > 0 ? " " + m + " 分" : "");
        }
        long d = sec / 86400, h = (sec % 86400) / 3600;
        return d + " 天" + (h > 0 ? " " + h + " 小时" : "");
    }

    public static String speedText(double bps) {
        if (bps <= 0) return "测速中";
        if (bps < 1024) return (long) bps + " B/s";
        if (bps < 1024 * 1024) return String.format("%.1f KiB/s", bps / 1024.0);
        return String.format("%.2f MiB/s", bps / (1024.0 * 1024.0));
    }

    /** 一行给横幅 / 通知 / 进度框复用。0.117：测速中不再重复写「预计还需 计算中…」。 */
    public static String line(double bps, long etaSec) {
        if (bps <= 0) return "当前 测速中 · 预计还需 计算中…（首 64 KiB 回来即出数）";
        return "当前 " + speedText(bps) + " · 预计还需 " + etaText(etaSec);
    }

    /** 节流：400ms 内不重复刷界面；GB 级下载原来每 64 KiB 就 post 一次主线程。 */
    public static boolean shouldPaint(long lastMs, long nowMs, long intervalMs) {
        return lastMs <= 0 || nowMs - lastMs >= intervalMs;
    }
}

