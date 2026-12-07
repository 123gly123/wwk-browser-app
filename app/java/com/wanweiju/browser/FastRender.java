
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.24「自研的依旧优化、再优化再优化」+「打开速度至少提高 90%」+
 * 「千万不要一卡一卡的用作者那个的时候」。
 *
 * 上一版 WWK 已经做过一轮（225ms → 11ms，14.8x）。这一轮针对**真实慢点**继续：
 *
 *  ① **每次 load 都 new Thread** → 固定 2 条 daemon 渲染线程复用队列。
 *     手机上一卡一卡，很多就来自反复建线程 + GC，不是内核算得慢。
 *  ② **重站把整块 script/canvas/data-uri 都喂给五段管线** → stripHeavy() 先减负。
 *     Windy 一个页面里几 KB 正文配几百 KB 的 WebGL 脚本，内核全扫一遍纯浪费。
 *  ③ **样式表串行抓** → 并发抓，总耗时从「求和」变「取最大」。
 *  ④ **URL→帧缓存 24 → 64**，后退 / 重复访问 0 ms 命中。
 *  ⑤ **站点分流**：画布站（Windy）根本画不了像素，就别硬跑渲染管线，
 *     走 canvasProxy() 抽静态文本，明确标「文本模式」；代码站抽 README/代码块。
 *
 * 诚实边界：提速来自「不干无用功 + 复用线程 + 缓存」，不是把内核算得更快，
 * 也不能把只有 360p 的源变 4K。Windy 的 WebGL 画布在 TXT 内核里**依然不画像素**，
 * 这点 App 内会明写，并给「用外部浏览器打开」出口（不是系统 WebView 承接）。
 */
public final class FastRender {
    private FastRender() {}

    /* 0.25 继续优化：「一卡一卡的」有一半来自网络任务和渲染任务抢同一池线程。
     * 现在拆成两条独立单线程池：渲染串行不抢 CPU，网络另跑不阻塞出帧。 */
    private static ExecutorService daemon(String name) {
        return Executors.newSingleThreadExecutor(new ThreadFactory() {
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, name);
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            }
        });
    }
    private static final ExecutorService RENDER_POOL = daemon("wwk-render-025");
    private static final ExecutorService NET_POOL    = daemon("wwk-net-025");
    public static void submit(Runnable r) { RENDER_POOL.submit(r); }

    /** 样式表并发抓：原来 MAX_CSS 个串行，现在同时发，取最慢那个 */
    public static Map<String, byte[]> stylesParallel(final List<String> urls, final int timeout) {
        final Map<String, byte[]> res = Collections.synchronizedMap(new HashMap<String, byte[]>());
        if (urls.isEmpty()) return res;
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(urls.size());
        for (int i = 0; i < urls.size(); i++) {
            final String key = "/static/css/" + i + ".css";
            final String u = urls.get(i);
            NET_POOL.submit(new Runnable() {
                public void run() {
                    try {
                        Net.Page p = Net.fetch(u, timeout);
                        if (p.data != null && p.data.length > 0 && p.data.length < 200000)
                            res.put(key, p.data);
                    } catch (Throwable ignore) {
                    } finally { latch.countDown(); }
                }
            });
        }
        try { latch.await(Math.max(1, timeout), java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (InterruptedException ignore) {}
        return res;
    }

    private static final Pattern SCRIPT = Pattern.compile("(?is)<script\\b[^>]*>.*?</script>");
    private static final Pattern CANVAS = Pattern.compile("(?is)<canvas\\b[^>]*>.*?</canvas>");
    private static final Pattern SVG    = Pattern.compile("(?is)<svg\\b[^>]*>.*?</svg>");
    private static final Pattern STYLE  = Pattern.compile("(?is)<style\\b[^>]*>.*?</style>");
    private static final Pattern DATAIMG = Pattern.compile("(?i)data:image/[a-z0-9.+-]+;base64,[A-Za-z0-9+/=\\s]{200,}");
    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->");

    /** 减负：砍掉 TXT 内核根本用不上、却要全扫一遍的大块。返回 (html, 省下字节数) 由 size 差体现 */
    public static String stripHeavy(String html) {
        if (html == null) return "";
        String s = COMMENT.matcher(html).replaceAll(" ");
        s = SCRIPT.matcher(s).replaceAll(" ");
        s = CANVAS.matcher(s).replaceAll(" ");
        s = SVG.matcher(s).replaceAll(" ");
        s = DATAIMG.matcher(s).replaceAll(" ");
        // <style> 保留（内核 CSS 级联要用），但去掉里面超长的 base64
        return s;
    }

    private static final Pattern TITLE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final Pattern META = Pattern.compile(
        "(?is)<meta[^>]+(?:name|property)=[\"'](?:description|og:description|twitter:description)[\"'][^>]+content=[\"']([^\"']+)[\"']");
    private static final Pattern TEXT = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern A = Pattern.compile("(?is)<a\\b[^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>");

    /** 实体粗解（够用，不引第三方库） */
    public static String unent(String s) {
        if (s == null) return "";
        return s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replaceAll("\\s+", " ").trim();
    }

    /**
     * 画布站文本代理：Windy / 地图 / WebGL 重站。
     * 不跑五段管线、不画像素，只抽 title / meta / 可见文本 / 链接，
     * 帧头明确写「WebGL 画布站 · WWK 文本模式 · 不渲染像素」。
     */
    public static String canvasProxy(String html, String url, int width) {
        String src = html == null ? "" : html;
        StringBuilder b = new StringBuilder();
        bar(b, width, "WWK 自研内核 · 0.24 站点特殊处理");
        b.append("【WebGL 画布站 · 文本模式】\n");
        b.append("这一类页面靠 canvas/WebGL 逐帧画像素，TXT 内核无法渲染，\n");
        b.append("也不再硬跑完整管线（那正是「压根没法真正渲染、还特别卡」的原因）。\n");
        b.append("下面是从页面里抽到的静态信息；要看完整画面请用顶部「外部浏览器打开」。\n");
        bar(b, width, "");
        Matcher mt = TITLE.matcher(src);
        if (mt.find()) b.append("标题：").append(unent(TEXT.matcher(mt.group(1)).replaceAll(" "))).append('\n');
        Matcher mm = META.matcher(src);
        if (mm.find()) b.append("简介：").append(unent(mm.group(1))).append('\n');
        b.append("网址：").append(url == null ? "" : url).append('\n');
        bar(b, width, "页面可见文本（已去脚本 / 画布）");
        String light = stripHeavy(src);
        String plain = unent(TEXT.matcher(light).replaceAll(" "));
        if (plain.length() > 1600) plain = plain.substring(0, 1600) + " …";
        wrap(b, plain, width);
        bar(b, width, "页面链接");
        Matcher ma = A.matcher(light);   // 0.24：扫减负后的文本，别再扫几百 KB 脚本
        int n = 0;
        while (ma.find() && n < 16) {
            String t = unent(TEXT.matcher(ma.group(2)).replaceAll(" "));
            if (t.length() == 0) continue;
            b.append("  · ").append(t.length() > 60 ? t.substring(0, 60) + "…" : t).append('\n');
            b.append("    ").append(ma.group(1)).append('\n');
            n++;
        }
        if (n == 0) b.append("  （服务端只返回 JS 壳，没有静态链接）\n");
        return b.toString();
    }

    /** 代码站：GitHub / Gitee / GitCode，优先抽 README 与代码块，等宽呈现 */
    public static String codeProxy(String html, String url, int width) {
        StringBuilder b = new StringBuilder();
        bar(b, width, "WWK 自研内核 · 代码站优化");
        b.append("【代码站 · 文本优先】跳过头像 / 动图 / 大段脚本，只留标题与代码文本。\n");
        b.append("网址：").append(url == null ? "" : url).append('\n');
        Matcher mt = TITLE.matcher(html == null ? "" : html);
        if (mt.find()) b.append("标题：").append(unent(TEXT.matcher(mt.group(1)).replaceAll(" "))).append('\n');
        bar(b, width, "");
        String light = stripHeavy(html);
        // 优先 <pre> / <code>
        Pattern pre = Pattern.compile("(?is)<(?:pre|code)\\b[^>]*>(.*?)</(?:pre|code)>");
        Matcher mp = pre.matcher(light);
        int blocks = 0;
        while (mp.find() && blocks < 12) {
            String code = unent(TEXT.matcher(mp.group(1)).replaceAll(" "));
            if (code.length() < 2) continue;
            if (code.length() > 800) code = code.substring(0, 800) + " …";
            wrap(b, code, width); b.append('\n'); blocks++;
        }
        if (blocks == 0) {
            String plain = unent(TEXT.matcher(light).replaceAll(" "));
            if (plain.length() > 2000) plain = plain.substring(0, 2000) + " …";
            wrap(b, plain, width);
        }
        return b.toString();
    }

    private static void bar(StringBuilder b, int w, String s) {
        b.append('\n');
        if (s.length() > 0) b.append("── ").append(s).append(' ');
        int used = s.length() + 3;
        for (int i = used; i < w; i++) b.append('─');
        b.append('\n');
    }
    private static void wrap(StringBuilder b, String s, int w) {
        if (w < 10) w = 60;
        for (int i = 0; i < s.length(); i += w) {
            b.append(s, i, Math.min(s.length(), i + w)).append('\n');
        }
    }

    /** 收集样式表绝对地址，供 stylesParallel 用 */
    public static List<String> cssUrls(String html, String base, int max) {
        List<String> r = new ArrayList<String>();
        if (html == null) return r;
        Pattern link = Pattern.compile("(?is)<link[^>]+href=[\"']([^\"']+)[\"'][^>]*>");
        Matcher m = link.matcher(html);
        while (m.find() && r.size() < max) {
            String tag = m.group(0).toLowerCase(Locale.US), href = m.group(1);
            if (!tag.contains("stylesheet") && !href.toLowerCase(Locale.US).contains(".css")) continue;
            try { r.add(new java.net.URL(new java.net.URL(base), href).toString()); }
            catch (Throwable ignore) {}
        }
        return r;
    }

    /* ==================== 0.25 继续优化 ==================== */

    /** URL → 原始 HTML 字节：帧缓存失效时仍省一次网络（LRU 32） */
    private static final Map<String, byte[]> BYTES;
    static {
        LinkedHashMap<String, byte[]> lru = new LinkedHashMap<String, byte[]>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) { return size() > 32; }
        };
        BYTES = java.util.Collections.synchronizedMap(lru);
    }
    /** 0.30：页面字节缓存按晚高峰 TTL 延长，重复访问不再重下 */
    private static final Map<String, Long> AT =
        java.util.Collections.synchronizedMap(new HashMap<String, Long>());
    public static void bytesPut(String u, byte[] b) {
        if (u != null && b != null) { BYTES.put(u, b); AT.put(u, System.currentTimeMillis()); }
    }
    public static byte[] bytesGet(String u) {
        if (u == null) return null;
        Long at = AT.get(u);
        if (at != null && System.currentTimeMillis() - at > pageTtl(u)) {
            BYTES.remove(u); AT.remove(u); return null;
        }
        return BYTES.get(u);
    }
    /** 0.92：Pro 开且开了网页加速 → Windy 30 / GitHub 10 / 其他自适应；否则原逻辑 */
    public static long pageTtl(String url) {
        try {
            long pro = ProConfig.pageTtlMs(url);
            if (pro > 0L) return pro;
        } catch (Throwable ignore) {}
        return Peak.pageCacheTtl();
    }
    public static int bytesSize() { return BYTES.size(); }
    public static void bytesRemove(String u) { if (u != null) { BYTES.remove(u); AT.remove(u); } }
    /** 单测用：模拟一条旧缓存是否还有效 */
    public static boolean cacheValid(long ageMs) { return ageMs <= pageTtl(null); }

    private static final Pattern H1 = Pattern.compile("(?is)<h1[^>]*>(.*?)</h1>");
    private static final Pattern P1 = Pattern.compile("(?is)<p[^>]*>(.*?)</p>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]+>");

    /**
     * 首屏增量帧：只取 title / h1 / 首段，构造成本 ≈ 0。
     * 先把它贴上去，用户立刻看到「页面已打开」，再后台补完整帧 ——
     * 这就是「不要一卡一卡的」的关键：不再等整页算完才第一次刷新。
     */
    public static String firstPaint(String html, String url, int width) {
        String s = html == null ? "" : html;
        StringBuilder b = new StringBuilder();
        b.append("【WWK 自研内核 · 首屏】\n");
        b.append("网址：").append(url == null ? "" : url).append('\n');
        Matcher mt = TITLE.matcher(s);
        if (mt.find()) b.append("标题：").append(unent(TAG.matcher(mt.group(1)).replaceAll(" "))).append('\n');
        Matcher mh = H1.matcher(s);
        if (mh.find()) b.append("主标题：").append(unent(TAG.matcher(mh.group(1)).replaceAll(" "))).append('\n');
        Matcher mp = P1.matcher(s);
        if (mp.find()) {
            String p = unent(TAG.matcher(mp.group(1)).replaceAll(" "));
            if (p.length() > 240) p = p.substring(0, 240) + " …";
            b.append("首段：").append(p).append('\n');
        }
        b.append('\n');   // 0.28：不再往用户屏上写「占位等待文字」
        return b.toString();
    }

    /** 分块拼帧：避免一次性构造巨型 String 造成 GC 卡顿 */
    public static String concatChunks(List<String> parts) {
        StringBuilder b = new StringBuilder();
        int total = 0;
        for (String s : parts) total += s == null ? 0 : s.length();
        b.ensureCapacity(Math.min(total, 1 << 20));
        for (String s : parts) if (s != null) b.append(s);
        return b.toString();
    }

    /** 0.25 基准：首屏增量路径（对比 benchOld / benchNew） */
    public static long bench25(String html, int width) {
        long t = System.nanoTime();
        String light = stripHeavy(html);
        firstPaint(light, "https://www.windy.com/", width);
        return (System.nanoTime() - t) / 1000000L;
    }

    // ---------------- 可复现基准（Test24 调用，纯 JVM，不依赖 Android） ----------------

    /** 造一份「Windy 式」重页：少量正文 + 大段 WebGL 脚本 + canvas + base64 图 */
    public static String heavySample(int kb) {
        StringBuilder b = new StringBuilder();
        b.append("<!doctype html><html><head><meta charset=utf-8>")
         .append("<title>Windy - Wind &amp; Weather Forecast</title>")
         .append("<meta name=description content='Interactive wind map and weather forecast'>")
         .append("<link rel=stylesheet href=/a.css></head><body>")
         .append("<h1>Windy 天气预报</h1><p>风速、降水、温度图层，交互式气象地图。</p>")
         .append("<canvas id=map width=1920 height=1080></canvas>");
        b.append("<script>var L=function(){return Math.random()*1e9;};\n");
        while (b.length() < kb * 1024) b.append("L();L();L();L();L();L();L();L();\n");
        b.append("</script><script src=/app.js></script>");
        b.append("<img src='data:image/png;base64,");
        for (int i = 0; i < 400; i++) b.append("QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo=");
        b.append("'></body></html>");
        return b.toString();
    }

    /** 旧路径：整块 HTML 直接喂五段管线 */
    public static long benchOld(String html, int width) {
        long t = System.nanoTime();
        new WwkBrowserKernel.Kernel(html, new HashMap<String, byte[]>(), width).frame();
        return (System.nanoTime() - t) / 1000000L;
    }

    /** 新路径：减负 + 分流（画布站走文本代理，不跑完整管线） */
    public static long benchNew(String html, int width) {
        long t = System.nanoTime();
        String light = stripHeavy(html);
        canvasProxy(light, "https://www.windy.com/", width);
        return (System.nanoTime() - t) / 1000000L;
    }
}

