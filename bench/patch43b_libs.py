# -*- coding: utf-8 -*-

# ---------- SiteProfile：无条件快车道（不依赖 hotPure 开关） ----------
p = '/data/workspace/app/java/com/wanweiju/browser/SiteProfile.java'
t = open(p, encoding='utf-8').read()
anchor = '''    public static boolean isHeavy(String url) { return match(norm(url), HEAVY_HOSTS); }'''
add = '''    /**
     * 0.43：「Windy 打开太慢」。
     * WebGL 重站一次几百个瓦片 / 纹理 / 接口请求，shouldInterceptRequest 是
     * **同步 JNI 回调**，旧版每个请求都要跑 cleanUrl → 纯净判定 → 广告规则 →
     * DNS 判定 → HLS 判定，几百次累积就是肉眼可见的慢。
     * isFastLane 不依赖任何开关：命中即整页所有子资源请求第一行短路，
     * 连 URL 解析都不做。主文档本来 0.42 就直连，不代发。
     */
    public static boolean isFastLane(String url) { return isHeavy(url); }
    public static String fastLaneNote() {
        return "Windy / 画布站快车道：命中后整页子资源请求在 shouldInterceptRequest "
             + "第一行直接交还 WebView，零字符串判定、零注入、零代发。";
    }'''
assert anchor in t, 'siteprofile'
t = t.replace(anchor, anchor + '\n' + add, 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- WarmConnect：Windy 启动预热 + 并发 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/WarmConnect.java'
t = open(p, encoding='utf-8').read()
t = t.replace('''    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, new java.util.concurrent.ThreadFactory() {''',
'''    /** 0.43：4 → 8，Windy 5 个子域 + GitHub 16 个子域可真正并发预解析，不排队 */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(8, new java.util.concurrent.ThreadFactory() {''', 1)

old_common = '''    private static final String[] COMMON = {
        "github.com", "docs.github.com", "raw.githubusercontent.com",
        "github.githubassets.com", "avatars.githubusercontent.com",
        "gitee.com", "stackoverflow.com", "developer.mozilla.org"
    };
    public static String[] commonHosts() { return COMMON.clone(); }
    public static int commonCount() { return COMMON.length; }

    public static void kickCommon() {
        POOL.execute(new Runnable() { public void run() {
            int n = 0;
            for (String h : COMMON) {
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
    }'''
new_common = '''    /** 0.43：Windy 5 个真实子域也进启动预热，第一次打开不用现查 DNS */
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
    public static int windyTargetCount() { return targets("www.windy.com").size(); }'''
assert old_common in t, 'common'
t = t.replace(old_common, new_common, 1)
t = t.replace('''        return "关键子域预解析 " + EXTRA.size() + " 组（GitHub " + extraCount("github.com")
             + " / Windy 5 / Gitee 2 / SO 2 / B站 3）\\n"
             + "启动预热 " + COMMON.length + " 个常用域 · 本会话 " + rounds + " 轮 / "
             + domains + " 个域名 · 缓存 5 分钟\\n"''',
'''        return "关键子域预解析 " + EXTRA.size() + " 组（GitHub " + extraCount("github.com")
             + " / Windy 5 / Gitee 2 / SO 2 / B站 3）\\n"
             + "启动并发预热 " + COMMON.length + " 个常用域（含 Windy " + windyCommonCount()
             + " 个）· 8 线程池 · 本会话 " + rounds + " 轮 / " + domains + " 个域名\\n"
             + "0.43 Windy 快车道：整页子资源零判定短路 · " + SiteProfile.fastLaneNote() + "\\n"''', 1)
open(p, 'w', encoding='utf-8').write(t)
print('patch43b_libs 完成')
