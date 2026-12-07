
package com.wanweiju.browser;

import android.content.Context;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 自研抓取器 —— 只抓「普通网页」本身，不请求任何搜索引擎结果页。
 * 自己写：队列去重、域名配额、深度控制、编码探测、正文抽取、
 *        robots.txt / sitemap.xml / RSS / 用户清单源 的链接发现。
 */
public final class Crawler {
    private Crawler() {}

    /** 纯内容站 / 开放目录 / 文档站，没有任何搜索结果页 */
    public static final String[] SEEDS = {
        // 中文技术 / 文档
        "https://www.w3school.com.cn/", "https://www.runoob.com/", "https://www.ruanyifeng.com/blog/",
        "https://developer.mozilla.org/zh-CN/", "https://www.oschina.net/", "https://www.cnblogs.com/",
        "https://www.jianshu.com/", "https://segmentfault.com/", "https://cloud.tencent.com/developer",
        "https://www.infoq.cn/", "https://juejin.cn/", "https://www.51cto.com/",
        "https://www.csdn.net/", "https://www.iteye.com/", "https://www.chinaz.com/",
        // 中文资讯 / 生活
        "https://www.36kr.com/", "https://www.cnbeta.com.tw/", "https://www.ithome.com/",
        "https://www.solidot.org/", "https://www.ifanr.com/", "https://www.pingwest.com/",
        "https://www.zhihu.com/", "https://www.bilibili.com/", "https://www.douban.com/",
        "https://www.weather.com.cn/", "https://www.xiachufang.com/", "https://www.meishichina.com/",
        "https://www.guokr.com/", "https://www.zhihuishu.com/", "https://www.baike.com/",
        // 百科 / 开放目录 / 文档
        "https://zh.wikipedia.org/", "https://zh.wikibooks.org/", "https://zh.wikisource.org/",
        "https://www.wikidata.org/", "https://www.gnu.org/", "https://www.apache.org/",
        "https://www.python.org/", "https://docs.python.org/zh-cn/3/", "https://nodejs.org/",
        "https://getbootstrap.com/", "https://jquery.com/", "https://vuejs.org/",
        "https://react.dev/", "https://www.w3.org/", "https://www.rfc-editor.org/",
        // 英文内容 / 社区
        "https://github.com/", "https://stackoverflow.com/", "https://www.reddit.com/",
        "https://news.ycombinator.com/", "https://www.theverge.com/", "https://arstechnica.com/",
        "https://www.nature.com/", "https://www.bbc.com/", "https://www.reuters.com/",
        "https://medium.com/", "https://dev.to/", "https://www.khanacademy.org/",
        // 天气 / 工具类（用户示例站）
        "https://www.windy.com/", "https://www.accuweather.com/", "https://openstreetmap.org/",
        "https://www.archlinux.org/", "https://ubuntu.com/", "https://www.debian.org/"
    };

    public interface Callback {
        void onProgress(String msg, int done, int total);
        void onDone(int pages, int indexed);
    }

    public static class Job {
        public final List<String> seeds = new ArrayList<String>();
        /** 清单源：任意网页 / 纯文本 / sitemap，把里面的 http 链接全部抽出来当种子 */
        public final List<String> sources = new ArrayList<String>();
        public int maxPages = 40;
        public int maxDepth = 1;
        public int perHost = 8;
        public boolean discover = true;
        public volatile boolean cancel = false;
    }

    private static class Task {
        String url; int depth;
        Task(String u, int d) { url = u; depth = d; }
    }

    public static void run(Context c, Job job, Callback cb) {
        Queue<Task> q = new LinkedList<Task>();
        Set<String> seen = new HashSet<String>();
        java.util.Map<String, Integer> hostCount = new java.util.HashMap<String, Integer>();

        // 用户自己保存的站点 / 清单源永远带上
        for (Prefs.Entry e : Prefs.sources(c)) {
            if (e.url == null || e.url.length() == 0) continue;
            if (e.title != null && e.title.startsWith("清单")) job.sources.add(e.url);
            else job.seeds.add(e.url);
        }

        for (String s : job.seeds) {
            String u = normSeed(s);
            if (u != null && seen.add(u)) q.add(new Task(u, 0));
        }

        // 站点自发现：robots.txt / sitemap.xml / RSS 里的链接
        if (job.discover) {
            List<String> found = discoverLinks(job.seeds, 240);
            cb.onProgress("发现 " + found.size() + " 个站点内链接", 0, job.maxPages);
            for (String u : found) if (seen.add(u)) q.add(new Task(u, 0));
        }
        // 用户清单源：抓一个页面，把里面所有 http 链接当种子
        for (String src : job.sources) {
            List<String> found = fromSource(src, 300);
            cb.onProgress("清单源 " + src + " → " + found.size() + " 个网址", 0, job.maxPages);
            for (String u : found) if (seen.add(u)) q.add(new Task(u, 0));
        }

        int total = job.maxPages;
        int done = 0, indexed = 0;
        while (!q.isEmpty() && done < total && !job.cancel) {
            Task t = q.poll();
            String host = Index.hostOfCompat(t.url);
            Integer hc = hostCount.get(host);
            if (hc != null && hc >= job.perHost) continue;
            cb.onProgress("抓取 " + t.url, done, total);
            try {
                Net.Page p = Net.fetch(t.url, 8000);
                if (p == null || p.data == null || p.data.length == 0) { done++; continue; }
                String type = p.type == null ? "" : p.type.toLowerCase();
                if (type.length() > 0 && !type.contains("html") && !type.contains("text/plain")
                        && !type.contains("xml") && !type.contains("rss") && !type.contains("json")) {
                    done++; continue;
                }
                String html = decode(p.data, p.charset);
                String body = bodyText(html);
                if (body.length() < 20) body = Util.strip(html);
                if (body.length() > 60000) body = body.substring(0, 60000);
                Index.put(c, new Index.Doc(p.finalUrl, title(html), body,
                        metaDesc(html) + " " + keywords(html)));
                indexed++;
                hostCount.put(host, (hc == null ? 0 : hc) + 1);

                if (t.depth < job.maxDepth) {
                    for (String link : links(html, p.finalUrl)) {
                        if (seen.contains(link)) continue;
                        String lh = Index.hostOfCompat(link);
                        Integer lhc = hostCount.get(lh);
                        if (lhc != null && lhc >= job.perHost) continue;
                        if (q.size() > total * 3) continue;
                        seen.add(link);
                        q.add(new Task(link, t.depth + 1));
                    }
                }
            } catch (Exception e) {
                cb.onProgress("跳过 " + t.url + "（" + shortMsg(e) + "）", done, total);
            }
            done++;
        }
        cb.onDone(done, indexed);
    }

    /** 抓一个具体网页并解析成待索引文档 */
    public static Index.Doc fromUrl(String url) throws Exception {
        Net.Page p = Net.fetch(url, 15000);
        String html = decode(p.data, p.charset);
        String body = bodyText(html);
        if (body.length() < 20) body = Util.strip(html);
        return new Index.Doc(p.finalUrl, title(html),
                body.length() > 60000 ? body.substring(0, 60000) : body,
                metaDesc(html) + " " + keywords(html));
    }

    /* ---------------------- 链接发现（自己解析，不用搜索服务） ---------------------- */
    private static List<String> discoverLinks(List<String> seeds, int cap) {
        List<String> out = new ArrayList<String>();
        Set<String> got = new HashSet<String>();
        String[] tails = { "/robots.txt", "/sitemap.xml", "/sitemap_index.xml", "/rss", "/feed", "/rss.xml" };
        int seedLimit = Math.min(seeds.size(), 12);   // 只探前 12 个站，避免串行请求太久
        for (int si = 0; si < seedLimit; si++) {
            String seed = seeds.get(si);
            if (out.size() >= cap) break;
            String root;
            try {
                URL u = new URL(seed);
                root = u.getProtocol() + "://" + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "");
            } catch (Exception e) { continue; }
            for (String tail : tails) {
                if (out.size() >= cap) break;
                try {
                    Net.Page p = Net.fetch(root + tail, 5000);
                    String txt = decode(p.data, p.charset);
                    for (String u : extractUrls(txt, root)) {
                        if (got.add(u) && out.size() < cap && !isAsset(u)) out.add(u);
                    }
                } catch (Exception e) {}
            }
        }
        return out;
    }

    /** 用户给的清单源：把里面所有 http(s) 链接抽出来 */
    public static List<String> fromSource(String src, int cap) {
        List<String> out = new ArrayList<String>();
        Set<String> got = new HashSet<String>();
        try {
            String u = normSeed(src);
            Net.Page p = Net.fetch(u, 10000);
            String txt = decode(p.data, p.charset);
            for (String x : extractUrls(txt, p.finalUrl)) {
                if (got.add(x) && out.size() < cap && !isAsset(x)) out.add(x);
            }
        } catch (Exception e) {}
        return out;
    }

    private static List<String> extractUrls(String txt, String base) {
        List<String> out = new ArrayList<String>();
        Matcher mloc = Pattern.compile("(?is)<loc>\\s*([^<]+?)\\s*</loc>").matcher(txt);
        while (mloc.find() && out.size() < 400) out.add(abs(base, mloc.group(1)));
        Matcher murl = Pattern.compile("(?:https?://|//)[^\\s<>\"'\\\\)\\]]{4,300}").matcher(txt);
        while (murl.find() && out.size() < 600) {
            String x = murl.group().replaceAll("[.,;）】]+$", "");
            String a = abs(base, x);
            if (a != null) out.add(a);
        }
        return out;
    }
    private static String abs(String base, String x) {
        if (x == null) return null;
        x = x.trim().replace("&amp;", "&");
        if (x.startsWith("//")) x = "https:" + x;
        try {
            String u = new URL(new URL(base), x).toString();
            int h = u.indexOf('#'); if (h >= 0) u = u.substring(0, h);
            if (!u.startsWith("http://") && !u.startsWith("https://")) return null;
            return u;
        } catch (Exception e) { return null; }
    }
    private static boolean isAsset(String u) {
        return u.matches("(?i).*\\.(apk|zip|rar|7z|pdf|jpg|jpeg|png|gif|webp|mp4|mp3|exe|bin|css|js|woff2?|ttf|ico)(\\?.*)?$");
    }

    private static String shortMsg(Exception e) {
        String m = e.getMessage();
        if (m == null) return e.getClass().getSimpleName();
        return m.length() > 40 ? m.substring(0, 40) : m;
    }
    private static String normSeed(String s) {
        String t = s.trim();
        if (t.length() == 0) return null;
        if (!t.startsWith("http://") && !t.startsWith("https://")) t = "https://" + t;
        return t;
    }

    /* ---------------------------- 编码探测 ---------------------------- */
    private static String decode(byte[] b, String fromHeader) {
        String cs = fromHeader;
        String head = new String(b, 0, Math.min(b.length, 2048)).replace(" ", "");
        Matcher m = Pattern.compile("(?is)charset=[\"']?([a-z0-9\\-_]+)").matcher(head);
        String fromMeta = m.find() ? m.group(1) : null;
        if (cs == null || cs.length() == 0) cs = fromMeta;
        if (cs != null && (cs.toLowerCase().contains("utf-8") || cs.toLowerCase().contains("utf8")))
            return Util.decode(b);
        if (cs != null && (cs.toLowerCase().contains("gbk") || cs.toLowerCase().contains("gb2312") || cs.toLowerCase().contains("gb18030"))) {
            try { return new String(b, "GBK"); } catch (Exception e) { return new String(b); }
        }
        return Util.decode(b);
    }

    /* ---------------------------- HTML 解析 ---------------------------- */
    private static String title(String h) {
        Matcher m = Pattern.compile("(?is)<title[^>]*>(.*?)</title>").matcher(h);
        return m.find() ? Util.strip(m.group(1)).replaceAll("\\s+", " ") : "";
    }
    private static String metaDesc(String h) { return meta(h, "description"); }
    private static String keywords(String h) { return meta(h, "keywords"); }
    private static String meta(String h, String name) {
        Matcher m = Pattern.compile("(?is)<meta[^>]+name=[\"']?" + name + "[\"']?[^>]*content=[\"']([^\"']*)[\"']").matcher(h);
        Matcher m2 = Pattern.compile("(?is)<meta[^>]+content=[\"']([^\"']*)[\"'][^>]*name=[\"']?" + name + "[\"']?").matcher(h);
        if (m.find()) return Util.strip(m.group(1));
        if (m2.find()) return Util.strip(m2.group(1));
        return "";
    }
    private static String bodyText(String h) {
        String x = h.replaceAll("(?is)<script.*?</script>", " ")
                    .replaceAll("(?is)<style.*?</style>", " ")
                    .replaceAll("(?is)<noscript.*?</noscript>", " ")
                    .replaceAll("(?is)<!--.*?-->", " ");
        Matcher a = Pattern.compile("(?is)<(?:article|main)[^>]*>(.*?)</(?:article|main)>").matcher(x);
        if (a.find()) x = a.group(1);
        return Util.strip(x);
    }
    private static List<String> links(String html, String base) {
        List<String> out = new ArrayList<String>();
        Matcher m = Pattern.compile("(?is)<a[^>]+href\\s*=\\s*[\"']([^\"'#]+)").matcher(html);
        while (m.find() && out.size() < 120) {
            String u = m.group(1).trim();
            if (u.length() < 2) continue;
            String low = u.toLowerCase();
            if (low.startsWith("javascript:") || low.startsWith("mailto:") || low.startsWith("tel:")
                    || low.startsWith("data:")) continue;
            String a = abs(base, u);
            if (a == null || isAsset(a)) continue;
            out.add(a);
        }
        return out;
    }
}

