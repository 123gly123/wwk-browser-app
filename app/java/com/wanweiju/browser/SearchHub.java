
package com.wanweiju.browser;

import android.content.Context;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 检索总入口（0.17）。
 *
 * 用户 0.17 三条新指令：
 *  ①「别用维基了，改用作者搜索到的」→ 移除了独立的维基百科查询与专属词条卡。
 *     维基若被检索源搜到，就作为一条普通结果（标来源 wikipedia.org）出现在网页分区，
 *     不再单独查、不再单独做卡、不再「没取到」时给按钮。
 *  ②「搜索到的也不要胡说八道」→ 汇总 / 答案生成整条链路彻底删除，
 *     Out 里不再有 answer / citations，结果只有原始条目。
 *  ③「太慢 / 快一点」→ 同词 45 秒缓存、第三方单源 4.5s / 总闸 5s、
 *     两路 join 5.5s；本地索引命中已足够时跳过本轮抓站（毫秒级）。
 *
 * mode 0 纯自研 / 1 仅本地索引 / 2 仅第三方聚合 / 3 混合（默认）
 *
 * 诚实边界：mode 2/3 会把查询词发给设置里列出的第三方站点；取回的 HTML 自己解析、
 * 自己过滤、自己打分，不接受对方排序。所有条目都带来源，不生成任何新文本。
 */
public final class SearchHub {
    private SearchHub() {}

    public static class Item {
        public String title, url, snippet, source;
        public double score;
        public boolean local;              // true = 本机自研索引 / 自研抓取
        public boolean third;              // true = 来自第三方源
        public int kind;                   // OwnSearch.OFFICIAL / ARTICLE / VIDEO / QA / WEB
        public Item(String t, String u, String s, String src, boolean l) {
            title = t; url = u; snippet = s; source = src; local = l; kind = OwnSearch.WEB;
        }
    }
    public static class Out {
        public List<Item> items = new ArrayList<Item>();
        public List<Item> officials = new ArrayList<Item>();
        public int localDocs = 0;
        public int localHits = 0, webHits = 0, okSources = 0, triedSources = 0;
        public long ms = 0;
        public String mode = "", note = "";
        public boolean webOk = false;
        public int crawledSites = 0, indexed = 0;
        public int thirdOk = 0, thirdTried = 0, thirdHits = 0;
        /** 0.34 国外引擎（Chrome·Google / Edge·Bing） */
        public boolean foreignEnabled = false;
        public int foreignGroups = 0, foreignHits = 0;
        public String foreignNote = "";
        public final List<String> sourceNames = new ArrayList<String>();
        public final List<String> discovered = new ArrayList<String>();
        public int discoveredHosts = 0;
        /** 本次是否来自缓存（UI 只显示一个「缓存」标签，不编造内容） */
        public boolean cached = false;
        public boolean skippedCrawl = false;
    }

    public static Out query(Context c, String q, int mode) {
        // ① 同词短时缓存：重复搜 / 后退直接毫秒级
        SearchHub.Out hit = SearchCache.get(q, mode);
        if (hit != null) {
            SearchHub.Out o = cloneOut(hit);
            o.cached = true;
            o.ms = 0;
            return o;
        }

        Out out = new Out();
        long t0 = System.currentTimeMillis();
        out.mode = mode == 1 ? "本地自研索引（离线）"
                 : mode == 2 ? "第三方聚合（非自研）"
                 : mode == 3 ? "混合 · 自研 + 多第三方源"
                 : "万维局自研引擎（零第三方）";
        try {
            if (mode == 2) {
                Federate.Out f = Federate.query(c, q, Prefs.webSources(c));
                absorbThird(out, f);
                dedupSort(out, q);
            } else if (mode == 3) {
                // 两路并行：自研抓取/索引 与 第三方聚合互不等待（不再有第三路维基）
                final OwnSearch.Out[] holderOwn = new OwnSearch.Out[1];
                final Federate.Out[] holderFed = new Federate.Out[1];
                final Throwable[] err = new Throwable[1];
                // 0.19：混合模式里本地索引只查不抓。137 个站内页抓取又慢又常拉不到，
                // 之前还被「索引够了就跳过」当成主力，把第三方挤成补充 —— 正是
                // 截图「自建索引 90 篇 / 第三方 5 条」的根因。现在每轮都以第三方为主，
                // 本地 BM25 只并进已入库的条目；想抓新页用设置里的「扩充索引」。
                Thread a = new Thread(new Runnable() { public void run() {
                    try { holderOwn[0] = OwnSearch.query(c, q, false, Prefs.ownCrawlSites(c)); }
                    catch (Throwable e) { err[0] = e; }
                }}, "wwj-own");
                Thread b = new Thread(new Runnable() { public void run() {
                    try { holderFed[0] = Federate.query(c, q, Prefs.webSources(c)); }
                    catch (Throwable e) { err[0] = e; }
                }}, "wwj-fed");
                a.start(); b.start();
                join(a, 4500);
                join(b, 4500);

                if (holderOwn[0] != null) absorbOwn(out, holderOwn[0]);
                if (holderFed[0] != null) absorbThird(out, holderFed[0]);
                dedupSort(out, q);
                if (out.items.isEmpty() && out.officials.isEmpty() && err[0] != null)
                    out.note = "两路检索都没跑通：" + err[0].getMessage();
            } else {
                OwnSearch.Out own = OwnSearch.query(c, q, mode == 0, Prefs.ownCrawlSites(c));
                absorbOwn(out, own);
            }
            if (out.items.isEmpty() && out.officials.isEmpty() && out.note.length() == 0)
                out.note = "没找到相关结果，换个词，或点「扩充索引 / 网址大全」加网址";
        } catch (Throwable e) {
            out.items.clear();
            out.note = "检索没跑通：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        out.ms = System.currentTimeMillis() - t0;
        SearchCache.put(q, mode, out);
        return out;
    }

    private static void join(Thread t, long ms) {
        try { t.join(ms); } catch (InterruptedException ignore) {}
    }

    /** 缓存读出时做一份浅拷贝，避免 UI 改动污染缓存对象 */
    private static Out cloneOut(Out s) {
        Out o = new Out();
        o.items = new ArrayList<Item>(s.items);
        o.officials = new ArrayList<Item>(s.officials);
        o.localDocs = s.localDocs; o.localHits = s.localHits; o.webHits = s.webHits;
        o.okSources = s.okSources; o.triedSources = s.triedSources;
        o.mode = s.mode; o.note = s.note; o.webOk = s.webOk;
        o.crawledSites = s.crawledSites; o.indexed = s.indexed;
        o.thirdOk = s.thirdOk; o.thirdTried = s.thirdTried; o.thirdHits = s.thirdHits;
        o.sourceNames.addAll(s.sourceNames);
        o.discovered.addAll(s.discovered);
        o.discoveredHosts = s.discoveredHosts;
        o.skippedCrawl = s.skippedCrawl;
        return o;
    }

    private static void absorbOwn(Out out, OwnSearch.Out own) {
        out.localDocs = own.localDocs;
        out.localHits = own.items.size();
        out.webHits = own.indexed;
        out.crawledSites = own.crawledSites;
        out.indexed = own.indexed;
        out.webOk = own.fresh;
        out.skippedCrawl = own.skippedCrawl;
        if (own.note.length() > 0 && out.note.length() == 0) out.note = own.note;
        for (OwnSearch.Item x : own.officials) {
            Item it = new Item(x.title, x.url, x.snippet, x.source, true);
            it.score = x.score; it.kind = OwnSearch.OFFICIAL;
            out.officials.add(it);
        }
        for (OwnSearch.Item x : own.items) {
            Item it = new Item(x.title, x.url, x.snippet, x.source, x.local);
            it.score = x.score; it.kind = x.kind;
            out.items.add(it);
        }
    }

    private static void absorbThird(Out out, Federate.Out f) {
        out.thirdOk = f.sourcesOk;
        out.thirdTried = f.sourcesTried;
        out.thirdHits = f.items.size();
        out.foreignEnabled = f.foreignEnabled;
        out.foreignGroups = f.foreignGroups;
        out.foreignHits = f.foreignHits;
        out.foreignNote = f.foreignNote;
        out.okSources = f.sourcesOk;
        out.triedSources = f.sourcesTried;
        out.sourceNames.addAll(f.sourceNames);
        out.discovered.addAll(f.discovered);
        out.discoveredHosts = f.discoveredHosts;
        if (f.note.length() > 0)
            out.note = out.note.length() == 0 ? f.note : out.note + "\n" + f.note;
        for (WebSearch.Item x : f.items) {
            Item it = new Item(x.title, x.url, x.snippet, x.source, false);
            it.score = x.score;
            it.third = true;
            it.kind = guessKind(x.url, x.title);
            out.items.add(it);
        }
    }

    /** 按 URL 特征给第三方结果分到文章 / 视频 / 问答 / 网页，分区才有内容 */
    public static int guessKind(String url, String title) {
        String u = (url == null ? "" : url.toLowerCase(Locale.US));
        String t = (title == null ? "" : title.toLowerCase(Locale.US));
        if (u.contains("bilibili.com") || u.contains("douyin.com") || u.contains("youtube.com")
            || u.contains("youku.com") || u.contains("iqiyi.com") || u.contains("ixigua.com")
            || u.contains("v.qq.com") || u.contains("mgtv.com") || u.contains("acfun.cn")
            || u.contains("kuaishou.com") || u.contains("haokan.baidu.com") || t.contains("视频"))
            return OwnSearch.VIDEO;
        if (u.contains("zhihu.com/question") || u.contains("zhidao.baidu.com")
            || u.contains("wenda.so.com") || u.contains("wenwen.sogou.com")
            || u.contains("stackoverflow.com") || u.contains("segmentfault.com/q")
            || u.contains("quora.com") || u.contains("stackexchange.com")
            || u.contains("tieba.baidu.com") || u.contains("v2ex.com") || t.contains("问答"))
            return OwnSearch.QA;
        if (u.contains("baike.") || u.contains("wikipedia.org") || u.contains("xueshu.baidu.com")
            || u.contains("github.com") || u.contains("gitee.com") || u.contains("mozilla.org")
            || u.contains("w3.org") || u.contains("rfc-editor") || u.contains("arxiv.org"))
            return OwnSearch.WEB;
        return OwnSearch.ARTICLE;
    }

    private static void dedupSort(final Out out, final String q) {
        final String core = Query.core(q);
        Set<String> seen = new HashSet<String>();
        List<Item> keep = new ArrayList<Item>();
        for (Item it : out.items) {
            if (it.url == null || !it.url.startsWith("http")) continue;
            // 0.17：所有条目（含本地索引）都过相关性，杜绝「彩虹 → 甲骨文」
            if (!Query.relevantFor(q, core, it.title, it.snippet, it.url)) continue;
            String k = OwnSearch.canon(it.url);
            if (k.length() == 0 || !seen.add(k)) continue;
            keep.add(it);
        }
        final String ql = q.toLowerCase(Locale.US).trim();
        for (Item it : keep) {
            double s = it.score;
            if (it.local) s *= 1.12;
            String t = (it.title == null ? "" : it.title.toLowerCase(Locale.US));
            if (t.contains(ql)) s += 8;
            s += Query.boost(core, it.title);
            it.score = s;
        }
        java.util.Collections.sort(keep, new Comparator<Item>() {
            public int compare(Item a, Item b) { return Double.compare(b.score, a.score); }
        });
        if (keep.size() > 600) keep = new ArrayList<Item>(keep.subList(0, 600));
        out.items = keep;
    }
}

