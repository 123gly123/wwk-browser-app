
package com.wanweiju.browser;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 自研全网检索的「素材层」。
 *
 * 说明白：这一层只负责把「公开网页索引页」当成一份 HTML 素材取回来，
 * 然后用自己写的解析器抽出标题 / 链接 / 摘要；去重、清洗、打分、排序、展示
 * 全部由本 App 自己完成（打分在 Index.rankWeb，合并在 SearchHub）。
 * 它不是把搜索外包给谁，也不调用任何搜索 API / 聚合接口 —— 和抓取普通网页
 * 走的是同一套 Net.fetch。设置里可以一键关掉，或改成作者自己的 {q} 模板。
 */
public final class WebSearch {
    private WebSearch() {}

    /**
     * 0.21 内置第三方素材源模板（{q} 为查询词占位），6 → 16 → 24 → 42 → 172 个。
     * 用户明确要求「调用第三方增加覆盖面积」，所以默认全部并发取回；
     * 每个都是普通 HTML 页面，取回来后**自己解析**标题/链接/摘要、
     * 自己去重、自己过滤广告、自己打分排序，不接受对方的排序。
     * 任何一个失败都不影响其它源；设置里可逐行改、可全删空。
     */
    /** 0.21 主轮素材源 60 个：每轮必跑，综合 + 高频垂直，全部国内可达。 */
    public static final String[] DEFAULT_SOURCES = {
        "https://www.baidu.com/s?wd={q}&rn=50",
        "https://www.baidu.com/s?wd={q}&rn=50&pn=50",
        "https://www.baidu.com/s?wd={q}&rn=50&pn=100",
        "https://m.baidu.com/s?word={q}",
        "https://cn.bing.com/search?q={q}&ensearch=0&count=50",
        "https://cn.bing.com/search?q={q}&count=50&first=51",
        "https://cn.bing.com/search?q={q}&count=50&first=101",
        "https://www.bing.com/search?q={q}&count=50",
        "https://www.sogou.com/web?query={q}&num=50",
        "https://www.sogou.com/web?query={q}&page=2",
        "https://www.so.com/s?q={q}&pn=1",
        "https://www.so.com/s?q={q}&pn=2",
        "https://m.sm.cn/s?q={q}",
        "https://quark.sm.cn/s?q={q}",
        "https://so.toutiao.com/search?keyword={q}",
        "https://www.toutiao.com/search/?keyword={q}",
        "https://www.baidu.com/s?wd={q}&rn=50&pn=150",
        "https://www.so.com/s?q={q}&pn=3",
        "https://baike.baidu.com/item/{q}",
        "https://baike.baidu.com/search?word={q}",
        "https://baike.sogou.com/Search.e?sp=S{q}",
        "https://baike.so.com/doc/search?word={q}",
        "https://www.baike.com/wikiid/{q}",
        "https://wiki.mbalib.com/wiki/{q}",
        "https://zh.moegirl.org.cn/{q}",
        "https://zhidao.baidu.com/search?word={q}",
        "https://wenwen.sogou.com/s/?w={q}",
        "https://wenda.so.com/search?q={q}",
        "https://www.zhihu.com/search?type=content&q={q}",
        "https://www.zhihu.com/search?type=question&q={q}",
        "https://tieba.baidu.com/f/search/res?ie=utf-8&qw={q}",
        "https://www.v2ex.com/search?q={q}",
        "https://www.guokr.com/search/?q={q}",
        "https://www.douban.com/search?q={q}",
        "https://so.csdn.net/so/search?q={q}",
        "https://juejin.cn/search?query={q}",
        "https://www.cnblogs.com/search?q={q}",
        "https://www.51cto.com/search?keywords={q}",
        "https://www.infoq.cn/search?query={q}",
        "https://segmentfault.com/search?q={q}",
        "https://www.oschina.net/search?q={q}",
        "https://www.jianshu.com/search?q={q}",
        "https://github.com/search?q={q}&type=repositories",
        "https://search.gitee.com/?q={q}",
        "https://gitcode.com/search?q={q}",
        "https://developer.mozilla.org/zh-CN/search?q={q}",
        "https://search.bilibili.com/all?keyword={q}",
        "https://www.bilibili.com/search?keyword={q}",
        "https://www.douyin.com/search/{q}",
        "https://www.xiaohongshu.com/search_result?keyword={q}",
        "https://s.weibo.com/weibo?q={q}",
        "https://www.ithome.com/search?keyword={q}",
        "https://www.acfun.cn/search?keyword={q}",
        "https://haokan.baidu.com/search?query={q}",
        "https://36kr.com/search/articles/{q}",
        "https://sspai.com/search?keyword={q}",
        "https://www.qbitai.com/?s={q}",
        "https://www.jiqizhixin.com/search?q={q}",
        "https://www.thepaper.cn/searchResult?keyWord={q}",
        "https://search.smzdm.com/?c=home&s={q}"
    };

    /** 0.21 长尾素材源 112 个：按查询轮转取样 + 后台全量跑写 LATE。
     * 学术 / 电商 / 招聘 / 政府 / 设计 / 游戏 / 汽车 / 医疗 / 金融…
     * 这些是「有的条目就没有」的补齐层：冷门词、型号、人名、专业词条靠它们。 */
    public static final String[] LONGTAIL_SOURCES = {
        "https://www.baidu.com/s?wd={q}&rn=50&pn=200",
        "https://www.sogou.com/web?query={q}&page=3",
        "https://www.sogou.com/web?query={q}&page=4",
        "https://cn.bing.com/search?q={q}&count=50&first=151",
        "https://www.so.com/s?q={q}&pn=4",
        "https://www.toutiao.com/search/?keyword={q}&offset=20",
        "https://m.baidu.com/s?word={q}&pn=50",
        "https://www.baidu.com/s?wd={q}&rn=50&tn=baidurt",
        "https://xueshu.baidu.com/s?wd={q}",
        "https://www.wanfangdata.com.cn/search/searchList.do?searchType=all&keyword={q}",
        "https://kns.cnki.net/kns8s/defaultresult/index?kw={q}",
        "http://qikan.cqvip.com/Qikan/Search/Index?key={q}",
        "https://www.docin.com/search?key={q}",
        "https://www.doc88.com/search.html?keyword={q}",
        "https://wenku.baidu.com/search?word={q}",
        "https://readpaper.com/search?q={q}",
        "https://www.cnki.net/search/?q={q}",
        "https://www.exam8.com/search?keyword={q}",
        "https://www.csdn.net/search?q={q}",
        "https://cloud.tencent.com/developer/search?q={q}",
        "https://developer.aliyun.com/search?q={q}",
        "https://bbs.huaweicloud.com/search?q={q}",
        "https://www.runoob.com/?s={q}",
        "https://www.w3school.com.cn/search.asp?q={q}",
        "https://juejin.cn/search?query={q}&type=article",
        "https://www.oschina.net/search?q={q}&type=news",
        "https://www.leiphone.com/search?s={q}",
        "https://www.cnbeta.com.tw/search?q={q}",
        "https://www.solidot.org/search?q={q}",
        "https://www.ithome.com/search?keyword={q}&page=2",
        "https://www.ixigua.com/search/{q}",
        "https://so.youku.com/search?q={q}",
        "https://so.iqiyi.com/so/q_{q}",
        "https://v.qq.com/x/search/?q={q}",
        "https://www.mgtv.com/so/{q}",
        "https://www.kuaishou.com/search/video?searchKey={q}",
        "https://music.163.com/search/?s={q}",
        "https://y.qq.com/n/ryqq/search?w={q}",
        "https://www.kugou.com/yy/html/search.html?searchKeyWord={q}",
        "https://www.ximalaya.com/search/{q}",
        "https://www.qingting.fm/search/{q}",
        "https://www.bilibili.com/search?keyword={q}&page=2",
        "https://www.huxiu.com/search.html?q={q}",
        "https://www.jiemian.com/search.html?keyword={q}",
        "https://search.sina.com.cn/?q={q}",
        "https://search.sohu.com/?keyword={q}",
        "https://news.163.com/search?keyword={q}",
        "https://news.qq.com/search?query={q}",
        "http://search.people.cn/s?keyword={q}",
        "https://search.cctv.com/search.php?qtext={q}",
        "https://sou.chinanews.com.cn/search.do?q={q}",
        "https://www.tmtpost.com/search?keyword={q}",
        "https://www.pingwest.com/search?q={q}",
        "https://www.mydrivers.com/search?word={q}",
        "https://www.gamersky.com/search/?q={q}",
        "https://www.3dmgame.com/search/?keyword={q}",
        "https://s.taobao.com/search?q={q}",
        "https://search.jd.com/Search?keyword={q}",
        "https://mobile.yangkeduo.com/search_result.html?search_key={q}",
        "https://search.suning.com/{q}/",
        "https://www.goofish.com/search?q={q}",
        "https://www.dianping.com/search/keyword/2/0_{q}",
        "https://you.ctrip.com/searchsite/all?query={q}",
        "https://www.mafengwo.cn/search/q.php?q={q}",
        "https://www.xiachufang.com/search/?keyword={q}",
        "https://www.douguo.com/search/recipe/{q}",
        "https://s.manmanbuy.com/default.aspx?key={q}",
        "https://www.douban.com/search?q={q}&cat=1001",
        "https://www.zhipin.com/web/geek/job?query={q}",
        "https://www.lagou.com/wn/jobs?kd={q}",
        "https://www.liepin.com/zhaopin/?key={q}",
        "https://sou.zhaopin.com/?kw={q}",
        "https://www.tianyancha.com/search?key={q}",
        "https://www.qcc.com/web/search?key={q}",
        "https://aiqicha.baidu.com/s?q={q}",
        "https://maimai.cn/search?query={q}",
        "http://sousuo.www.gov.cn/sousuo/search.shtml?searchWord={q}",
        "https://www.weather.com.cn/search/?q={q}",
        "http://www.nmc.cn/publish/search.html?q={q}",
        "https://www.miit.gov.cn/search/index.html?q={q}",
        "https://std.samr.gov.cn/gb/search/gbQueryPage?searchText={q}",
        "http://www.stats.gov.cn/search/?q={q}",
        "https://www.zcool.com.cn/search/content?word={q}",
        "https://www.ui.cn/search.html?keyword={q}",
        "https://huaban.com/search?q={q}",
        "https://www.iconfont.cn/search/index?searchType=icon&q={q}",
        "https://www.58pic.com/tupian/{q}.html",
        "https://ibaotu.com/tupian/{q}.html",
        "https://www.taptap.cn/search/{q}",
        "https://bbs.nga.cn/search.php?keyword={q}",
        "https://www.gcores.com/search?q={q}",
        "https://bgm.tv/search/{q}",
        "https://store.steampowered.com/search/?term={q}",
        "https://www.gcores.com/search?q={q}&type=article",
        "https://sou.autohome.com.cn/zonghe?q={q}",
        "https://www.dongchedi.com/search?keyword={q}",
        "https://ks.pconline.com.cn/?q={q}",
        "https://detail.zol.com.cn/index.php?keyword={q}",
        "https://www.it168.com/search/?q={q}",
        "https://www.antutu.com/search.htm?keyword={q}",
        "https://jiankang.baidu.com/search?word={q}",
        "https://www.chunyuyisheng.com/search?q={q}",
        "https://www.haodf.com/search?kw={q}",
        "https://baike.qq.com/search?word={q}",
        "https://www.eol.cn/search/?q={q}",
        "https://www.fenbi.com/search?q={q}",
        "https://so.eastmoney.com/web/s?keyword={q}",
        "https://xueqiu.com/k?q={q}",
        "https://so.hexun.com/search?keyword={q}",
        "https://www.lianjia.com/search?keyword={q}",
        "https://www.anjuke.com/search?kw={q}",
        "https://www.ke.com/search?keyword={q}"
    };

    /** 全部内置源（主轮 + 长尾），设置页显示与「恢复默认」用 */
    public static String[] allSources() {
        String[] r = new String[DEFAULT_SOURCES.length + LONGTAIL_SOURCES.length];
        System.arraycopy(DEFAULT_SOURCES, 0, r, 0, DEFAULT_SOURCES.length);
        System.arraycopy(LONGTAIL_SOURCES, 0, r, DEFAULT_SOURCES.length, LONGTAIL_SOURCES.length);
        return r;
    }

    /** 按查询词稳定轮转取 n 个长尾源：同一个词总拿到同一组，不同词逐步覆盖全部长尾 */
    public static List<String> rotateLongtail(String q, int n) {
        List<String> r = new ArrayList<String>();
        int len = LONGTAIL_SOURCES.length;
        if (len == 0) return r;
        int h = (q == null ? 0 : q.hashCode());
        int start = Math.abs(h % len);
        for (int i = 0; i < len && r.size() < n; i++)
            r.add(LONGTAIL_SOURCES[(start + i) % len]);
        return r;
    }

    /**
     * 0.19：海外源**默认不启用**（国内多数网络访问不了，0.18 把它们排进默认表是错的）。
     * 设置里点「追加海外源」才会写进用户源列表；追加后仍与国内源并发，
     * 连不上就跳过，不拖累国内结果。
     */
    public static final String[] OVERSEAS_SOURCES = {
        "https://www.google.com/search?q={q}&num=50",
        "https://html.duckduckgo.com/html/?q={q}",
        "https://lite.duckduckgo.com/lite/?q={q}",
        "https://www.mojeek.com/search?q={q}",
        "https://search.brave.com/search?q={q}",
        "https://www.ecosia.org/search?q={q}",
        "https://www.startpage.com/sp/search?query={q}",
        "https://yandex.com/search/?text={q}",
        "https://search.yahoo.com/search?p={q}",
        "https://www.qwant.com/?q={q}",
        "https://stackoverflow.com/search?q={q}"
    };

    /** 判断一个源模板是否属于「国内常不可达」组（错误页提示 / 迁移重置用） */
    public static boolean isOverseas(String tpl) {
        if (tpl == null) return false;
        for (String s : OVERSEAS_SOURCES) if (s.equals(tpl.trim())) return true;
        String l = tpl.toLowerCase(java.util.Locale.US);
        return l.contains("google.com/search") || l.contains("yandex.com/search")
            || l.contains("startpage.com") || l.contains("ecosia.org/search")
            || l.contains("qwant.com") || l.contains("search.brave.com")
            || l.contains("duckduckgo.com") || l.contains("mojeek.com/search")
            || l.contains("search.yahoo.com");
    }

    public static class Item {
        public String title, url, snippet, source;
        public double score;
        public Item(String t, String u, String s, String src) {
            title = t == null ? "" : t; url = u == null ? "" : u;
            snippet = s == null ? "" : s; source = src == null ? "" : src;
        }
    }
    public static class Out {
        public List<Item> items = new ArrayList<Item>();
        public int okSources = 0, triedSources = 0;
        public String note = "";
        public boolean early = false;   // 0.20：达到早停条件先返回，慢源后台继续
    }

    /**
     * 0.20：慢源迟到结果回填。早停后仍在跑的线程把结果写这里，
     * 下次同词检索先合并进来 —— 既不丢结果，也不让本轮等最慢的那个。
     */
    private static final java.util.Map<String, List<Item>> LATE =
        java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, List<Item>>(16, 0.75f, true) {
                private static final long serialVersionUID = 1L;
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, List<Item>> e) {
                    return size() > 24;
                }
            });
    public static int lateSize() { return LATE.size(); }
    public static void clearLate() { LATE.clear(); }

    /** 0.21：172 源不能每个起一条线程。固定 24 条 daemon 线程跑队列，
     *  早停后剩余任务继续把结果写进 LATE，不阻塞调用方也不炸内存。 */
    private static final java.util.concurrent.ThreadFactory DAEMON =
        new java.util.concurrent.ThreadFactory() {
            private final java.util.concurrent.atomic.AtomicInteger n =
                new java.util.concurrent.atomic.AtomicInteger(1);
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "wwj-src-" + n.getAndIncrement());
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            }
        };

    /**
     * 0.20 并行取多个素材页：**分级早停**。
     * 单源 3.2s、总闸 4.2s；只要「≥12 个源已回且过了 2.4s」就先收割返回，
     * 剩余线程继续把结果写进 LATE 供下轮合并。感知从「等满 6 秒」变成 2~3 秒。
     */
    /**
     * 0.21：长尾源全量后台跑。不占本轮等待时间，结果写进 LATE 槽位，
     * 下一次同词检索（或用户点「继续找更多」后重搜）自动合并 —— 越搜越全。
     * 必须在 query() 建好槽位之后调用，否则会被 remove 当成 prior 吃掉也没关系（同样是合并）。
     */
    public static void background(final String q, final List<String> srcs) {
        if (srcs == null || srcs.isEmpty()) return;
        final String term = Query.core(q);
        final String key = term.toLowerCase(Locale.US);
        final java.util.concurrent.ExecutorService pool =
            java.util.concurrent.Executors.newFixedThreadPool(8, DAEMON);
        for (final String tpl : srcs) {
            pool.submit(new Runnable() {
                public void run() {
                    try {
                        String u = tpl.replace("{q}", URLEncoder.encode(term, "UTF-8"));
                        Net.Page p = Net.fetch(u, 3200);
                        List<Item> got = parse(Util.decode(p.data), p.finalUrl, sourceName(tpl));
                        if (got.isEmpty()) return;
                        List<Item> slot;
                        synchronized (LATE) {
                            slot = LATE.get(key);
                            if (slot == null) {
                                slot = Collections.synchronizedList(new ArrayList<Item>());
                                LATE.put(key, slot);
                            }
                        }
                        synchronized (slot) { slot.addAll(got); }
                    } catch (Throwable ignore) {}
                }
            });
        }
        pool.shutdown();
    }

    /** 当前某词攒了多少条迟到结果（UI「继续找更多」显示用） */
    public static int lateCount(String q) {
        String key = Query.core(q).toLowerCase(Locale.US);
        List<Item> s = LATE.get(key);
        if (s == null) return 0;
        synchronized (s) { return s.size(); }
    }

    public static Out query(final String q, final List<String> sources) {
        // 0.16：中文长句先提核心词，避免「为什么会出现彩虹」被拆成「为」→ 甲骨文词条
        final String term = Query.core(q);
        final Out out = new Out();
        final List<String> srcs = new ArrayList<String>();
        if (sources != null) for (String s : sources) if (s != null && s.trim().length() > 0) srcs.add(s.trim());
        if (srcs.isEmpty()) for (String s : DEFAULT_SOURCES) srcs.add(s);
        out.triedSources = srcs.size();

        final String lateKey = term.toLowerCase(java.util.Locale.US);
        // 上一轮早停后慢源才回来的结果，这轮直接吃进来（越用越全）
        final List<Item> prior = LATE.remove(lateKey);
        // 本轮槽位：早停后仍在跑的线程把结果写这里，留给下一轮
        final List<Item> lateSlot = Collections.synchronizedList(new ArrayList<Item>());
        LATE.put(lateKey, lateSlot);

        final CountDownLatch latch = new CountDownLatch(srcs.size());
        final List<Item> bucket = Collections.synchronizedList(new ArrayList<Item>());
        final int[] ok = { 0 };
        final java.util.concurrent.atomic.AtomicInteger finished =
            new java.util.concurrent.atomic.AtomicInteger(0);
        final boolean[] stopped = { false };

        final java.util.concurrent.ExecutorService pool =
            java.util.concurrent.Executors.newFixedThreadPool(24, DAEMON);
        for (int i = 0; i < srcs.size(); i++) {
            final String tpl = srcs.get(i);
            final String name = sourceName(tpl);
            pool.submit(new Runnable() {
                public void run() {
                    try {
                        String u = tpl.replace("{q}", URLEncoder.encode(term, "UTF-8"));
                        Net.Page p = Net.fetch(u, 3200);
                        String html = Util.decode(p.data);
                        List<Item> got = parse(html, p.finalUrl, name);
                        if (!got.isEmpty()) {
                            synchronized (ok) { ok[0]++; }
                            synchronized (bucket) { bucket.addAll(got); }
                            // 已经早停的：本轮 UI 不会再读 bucket，写进槽位留给下轮
                            synchronized (stopped) {
                                if (stopped[0]) synchronized (lateSlot) { lateSlot.addAll(got); }
                            }
                        }
                    } catch (Throwable e) {
                        // 单个源失败直接跳过，绝不往上抛
                    } finally {
                        finished.incrementAndGet();
                        latch.countDown();
                    }
                }
            });
        }
        pool.shutdown();   // 已提交任务继续跑完；daemon 线程不会拖住进程

        // 0.21 分级早停：源从 42 → 76，阈值按源数缩放，先等到「够用的源回来」，仍 2~3 秒出结果
        long t0 = System.currentTimeMillis();
        while (latch.getCount() > 0) {
            long el = System.currentTimeMillis() - t0;
            if (el >= 4200) break;
            if (el >= 2400 && finished.get() >= Math.min(16, srcs.size())) break;
            try { latch.await(150, TimeUnit.MILLISECONDS); }
            catch (InterruptedException e) { break; }
        }
        out.early = latch.getCount() > 0;
        synchronized (stopped) { stopped[0] = out.early; }

        synchronized (ok) { out.okSources = ok[0]; }
        // 拷贝时加锁：超时的后台线程可能仍在往 bucket 写
        List<Item> all;
        synchronized (bucket) { all = new ArrayList<Item>(bucket); }
        if (prior != null) synchronized (prior) { all.addAll(prior); }

        // 自研去重：URL 规范化后只留一条；同源重复标题也去掉
        MapLike seenUrl = new MapLike();
        Set<String> seenTitle = new HashSet<String>();
        for (Item it : all) {
            String u = canonical(it.url);
            if (u.length() == 0 || !u.startsWith("http")) continue;
            if (isJunk(u, it.title)) continue;
            if (Guard.isAdResult(it.title, u, it.snippet)) continue;
            // 0.16 关键：标题+摘要必须命中核心词，否则就是拆字召回的垃圾
            // （搜「为什么会出现彩虹」返回「为：甲骨文、会意字」这种）
            if (!Query.relevantFor(q, term, it.title, it.snippet, u)) continue;
            if (!seenUrl.add(u)) continue;
            // 0.21：标题去重改成「标题 + 域名」。旧版全局按标题去重，
            // 同一篇稿被 CSDN / 掘金 / 博客园 转载时只留一条 —— 用户说
            // 「有的条目就没有」，这就是被砍掉的那部分。现在不同站同名都保留。
            String key = it.title.replaceAll("\\s+", "").toLowerCase(Locale.US)
                       + "|" + Index.hostOfCompat(u);
            if (key.length() > 4 && !seenTitle.add(key)) continue;
            it.url = u;
            it.title = clean(it.title, 110);
            it.snippet = clean(it.snippet, 220);
            it.score = Index.rankWeb(term, it.title, it.url, it.snippet)
                     + Query.boost(term, it.title)
                     + Query.questionAdjust(q, it.title, it.url);   // 0.19 疑问句：科普上浮 / MV 下沉
            out.items.add(it);
        }
        Collections.sort(out.items, new java.util.Comparator<Item>() {
            public int compare(Item a, Item b) { return Double.compare(b.score, a.score); }
        });
        if (out.items.size() > 600) out.items = new ArrayList<Item>(out.items.subList(0, 600));
        if (out.items.isEmpty())
            out.note = "按核心词「" + term + "」检索：这一轮没有相关结果（源限流 / 改版 / 网络）；"
                    + "拆字召回的不相关条目已全部过滤。";
        return out;
    }

    /** 极简线程安全的「去重集合」，避免引入额外依赖 */
    private static final class MapLike {
        private final Set<String> s = new HashSet<String>();
        synchronized boolean add(String k) { return s.add(k); }
    }

    private static String sourceName(String tpl) {
        // 0.34：Chrome 默认引擎 = Google，Edge 默认 = Bing 全球版。
        // 标成组名，结果页才知道这条是「国外的时候」那两组来的。
        String dn = ForeignSearch.displayName(tpl);
        if (dn.length() > 0) return dn;
        String h = Index.hostOfCompat(tpl.replace("{q}", "x"));
        if (h.length() == 0) return "自定义源";
        return h.replaceFirst("^www\\.", "");
    }

    /* --------------------------- 自己写的 HTML 解析 --------------------------- */
    private static List<Item> parse(String html, String base, String src) {
        List<Item> out = new ArrayList<Item>();
        if (html == null || html.length() < 100) return out;

        // 摘要池：按出现顺序收集各种 snippet 容器
        List<String> snips = new ArrayList<String>();
        Matcher sm = Pattern.compile(
            "(?is)<(?:p|div|td|span|section)[^>]+(?:class|id)=[\"'][^\"']*(?:snippet|abstract|desc|summary|content-right|b_caption|result__snippet|text-layout|c-abstract|result__excerpt|res-desc|content|fzbjjt|str-text-info|space-txt|item-desc|video-desc|card-desc)[^\"']*[\"'][^>]*>(.*?)</(?:p|div|td|span|section)>")
            .matcher(html);
        while (sm.find() && snips.size() < 200) {
            String t = clean(Util.strip(sm.group(1)), 260);
            if (t.length() > 12) snips.add(t);
        }
        if (snips.isEmpty()) {
            Matcher pm = Pattern.compile("(?is)<p[^>]*>(.*?)</p>").matcher(html);
            while (pm.find() && snips.size() < 200) {
                String t = clean(Util.strip(pm.group(1)), 260);
                if (t.length() > 18) snips.add(t);
            }
        }

        // 结果链接优先（带常见结果类名），再兜底所有外链
        Matcher a1 = Pattern.compile(
            "(?is)<a[^>]+class=[\"'][^\"']*(?:result__a|result-link|b_algo|tit|vr-title|res-title|pt|t|"
          + "title|js-title|search-title|content-title|video-title|card-title|question-title|"
          + "result-title|news-title|fzbj|str-text|item-title)[^\"']*[\"'][^>]+href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>")
            .matcher(html);
        addLinks(out, a1, base, src);
        {
            Matcher a2 = Pattern.compile(
                "(?is)<a[^>]+href=[\"']([^\"']+)[\"'][^>]+class=[\"'][^\"']*(?:result__a|result-link|b_algo|tit|vr-title|res-title)[^\"']*[\"'][^>]*>(.*?)</a>")
                .matcher(html);
            addLinks(out, a2, base, src);
        }
        {
            Matcher a3 = Pattern.compile("(?is)<a[^>]+href=[\"'](https?://[^\"']+)[\"'][^>]*>(.*?)</a>").matcher(html);
            addLinks(out, a3, base, src);
        }
        for (int i = 0; i < out.size() && i < snips.size(); i++) {
            if (out.get(i).snippet.length() < 8) out.get(i).snippet = snips.get(i);
        }
        return out;
    }

    private static void addLinks(List<Item> out, Matcher m, String base, String src) {
        while (m.find() && out.size() < 300) {
            String href = m.group(1).trim();
            String title = clean(Util.strip(m.group(2)), 140);
            if (title.length() < 2 || title.length() > 130) continue;
            String u = unwrap(absolute(base, href));
            if (u.length() == 0 || !u.startsWith("http")) continue;
            if (isJunk(u, title)) continue;
            out.add(new Item(title, u, "", src));
        }
    }

    private static String absolute(String base, String href) {
        try {
            if (href.startsWith("//")) href = "https:" + href;
            return new java.net.URL(new java.net.URL(base), href).toString();
        } catch (Throwable e) { return ""; }
    }

    /** 解包 ?uddg= / ?u= / ?url= 这类跳转参数，拿到真实目标网页 */
    private static String unwrap(String u) {
        try {
            int q = u.indexOf('?');
            if (q < 0) return u;
            String[] ps = u.substring(q + 1).split("&");
            for (String p : ps) {
                int eq = p.indexOf('=');
                if (eq < 0) continue;
                String k = p.substring(0, eq).toLowerCase(Locale.US);
                if (k.equals("uddg") || k.equals("u") || k.equals("url") || k.equals("target")
                        || k.equals("redirect") || k.equals("r") || k.equals("link")) {
                    String v = URLDecoder.decode(p.substring(eq + 1), "UTF-8");
                    if (v.startsWith("http://") || v.startsWith("https://")) return v;
                }
            }
        } catch (Throwable e) {}
        return u;
    }

    /** 去掉 tracking 参数与锚点，用于去重 */
    private static String canonical(String u) {
        try {
            int h = u.indexOf('#'); if (h >= 0) u = u.substring(0, h);
            int q = u.indexOf('?');
            if (q < 0) return u;
            String head = u.substring(0, q);
            StringBuilder keep = new StringBuilder();
            for (String p : u.substring(q + 1).split("&")) {
                String k = p.toLowerCase(Locale.US);
                if (k.startsWith("utm_") || k.startsWith("spm") || k.startsWith("from=")
                        || k.startsWith("ref=") || k.startsWith("src=") || k.startsWith("fr=")
                        || k.startsWith("baiduid") || k.startsWith("tn=") || k.startsWith("ie=")
                        || k.startsWith("wd=") || k.startsWith("query=") || k.startsWith("q=")) continue;
                if (keep.length() > 0) keep.append('&');
                keep.append(p);
            }
            return keep.length() == 0 ? head : head + "?" + keep;
        } catch (Throwable e) { return u; }
    }

    /**
     * 0.21：过滤「检索页自身」，但**尽量少误杀真条目**。
     * 用户说「有的条目就没有」——旧版靠一长串精确 host 列表，新增 172 源后
     * 列表根本列不全；反过来若把 /search 泛化到所有站，又会砍掉真内容页。
     * 做法：
     *   ① 内容页白名单优先（/item/ /question/ /article/ /video/ /wiki/ /p/ …）→ 一律保留
     *   ② 明确广告 / 登录 / 设置 → 丢
     *   ③ URL path 含搜索标记且 host 是已知检索站 → 丢
     *   ④ 标题是导航词（下一页 / 相关搜索…）→ 丢
     */
    private static boolean isJunk(String u, String title) {
        String l = u.toLowerCase(Locale.US);
        // ① 真内容页优先保护：这些路径下的链接是「条目」，不是检索页
        String[] keep = { "/item/", "/question/", "/article/", "/video/", "/wiki/", "/p/",
            "/post/", "/topic/", "/column/", "/doc/", "/product/", "/job/", "/company/",
            "/recipe/", "/goods/", "/course/", "/paper/", "/book/", "/music/", "/album/",
            "/play/", "/channel/", "/user/", "/space/", "/note/", "/entry/",
            "/archives/", "/blog/", "/detail/", "/content/", "/thread/", "?id=", "/av", "/bv" };
        for (String k : keep) if (l.contains(k)) {
            // 例外：标题明显是导航/广告词仍丢
            String tt0 = title == null ? "" : title.toLowerCase(Locale.US);
            String[] nav0 = { "下一页", "上一页", "相关搜索", "登录", "注册", "advertisement" };
            for (String n : nav0) if (tt0.contains(n)) return true;
            return false;
        }
        String[] bad = {
            "javascript:", "mailto:", "doubleclick", "googlesyndication",
            "pos.baidu.com", "union.baidu.com", "/preferences", "/settings",
            "/account", "/login", "/signin",
            "google.com/search", "yandex.com/search", "startpage.com", "ecosia.org/search",
            "qwant.com", "search.brave.com", "search.yahoo.com", "duckduckgo.com",
            "mojeek.com/search", "microsoft.com", "w3.org"
        };
        for (String b : bad) if (l.contains(b)) return true;

        // ② 通用检索页判定：path 含搜索标记，且 host 属于已知检索站
        String[] searchMark = { "/search", "/s?", "/so/", "/sou", "/web?", "/query",
            "/searchresult", "/search_result", "/all?keyword", "/f/search/res",
            "/Search.e", "/doc/search", "/defaultresult/index", "/searchList.do",
            "/kns8s", "/qikan/search", "/sousuo", "/kb?" };
        boolean hasMark = false;
        for (String m : searchMark) if (l.contains(m)) { hasMark = true; break; }
        if (hasMark) {
            String[] searchHost = { "baidu.com", "bing.com", "sogou.com", "so.com", "sm.cn",
                "toutiao.com", "zhihu.com", "bilibili.com", "csdn.net", "juejin.cn",
                "cnblogs.com", "51cto.com", "infoq.cn", "segmentfault.com", "oschina.net",
                "jianshu.com", "github.com", "gitee.com", "gitcode.com", "mozilla.org",
                "douyin.com", "xiaohongshu.com", "weibo.com", "ithome.com", "acfun.cn",
                "36kr.com", "sspai.com", "qbitai.com", "jiqizhixin.com", "thepaper.cn",
                "smzdm.com", "wanfangdata.com.cn", "cnki.net", "cqvip.com", "docin.com",
                "doc88.com", "readpaper.com", "cloud.tencent.com", "aliyun.com",
                "huaweicloud.com", "runoob.com", "w3school.com.cn", "leiphone.com",
                "cnbeta.com", "solidot.org", "ixigua.com", "youku.com", "iqiyi.com",
                "v.qq.com", "mgtv.com", "kuaishou.com", "music.163.com", "y.qq.com",
                "kugou.com", "ximalaya.com", "qingting.fm", "huxiu.com", "jiemian.com",
                "sina.com.cn", "sohu.com", "163.com", "news.qq.com", "people.cn",
                "cctv.com", "chinanews.com.cn", "tmtpost.com", "pingwest.com",
                "mydrivers.com", "gamersky.com", "3dmgame.com", "taobao.com", "jd.com",
                "yangkeduo.com", "suning.com", "goofish.com", "dianping.com", "ctrip.com",
                "mafengwo.cn", "xiachufang.com", "douguo.com", "manmanbuy.com",
                "douban.com", "zhipin.com", "lagou.com", "liepin.com", "zhaopin.com",
                "tianyancha.com", "qcc.com", "aiqicha.baidu.com", "maimai.cn", "gov.cn",
                "weather.com.cn", "nmc.cn", "miit.gov.cn", "samr.gov.cn", "stats.gov.cn",
                "zcool.com.cn", "ui.cn", "huaban.com", "iconfont.cn", "58pic.com",
                "ibaotu.com", "taptap.cn", "nga.cn", "gcores.com", "bgm.tv",
                "steampowered.com", "autohome.com.cn", "dongchedi.com", "pconline.com.cn",
                "zol.com.cn", "it168.com", "antutu.com", "jiankang.baidu.com",
                "chunyuyisheng.com", "haodf.com", "baike.qq.com", "eol.cn", "fenbi.com",
                "eastmoney.com", "xueqiu.com", "hexun.com", "lianjia.com", "anjuke.com",
                "ke.com", "baike.baidu.com", "baike.sogou.com", "baike.so.com",
                "zhidao.baidu.com", "wenwen.sogou.com", "wenda.so.com", "tieba.baidu.com",
                "v2ex.com", "guokr.com", "xueshu.baidu.com", "wenku.baidu.com",
                "exam8.com", "baike.com", "mbalib.com", "moegirl.org.cn" };
            for (String h : searchHost) if (l.contains(h)) return true;
        }
        // ③ 导航/广告标题
        String t = title == null ? "" : title.toLowerCase(Locale.US);
        String[] bt = { "下一页", "上一页", "相关搜索", "更多结果", "登录", "注册", "设置", "广告",
            "赞助", "推广", "next page", "sign in", "log in", "privacy", "terms of",
            "advertisement", "sponsored" };
        for (String b : bt) if (t.contains(b)) return true;
        return false;
    }

    private static String clean(String s, int max) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }
}

