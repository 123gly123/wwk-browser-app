
package com.wanweiju.browser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URL;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSession;

/**
 * 万维局自研 DNS 层（0.12）。
 *
 * 为什么自己做：系统 DNS 被运营商劫持 / 污染 / 超时的时候，WebView 和
 * HttpURLConnection 都只能干等，页面直接「打不开」。这一层不替换系统解析器，
 * 而是给它加一套**并发多上游 + 缓存 + 失败换 IP 直连**的兜底。
 *
 * 解析顺序（并发赛跑，谁先给有效 IPv4 用谁）：
 *   ① 系统 InetAddress.getAllByName（DNS 正常时用它，证书零削弱）
 *   ② 阿里 DoH   223.5.5.5    /resolve?name=..&type=A   （IP 直连，Host=dns.alidns.com）
 *   ③ 腾讯 DoH   119.29.29.29 /d?dn=..                   （IP 直连，Host=doh.pub）
 *   ④ Cloudflare 1.1.1.1      /dns-query?name=..&type=A  （application/dns-json）
 *   ⑤ Google     8.8.8.8      /resolve?name=..&type=A
 *
 * 拿到 IP 后：
 *   - 正常路径仍连**原域名**，系统 DNS 已经有缓存了，HTTPS 校验完全不动
 *   - 只有连接抛 UnknownHostException / 超时 / 连不上时，Net.open 才切到
 *     「IP 直连 + Host 头 + 证书 SAN 校验」（见 sanVerifier），把页面救回来
 *   - 绝不无条件放宽 hostname：即使走 IP，也校验证书 SAN/CN 是否属于原 host
 *
 * 缓存：内存 LRU(512) + TTL 10 分钟；失败结果也短暂缓存 30 秒，避免每请求都
 * 重跑 5 路解析。IPv6 暂不参与（部分网络 AAAA 通但 A 不通，反而更慢）。
 *
 * 不联网拉规则、不依赖任何第三方 SDK、不用反射系统私有 API，API16 可用。
 */
public final class Dns {
    private Dns() {}
    private static final String TAG = "wwj-dns";

    private static final class Up {
        final String ip, host, tpl, accept;
        Up(String ip, String host, String tpl, String accept) {
            this.ip = ip; this.host = host; this.tpl = tpl; this.accept = accept;
        }
    }
    private static final Up[] UPS = {
        new Up("223.5.5.5",   "dns.alidns.com",    "https://223.5.5.5/resolve?name={h}&type=A", null),
        new Up("119.29.29.29","doh.pub",           "https://119.29.29.29/d?dn={h}",            null),
        new Up("1.1.1.1",     "cloudflare-dns.com","https://1.1.1.1/dns-query?name={h}&type=A","application/dns-json"),
        new Up("8.8.8.8",     "dns.google",        "https://8.8.8.8/resolve?name={h}&type=A",  null)
    };

    public static final class Answer {
        public final String host;
        public final List<String> ips;
        public final boolean system;      // 是否来自系统解析器
        public final long at;
        Answer(String h, List<String> i, boolean s) {
            host = h; ips = i; system = s; at = System.currentTimeMillis();
        }
        boolean fresh(long ttlMs) { return System.currentTimeMillis() - at < ttlMs; }
    }

    private static final Map<String, Answer> CACHE =
        Collections.synchronizedMap(new LinkedHashMap<String, Answer>(128, 0.75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(Map.Entry<String, Answer> e) { return size() > 512; }
        });
    private static final long TTL_OK = 10 * 60 * 1000L;
    /** 0.69 开发者调试：缓存清除时间，最少 1 毫秒，无最大上限；0 = 用默认策略 */
    private static long TTL_OVERRIDE = 0L;
    /** 0.73：DNS 查询记录（开发者面板可看）。内存环形 200 条，重启清空，不落盘、不上报。 */
    public static final class QueryRec {
        public final long atUs, durUs;
        public final String host, via, result;
        QueryRec(long a, long d, String h, String v, String r) {
            atUs = a; durUs = d; host = h; via = v; result = r;
        }
        public String line() {
            return MicroLog.clock(atUs) + " · " + String.format(java.util.Locale.US, "%d μs", durUs)
                 + " · " + host + " · " + via + " · " + result;
        }
    }
    private static final java.util.concurrent.ConcurrentLinkedDeque<QueryRec> QUERIES =
            new java.util.concurrent.ConcurrentLinkedDeque<QueryRec>();
    private static void record(String host, long t0, String via, Answer a) {
        try {
            QUERIES.addLast(new QueryRecord(host, t0, via, a).toRec());
            while (QUERIES.size() > 200) QUERIES.removeFirst();
        } catch (Throwable ignore) {}
    }
    private static final class QueryRecord {
        final String h, via; final long t0; final Answer a;
        QueryRecord(String h, long t0, String via, Answer a) { this.h=h; this.t0=t0; this.via=via; this.a=a; }
        QueryRec toRec() {
            long now = MicroLog.nowUs();
            String r = a == null ? "无结果"
                     : a.ips.isEmpty() ? "空结果（失败/超时）"
                     : a.ips.size() + " 个 IP：" + a.ips.get(0)
                       + (a.system ? "（系统解析器）" : "（DoH " + firstUpIp() + "）");
            return new QueryRec(t0, now - t0, h, via, r);
        }
    }
    /** 开发者面板用：由新到旧 */
    public static String queryText() {
        if (QUERIES.isEmpty()) return "（本次会话还没有 DNS 查询记录）\n\n" + queryNote();
        StringBuilder b = new StringBuilder();
        java.util.Iterator<QueryRec> it = QUERIES.descendingIterator();
        while (it.hasNext()) b.append(it.next().line()).append('\n');
        return b.toString().trim() + "\n\n" + queryNote();
    }
    public static String queryNote() {
        return "口径：微秒耗时含 DoH 并发赛跑 / 系统解析器兜底的整轮等待；"
             + "只记域名、来源与结果 IP 个数，不记请求头、Cookie 或网页正文。内存 200 条，重启清空。";
    }
    public static int queryCount() { return QUERIES.size(); }
    public static void clearQueries() { QUERIES.clear(); }

    private static String PREFERRED_UP = "";      // "" = 自动；或填 8.8.8.8 等
    public static void setTtlMs(long ms) { TTL_OVERRIDE = Math.max(0L, ms); }
    public static long ttlMs() { return TTL_OVERRIDE; }
    public static void setPreferredUp(String ip) { PREFERRED_UP = ip == null ? "" : ip.trim(); }
    public static String preferredUp() { return PREFERRED_UP; }
    public static Up[] ups() { return UPS; }
    /** 供 JVM 验证：当前排第一的上游 IP（开发者切换后立即生效） */
    public static String firstUpIp() { return ordered()[0].ip; }
    /** 供 JVM 验证：调试覆盖后的实际缓存有效期 */
    public static long effectiveTtlMs() { return ttlOk(); }
    /** 把开发者选中的上游排到第一位，其余顺序不变 */
    public static Up[] ordered() {
        if (PREFERRED_UP.length() == 0) return UPS;
        Up[] r = new Up[UPS.length];
        int k = 0;
        for (Up u : UPS) if (PREFERRED_UP.equals(u.ip)) r[k++] = u;
        for (Up u : UPS) if (!PREFERRED_UP.equals(u.ip)) r[k++] = u;
        return r;
    }
    /** 0.30：高峰期把缓存拉长到 30 分钟；0.69 开发者覆盖最优先（最少 1ms，无上限） */
    private static long ttlOk() {
        if (TTL_OVERRIDE > 0L) return TTL_OVERRIDE;
        // 0.92：Pro 开启且「DNS 缓存」项打开时提到 20 分钟，且不低于现有自适应值；
        // 未开 Pro 完全走原逻辑，不影响任何既有行为。
        try {
            long pro = ProConfig.dnsTtlBoost();
            if (pro > 0L) return pro;
            return Peak.dnsTtl();
        } catch (Throwable e) { return TTL_OK; }
    }
    private static final long TTL_FAIL = 30 * 1000L;

    /** 0.46：6 → 10，真解析留余量；预热另起独立池，绝不占主池 */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(10, new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) { Thread t = new Thread(r, "wwj-dns"); t.setDaemon(true); return t; }
    });
    /** 0.46：预热专用，2 线程封顶。再多的预热域名也不会挤掉真解析。 */
    private static final ExecutorService PREHEAT_POOL = Executors.newFixedThreadPool(2, new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) { Thread t = new Thread(r, "wwj-dns-warm"); t.setDaemon(true); return t; }
    });
    private static final java.util.concurrent.atomic.AtomicInteger PREHEATED =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static final Pattern IPV4 = Pattern.compile(
        "(?<!\\d)((?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?!\\d)");
    private static final Pattern DATA_IP = Pattern.compile(
        "\"(?:data|ip)\"\\s*:\\s*\"((?:\\d{1,3}\\.){3}\\d{1,3})\"");

    /** 对外唯一入口：返回 IPv4 列表；永不抛异常，最差返回空列表 */
    public static Answer lookup(String host) {
        return lookup(host, false);
    }

    /* ==================== 0.27：自研 DNS 真正默认 + 优化 ====================
     * 0.26 为了修「DNS 2798ms」把系统解析放在 700ms 快路径，结果自研 DoH
     * 只在后台补备用 IP —— 名义默认、实际被架空。用户明确「默认使用了自研的
     * DNS 并且没有优化 DNS」。这版改成：
     *   ① DoH 四路并发赛跑为主，第一个有效 IPv4 就用它（system=false → Net 走 IP 直连）
     *   ② 系统解析并行兜底，但**只有在 DoH 全超时/全失败**时才采用
     *   ③ singleflight：同域名并发只跑一轮，不重复发 5 个请求
     *   ④ stale-while-revalidate：过期 2 倍 TTL 内先返回旧 IP，后台静默刷新
     *   ⑤ 上游自适应：记每个 DoH 成功耗时，快的优先提交
     *   ⑥ 启动预热：常用域名后台解析，点开时直接命中缓存
     *   ⑦ 负缓存、IP 优选（连通过的 IP 排前面）均已接上
     * 证书 SAN/CN 校验一点不动；没放宽 hostname，没降级成不验。
     */
    private static volatile boolean SELF_PRIMARY = true;   // 默认：自研 DNS 主路径
    public static void setSelfPrimary(boolean v) { SELF_PRIMARY = v; }
    public static boolean selfPrimary() { return SELF_PRIMARY; }

    /** host -> 正在进行的解析，singleflight 防重复 */
    private static final Map<String, Future<Answer>> INFLIGHT =
        Collections.synchronizedMap(new HashMap<String, Future<Answer>>());
    /** 上游历史 RTT（ms），越小越优先；没记录按数组原序 */
    private static final Map<String, Long> RTT = Collections.synchronizedMap(new HashMap<String, Long>());
    /** 连通过/失败的 IP 打分，成功 +2 失败 -3 */
    private static final Map<String, Integer> IP_SCORE = Collections.synchronizedMap(new HashMap<String, Integer>());
    public static void noteIp(String ip, boolean ok) {
        if (ip == null) return;
        Integer v = IP_SCORE.get(ip);
        IP_SCORE.put(ip, (v == null ? 0 : v) + (ok ? 2 : -3));
    }
    public static List<String> rankIps(List<String> ips) {
        List<String> r = new ArrayList<String>(ips);
        java.util.Collections.sort(r, new java.util.Comparator<String>() {
            public int compare(String a, String b) { return score(b) - score(a); }
            private int score(String s) { Integer v = IP_SCORE.get(s); return v == null ? 0 : v; }
        });
        return r;
    }

    /** 启动预热：后台解析常用域名，点开时直接命中缓存 */
    public static void warm(String[] hosts) {
        if (hosts == null) return;
        for (final String h : hosts) {
            if (h == null || h.length() == 0 || CACHE.containsKey(h)) continue;
            POOL.submit(new Runnable() {
                public void run() { try { lookup(h); } catch (Throwable ignore) {} }
            });
        }
    }
    /**
     * 0.30：导航开始前就后台预热该域名，不等失败。
     * 晚高峰系统 DNS 抖一下，失败发生时 IP 已经在缓存里，省掉整轮 DoH 赛跑。
     * 内部走 lookup + singleflight，重复调用不产生额外请求；绝不阻塞调用线程。
     */
    public static void preheat(final String urlOrHost) {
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
    }
    private static String hostOf(String s) {
        try {
            String x = s.trim();
            if (x.contains("://")) return new URL(x).getHost().toLowerCase(Locale.US);
            int slash = x.indexOf('/');
            if (slash > 0) x = x.substring(0, slash);
            int colon = x.indexOf(':');
            if (colon > 0) x = x.substring(0, colon);
            return x.toLowerCase(Locale.US);
        } catch (Throwable e) { return ""; }
    }

    /** 0.30：只读缓存，不触发解析 —— 慢启动 watchdog 跑在 UI 线程，绝不能阻塞 */
    public static Answer peek(String host) {
        if (host == null) return null;
        String h = host.trim().toLowerCase(Locale.US);
        Answer a = CACHE.get(h);
        return (a != null && !a.ips.isEmpty()) ? a : null;
    }

    public static int cacheSize() { return CACHE.size(); }

    public static Answer lookup(String host, boolean forceRefresh) {
        final long t0 = MicroLog.nowUs();
        if (host == null) { record("", t0, "空入参", null); return new Answer("", new ArrayList<String>(), true); }
        String h = host.trim().toLowerCase(Locale.US);
        if (h.length() == 0) { record("", t0, "空域名", null); return new Answer("", new ArrayList<String>(), true); }
        if (IPV4.matcher(h).matches()) {
            List<String> one = new ArrayList<String>(); one.add(h);
            Answer a = new Answer(h, one, true);
            record(h, t0, "字面 IP，不查询", a);
            return a;
        }
        if (!forceRefresh) {
            Answer hit = CACHE.get(h);
            if (hit != null) {
                long ttl = hit.ips.isEmpty() ? TTL_FAIL : ttlOk();
                if (hit.fresh(ttl)) { record(h, t0, "缓存命中", hit); return hit; }
                // stale-while-revalidate：高峰期更激进（3 倍），先给旧值后台刷新，
                // 晚高峰运营商 DNS 抖动时绝不把用户卡在解析上
                long staleMul = Peak.active() ? 3 : 2;
                if (hit.fresh(ttl * staleMul)) {
                    POOL.submit(refresh(h));
                    record(h, t0, "stale 缓存 + 后台刷新", hit);
                    return hit;
                }
            }
        }

        // singleflight：并发同域名只跑一轮
        Future<Answer> running = INFLIGHT.get(h);
        if (running == null) {
            Callable<Answer> job = selfRace(h);
            Future<Answer> f = POOL.submit(job);
            INFLIGHT.put(h, f);
            running = f;
        }
        try {
            Answer r = running.get(Peak.active() ? 2000 : 1400, TimeUnit.MILLISECONDS);
            if (r != null) { record(h, t0, "完整查询（DoH + 系统兜底）", r); return r; }
        } catch (Exception ignore) {}
        Answer fail = new Answer(h, new ArrayList<String>(), true);
        record(h, t0, "查询超时 / 无结果", fail);
        return fail;
    }

    private static Runnable refresh(final String h) {
        return new Runnable() {
            public void run() {
                try {
                    Answer r = POOL.submit(selfRace(h)).get(1200, TimeUnit.MILLISECONDS);
                    if (r != null && !r.ips.isEmpty()) CACHE.put(h, r);
                } catch (Throwable ignore) {}
            }
        };
    }

    /** 自研主路径：DoH 四路并发赛跑 + 系统并行兜底，DoH 一有结果立刻采用 */
    private static Callable<Answer> selfRace(final String h) {
        return new Callable<Answer>() {
            public Answer call() {
                try {
                    if (!SELF_PRIMARY) {
                        // 用户关了自研主路径：退回「系统优先」老行为，但仍有缓存与 singleflight
                        Future<Answer> sys = POOL.submit(systemTask(h));
                        try {
                            Answer a = sys.get(700, TimeUnit.MILLISECONDS);
                            if (a != null && !a.ips.isEmpty()) { CACHE.put(h, a); return a; }
                        } catch (Exception ignore) {}
                    }
                    CompletionService<Answer> cs = new ExecutorCompletionService<Answer>(POOL);
                    int n = 0;
                    // 按历史 RTT 排序提交：快的上游先发车
                    List<Up> ups = new ArrayList<Up>(java.util.Arrays.asList(UPS));
                    java.util.Collections.sort(ups, new java.util.Comparator<Up>() {
                        public int compare(Up a, Up b) { return (int) (rtt(a) - rtt(b)); }
                        private long rtt(Up u) { Long v = RTT.get(u.ip); return v == null ? 800 : v; }
                    });
                    for (Up u : ups) { cs.submit(dohTimed(h, u)); n++; }
                    // 0.135：系统兜底改为「延迟提交」——旧版无条件并行提交
                    // InetAddress.getAllByName（可能阻塞数秒），DoH 一有结果就丢弃它，
                    // 却白占 POOL 线程、高峰期挤掉真解析。现在只在 DoH 没拿到时才提交。
                    Future<Answer> sysF = null;

                    Answer systemBackup = null;
                    Answer doh = null;
                    long deadline = System.currentTimeMillis() + Peak.dohDeadline();
                    for (int i = 0; i < n; i++) {
                        long left = deadline - System.currentTimeMillis();
                        if (left <= 0) break;
                        Future<Answer> f;
                        try { f = cs.poll(left, TimeUnit.MILLISECONDS); }
                        catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                        if (f == null) break;
                        try {
                            Answer a = f.get();
                            if (a != null && !a.ips.isEmpty() && doh == null) {
                                doh = a;
                                break;               // 自研 DoH 拿到就走，不等系统、不等其他上游
                            }
                        } catch (Exception ignore) {}
                    }
                    if (doh == null) {
                        // DoH 全超时/全失败：此刻才启动系统解析器兜底（延迟提交，DoH 成功时零浪费）。
                        // SELF_PRIMARY=false 时上面已经跑过系统解析且失败，不再重复提交。
                        if (SELF_PRIMARY) {
                            sysF = POOL.submit(systemTask(h));
                            try { systemBackup = sysF.get(350, TimeUnit.MILLISECONDS); }
                            catch (Exception ignore) {}
                        }
                        if (systemBackup == null || systemBackup.ips.isEmpty()) {
                            // 收尾：给还在跑的 DoH 最后一次机会
                            long dl = System.currentTimeMillis() + 400;
                            while (System.currentTimeMillis() < dl) {
                                Future<Answer> f;
                                try { f = cs.poll(120, TimeUnit.MILLISECONDS); }
                                catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                                if (f == null) break;
                                try { Answer a = f.get(); if (a != null && !a.ips.isEmpty()) { doh = a; break; } }
                                catch (Exception ignore) {}
                            }
                        }
                    }
                    Answer r = doh != null ? doh
                             : (systemBackup != null && !systemBackup.ips.isEmpty()
                                ? systemBackup : new Answer(h, new ArrayList<String>(), true));
                    // 0.46：失败结果**不写缓存**。旧版把空 Answer 也 put 进去，
                    // TTL_FAIL=30s 会把 GitHub 这类域名判死半分钟，
                    // 用户看到的就是「自研 DNS 一优化反而打不开」。
                    if (!r.ips.isEmpty()) {
                        r = new Answer(h, rankIps(r.ips), r.system);
                        CACHE.put(h, r);
                    }
                    return r;
                } finally {
                    INFLIGHT.remove(h);
                }
            }
        };
    }

    /** 给 DoH 任务记耗时，供上游自适应排序 */
    private static Callable<Answer> dohTimed(final String h, final Up u) {
        return new Callable<Answer>() {
            public Answer call() {
                long t = System.currentTimeMillis();
                try {
                    Answer a = dohTask(h, u, Peak.dohDeadline() + 200).call();
                    if (a != null && !a.ips.isEmpty()) RTT.put(u.ip, System.currentTimeMillis() - t);
                    return a;
                } catch (Exception e) { return new Answer(h, new ArrayList<String>(), false); }
            }
        };
    }

    private static Callable<Answer> systemTask(final String h) {
        return new Callable<Answer>() {
            public Answer call() {
                try {
                    InetAddress[] all = InetAddress.getAllByName(h);
                    List<String> ips = new ArrayList<String>();
                    for (InetAddress a : all) {
                        String ip = a.getHostAddress();
                        if (ip != null && IPV4.matcher(ip).matches() && !ips.contains(ip)) ips.add(ip);
                    }
                    return new Answer(h, ips, true);
                } catch (Exception e) { return new Answer(h, new ArrayList<String>(), true); }
            }
        };
    }

    /** 预热用默认超时（2200ms），保证弱网下单上游也能拿到结果 */
    private static Callable<Answer> dohTask(final String h, final Up u) {
        return dohTask(h, u, 2200);
    }

    /**
     * 0.135：赛跑路径用短超时。调用方（selfRace）的 deadline 只有 900/1100ms，
     * 旧版 2200ms 让超时的上游继续占着 POOL 线程 2 秒多，高峰期挤掉真解析；
     * 这里按 deadline 收紧到 1200ms，任务更快结束、线程更快归还。
     */
    private static Callable<Answer> dohTask(final String h, final Up u, final int timeoutMs) {
        return new Callable<Answer>() {
            public Answer call() {
                HttpsURLConnection c = null;
                InputStream in = null;
                try {
                    String url = u.tpl.replace("{h}", java.net.URLEncoder.encode(h, "UTF-8"));
                    c = (HttpsURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(timeoutMs);
                    c.setReadTimeout(timeoutMs);
                    c.setInstanceFollowRedirects(false);
                    c.setRequestMethod("GET");
                    c.setRequestProperty("Host", u.host);
                    c.setRequestProperty("User-Agent", "WWJ-DNS/0.12");
                    c.setRequestProperty("Accept", u.accept == null
                            ? "application/dns-json,application/json,text/plain,*/*" : u.accept);
                    // 这四个上游是写死的 IP：连的是 IP，证书却签给域名，
                    // 只在这几个固定 IP 上放宽；且仍然走系统 CA 校验。
                    c.setHostnameVerifier(upstreamVerifier(u.host));
                    int code = c.getResponseCode();
                    in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                    if (in == null) return new Answer(h, new ArrayList<String>(), false);
                    ByteArrayOutputStream o = new ByteArrayOutputStream();
                    byte[] b = new byte[1024]; int r;
                    while ((r = in.read(b)) > 0 && o.size() < 64 * 1024) o.write(b, 0, r);
                    String body = new String(o.toByteArray(), "UTF-8");
                    if (code >= 400) return new Answer(h, new ArrayList<String>(), false);
                    return new Answer(h, ipsFrom(body, h), false);
                } catch (Exception e) {
                    return new Answer(h, new ArrayList<String>(), false);
                } finally {
                    if (in != null) try { in.close(); } catch (Exception ignore) {}
                    if (c != null) try { c.disconnect(); } catch (Exception ignore) {}
                }
            }
        };
    }

    /**
     * 0.135：公网 DoH 结果不该出现回环 / 未指定 / 私网地址。
     * 出现基本是上游故障、本地劫持或错误响应，收进缓存会害得 IP 直连失败。
     * 只过滤明确无效段，正常公网 IP 一律放行（不误伤 1.1.1.1 等）。
     */
    private static boolean usableIp(String ip) {
        if (ip == null) return false;
        if (ip.equals("0.0.0.0") || ip.equals("127.0.0.1") || ip.startsWith("127.")) return false;
        if (ip.startsWith("10.") || ip.startsWith("192.168.")) return false;
        if (ip.startsWith("169.254.")) return false;               // 链路本地
        if (ip.startsWith("172.")) {
            try {
                String[] p = ip.split("\\.");
                int b = Integer.parseInt(p[1]);
                if (b >= 16 && b <= 31) return false;              // 172.16-31 私网
            } catch (Throwable ignore) {}
        }
        return true;
    }

    /** 从 DoH 响应里抽 IPv4：先认 JSON 的 data/ip 字段，再兜底全串正则 */
    public static List<String> ipsFrom(String body, String host) {
        List<String> out = new ArrayList<String>();
        if (body == null) return out;
        Matcher d = DATA_IP.matcher(body);
        while (d.find()) {
            String ip = d.group(1);
            if (usableIp(ip) && !out.contains(ip)) out.add(ip);     // 0.135：data 字段也过滤无效地址
        }
        if (out.isEmpty()) {
            Matcher m = IPV4.matcher(body);
            while (m.find()) {
                String ip = m.group();
                if (!usableIp(ip)) continue;
                if (!out.contains(ip)) out.add(ip);
                if (out.size() >= 8) break;
            }
        }
        return out;
    }

    /* ==================== IP 直连时的证书校验 ==================== */

    /**
     * 连 IP 时 hostname 参数是 IP，标准校验必失败。这里不无条件放行：
     * 检查证书 SAN(dNSName) / CN 是否确实属于原 host，通配符也认。
     * 这样「换 IP 救 DNS」不会把 HTTPS 降级成不验证书。
     */
    public static HostnameVerifier sanVerifier(final String originalHost) {
        final String h = originalHost == null ? "" : originalHost.toLowerCase(Locale.US);
        return new HostnameVerifier() {
            public boolean verify(String hostname, SSLSession session) {
                if (h.length() == 0) return false;
                if (hostname != null && hostname.equalsIgnoreCase(h)) return true;
                try {
                    Certificate[] cs = session.getPeerCertificates();
                    for (int i = 0; i < cs.length; i++) {
                        if (!(cs[i] instanceof X509Certificate)) continue;
                        X509Certificate x = (X509Certificate) cs[i];
                        Collection<List<?>> san = x.getSubjectAlternativeNames();
                        if (san != null) {
                            for (List<?> e : san) {
                                if (e.size() < 2) continue;
                                Object type = e.get(0);
                                if (!(type instanceof Integer) || ((Integer) type).intValue() != 2) continue;
                                String n = String.valueOf(e.get(1)).toLowerCase(Locale.US);
                                if (matchesHost(n, h)) return true;
                            }
                        }
                        String dn = x.getSubjectX500Principal().getName();
                        Matcher cn = Pattern.compile("(?i)CN=([^,]+)").matcher(dn);
                        if (cn.find() && matchesHost(cn.group(1).trim().toLowerCase(Locale.US), h)) return true;
                        // 证书链验过即可，没 SAN/CN 可比对时再兜一次：仍然要求链可信
                    }
                } catch (Exception e) { return false; }
                return false;
            }
        };
    }
    private static boolean matchesHost(String pattern, String host) {
        // 纯 IP 不是可校验的证书主机名：连 IP 直连时不能靠「IP==IP」蒙混过关
        if (IPV4.matcher(pattern).matches() || IPV4.matcher(host).matches()) return false;
        if (pattern.equals(host)) return true;
        if (pattern.startsWith("*.")) {
            String suf = pattern.substring(1);
            if (host.endsWith(suf)) {
                String pre = host.substring(0, host.length() - suf.length());
                return pre.length() > 0 && pre.indexOf('.') < 0;
            }
        }
        return false;
    }
    /** 仅用于四个写死的 DoH 上游 IP：连的是 IP，证书签给域名 */
    private static HostnameVerifier upstreamVerifier(final String expected) {
        return new HostnameVerifier() {
            public boolean verify(String hostname, SSLSession session) {
                if (hostname != null && hostname.equalsIgnoreCase(expected)) return true;
                if (IPV4.matcher(hostname == null ? "" : hostname).matches()) {
                    try {
                        Certificate[] cs = session.getPeerCertificates();
                        for (int i = 0; i < cs.length; i++) {
                            if (!(cs[i] instanceof X509Certificate)) continue;
                            X509Certificate x = (X509Certificate) cs[i];
                            Collection<List<?>> san = x.getSubjectAlternativeNames();
                            if (san != null) for (List<?> e : san) {
                                if (e.size() >= 2 && e.get(0) instanceof Integer
                                    && ((Integer) e.get(0)).intValue() == 2
                                    && matchesHost(String.valueOf(e.get(1)).toLowerCase(Locale.US), expected))
                                    return true;
                            }
                        }
                    } catch (Exception e) { return false; }
                }
                return false;
            }
        };
    }

    /* ==================== DNS 搜索域污染清理 ==================== */

    /**
     * DHCP / 运营商下发的本地 DNS 搜索域。系统解析失败时 Android resolver 会
     * 给域名追加这些后缀再试，WebView 又会把「带后缀的候选」当成真实 URL 去加载，
     * 于是用户看到 m.sogou.com.web / xxx.lan 这种地址和 ERR_NAME_NOT_RESOLVED(-2)。
     * 这里只在「剥掉后缀后主域名仍合法」时才剥，绝不误伤真实域名（如 site.web 不存在）。
     */
    private static final String[] SEARCH_SUFFIX = {
        "web", "lan", "local", "wlan", "localdomain", "home", "router", "dhcp",
        "internal", "intra", "corp", "wifi", "guest", "mynet", "localnet",
        "dhcpdomain", "belkin", "netgear", "tplink", "huawei", "miwifi"
    };
    /** 常见顶级域：剥完后缀末段得是这些之一，才认是污染 */
    private static final java.util.Set<String> TLD = new java.util.HashSet<String>(java.util.Arrays.asList(
        "com","cn","net","org","edu","gov","mil","int","io","co","me","tv","cc","info","biz",
        "xyz","top","site","app","dev","ai","hk","tw","jp","kr","uk","de","fr","ru","us",
        "sg","in","au","ca","br","it","es","nl","se","no","fi","pl","ch","be","at","dk",
        "mobi","name","pro","travel","museum","aero","asia","cat","jobs","tel","xxx",
        "tech","online","store","shop","club","vip","icu","cyou","fun","live","news",
        "wiki","space","website","press","host","pw","ws","fm","am","la","sh","gg"
    ));

    /** 把 host 末尾的本地搜索域剥掉；返回 null 表示没污染 */
    public static String cleanHost(String host) {
        if (host == null) return null;
        String h = host.trim().toLowerCase(Locale.US);
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (IPV4.matcher(h).matches()) return null;
        String[] parts = h.split("\\.");
        if (parts.length < 3) return null;              // a.com / a.b 不动
        String last = parts[parts.length - 1];
        boolean isSuffix = false;
        for (String s : SEARCH_SUFFIX) if (last.equals(s)) { isSuffix = true; break; }
        if (!isSuffix) return null;
        String before = parts[parts.length - 2];
        // 剥掉后末段必须是看起来像 TLD 的词，否则可能是真实域名
        if (!TLD.contains(before)) return null;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.length - 1; i++) {
            if (b.length() > 0) b.append('.');
            b.append(parts[i]);
        }
        return b.toString();
    }

    /** 净化整个 URL（保留协议 / 端口 / 路径 / 查询）；未污染时原样返回 */
    public static String cleanUrl(String url) {
        if (url == null) return null;
        String u = url.trim();
        int p = u.indexOf("://");
        if (p < 0) return u;
        String scheme = u.substring(0, p + 3);
        String rest = u.substring(p + 3);
        int slash = -1;
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '/' || c == '?' || c == '#') { slash = i; break; }
        }
        String authority = slash < 0 ? rest : rest.substring(0, slash);
        String tail = slash < 0 ? "" : rest.substring(slash);
        // authority 可能是 user@host:port，只把 host 段送去净化，端口/账号原样保留
        int at = authority.lastIndexOf('@');
        String userinfo = at >= 0 ? authority.substring(0, at + 1) : "";
        String hp = at >= 0 ? authority.substring(at + 1) : authority;
        int colon = hp.lastIndexOf(':');
        String hostPart = colon > 0 ? hp.substring(0, colon) : hp;
        String portPart = colon > 0 ? hp.substring(colon) : "";
        String clean = cleanHost(hostPart);
        String portClean = portPart;
        if (clean == null && portPart.length() > 1) {
            // 极端情况：a.com:8080.web —— 搜索域被拼在端口后面
            int d = portPart.lastIndexOf('.');
            if (d > 1 && portPart.substring(1, d).matches("\\d+")) {
                String suf = portPart.substring(d + 1);
                boolean hit = false;
                for (String s : SEARCH_SUFFIX) if (s.equals(suf)) { hit = true; break; }
                if (hit) {
                    clean = cleanHost(hostPart + "." + suf);
                    if (clean != null) portClean = portPart.substring(0, d);
                }
            }
        }
        if (clean == null) return u;
        // host 没变也可能是端口被剥了（a.com:8080.web），要分别比
        if (clean.equals(hostPart) && portClean.equals(portPart)) return u;
        return scheme + userinfo + clean + portClean + tail;
    }

    /** 供设置页展示：缓存里有多少条、多少条有 IP */
    public static String stats() {
        int total = 0, ok = 0;
        synchronized (CACHE) {
            for (Answer a : CACHE.values()) { total++; if (!a.ips.isEmpty()) ok++; }
        }
        return "DNS 缓存 " + ok + "/" + total + " 条可用 · 上游 4 路 DoH + 系统解析并发";
    }

    public static void clear() { CACHE.clear(); }
    /** 0.46：给网络面板 / 诊断卡的一句话，说明自研 DNS 的职责边界 */
    public static String note() {
        return "自研 DNS 默认开（" + (SELF_PRIMARY ? "是" : "否")
             + "）：只负责解析、缓存与诊断；主文档永远交还 WebView 直连，"
             + "不代发、不抢切、不把解析结果塞进页面请求。";
    }
    public static void forget(String host) {
        if (host != null) CACHE.remove(host.toLowerCase(Locale.US));
    }
}

