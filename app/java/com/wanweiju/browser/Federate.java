
package com.wanweiju.browser;

import android.content.Context;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.14 覆盖扩容层 —— 采用 QQ 浏览器 / 元宝搜索的思路，但边界写清楚。
 *
 * QQ 浏览器思路：多引擎并行取回、结果分区、官网卡、每条标来源、可切默认引擎。
 *   → 这里 16 个第三方源并发取回，HTML 由 WebSearch 自己解析，自己去重、
 *     自己过滤广告、自己打分；每个源成败都统计出来，设置里可逐行改。
 *
 * 0.17：用户明确「搜索到的也不要胡说八道用汇总到的」——
 *   汇总 / 答案生成整条链路已删除，不做任何句子拼接、不搬运摘要当答案。
 *
 * 「从第三方抓取更多的第三方」：二级发现 expand()。
 *   拿到第三方结果链接 → 自己抓这些页面 → 自己抽里面的外链 →
 *   按域名去重 / 配额 → 得到「更多第三方站点」候选 → 交给 Crawler 入本机索引。
 *   即：第三方结果 → 更多第三方站点 → 本地自研索引，越用覆盖越广。
 *
 * 诚实边界：这些源会把查询词发给对应站点；取不取得到取决于对方是否限流/改版。
 * 本地自研索引（OwnSearch）始终并行在跑，第三方全挂也不会白屏。
 */
public final class Federate {
    private Federate() {}

    public static final class Out {
        public final List<WebSearch.Item> items = new ArrayList<WebSearch.Item>();
        public final List<String> sourceNames = new ArrayList<String>();
        /** 二级发现到的更多第三方站点 URL */
        public final List<String> discovered = new ArrayList<String>();
        public int discoveredHosts = 0;
        public int sourcesOk = 0, sourcesTried = 0;
        /** 0.34 国外引擎（Chrome·Google / Edge·Bing） */
        public boolean foreignEnabled = false;
        public int foreignGroups = 0, foreignHits = 0;
        public String foreignNote = "";
        public String note = "";
    }

    private static final Pattern HREF = Pattern.compile(
        "(?is)<a[^>]+href=[\"'](https?://[^\"']+)[\"'][^>]*>(.*?)</a>");
    private static final Pattern SENT = Pattern.compile(
        "[^。！？；!?;\\n]{12,150}[。！？；!?;]?");
    private static final String[] SKIP_HOST = {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "baidu.com",
        "bing.com", "sogou.com", "so.com", "google.com", "duckduckgo.com", "mojeek.com",
        "brave.com", "ecosia.org", "startpage.com", "yandex.com", "zhihu.com", "bilibili.com",
        "csdn.net", "juejin.cn", "w3.org", "microsoft.com", "apple.com", "adobe.com",
        "facebook.com", "twitter.com", "instagram.com", "youtube.com", "tiktok.com",
        "weibo.com", "qq.com", "weixin.qq.com", "github.com", "gitee.com"
    };
    private static final String[] SKIP_EXT = {
        ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico", ".css", ".js",
        ".woff", ".woff2", ".ttf", ".mp4", ".mp3", ".zip", ".apk", ".pdf"
    };

    /** 并行取多个第三方源 → 自解析 → 生成抽取式答案卡与来源清单 */
    public static Out query(Context c, final String q, List<String> sources) {
        Out out = new Out();
        List<String> srcs = new ArrayList<String>();
        if (sources != null) for (String s : sources)
            if (s != null && s.trim().length() > 0) srcs.add(s.trim());
        if (srcs.isEmpty()) for (String s : WebSearch.DEFAULT_SOURCES) srcs.add(s);
        // 0.20：能连上的海外源自动启用。探测完全后台跑，本轮只用上次缓存结果；
        // 连不上的一个都不进并发，绝不拖慢国内源。用户说 Chrome/Edge 在国内也能打开，
        // 那就让 App 自己判断，不再一刀切。
        if (Prefs.autoOverseas(c)) {
            SourceProbe.kick();
            for (String s : SourceProbe.available()) if (!srcs.contains(s)) srcs.add(s);
        }
        // 0.34：按版本需求调整（注释已中性化，不收录对话原文）
        // 不是 UA、不是交给外部浏览器，是把 Chrome 默认的 Google、Edge 默认的 Bing
        // 作为检索源并进本轮。只在判定为国外场景时追加，国内中文查询一个都不加，
        // 不重演 0.19「海外源占并发拖慢国内结果」。
        final boolean[] grp = SourceProbe.availableForeign();
        final int fm = Prefs.foreignSearchMode(c);
        final boolean systemZh = LocaleKit.isZh();
        if (ForeignSearch.shouldEnable(q, ForeignSearch.currentUrl(), fm,
                                       systemZh, grp[0], grp[1])) {
            int before = srcs.size();
            for (String s : ForeignSearch.sources()) if (!srcs.contains(s)) srcs.add(s);
            out.foreignEnabled = true;
            out.foreignGroups = ForeignSearch.groupCount();
            out.foreignNote = ForeignSearch.note(fm, systemZh, grp[0], grp[1], q);
        } else {
            out.foreignNote = ForeignSearch.note(fm, systemZh, grp[0], grp[1], q);
        }
        // 0.21：长尾源轮转取样（每个词稳定拿 16 个，不同词逐步覆盖全部 112 个）。
        // 它们是「有的条目就没有」的补齐层：冷门词、型号、人名、专业词条。
        final List<String> bg = new ArrayList<String>();
        if (Prefs.moreSources(c)) {
            for (String s : WebSearch.rotateLongtail(q, 16)) if (!srcs.contains(s)) srcs.add(s);
            for (String s : WebSearch.LONGTAIL_SOURCES) if (!srcs.contains(s)) bg.add(s);
        }
        out.sourcesTried = srcs.size();
        for (String s : srcs) {
            String n = sourceName(s);
            if (!out.sourceNames.contains(n)) out.sourceNames.add(n);
        }

        WebSearch.Out w = WebSearch.query(q, srcs);
        // 0.21：主轮返回后再起长尾全量后台跑，写进 LATE 槽位给下一轮吃。
        // 放在 query() 之后，槽位已建好，不会和 prior 抢占。
        if (!bg.isEmpty()) {
            final String bq = q;
            new Thread(new Runnable() { public void run() { WebSearch.background(bq, bg); } },
                       "wwj-longtail").start();
        }
        out.sourcesOk = w.okSources;
        out.items.addAll(w.items);
        // 0.34：统计这两组实际贡献了多少条（按 source 名，不编数字）
        for (WebSearch.Item x : w.items) {
            if (ForeignSearch.CHROME_NAME.equals(x.source)
                    || ForeignSearch.EDGE_NAME.equals(x.source)) out.foreignHits++;
        }
        // 0.16：用户明确「没让作者做汇总」——不再生成抽取式答案卡，
        // 结果就是一条条带来源的网页，不拼句子、不搬运摘要当答案。
        if (out.items.isEmpty())
            out.note = w.note;
        else
            out.note = "按核心词「" + Query.core(q) + "」检索：以第三方源为主，"
                    + out.sourcesOk + "/" + out.sourcesTried + " 个可用，相关结果 "
                    + out.items.size() + " 条（已过滤拆字 / 广告 / 不相关条目；本地索引仅作补充）。"
                    + (bg.isEmpty() ? "" : " · 长尾 " + bg.size() + " 源后台补齐中，再搜一次会更全");
        return out;
    }

    private static String sourceName(String tpl) {
        String dn = ForeignSearch.displayName(tpl);
        if (dn.length() > 0) return dn;
        String h = Index.hostOfCompat(tpl.replace("{q}", "x"));
        if (h.length() == 0) return "自定义源";
        return h.replaceFirst("^www\\.", "").replaceFirst("^cn\\.", "");
    }

    // 0.17：按版本需求调整（注释已中性化，不收录对话原文）

    /* ==================== 从第三方抓取更多的第三方 ==================== */

    /**
     * 二级发现：抓 seedUrls 里的页面 → 抽外链 → 按域名去重 / 配额 →
     * 返回「更多第三方站点」候选。调用方再交给 Crawler 写进本机索引。
     * 不递归无限展开：每轮最多 maxPages 个页面、每域名最多 3 条、总闸 6 秒。
     */
    public static List<String> expand(List<String> seedUrls, int maxPages, int maxHosts) {
        final List<String> seeds = new ArrayList<String>();
        Set<String> seenSeed = new HashSet<String>();
        for (String u : seedUrls) {
            if (u == null || !u.startsWith("http")) continue;
            String k = OwnSearch.canon(u);
            if (k.length() == 0 || !seenSeed.add(k)) continue;
            seeds.add(u);
            if (seeds.size() >= maxPages) break;
        }
        final List<String> found = Collections.synchronizedList(new ArrayList<String>());
        final CountDownLatch latch = new CountDownLatch(seeds.size());
        for (int i = 0; i < seeds.size(); i++) {
            final String u = seeds.get(i);
            new Thread(new Runnable() {
                public void run() {
                    try {
                        String html = Net.getText(u);
                        Matcher m = HREF.matcher(html);
                        int take = 0;
                        while (m.find() && take < 24) {
                            String link = m.group(1).trim();
                            if (!link.startsWith("http")) continue;
                            String clean = Dns.cleanUrl(link);
                            if (clean != null) link = clean;
                            if (badLink(link)) continue;
                            found.add(link);
                            take++;
                        }
                    } catch (Throwable ignore) {}
                    finally { latch.countDown(); }
                }
            }, "wwj-fed-expand").start();
        }
        try { latch.await(6, TimeUnit.SECONDS); } catch (InterruptedException ignore) {}

        // 按 host 去重 + 配额，得到「更多第三方站点」
        Map<String, Integer> hostCount = new LinkedHashMap<String, Integer>();
        Set<String> seenUrl = new HashSet<String>();
        List<String> out = new ArrayList<String>();
        List<String> all;
        synchronized (found) { all = new ArrayList<String>(found); }
        for (String u : all) {
            String h = Index.hostOfCompat(u);
            if (h.length() == 0) continue;
            Integer c = hostCount.get(h);
            if (c != null && c.intValue() >= 3) continue;
            if (hostCount.size() >= maxHosts && c == null) continue;
            String k = OwnSearch.canon(u);
            if (!seenUrl.add(k)) continue;
            hostCount.put(h, Integer.valueOf(c == null ? 1 : c.intValue() + 1));
            out.add(u);
            if (out.size() >= maxHosts * 3) break;
        }
        return out;
    }

    private static boolean badLink(String u) {
        String l = u.toLowerCase(Locale.US);
        String h = Index.hostOfCompat(u);
        for (String s : SKIP_HOST) if (h.equals(s) || h.endsWith("." + s)) return true;
        int q = l.indexOf('?'); if (q > 0) l = l.substring(0, q);
        for (String e : SKIP_EXT) if (l.endsWith(e)) return true;
        if (l.contains("/search") || l.contains("/login") || l.contains("/signin")
            || l.contains("/account") || l.contains("/preferences")) return true;
        if (Guard.isAdResult("", u, "")) return true;
        return u.length() > 400;
    }

    /** 二级发现发现的独立域名数，用于 UI 统计 */
    public static int hostCount(List<String> urls) {
        Set<String> s = new HashSet<String>();
        for (String u : urls) {
            String h = Index.hostOfCompat(u);
            if (h.length() > 0) s.add(h);
        }
        return s.size();
    }
}

