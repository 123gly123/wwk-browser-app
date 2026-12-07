
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 0.20 智能海外源探测；0.34 补上 Chrome·Google / Edge·Bing 两组。
 *
 * 用户说得对：**Chrome / Edge 这类浏览器在国内是能下载、能打开的，
 * 有些网络下 google / DDG / Bing 全球版也确实能连**。所以 0.19「一刀切把海外源
 * 全踢出默认表」不该是终点。这里改成自适应：
 *
 *   - 后台线程逐个探测 WebSearch.OVERSEAS_SOURCES（并发、单源 2.5s、总闸 4s）
 *   - 另外单独探测 ForeignSearch.HEADS 两条（Google 一条 / Bing 全球一条），
 *     结果给 0.34 的「国外的时候用 Chrome / Edge 搜索引擎」判定用
 *   - **只有真的取回 HTML 的源**才进 okSources，缓存 10 分钟
 *   - 探测完全异步：本轮检索用上一次的缓存结果，不等待、不占检索总闸
 *   - 连不上的源一个都不进并发，绝不拖慢国内结果
 *
 * total() 仍只算 11 个 OVERSEAS_SOURCES —— 两组 HEAD 是判定信号，不是检索源表，
 * 不混进 available()，也不改变 0.19/0.20 的默认表语义。
 *
 * 设置里可关（关了就回到纯国内源），也可点「立即重测」强制重跑。
 */
public final class SourceProbe {
    private SourceProbe() {}

    private static final long TTL = 10 * 60 * 1000L;
    private static final AtomicBoolean running = new AtomicBoolean(false);
    private static volatile long at = 0L;
    private static volatile List<String> okSources = new ArrayList<String>();
    /** 0.34：[0]=Chrome·Google 可连 [1]=Edge·Bing 可连 */
    private static volatile boolean[] okGroups = { false, false };

    /** 触发一次后台探测；已在跑或缓存还新就直接返回，绝不阻塞调用方 */
    public static void kick() {
        if (System.currentTimeMillis() - at < TTL) return;
        if (!running.compareAndSet(false, true)) return;
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<String> ok = Collections.synchronizedList(new ArrayList<String>());
                    final boolean[] g = { false, false };
                    final int n = WebSearch.OVERSEAS_SOURCES.length;
                    final java.util.concurrent.CountDownLatch latch =
                        new java.util.concurrent.CountDownLatch(n + ForeignSearch.HEADS.length);
                    for (final String tpl : WebSearch.OVERSEAS_SOURCES) {
                        new Thread(new Runnable() {
                            public void run() {
                                try {
                                    String u = tpl.replace("{q}", "test");
                                    Net.Page p = Net.fetch(u, 2500);
                                    if (p != null && p.data != null && p.data.length > 200) ok.add(tpl);
                                } catch (Throwable ignore) {
                                } finally { latch.countDown(); }
                            }
                        }, "wwj-probe").start();
                    }
                    // 0.34：两组 HEAD 只记可达性，不 add 进 ok（不污染 available()）
                    for (int k = 0; k < ForeignSearch.HEADS.length; k++) {
                        final int idx = k;
                        new Thread(new Runnable() {
                            public void run() {
                                try {
                                    String u = ForeignSearch.HEADS[idx].replace("{q}", "test");
                                    Net.Page p = Net.fetch(u, 2500);
                                    if (p != null && p.data != null && p.data.length > 200) g[idx] = true;
                                } catch (Throwable ignore) {
                                } finally { latch.countDown(); }
                            }
                        }, "wwj-probe-group").start();
                    }
                    try { latch.await(4, java.util.concurrent.TimeUnit.SECONDS); }
                    catch (InterruptedException ignore) {}
                    okSources = new ArrayList<String>(ok);
                    okGroups = g;
                    at = System.currentTimeMillis();
                } catch (Throwable ignore) {
                } finally { running.set(false); }
            }
        }, "wwj-probe-all").start();
    }

    /** 强制重跑（设置里的「立即重测」） */
    public static void force() { at = 0L; kick(); }

    /** 当前可连的海外源；没探测过返回空表 */
    public static List<String> available() {
        if (System.currentTimeMillis() - at >= TTL) return new ArrayList<String>();
        return new ArrayList<String>(okSources);
    }

    /** 0.34：两组可达性；没探测过返回 {false,false} */
    public static boolean[] availableForeign() {
        if (System.currentTimeMillis() - at >= TTL) return new boolean[] { false, false };
        return okGroups.clone();
    }

    public static long lastAt() { return at; }
    public static int total()   { return WebSearch.OVERSEAS_SOURCES.length; }

    /** 单测用：脱离网络直接校验缓存与 TTL 逻辑 */
    public static void setForTest(List<String> ok, long timestamp) {
        okSources = new ArrayList<String>(ok);
        okGroups = new boolean[] { false, false };
        at = timestamp;
    }
    /** 0.34 单测用：单独注入两组可达性 */
    public static void setGroupsForTest(boolean g, boolean b, long timestamp) {
        okGroups = new boolean[] { g, b };
        at = timestamp;
    }
}

