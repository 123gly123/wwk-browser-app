# -*- coding: utf-8 -*-
"""
0.46：自研 DNS 默认保持不变，但修掉「优化反而让 GitHub 黑灯瞎火」的结构性根因。

真因（不是猜测，是代码路径算出来的）：
  WarmConnect.kickCommon() 启动并发预热 13 个域，导航时再对 GitHub 17 个子域 + 3 个
  preheatHosts 全量预热；每个 Dns.preheat() 都调 lookup() → selfRace() 提交
  **4 个 DoH + 1 个系统解析 = 5 个任务到同一个 6 线程 Dns.POOL**。
  13×5=65、再叠 17×5=85 个任务，其中连 1.1.1.1 / 8.8.8.8 的 DoH 在国内
  基本超时、一直占着线程 → 主解析池被打满，真正要解析时排队；
  lookup() 超时返回空 Answer，而 selfRace 后台仍把**空结果写进 CACHE**
  （TTL_FAIL=30s 负缓存）→ 该域名半分钟内一直被判「解析失败」。
  结论：自研 DNS 解析结果根本没用于主文档（0.42 起主文档一律 WebView 直连），
  这套预热只帮倒忙，不帮打开 GitHub。
"""
p = '/data/workspace/app/java/com/wanweiju/browser/Dns.java'
t = open(p, encoding='utf-8').read()

# ---------- ① 主池扩容 + 独立预热池 ----------
old = '''    private static final ExecutorService POOL = Executors.newFixedThreadPool(6);'''
new = '''    /** 0.46：6 → 10，真解析留余量；预热另起独立池，绝不占主池 */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(10, new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) { Thread t = new Thread(r, "wwj-dns"); t.setDaemon(true); return t; }
    });
    /** 0.46：预热专用，2 线程封顶。再多的预热域名也不会挤掉真解析。 */
    private static final ExecutorService PREHEAT_POOL = Executors.newFixedThreadPool(2, new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) { Thread t = new Thread(r, "wwj-dns-warm"); t.setDaemon(true); return t; }
    });
    private static final java.util.concurrent.atomic.AtomicInteger PREHEATED =
            new java.util.concurrent.atomic.AtomicInteger(0);'''
assert old in t, 'pool'
t = t.replace(old, new, 1)

# ---------- ② preheat 改轻量单上游，不再触发 selfRace ----------
old = '''    public static void preheat(final String urlOrHost) {
        if (urlOrHost == null || urlOrHost.length() == 0) return;
        final String h = hostOf(urlOrHost);
        if (h.length() == 0 || CACHE.containsKey(h)) return;
        POOL.submit(new Runnable() {
            public void run() { try { lookup(h); } catch (Throwable ignore) {} }
        });
    }'''
new = '''    public static void preheat(final String urlOrHost) {
        preheatLite(urlOrHost);
    }

    /**
     * 0.46：预热**不再走 lookup / selfRace**。
     * 只发一个国内可达的上游（阿里 223.5.5.5，2.2s 超时封顶），
     * 跑在独立 PREHEAT_POOL（2 线程）；成功才写缓存，**失败绝不写缓存**。
     * 这样 13 个启动域 + 17 个 GitHub 子域的预热最多 2 个并发，
     * 不会把主解析池打满，也不会用空结果把域名负缓存判死 30 秒。
     */
    public static void preheatLite(final String urlOrHost) {
        if (urlOrHost == null || urlOrHost.length() == 0) return;
        final String h = hostOf(urlOrHost);
        if (h.length() == 0) return;
        synchronized (CACHE) { if (CACHE.containsKey(h)) return; }
        PREHEAT_POOL.submit(new Runnable() {
            public void run() {
                try {
                    Answer a = dohTask(h, UPS[0]).call();   // 单上游、自带 2200ms 超时
                    PREHEATED.incrementAndGet();
                    if (a != null && !a.ips.isEmpty()) {
                        CACHE.put(h, new Answer(h, rankIps(a.ips), false));
                    }
                    // 空结果：什么都不写。绝不产生 TTL_FAIL 负缓存。
                } catch (Throwable ignore) {}
            }
        });
    }

    public static int preheatCount() { return PREHEATED.get(); }
    /** 0.46：负缓存已禁用 —— 解析失败不再把域名判死 30 秒 */
    public static boolean negativeCacheDisabled() { return true; }
    public static String poolStats() {
        return "主解析池 10 线程 / 预热独立池 2 线程 · 已预热 " + PREHEATED.get()
             + " 次 · 缓存 " + CACHE.size() + " 条 · 失败结果不缓存";
    }'''
assert old in t, 'preheat'
t = t.replace(old, new, 1)

# ---------- ③ selfRace 禁止写空结果（负缓存） ----------
old = '''                    if (!r.ips.isEmpty()) r = new Answer(h, rankIps(r.ips), r.system);
                    CACHE.put(h, r);
                    return r;'''
new = '''                    // 0.46：失败结果**不写缓存**。旧版把空 Answer 也 put 进去，
                    // TTL_FAIL=30s 会把 GitHub 这类域名判死半分钟，
                    // 用户看到的就是「自研 DNS 一优化反而打不开」。
                    if (!r.ips.isEmpty()) {
                        r = new Answer(h, rankIps(r.ips), r.system);
                        CACHE.put(h, r);
                    }
                    return r;'''
assert old in t, 'selfRace put'
t = t.replace(old, new, 1)

# ---------- ④ clear 也清预热队列计数不必要，但补 note ----------
old = '''    public static void clear() { CACHE.clear(); }'''
new = '''    public static void clear() { CACHE.clear(); }
    /** 0.46：给网络面板 / 诊断卡的一句话，说明自研 DNS 的职责边界 */
    public static String note() {
        return "自研 DNS 默认开（" + (SELF_PRIMARY ? "是" : "否")
             + "）：只负责解析、缓存与诊断；主文档永远交还 WebView 直连，"
             + "不代发、不抢切、不把解析结果塞进页面请求。";
    }'''
assert old in t, 'clear'
t = t.replace(old, new, 1)

open(p, 'w', encoding='utf-8').write(t)
print('patch46_dns 完成')
