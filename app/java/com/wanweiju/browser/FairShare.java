
package com.wanweiju.browser;

import android.content.Context;

/**
 * 0.116 共享带宽里「多吃一点，但不把别人卡死」；0.117 修「把自己让路让到 1MB 下半天」。
 *
 * 0.117 真因：noteFirstByte 只看**单次**首字节时延，移动网络 / CDN 抖一下
 * 超过 100 ms 就乘性减到 0.7 并挂上让路；shouldYield 又只看最后一段，
 * 于是抖动会一直续命 → 每 1 MiB 都 sleep，慢速链路上「下 1 MB 要很久」。
 * 这版给让路加**自愈**：
 *   · 只在「从正常进入超标」时记一次让路，连续抖动不续命；
 *   · 让路状态最多活 2 秒，超时自动全速；一次正常样本立刻解除；
 *   · 实测吞吐掉到基线 60% 以下，说明是自己在限速，立即恢复不限速；
 *   · 绝大多数时间 armed=false，零干预、零 sleep。
 *
 * 原理仍是 RFC 6817 LEDBAT（目标附加排队时延 ≤100 ms）+ AIMD + 令牌桶 pacing。
 * 手机 App 改不了内核拥塞控制（BBR 要 sysctl）、改不了路由器 QoS，
 * 也不探测或限速别的设备；这里的 30~40% 只是给本机设的上浮上限，
 * **不是**真的测到别的设备慢了这么多。
 */
public final class FairShare {
    private FairShare() {}

    public static final int[] OPTIONS = { 0, 10, 20, 30, 35, 40 };
    public static final int DEFAULT_PCT = 35;
    public static final String PREF = "fairSharePct";

    public static final long TARGET_QUEUE_MS = 100L;          // RFC 6817 §3.3
    /** 0.117：一次让路最多持续 2 秒，超时自动全速，防抖动误伤 */
    public static final long YIELD_COOL_MS = 2000L;
    /** 0.117：吞吐掉到基线这个比例以下，判定「是自己限速」并立刻放开 */
    public static final double SELF_THROTTLE_RATIO = 0.60;
    public static final double ADD_GAIN = 0.08;
    public static final double MULT_DECREASE = 0.70;
    public static final double LOSS_DECREASE = 0.50;
    public static final long MIN_BURST = 64L * 1024L;

    public static boolean isOption(int p) {
        for (int x : OPTIONS) if (x == p) return true;
        return false;
    }
    public static boolean enabled(int pct) { return pct > 0 && isOption(pct); }

    public static String label(int pct) {
        if (!enabled(pct)) return "关（极速优先：不额外抢占，也不让路）";
        return "最多额外占用 " + pct + "%（轻微影响档）";
    }

    public static int pct(Context c) {
        try {
            int p = Integer.parseInt(Prefs.raw(c, PREF, String.valueOf(DEFAULT_PCT)));
            return isOption(p) ? p : DEFAULT_PCT;
        } catch (Throwable e) { return DEFAULT_PCT; }
    }
    public static void setPct(Context c, int p) {
        Prefs.setRaw(c, PREF, String.valueOf(isOption(p) ? p : DEFAULT_PCT));
        global().reset();
    }

    /* ------------------------- 纯逻辑，JVM 可真跑 ------------------------- */

    public static double capBps(double baseline, int pct) {
        if (baseline <= 0) return 0;
        if (!enabled(pct)) return Double.MAX_VALUE;
        return baseline * (1.0 + pct / 100.0);
    }

    public static double offTarget(double queueMs) {
        double v = (TARGET_QUEUE_MS - queueMs) / (double) TARGET_QUEUE_MS;
        return Math.max(-1.0, Math.min(1.0, v));
    }

    public static double nextRate(double cur, double baseline, double queueMs,
                                  boolean loss, int pct) {
        if (baseline <= 0) return 0;
        double floor = baseline * LOSS_DECREASE;
        double cap = capBps(baseline, pct);
        if (loss) return Math.max(floor, cur * LOSS_DECREASE);
        if (queueMs > TARGET_QUEUE_MS) return Math.max(floor, cur * MULT_DECREASE);
        double inc = baseline * ADD_GAIN * Math.max(0, offTarget(queueMs));
        double next = Math.min(cap, cur + inc);
        return Math.max(floor, next);
    }

    public static int limitThreads(int requested, int pct) {
        if (!enabled(pct)) return requested;
        return Math.max(2, Math.min(requested, 8));
    }

    /* ------------------------------ 令牌桶 ------------------------------ */

    public static final class Bucket {
        private double rate, cap, tokens;
        private long lastMs;
        public Bucket() { reset(); }
        public void reset() { rate = 0; cap = MIN_BURST; tokens = cap; lastMs = -1; }
        public void setRate(double bps) {
            rate = bps > 0 ? bps : 0;
            cap = Math.max(MIN_BURST, rate / 4.0);
            tokens = Math.min(tokens, cap);
        }
        public double rate() { return rate; }
        public double cap() { return cap; }
        public long reserveMs(long bytes, long nowMs) {
            if (rate <= 0 || bytes <= 0) { lastMs = nowMs; return 0; }
            if (lastMs < 0) lastMs = nowMs;
            long dt = nowMs - lastMs;
            if (dt > 0) {
                tokens = Math.min(cap, tokens + dt / 1000.0 * rate);
                lastMs = nowMs;
            }
            tokens -= bytes;
            if (tokens >= 0) return 0;
            return (long) Math.ceil(-tokens / rate * 1000.0);
        }
    }

    /* ---------------------------- 运行态控制器 ---------------------------- */

    public static final class Controller {
        private double baseline, rate, minRtt = -1, lastRtt;
        private int yields, losses;
        private double peak;
        private boolean armed;                 // 是否处于让路态
        private long armedAtMs = -1, clockMs;  // clockMs 由 noteX 推进，便于 JVM 真跑
        private int selfReleases;
        private final Bucket bucket = new Bucket();
        private final Object lock = new Object();

        public void reset() {
            synchronized (lock) {
                baseline = 0; rate = 0; minRtt = -1; lastRtt = 0;
                yields = 0; losses = 0; peak = 0;
                armed = false; armedAtMs = -1; clockMs = 0; selfReleases = 0;
                bucket.reset();
            }
        }
        /** 测试用：推进内部时钟，验证「2 秒后自动全速」。 */
        public void advanceClock(long ms) {
            synchronized (lock) { clockMs += Math.max(0, ms); }
        }

        /** 每个段拿到响应头时喂一次首字节时延（近似排队时延，不是真 RTT，如实写）。 */
        public void noteFirstByte(double ms, int pct) {
            if (ms <= 0) return;
            synchronized (lock) {
                lastRtt = ms;
                if (minRtt < 0 || ms < minRtt) minRtt = ms;
                double queue = Math.max(0, ms - minRtt);
                if (queue > TARGET_QUEUE_MS) {
                    if (!armed) {                  // 只在「刚进入超标」时记一次，连续抖动不续命
                        armed = true; armedAtMs = clockMs; yields++;
                    }
                } else {
                    armed = false;                 // 一次正常样本立刻解除，不再 sleep
                }
                if (baseline > 0) rate = nextRate(rate > 0 ? rate : baseline,
                        baseline, queue, false, pct);
            }
        }
        public void noteThroughput(double bps, int pct) {
            if (bps <= 0) return;
            synchronized (lock) {
                baseline = baseline <= 0 ? bps : baseline * 0.8 + bps * 0.2;
                if (rate <= 0) rate = baseline;
                rate = Math.min(capBps(baseline, pct), Math.max(baseline * 0.5, rate));
                peak = Math.max(peak, bps);
                // 0.117：吞吐掉到基线 60% 以下 = 自己在限速，立刻放开
                if (armed && baseline > 0 && bps < baseline * SELF_THROTTLE_RATIO) {
                    armed = false; selfReleases++;
                }
                bucket.setRate(enabled(pct) ? rate : 0);
            }
        }
        public void noteLoss(int pct) {
            synchronized (lock) {
                losses++;
                if (baseline > 0) rate = nextRate(rate, baseline, 0, true, pct);
                bucket.setRate(enabled(pct) ? rate : 0);
            }
        }
        public long paceMs(long bytes, long nowMs) {
            synchronized (lock) { return bucket.reserveMs(bytes, nowMs); }
        }
        public double queueMs() {
            synchronized (lock) { return minRtt < 0 ? 0 : Math.max(0, lastRtt - minRtt); }
        }
        /** 0.117：让路态最多活 2 秒；且必须真的处于 armed 状态才减速。 */
        public boolean shouldYield() {
            synchronized (lock) {
                if (!enabled(runtimePct()) || !armed) return false;
                if (clockMs - armedAtMs > YIELD_COOL_MS) { armed = false; return false; }
                return true;
            }
        }
        public long yieldWaitMs(long bytes, long nowMs) {
            synchronized (lock) {
                if (!shouldYield()) return 0;
                bucket.setRate(rate > 0 ? rate * MULT_DECREASE : 0);
                return bucket.reserveMs(bytes, nowMs);
            }
        }
        public String summary(int pct) {
            synchronized (lock) {
                if (!enabled(pct)) return "公平带宽：关（极速优先，不让路、不抢占）";
                return "公平带宽：" + label(pct) + " · 基线 " + Util.size((long) baseline)
                     + "/s · 上限 " + Util.size((long) Math.min(Double.MAX_VALUE, capBps(baseline, pct)))
                     + "/s · 让路 " + yields + " 次（自愈放开 " + selfReleases
                     + " 次）· 排队 " + (long) queueMs() + " ms";
            }
        }
        public int yields() { synchronized (lock) { return yields; } }
        public int selfReleases() { synchronized (lock) { return selfReleases; } }
        public double rate() { synchronized (lock) { return rate; } }
    }

    /** 下载线程拿不到 Context，由 AppDownload 在起任务时把设置里的档位灌进来。 */
    private static volatile int RUNTIME_PCT = DEFAULT_PCT;
    public static void setRuntimePct(int p) { RUNTIME_PCT = isOption(p) ? p : DEFAULT_PCT; }
    public static int runtimePct() { return RUNTIME_PCT; }

    private static final Controller GLOBAL = new Controller();
    public static Controller global() { return GLOBAL; }

    public static String note() {
        return "0.116 共享带宽自作者约束（LEDBAT 100 ms + AIMD + 令牌桶）；"
             + "0.117 修抖动误判：让路只在刚超标时记一次、最多活 2 秒、"
             + "吞吐掉到基线 60% 自动放开，绝大多数时间零干预零 sleep。"
             + "只管自己发出的连接，不改内核拥塞控制、不改路由器、不碰别的设备。";
    }
}

