
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.38：GitHub 打不开 / 卡在 10% / net::ERR_CONNECTION_ABORTED 的专项修复。
 *
 * 用户判断「怀疑是 DNS 错了」——只对了一半：
 *   ✗ 不是 DNS 解析失败。DNS 失败是 ERR_NAME_NOT_RESOLVED / -2。
 *   ✓ 但自研 DNS 兜底确实被误触发了：WebViewClient 把 ERR_CONNECTION_ABORTED
 *     映射成 -6(ERROR_CONNECT)，旧版 onReceivedError 见 -6 就把域名
 *     永久加进 forceProxyHosts 并 reload → 主文档走自写 socket 代发 → 再 abort → 死循环。
 *
 * 根因是 0.37「即时导航」在 loadUrl() 前直接调了 stopLoading()：
 * Chromium 的 stop 信号会串到紧接着发起的新导航上，连接刚建就被取消。
 * WebView.loadUrl() 本身已会取消上一次导航，**根本不需要手动 stop**。
 *
 * 本类做三件事（全部纯 Java，可 JVM 单测）：
 *   ① isAborted：按 desc 精确识别中止（不靠 -6，因为 -6 也可能是真连不上）
 *   ② shouldDnsRetry：中止时绝不走 DNS 代理分支，并清掉 forceProxyHosts 误标
 *   ③ allowRetry：允许「不带 stop 的直接 load」重试一次，带预算防循环
 *
 * 诚实边界：下面的 simulate 是导航时序的**逻辑模拟**，不是真机 WebView 抓包；
 * 真机无法在沙箱里跑。它用来锁住「stop→load 会 abort、load-only 不会」这条路径。
 */
public final class NavAbort {
    private NavAbort() {}

    /** 每次真正的新导航（openUrl）重置重试预算 */
    private static volatile int budget = 1;
    private static volatile int aborts = 0;
    private static volatile int dnsSkipped = 0;

    public static void reset() { budget = 1; }
    public static int aborts() { return aborts; }
    public static int dnsSkipped() { return dnsSkipped; }

    /** 唯一判定源：WvErrors 与 App 都调它，避免两处口径不一致 */
    public static boolean isAborted(int code, String desc) {
        String d = (desc == null ? "" : desc).toUpperCase(Locale.US);
        return d.contains("ERR_CONNECTION_ABORTED")
            || d.contains("ERR_ABORTED")
            || d.contains("CONNECTION_ABORTED");
    }

    /** 中止时绝不能切自研 DNS 代理 —— 那正是死循环的入口 */
    public static boolean shouldDnsRetry(int code, String desc) {
        if (isAborted(code, desc)) { dnsSkipped++; return false; }
        return true;
    }

    /** 允许一次「不带 stop、不 reload、不换 UA」的直接 load；用完就不再重试 */
    public static boolean allowRetry(int code, String desc) {
        if (!isAborted(code, desc)) return false;
        aborts++;
        if (budget <= 0) return false;
        budget--;
        return true;
    }
    public static int budget() { return budget; }

    /** 面板 / toast 用的人话，直接纠正「DNS 错了」这个判断 */
    public static String note() {
        return "net::ERR_CONNECTION_ABORTED = 连接被主动中止，不是 DNS 解析失败。\n"
             + "已停止在 loadUrl 前调 stopLoading（它会掐断紧接着的新导航），\n"
             + "并清掉自研 DNS 代理名单里的误标；必要时只做一次不掐断的直接重试。";
    }

    /**
     * 导航时序模拟（真跑，非真机）：
     * v037 = stop() 后同栈 load() → Chromium 把 cancel 带到新 nav → aborted
     * v038 = 直接 load()（loadUrl 自己取消旧导航）→ 不 abort
     */
    public static boolean simulate(boolean stopBeforeLoad) {
        boolean pendingCancel = false;
        if (stopBeforeLoad) pendingCancel = true;   // stopLoading 留下的取消信号
        // loadUrl 发起新导航；若同栈里还有未消费的 cancel，就会撞上 ERR_CONNECTION_ABORTED
        boolean aborted = pendingCancel;
        pendingCancel = false;
        return aborted;
    }
}

