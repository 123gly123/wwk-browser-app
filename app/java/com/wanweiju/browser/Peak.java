
package com.wanweiju.browser;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * 0.30 晚高峰自适应。
 *
 * 按版本需求调整（注释已中性化，不收录对话原文）
 * 的典型症状不是带宽小，而是：运营商递归 DNS 抖动、首包 RTT 拉长、丢包后
 * 固定超时被误判成失败、后台抓取跟当前页面抢连接。
 *
 * 这层做四件事，全部自适应、不需要用户晚八点手动开关：
 *   ① 时段识别：Asia/Shanghai 19:00–24:00（可在设置里改起止）
 *   ② 拥塞识别：最近 8 次页面 TTFB 滑动平均 > 900ms 也算「拥塞」，
 *      白天网络烂照样进优化，不只认时钟
 *   ③ 后台让路：页面正在加载时，自动建索引 / 长尾抓取 / 预取先歇着，
 *      把连接和带宽留给当前网页（页面加载完立刻放行，不拖死后台）
 *   ④ 参数自适应：DNS 缓存 TTL 拉长、App 层网络超时放宽（避免高峰期误判失败
 *      触发无谓重试）、慢启动抢切阈值提前
 *
 * 纯 Java、无 SDK 依赖、单例状态、线程安全；不联网、不采集任何数据。
 */
public final class Peak {
    private Peak() {}

    private static volatile boolean enabled = true;
    private static volatile boolean forced = false;
    // 0.42：按版本需求调整（注释已中性化，不收录对话原文）
    private static volatile boolean alwaysFast = true;
    private static volatile boolean loading = false;
    private static volatile long loadingSince = 0L;
    private static volatile int startHour = 19, endHour = 24;

    private static final long[] SAMPLES = new long[8];
    private static int idx = 0, count = 0;

    public static void setEnabled(boolean v) { enabled = v; }
    public static boolean enabled() { return enabled; }
    public static void setForced(boolean v) { forced = v; }
    public static boolean forced() { return forced; }
    public static void setAlwaysFast(boolean v) { alwaysFast = v; }
    public static boolean alwaysFast() { return alwaysFast; }
    public static void setWindow(int start, int end) {
        startHour = Math.max(0, Math.min(23, start));
        endHour = Math.max(1, Math.min(24, end));
    }
    public static int startHour() { return startHour; }
    public static int endHour() { return endHour; }

    /** 北京时间是否在晚高峰窗口（跨零点窗口也支持） */
    public static boolean inWindow() {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        int h = c.get(Calendar.HOUR_OF_DAY);
        if (startHour <= endHour) return h >= startHour && h < endHour;
        return h >= startHour || h < endHour;   // 例如 22→6
    }
    /** 手动指定时间，供单测 */
    public static boolean inWindow(int hour) {
        if (startHour <= endHour) return hour >= startHour && hour < endHour;
        return hour >= startHour || hour < endHour;
    }

    /** 记一次页面首包耗时；只记真实发生的正向样本 */
    public static void noteRtt(long ms) {
        if (ms <= 0 || ms > 30000) return;
        synchronized (SAMPLES) {
            SAMPLES[idx] = ms;
            idx = (idx + 1) % SAMPLES.length;
            if (count < SAMPLES.length) count++;
        }
    }
    public static long avgRtt() {
        synchronized (SAMPLES) {
            if (count == 0) return 0;
            long s = 0;
            for (int i = 0; i < count; i++) s += SAMPLES[i];
            return s / count;
        }
    }
    public static int samples() { synchronized (SAMPLES) { return count; } }
    public static void clearRtt() { synchronized (SAMPLES) { idx = 0; count = 0; } }

    /** 网络是否拥塞：时段命中 或 实测 RTT 偏高 或 用户强制 */
    public static boolean congested() { return avgRtt() >= 900; }
    /** 0.42：全天加速 = 默认就生效，白天不再等时段 / 等 RTT 采样攒够 */
    public static boolean active() {
        return enabled && (alwaysFast || forced || inWindow() || congested());
    }

    /* ---------------- 页面加载状态 ---------------- */
    public static void setLoading(boolean v) {
        loading = v;
        loadingSince = v ? System.currentTimeMillis() : 0L;
    }
    public static boolean loading() { return loading; }

    /** 后台任务是否该让路：仅「高峰期 + 当前真有页面在加载 + 加载刚开始 8 秒内」 */
    public static boolean shouldYield() {
        return active() && loading && loadingSince > 0
                && System.currentTimeMillis() - loadingSince < 8000;
    }
    /** 后台线程开头调用：让路最多 maxMs，页面一加载完立刻继续 */
    public static void yield(long maxMs) {
        if (!shouldYield()) return;
        long end = System.currentTimeMillis() + Math.max(0, maxMs);
        while (System.currentTimeMillis() < end && shouldYield()) {
            try { Thread.sleep(200); } catch (InterruptedException ie) { return; }
        }
    }

    /* ---------------- 自适应参数 ---------------- */
    /** DNS 缓存：高峰期 30 分钟（少重复解析），常规 10 分钟 */
    public static long dnsTtl() { return active() ? 30 * 60 * 1000L : 10 * 60 * 1000L; }
    /** App 层网络超时：高峰期放宽 +3s，但上限 15s；避免丢包被误判成失败再重试一轮 */
    public static int fetchTimeout(int base) {
        if (!active()) return base;
        return Math.min(15000, base + 3000);
    }
    /** DoH 赛跑总闸：高峰期多给一点耐心，但上游仍是 4 路并发，不会串行等 */
    public static int dohDeadline() { return active() ? 1100 : 900; }
    /** 慢启动抢切阈值：高峰期更早介入（毫秒） */
    /** 0.43：全天加速下 800ms 就补一次无损预热（仍是纯 DNS 预热，不切线路） */
    public static int slowMs() { return active() ? 800 : 1800; }
    /** 慢启动判定时允许的最大进度：超过说明页面已经在下来了，不打断 */
    public static int slowProgressMax() { return 30; }
    /** 页面字节缓存：高峰期 20 分钟，常规 5 分钟 */
    public static long pageCacheTtl() { return active() ? 20 * 60 * 1000L : 5 * 60 * 1000L; }

    public static String describe() {
        if (!enabled) return "加速：已关闭";
        if (active()) {
            String why = alwaysFast ? "全天加速" : (forced ? "手动开启" : (inWindow() ? "时段" : "RTT 偏高"));
            return "加速已生效（" + why + " · 平均首包 " + avgRtt() + " ms · DNS 缓存 "
                 + (dnsTtl() / 60000) + " 分钟 · 后台任务让路）";
        }
        return "常规模式（平均首包 " + avgRtt() + " ms）";
    }
    /** 0.42：全天加速下，慢启动只做无损预热，绝不切线路 / reload */
    public static boolean harmlessBoost() { return active(); }
}

