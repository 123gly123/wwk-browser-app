
package com.wanweiju.browser;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 0.51：连接超时计数。
 * 只用于诊断展示与「稍后再试」按钮的提示，不触发任何自动 reload / 代理切换。
 * 0.38 / 0.42 的教训：自动重试与代发都会把卡 10% 变成死循环。
 */
public final class TimeoutWatch {
    private TimeoutWatch() {}
    private static final AtomicInteger N = new AtomicInteger(0);
    private static volatile long last = 0L;

    public static void note() { N.incrementAndGet(); last = System.currentTimeMillis(); }
    public static int count() { return N.get(); }
    public static long lastAt() { return last; }
    public static void reset() { N.set(0); last = 0L; }

    public static String noteText() {
        int n = N.get();
        return n == 0 ? "本会话没有连接超时"
             : "本会话连接超时 " + n + " 次（网络层，不是 DNS 解析失败）；"
               + "主文档始终 WebView 直连，没有自动代发、没有循环重试。";
    }
}

