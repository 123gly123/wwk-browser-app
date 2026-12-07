
package com.wanweiju.browser;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 0.37：连接更快 —— Windy / GitHub 打开慢的专项。
 *
 * 先说清一个不能装能的边界：**App 进程里自己开的 TCP/TLS socket，WebView 的网络栈
 * 不会复用**（两套连接池）。所以这里不假装「预热 TCP 就能让 WebView 秒连」。
 * 真正能省时间的四件事：
 *
 *   ① 关键子域一起做自研 DNS 预解析（Dns.preheat），失败兜底时不用现查：
 *      Windy 的 api / tiles / static 子域、GitHub 的 raw / avatars / camo / gist
 *      一进地址栏就并发预热，而不是等页面里逐个请求时才解析。
 *   ② 导航即时化：MainActivity.openUrl 去掉 `view.post(...)` 排队，
 *      立刻 stopLoading + load，省掉一整个消息队列轮次；并用 navSeq 让旧回调失效，
 *      不再「先把上一次网页加载完才加载下一个」。
 *   ③ 页面内媒体懒加载（LazyMedia），首屏请求数大减，主文档和 CSS 抢到带宽。
 *   ④ 纯净站零注入 + Windy 短超时首帧（SiteGuard 已有），不跟画布站抢主线程。
 *
 * 本类只负责 ① 的调度、去重、状态；单测可跑（不联网部分）。
 */
public final class WarmConnect {
    private WarmConnect() {}

    /** 0.43：4 → 8，Windy 5 个子域 + GitHub 16 个子域可真正并发预解析，不排队 */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(8, new java.util.concurrent.ThreadFactory() {
        public Thread newThread(Runnable r) { Thread t = new Thread(r, "wwj-warm"); t.setDaemon(true); return t; }
    });

    /** 站点 → 关键子域（都是真实会发请求的域，不是编的） */
    private static final Map<String, String[]> EXTRA = new LinkedHashMap<String, String[]>();
    static {
        EXTRA.put("windy.com", new String[] {
            "api.windy.com", "tiles.windy.com", "static.windy.com", "cdn.windy.com", "www.windy.com" });
        // 0.43：GitHub 子域补全 —— 登录 / 验证 / 通知 / 首页会真实请求这些域，
        // 进地址栏就并发预解析，等页面里逐个发请求时才查 DNS 就晚了。
        EXTRA.put("github.com", new String[] {
            "github.com", "www.github.com", "docs.github.com", "support.github.com",
            "gist.github.com", "api.github.com", "github.githubassets.com",
            "raw.githubusercontent.com", "avatars.githubusercontent.com",
            "camo.githubusercontent.com", "gist.githubusercontent.com",
            "user-images.githubusercontent.com", "private-user-images.githubusercontent.com",
            "objects.githubusercontent.com", "repository-images.githubusercontent.com",
            "media.githubusercontent.com", "alive.github.com" });
        EXTRA.put("gitlab.com", new String[] { "gitlab.com", "assets.gitlab.com" });
        EXTRA.put("npmjs.com", new String[] { "registry.npmjs.org", "www.npmjs.com" });
        EXTRA.put("pypi.org", new String[] { "pypi.org", "files.pythonhosted.org" });
        EXTRA.put("gitee.com", new String[] { "gitee.com", "images.gitee.com" });
        EXTRA.put("stackoverflow.com", new String[] { "cdn.sstatic.net", "i.stack.imgur.com" });
        EXTRA.put("bilibili.com", new String[] { "api.bilibili.com", "i0.hdslb.com", "s1.hdslb.com" });
    }

    private static final LinkedHashMap<String, Long> warmed = new LinkedHashMap<String, Long>();
    private static final long TTL = 5 * 60 * 1000L;
    private static volatile int rounds = 0, domains = 0;

    public static int rounds() { return rounds; }
    public static int domains() { return domains; }

    /** 该 host 命中哪组关键子域 */
    public static String[] extrasFor(String host) {
        if (host == null) return new String[0];
        String h = host.toLowerCase(java.util.Locale.US);
        for (Map.Entry<String, String[]> e : EXTRA.entrySet())
            if (h.equals(e.getKey()) || h.endsWith("." + e.getKey())) return e.getValue();
        return new String[0];
    }

    /** 去重后的预热集合（单测用） */
    public static Set<String> targets(String host) {
        LinkedHashSet<String> s = new LinkedHashSet<String>();
        if (host != null && host.length() > 0) s.add(host.toLowerCase(java.util.Locale.US));
        for (String x : extrasFor(host)) s.add(x);
        return s;
    }
    public static int extraCount(String host) { return extrasFor(host).length; }

    /** 从完整 URL 预热：主域 + 关键子域，后台并发，绝不阻塞导航线程 */
    public static void kick(String url) {
        if (url == null || url.length() == 0) return;
        final String host;
        try { host = Index.hostOfCompat(url); } catch (Throwable e) { return; }
        if (host.length() == 0) return;
        final Set<String> ts = targets(host);
        POOL.execute(new Runnable() { public void run() {
            int n = 0;
            for (String h : ts) {
                Long at = null;
                synchronized (warmed) { at = warmed.get(h); }
                if (at != null && System.currentTimeMillis() - at < TTL) continue;
                try { Dns.preheat("https://" + h + "/"); } catch (Throwable ignore) {}
                synchronized (warmed) { warmed.put(h, System.currentTimeMillis()); }
                n++;
            }
            domains += n;
            rounds++;
        }});
    }

    /** 状态面板：如实写「不与 WebView 共享连接池」 */
    /** 0.43：启动时后台预热一批常用域，第一次打开 GitHub 不用现查 DNS */
    /** 0.43：Windy 5 个真实子域也进启动预热，第一次打开不用现查 DNS */
    private static final String[] COMMON = {
        "github.com", "docs.github.com", "raw.githubusercontent.com",
        "github.githubassets.com", "avatars.githubusercontent.com",
        "gitee.com", "stackoverflow.com", "developer.mozilla.org",
        "www.windy.com", "api.windy.com", "tiles.windy.com",
        "static.windy.com", "cdn.windy.com"
    };
    public static String[] commonHosts() { return COMMON.clone(); }
    public static int commonCount() { return COMMON.length; }
    public static int windyCommonCount() {
        int n = 0;
        for (String h : COMMON) if (h.endsWith("windy.com")) n++;
        return n;
    }

    /** 单个域的预解析任务（并发提交，不串行等） */
    private static void warmOne(final String h) {
        POOL.execute(new Runnable() { public void run() {
            Long at = null;
            synchronized (warmed) { at = warmed.get(h); }
            if (at != null && System.currentTimeMillis() - at < TTL) return;
            try { Dns.preheat("https://" + h + "/"); } catch (Throwable ignore) {}
            synchronized (warmed) {
                warmed.put(h, System.currentTimeMillis());
                domains++;
            }
        }});
    }

    /** 0.43：启动时每域单独 submit —— 旧版一个 Runnable 串行查 8 个域，慢 */
    public static void kickCommon() {
        for (String h : COMMON) warmOne(h);
        rounds++;
    }

    /** 0.43：命中 Windy 时地址栏一输入就把全部子域并发预热（不等 TTL 串行循环） */
    public static void kickFast(String url) {
        if (url == null || !SiteProfile.isFastLane(url)) return;
        String host;
        try { host = Index.hostOfCompat(url); } catch (Throwable e) { return; }
        if (host.length() == 0) return;
        Set<String> ts = targets(host);
        for (String h : ts) warmOne(h);
        rounds++;
    }
    public static int windyTargetCount() { return targets("www.windy.com").size(); }

    public static String describe() {
        return "关键子域预解析 " + EXTRA.size() + " 组（GitHub " + extraCount("github.com")
             + " / Windy 5 / Gitee 2 / SO 2 / B站 3）\n"
             + "启动并发预热 " + COMMON.length + " 个常用域（含 Windy " + windyCommonCount()
             + " 个）· 8 线程池 · 本会话 " + rounds + " 轮 / " + domains + " 个域名\n"
             + "0.43 Windy 快车道：整页子资源零判定短路 · " + SiteProfile.fastLaneNote() + "\n"
             + "导航即时化：不再 post 排队，旧页迟到的 reload 全部按导航序号丢弃\n"
             + "如实说：App 自己开的 socket WebView 不复用，这里预热的是 DNS 缓存，"
             + "不是假装 TCP 连接池共享。";
    }
}

