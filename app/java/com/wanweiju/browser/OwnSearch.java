
package com.wanweiju.browser;

import android.content.Context;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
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
 * 万维局自研搜索引擎（0.11 起为默认引擎）。
 *
 * 和 0.10 那版「抓搜索引擎结果页当素材」彻底不同，这一版不借用任何现成索引：
 *
 *   ① 自己定站点表：CSDN / 掘金 / 知乎 / B站 / 百度百科 / 百度知道 / 简书 /
 *      开源中国 / SegmentFault / 少数派 / IT之家 / 腾讯新闻 / 维基百科 …
 *      每个站给「站内检索页」和「栏目种子页」，都是该站自己的页面，不是搜索引擎结果页。
 *   ② 自己抓：同一套 Net.fetch，并行、限时、失败跳过，不调任何搜索 API / 聚合接口。
 *   ③ 自己解析：自写 HTML 抽取器，出标题 / 链接 / 摘要 / 来源 / 类型。
 *   ④ 自己建索引：抓回来的条目全部写进本 App 的 SQLite 倒排索引（Index.put），
 *      带上 source 与 kind。索引库是这台手机自己一条条攒出来的。
 *   ⑤ 自己排序：查询走自己的分词 + BM25（Index.search），再叠加自算的
 *      标题短语加成、来源权重、类型权重、时效性；去重、开窗摘要、分区全本地。
 *   ⑥ 官网卡：本地权威域名表 + 自己算的品牌匹配分，不查任何服务。
 *
 * 结果按「官网 / 文章 / 视频 / 问答 / 网页」分区，每条标来源域名与类型。
 *
 * 诚实边界：这是**自建索引的垂直自研引擎**，覆盖 = 作者让它抓过的站点 + 已入库的页面，
 * 不是千亿级全网索引。站点反爬 / 改 JS 渲染时该站这一轮取不到，会自动退回
 * 已有的本地索引并如实提示；不会白屏，也不会偷偷改去调搜索 API。
 */
public final class OwnSearch {
    private OwnSearch() {}

    public static final int OFFICIAL = 0, ARTICLE = 1, VIDEO = 2, QA = 3, WEB = 4;
    public static String kindName(int k) {
        if (k == OFFICIAL) return "官网";
        if (k == ARTICLE) return "文章";
        if (k == VIDEO) return "视频";
        if (k == QA) return "问答";
        return "网页";
    }

    public static final class Site {
        public final String name, host, searchTpl, seed;
        public final int kind;
        Site(String n, String h, int k, String s, String sd) {
            name = n; host = h; kind = k; searchTpl = s; seed = sd;
        }
    }

    /** 站点表：全部是该站自己的页面，不是搜索引擎结果页。{q} 为查询词占位。 */
    public static final Site[] SITES = {
        // ---- 技术文章 ----
        new Site("CSDN",        "csdn.net",        ARTICLE, "https://so.csdn.net/so/search?q={q}",         "https://www.csdn.net/"),
        new Site("掘金",         "juejin.cn",      ARTICLE, "https://juejin.cn/search?query={q}",         "https://juejin.cn/"),
        new Site("博客园",       "cnblogs.com",    ARTICLE, "https://zzk.cnblogs.com/s?w={q}",            "https://www.cnblogs.com/"),
        new Site("51CTO",       "51cto.com",      ARTICLE, "https://so.51cto.com/?keywords={q}",         "https://www.51cto.com/"),
        new Site("InfoQ",       "infoq.cn",       ARTICLE, "https://www.infoq.cn/search?query={q}",      "https://www.infoq.cn/"),
        new Site("开源中国",      "oschina.net",    ARTICLE, "https://www.oschina.net/search?q={q}",       "https://www.oschina.net/"),
        new Site("SegmentFault", "segmentfault.com", QA,    "https://segmentfault.com/search?q={q}",      "https://segmentfault.com/"),
        new Site("简书",         "jianshu.com",    ARTICLE, "https://www.jianshu.com/search?q={q}",       "https://www.jianshu.com/"),
        new Site("少数派",       "sspai.com",      ARTICLE, "https://sspai.com/search?q={q}",            "https://sspai.com/"),
        new Site("36氪",         "36kr.com",       ARTICLE, "https://36kr.com/search/articles/{q}",       "https://36kr.com/"),
        new Site("虎嗅",         "huxiu.com",      ARTICLE, "https://www.huxiu.com/search?q={q}",        "https://www.huxiu.com/"),
        new Site("V2EX",        "v2ex.com",       QA,      "https://www.v2ex.com/search?q={q}",         "https://www.v2ex.com/"),
        new Site("腾讯云开发者",  "cloud.tencent.com", ARTICLE, "https://cloud.tencent.com/developer/search?keyword={q}", "https://cloud.tencent.com/developer"),
        new Site("阿里云开发者",  "aliyun.com",     ARTICLE, "https://developer.aliyun.com/search?q={q}", "https://developer.aliyun.com/"),
        new Site("GitHub",      "github.com",     WEB,     "https://github.com/search?q={q}&type=repositories", "https://github.com/"),
        new Site("StackOverflow","stackoverflow.com", QA,   "https://stackoverflow.com/search?q={q}",    "https://stackoverflow.com/"),
        new Site("MDN",         "mozilla.org",    ARTICLE, "https://developer.mozilla.org/zh-CN/search?q={q}", "https://developer.mozilla.org/zh-CN/"),
        new Site("菜鸟教程",      "runoob.com",     ARTICLE, "https://www.runoob.com/?s={q}",             "https://www.runoob.com/"),
        // ---- 视频 ----
        new Site("哔哩哔哩",      "bilibili.com",   VIDEO,   "https://search.bilibili.com/all?keyword={q}", "https://www.bilibili.com/"),
        new Site("抖音",         "douyin.com",     VIDEO,   "https://www.douyin.com/search/{q}",         "https://www.douyin.com/"),
        new Site("西瓜视频",      "ixigua.com",     VIDEO,   "https://www.ixigua.com/search/{q}",         "https://www.ixigua.com/"),
        new Site("优酷",         "youku.com",      VIDEO,   "https://so.youku.com/search?q={q}",         "https://www.youku.com/"),
        new Site("爱奇艺",       "iqiyi.com",      VIDEO,   "https://so.iqiyi.com/so/q_{q}",             "https://www.iqiyi.com/"),
        // ---- 问答 / 社区 ----
        new Site("知乎",         "zhihu.com",      QA,      "https://www.zhihu.com/search?q={q}",        "https://www.zhihu.com/hot"),
        new Site("百度知道",      "zhidao.baidu.com", QA,    "https://zhidao.baidu.com/search?word={q}",  "https://zhidao.baidu.com/"),
        new Site("豆瓣",         "douban.com",     QA,      "https://www.douban.com/search?q={q}",       "https://www.douban.com/"),
        new Site("微博",         "weibo.com",      WEB,     "https://s.weibo.com/weibo?q={q}",           "https://weibo.com/"),
        new Site("小红书",       "xiaohongshu.com", ARTICLE, "https://www.xiaohongshu.com/search_result?keyword={q}", "https://www.xiaohongshu.com/"),
        // ---- 百科 / 文档 / 资讯 ----
        new Site("百度百科",      "baike.baidu.com", WEB,    "https://baike.baidu.com/search?word={q}",   "https://baike.baidu.com/"),
        new Site("百度经验",      "jingyan.baidu.com", ARTICLE, "https://jingyan.baidu.com/search?word={q}", "https://jingyan.baidu.com/"),
        new Site("百度学术",      "xueshu.baidu.com", WEB,   "https://xueshu.baidu.com/s?wd={q}",        "https://xueshu.baidu.com/"),
        new Site("维基百科",      "wikipedia.org",  WEB,     "https://zh.wikipedia.org/w/index.php?search={q}", "https://zh.wikipedia.org/"),
        new Site("IT之家",       "ithome.com",     ARTICLE, "https://so.ithome.com/?keyword={q}",        "https://www.ithome.com/"),
        new Site("腾讯新闻",      "qq.com",         ARTICLE, "https://news.qq.com/search?query={q}",      "https://news.qq.com/"),
        new Site("搜狐",         "sohu.com",       ARTICLE, "https://search.sohu.com/?keyword={q}",      "https://www.sohu.com/"),
        new Site("网易",         "163.com",        ARTICLE, "https://news.163.com/search?keyword={q}",   "https://news.163.com/"),
        new Site("新浪",         "sina.com.cn",    ARTICLE, "https://search.sina.com.cn/?q={q}",        "https://www.sina.com.cn/"),
        // ---- 0.14 大幅扩容：更多第三方站内检索页，仍由自己抓、自己解析、自己建索引 ----
        new Site("知乎专栏",      "zhuanlan.zhihu.com", ARTICLE, "https://www.zhihu.com/search?type=content&q={q}", "https://zhuanlan.zhihu.com/"),
        new Site("微信公众号",     "weixin.qq.com",  ARTICLE, "https://weixin.sogou.com/weixin?type=2&query={q}", "https://mp.weixin.qq.com/"),
        new Site("百度文库",      "wenku.baidu.com", WEB,    "https://wenku.baidu.com/search?word={q}",    "https://wenku.baidu.com/"),
        new Site("豆丁网",        "docin.com",      WEB,     "https://www.docin.com/search?k={q}",        "https://www.docin.com/"),
        new Site("道客巴巴",      "doc88.com",      WEB,     "https://www.doc88.com/search?k={q}",        "https://www.doc88.com/"),
        new Site("百度图片",      "image.baidu.com", WEB,    "https://image.baidu.com/search/index?tn=baiduimage&word={q}", "https://image.baidu.com/"),
        new Site("搜狗百科",      "baike.sogou.com", WEB,   "https://baike.sogou.com/Search.e?sp=S{q}",  "https://baike.sogou.com/"),
        new Site("搜狗问问",      "wenwen.sogou.com", QA,   "https://wenwen.sogou.com/s/?w={q}",         "https://wenwen.sogou.com/"),
        new Site("360问答",       "wenda.so.com",   QA,      "https://wenda.so.com/search?q={q}",         "https://wenda.so.com/"),
        new Site("Quora",        "quora.com",      QA,      "https://www.quora.com/search?q={q}",        "https://www.quora.com/"),
        new Site("Hacker News",  "news.ycombinator.com", QA, "https://hn.algolia.com/?q={q}",            "https://news.ycombinator.com/"),
        new Site("Gitee",        "gitee.com",      WEB,     "https://search.gitee.com/?q={q}",           "https://gitee.com/"),
        new Site("GitLab",       "gitlab.com",     WEB,     "https://gitlab.com/search?search={q}",      "https://gitlab.com/"),
        new Site("npm",         "npmjs.com",      WEB,     "https://www.npmjs.com/search?q={q}",        "https://www.npmjs.com/"),
        new Site("PyPI",         "pypi.org",       WEB,     "https://pypi.org/search/?q={q}",            "https://pypi.org/"),
        new Site("Maven",        "mvnrepository.com", WEB,  "https://mvnrepository.com/search?q={q}",    "https://mvnrepository.com/"),
        new Site("Docker Hub",   "docker.com",     WEB,     "https://hub.docker.com/search?q={q}",       "https://hub.docker.com/"),
        new Site("掘金·文章",     "juejin.cn",      ARTICLE, "https://juejin.cn/search?query={q}&type=article", "https://juejin.cn/"),
        new Site("CSDN博客",      "blog.csdn.net",  ARTICLE, "https://blog.csdn.net/search?keywords={q}", "https://blog.csdn.net/"),
        new Site("博客园找找看",   "zzk.cnblogs.com", ARTICLE, "https://zzk.cnblogs.com/s?w={q}",         "https://www.cnblogs.com/"),
        new Site("简书专题",      "jianshu.com",    ARTICLE, "https://www.jianshu.com/search?q={q}&page=1", "https://www.jianshu.com/"),
        new Site("少数派·文章",    "sspai.com",      ARTICLE, "https://sspai.com/search?q={q}&type=article", "https://sspai.com/"),
        new Site("果壳",          "guokr.com",      ARTICLE, "https://www.guokr.com/search?q={q}",       "https://www.guokr.com/"),
        new Site("知乎日报",      "daily.zhihu.com", ARTICLE, "https://daily.zhihu.com/search?q={q}",     "https://daily.zhihu.com/"),
        new Site("澎湃新闻",      "thepaper.cn",    ARTICLE, "https://www.thepaper.cn/searchResult?wd={q}", "https://www.thepaper.cn/"),
        new Site("界面新闻",      "jiemian.com",    ARTICLE, "https://www.jiemian.com/search.html?keyword={q}", "https://www.jiemian.com/"),
        new Site("钛媒体",        "tmtpost.com",    ARTICLE, "https://www.tmtpost.com/search?keyword={q}", "https://www.tmtpost.com/"),
        new Site("第一财经",      "yicai.com",      ARTICLE, "https://www.yicai.com/search?keys={q}",    "https://www.yicai.com/"),
        new Site("新华网",        "xinhuanet.com",  ARTICLE, "https://so.news.cn/#search/0/{q}/1/",     "https://www.xinhuanet.com/"),
        new Site("人民网",        "people.com.cn",  ARTICLE, "http://search.people.cn/s?keyword={q}",   "http://www.people.com.cn/"),
        new Site("央视网",        "cctv.com",       ARTICLE, "https://search.cctv.com/search.php?qtext={q}", "https://www.cctv.com/"),
        new Site("AcFun",        "acfun.cn",       VIDEO,   "https://www.acfun.cn/search?keyword={q}",  "https://www.acfun.cn/"),
        new Site("快手",          "kuaishou.com",   VIDEO,   "https://www.kuaishou.com/search?keyword={q}", "https://www.kuaishou.com/"),
        new Site("腾讯视频",      "v.qq.com",       VIDEO,   "https://v.qq.com/x/search/?q={q}",         "https://v.qq.com/"),
        new Site("芒果TV",        "mgtv.com",       VIDEO,   "https://so.mgtv.com/search?query={q}",     "https://www.mgtv.com/"),
        new Site("好看视频",      "haokan.baidu.com", VIDEO, "https://haokan.baidu.com/search?word={q}", "https://haokan.baidu.com/"),
        new Site("YouTube",       "youtube.com",    VIDEO,   "https://www.youtube.com/results?search_query={q}", "https://www.youtube.com/"),
        new Site("百度贴吧",      "tieba.baidu.com", QA,     "https://tieba.baidu.com/f/search/res?ie=utf-8&qw={q}", "https://tieba.baidu.com/"),
        new Site("豆瓣读书",      "book.douban.com", WEB,    "https://book.douban.com/subject_search?search_text={q}", "https://book.douban.com/"),
        new Site("豆瓣电影",      "movie.douban.com", WEB,   "https://movie.douban.com/subject_search?search_text={q}", "https://movie.douban.com/"),
        new Site("微博搜索",      "s.weibo.com",    WEB,     "https://s.weibo.com/weibo?q={q}",          "https://weibo.com/"),
        new Site("中国知网",      "cnki.net",       WEB,     "https://kns.cnki.net/kns8s/defaultresult/index?kw={q}", "https://www.cnki.net/"),
        new Site("维基·搜索页",    "wikipedia.org",  WEB,     "https://zh.wikipedia.org/w/index.php?search={q}&title=Special:搜索", "https://zh.wikipedia.org/"),
        new Site("RFC",           "rfc-editor.org", WEB,     "https://www.rfc-editor.org/search/rfc_search_detail.php?title={q}", "https://www.rfc-editor.org/"),
        new Site("MDN 英文",      "mozilla.org",    ARTICLE, "https://developer.mozilla.org/en-US/search?q={q}", "https://developer.mozilla.org/"),
        new Site("StackExchange", "stackexchange.com", QA,   "https://stackexchange.com/search?q={q}",   "https://stackexchange.com/"),
        new Site("Dev.to",        "dev.to",         ARTICLE, "https://dev.to/search?q={q}",             "https://dev.to/"),
        new Site("Medium",        "medium.com",     ARTICLE, "https://medium.com/search?q={q}",         "https://medium.com/"),
        new Site("Reddit",        "reddit.com",     QA,      "https://www.reddit.com/search?q={q}",      "https://www.reddit.com/"),
        new Site("BBC",           "bbc.com",        ARTICLE, "https://www.bbc.co.uk/search?q={q}",      "https://www.bbc.com/"),
        new Site("Reuters",       "reuters.com",    ARTICLE, "https://www.reuters.com/site-search/?query={q}", "https://www.reuters.com/"),
        new Site("The Verge",     "theverge.com",   ARTICLE, "https://www.theverge.com/search?q={q}",   "https://www.theverge.com/"),
        new Site("Ars Technica",  "arstechnica.com", ARTICLE, "https://arstechnica.com/search/?q={q}",  "https://arstechnica.com/"),
        new Site("Nature",        "nature.com",     WEB,     "https://www.nature.com/search?q={q}",     "https://www.nature.com/"),
        new Site("W3C",           "w3.org",         WEB,     "https://www.w3.org/search/?q={q}",        "https://www.w3.org/"),
        new Site("Khan Academy",  "khanacademy.org", VIDEO,  "https://www.khanacademy.org/search?page_search_query={q}", "https://www.khanacademy.org/"),
        new Site("Coursera",      "coursera.org",   VIDEO,   "https://www.coursera.org/search?query={q}", "https://www.coursera.org/"),
        new Site("Bing 学术",     "bing.com",       WEB,     "https://www.bing.com/academic/search?q={q}", "https://www.bing.com/"),
        // ---- 0.17 再扩 40 个站内检索页：政府 / 学术 / 媒体 / 海外 / 设计 ----
        new Site("凤凰网",        "ifeng.com",      ARTICLE, "https://search.ifeng.com/sofeng/search.action?q={q}", "https://www.ifeng.com/"),
        new Site("中华网",        "china.com",      ARTICLE, "https://search.china.com/?q={q}", "https://www.china.com/"),
        new Site("观察者网",      "guancha.cn",     ARTICLE, "https://www.guancha.cn/search?keyword={q}", "https://www.guancha.cn/"),
        new Site("爱范儿",        "ifanr.com",      ARTICLE, "https://www.ifanr.com/search?q={q}", "https://www.ifanr.com/"),
        new Site("驱动之家",      "drivers.com.cn", ARTICLE, "https://so.mydrivers.com/?q={q}", "https://www.mydrivers.com/"),
        new Site("太平洋电脑网",   "pconline.com.cn", ARTICLE, "https://search.pconline.com.cn/?q={q}", "https://www.pconline.com.cn/"),
        new Site("中关村在线",    "zol.com.cn",     ARTICLE, "https://search.zol.com.cn/s/all.php?kword={q}", "https://www.zol.com.cn/"),
        new Site("IT168",         "it168.com",      ARTICLE, "https://search.it168.com/?q={q}", "https://www.it168.com/"),
        new Site("TesterHome",    "testerhome.com", ARTICLE, "https://testerhome.com/search?q={q}", "https://testerhome.com/"),
        new Site("宝宝知道",      "baobao.baidu.com", QA,    "https://baobao.baidu.com/search?word={q}", "https://baobao.baidu.com/"),
        new Site("丁香园",        "dxy.cn",         ARTICLE, "https://search.dxy.cn/?q={q}", "https://www.dxy.cn/"),
        new Site("中国政府网",    "gov.cn",         WEB,     "https://sousuo.www.gov.cn/sousuo/search.shtml?searchWord={q}", "https://www.gov.cn/"),
        new Site("国家统计局",    "stats.gov.cn",   WEB,     "https://www.stats.gov.cn/search.htm?q={q}", "https://www.stats.gov.cn/"),
        new Site("工信部",        "miit.gov.cn",    WEB,     "https://www.miit.gov.cn/search/index.html?q={q}", "https://www.miit.gov.cn/"),
        new Site("教育部",        "moe.gov.cn",     WEB,     "http://so.moe.gov.cn/s?qt={q}", "http://www.moe.gov.cn/"),
        new Site("中国人民银行",  "pbc.gov.cn",     WEB,     "http://www.pbc.gov.cn/search?query={q}", "http://www.pbc.gov.cn/"),
        new Site("中央气象台",    "nmc.cn",         WEB,     "https://www.nmc.cn/search?q={q}", "https://www.nmc.cn/"),
        new Site("中国天气网",    "weather.com.cn", WEB,     "https://www.weather.com.cn/search/?q={q}", "https://www.weather.com.cn/"),
        new Site("Windy",         "windy.com",      WEB,     "https://www.windy.com/search?q={q}", "https://www.windy.com/"),
        new Site("NOAA",          "noaa.gov",       WEB,     "https://www.noaa.gov/search?q={q}", "https://www.noaa.gov/"),
        new Site("NASA",          "nasa.gov",       WEB,     "https://www.nasa.gov/search?q={q}", "https://www.nasa.gov/"),
        new Site("National Geographic", "nationalgeographic.com", ARTICLE, "https://www.nationalgeographic.com/search?q={q}", "https://www.nationalgeographic.com/"),
        new Site("ScienceDaily",  "sciencedaily.com", ARTICLE, "https://www.sciencedaily.com/search/?keyword={q}", "https://www.sciencedaily.com/"),
        new Site("Phys.org",      "phys.org",       ARTICLE, "https://phys.org/search/?search={q}", "https://phys.org/"),
        new Site("IEEE Xplore",   "ieee.org",       WEB,     "https://ieeexplore.ieee.org/search/searchresult.jsp?querytext={q}", "https://ieeexplore.ieee.org/"),
        new Site("ACM DL",        "acm.org",        WEB,     "https://dl.acm.org/action/doSearch?AllField={q}", "https://dl.acm.org/"),
        new Site("Springer",      "springer.com",   WEB,     "https://link.springer.com/search?query={q}", "https://link.springer.com/"),
        new Site("Wiley",         "wiley.com",      WEB,     "https://onlinelibrary.wiley.com/search?query={q}", "https://onlinelibrary.wiley.com/"),
        new Site("万方数据",      "wanfangdata.com.cn", WEB, "https://www.wanfangdata.com.cn/search/searchList.do?searchType=all&keyword={q}", "https://www.wanfangdata.com.cn/"),
        new Site("维普",          "cqvip.com",      WEB,     "https://www.cqvip.com/search?k={q}", "https://www.cqvip.com/"),
        new Site("超星",          "chaoxing.com",   WEB,     "https://www.chaoxing.com/search?k={q}", "https://www.chaoxing.com/"),
        new Site("Project Gutenberg", "gutenberg.org", WEB,  "https://www.gutenberg.org/ebooks/search/?query={q}", "https://www.gutenberg.org/"),
        new Site("Google Books",  "books.google.com", WEB,   "https://books.google.com/books?q={q}", "https://books.google.com/"),
        new Site("淘宝",          "taobao.com",     WEB,     "https://s.taobao.com/search?q={q}", "https://www.taobao.com/"),
        new Site("京东",          "jd.com",         WEB,     "https://search.jd.com/Search?keyword={q}", "https://www.jd.com/"),
        new Site("什么值得买",    "smzdm.com",      ARTICLE, "https://search.smzdm.com/?c=home&s={q}", "https://www.smzdm.com/"),
        new Site("站酷",          "zcool.com.cn",   ARTICLE, "https://www.zcool.com.cn/search/content?word={q}", "https://www.zcool.com.cn/"),
        new Site("Behance",       "behance.net",    ARTICLE, "https://www.behance.net/search/projects?search={q}", "https://www.behance.net/"),
        new Site("Dribbble",      "dribbble.com",   ARTICLE, "https://dribbble.com/search/{q}", "https://dribbble.com/"),
        new Site("Unsplash",      "unsplash.com",   WEB,     "https://unsplash.com/s/photos/{q}", "https://unsplash.com/"),
        new Site("Pexels",        "pexels.com",     WEB,     "https://www.pexels.com/search/{q}/", "https://www.pexels.com/"),
        new Site("Pixabay",       "pixabay.com",    WEB,     "https://pixabay.com/images/search/{q}/", "https://pixabay.com/")
    };

    /**
     * 网址大全：本地静态清单，不联网、不是搜索接口。
     * 用途：①「更多网址」分类直达；② 后台静默抓首页进自建索引；③ 输入联想。
     * 格式：{ 分类, 站名, 网址 }
     */
    public static final String[][] CATALOG = {
        {"官方 / 常用", "QQ 官网", "https://im.qq.com/"},
        {"官方 / 常用", "微信", "https://weixin.qq.com/"},
        {"官方 / 常用", "腾讯网", "https://www.qq.com/"},
        {"官方 / 常用", "百度", "https://www.baidu.com/"},
        {"官方 / 常用", "阿里巴巴", "https://www.alibabagroup.com/"},
        {"官方 / 常用", "淘宝", "https://www.taobao.com/"},
        {"官方 / 常用", "京东", "https://www.jd.com/"},
        {"官方 / 常用", "支付宝", "https://www.alipay.com/"},
        {"官方 / 常用", "腾讯元宝", "https://yuanbao.tencent.com/"},
        {"官方 / 常用", "QQ 浏览器", "https://browser.qq.com/"},
        {"官方 / 常用", "万维局浏览器（作者的作品）", "https://share.feijipan.com/s/XcyGO4fr"},
        {"技术 / 文档", "CSDN", "https://www.csdn.net/"},
        {"技术 / 文档", "掘金", "https://juejin.cn/"},
        {"技术 / 文档", "博客园", "https://www.cnblogs.com/"},
        {"技术 / 文档", "51CTO", "https://www.51cto.com/"},
        {"技术 / 文档", "InfoQ", "https://www.infoq.cn/"},
        {"技术 / 文档", "开源中国", "https://www.oschina.net/"},
        {"技术 / 文档", "SegmentFault", "https://segmentfault.com/"},
        {"技术 / 文档", "V2EX", "https://www.v2ex.com/"},
        {"技术 / 文档", "GitHub", "https://github.com/"},
        {"技术 / 文档", "Gitee", "https://gitee.com/"},
        {"技术 / 文档", "StackOverflow", "https://stackoverflow.com/"},
        {"技术 / 文档", "MDN Web Docs", "https://developer.mozilla.org/zh-CN/"},
        {"技术 / 文档", "W3C", "https://www.w3.org/"},
        {"技术 / 文档", "菜鸟教程", "https://www.runoob.com/"},
        {"技术 / 文档", "W3School 中文", "https://www.w3school.com.cn/"},
        {"技术 / 文档", "阮一峰的网络日志", "https://www.ruanyifeng.com/blog/"},
        {"技术 / 文档", "廖雪峰的官方网站", "https://liaoxuefeng.com/"},
        {"技术 / 文档", "Python 官方文档", "https://docs.python.org/zh-cn/3/"},
        {"技术 / 文档", "Node.js", "https://nodejs.org/"},
        {"技术 / 文档", "Vue.js", "https://cn.vuejs.org/"},
        {"技术 / 文档", "React", "https://react.dev/"},
        {"技术 / 文档", "Android 开发者", "https://developer.android.google.cn/"},
        {"技术 / 文档", "腾讯云开发者", "https://cloud.tencent.com/developer"},
        {"技术 / 文档", "阿里云开发者", "https://developer.aliyun.com/"},
        {"技术 / 文档", "华为开发者", "https://developer.huawei.com/consumer/cn/"},
        {"视频 / 影音", "哔哩哔哩", "https://www.bilibili.com/"},
        {"视频 / 影音", "抖音", "https://www.douyin.com/"},
        {"视频 / 影音", "西瓜视频", "https://www.ixigua.com/"},
        {"视频 / 影音", "优酷", "https://www.youku.com/"},
        {"视频 / 影音", "爱奇艺", "https://www.iqiyi.com/"},
        {"视频 / 影音", "腾讯视频", "https://v.qq.com/"},
        {"视频 / 影音", "芒果 TV", "https://www.mgtv.com/"},
        {"视频 / 影音", "YouTube", "https://www.youtube.com/"},
        {"问答 / 社区", "知乎", "https://www.zhihu.com/"},
        {"问答 / 社区", "百度知道", "https://zhidao.baidu.com/"},
        {"问答 / 社区", "百度贴吧", "https://tieba.baidu.com/"},
        {"问答 / 社区", "豆瓣", "https://www.douban.com/"},
        {"问答 / 社区", "微博", "https://weibo.com/"},
        {"问答 / 社区", "小红书", "https://www.xiaohongshu.com/"},
        {"问答 / 社区", "简书", "https://www.jianshu.com/"},
        {"问答 / 社区", "少数派", "https://sspai.com/"},
        {"问答 / 社区", "Reddit", "https://www.reddit.com/"},
        {"百科 / 知识", "百度百科", "https://baike.baidu.com/"},
        {"百科 / 知识", "百度学术", "https://xueshu.baidu.com/"},
        {"百科 / 知识", "维基百科", "https://zh.wikipedia.org/"},
        {"百科 / 知识", "百度经验", "https://jingyan.baidu.com/"},
        {"百科 / 知识", "果壳", "https://www.guokr.com/"},
        {"百科 / 知识", "中国知网", "https://www.cnki.net/"},
        {"百科 / 知识", "RFC Editor", "https://www.rfc-editor.org/"},
        {"资讯 / 媒体", "IT之家", "https://www.ithome.com/"},
        {"资讯 / 媒体", "36氪", "https://36kr.com/"},
        {"资讯 / 媒体", "虎嗅", "https://www.huxiu.com/"},
        {"资讯 / 媒体", "腾讯新闻", "https://news.qq.com/"},
        {"资讯 / 媒体", "搜狐", "https://www.sohu.com/"},
        {"资讯 / 媒体", "网易新闻", "https://news.163.com/"},
        {"资讯 / 媒体", "新浪", "https://www.sina.com.cn/"},
        {"资讯 / 媒体", "澎湃新闻", "https://www.thepaper.cn/"},
        {"资讯 / 媒体", "Solidot", "https://www.solidot.org/"},
        {"资讯 / 媒体", "BBC 中文", "https://www.bbc.com/zhongwen/simp"},
        {"工具 / 实用", "Windy 风场", "https://www.windy.com/"},
        {"工具 / 实用", "中国天气网", "https://www.weather.com.cn/"},
        {"工具 / 实用", "高德地图", "https://www.amap.com/"},
        {"工具 / 实用", "OpenStreetMap", "https://www.openstreetmap.org/"},
        {"工具 / 实用", "小飞机网盘", "https://share.feijipan.com/"},
        {"工具 / 实用", "腾讯文档", "https://docs.qq.com/"},
        {"工具 / 实用", "在线 HTML 预览", "https://htmledit.square7.ch/"},
        {"工具 / 实用", "JSON 格式化", "https://www.json.cn/"},
        {"工具 / 实用", "MDN 参考", "https://developer.mozilla.org/"},
        {"官方 / 常用", "钉钉", "https://www.dingtalk.com/"},
        {"官方 / 常用", "飞书", "https://www.feishu.cn/"},
        {"官方 / 常用", "WPS  Office", "https://www.wps.cn/"},
        {"官方 / 常用", "腾讯会议", "https://meeting.tencent.com/"},
        {"官方 / 常用", "QQ 邮箱", "https://mail.qq.com/"},
        {"官方 / 常用", "网易邮箱", "https://mail.163.com/"},
        {"官方 / 常用", "百度网盘", "https://pan.baidu.com/"},
        {"官方 / 常用", "快手", "https://www.kuaishou.com/"},
        {"官方 / 常用", "哔哩哔哩直播", "https://live.bilibili.com/"},
        {"技术 / 文档", "Docker", "https://www.docker.com/"},
        {"技术 / 文档", "Kubernetes", "https://kubernetes.io/zh-cn/"},
        {"技术 / 文档", "Nginx", "https://nginx.org/"},
        {"技术 / 文档", "Apache", "https://www.apache.org/"},
        {"技术 / 文档", "Git", "https://git-scm.com/"},
        {"技术 / 文档", "Maven 中央仓库", "https://repo1.maven.org/maven2/"},
        {"技术 / 文档", "npm", "https://www.npmjs.com/"},
        {"技术 / 文档", "VS Code", "https://code.visualstudio.com/"},
        {"技术 / 文档", "JetBrains", "https://www.jetbrains.com/"},
        {"技术 / 文档", "Flutter", "https://flutter.dev/"},
        {"技术 / 文档", "Go 语言", "https://go.dev/"},
        {"技术 / 文档", "Rust 语言", "https://www.rust-lang.org/"},
        {"技术 / 文档", "MySQL", "https://www.mysql.com/"},
        {"技术 / 文档", "Redis", "https://redis.io/"},
        {"技术 / 文档", "PostgreSQL", "https://www.postgresql.org/"},
        {"技术 / 文档", "Postman", "https://www.postman.com/"},
        {"技术 / 文档", "Postwoman / Hoppscotch", "https://hoppscotch.io/"},
        {"技术 / 文档", "正则表达式测试", "https://regex101.com/"},
        {"视频 / 影音", "AcFun", "https://www.acfun.cn/"},
        {"视频 / 影音", "腾讯微视", "https://weishi.qq.com/"},
        {"视频 / 影音", "好看视频", "https://haokan.baidu.com/"},
        {"视频 / 影音", "央视网", "https://www.cctv.com/"},
        {"问答 / 社区", "Quora", "https://www.quora.com/"},
        {"问答 / 社区", "搜狗问问", "https://wenwen.sogou.com/"},
        {"问答 / 社区", "360 问答", "https://wenda.so.com/"},
        {"百科 / 知识", "MBA 智库", "https://wiki.mbalib.com/"},
        {"百科 / 知识", "中国大百科全书", "https://www.zgbk.com/"},
        {"资讯 / 媒体", "界面新闻", "https://www.jiemian.com/"},
        {"资讯 / 媒体", "钛媒体", "https://www.tmtpost.com/"},
        {"资讯 / 媒体", "品玩", "https://www.pingwest.com/"},
        {"资讯 / 媒体", "cnBeta", "https://www.cnbeta.com.tw/"},
        {"资讯 / 媒体", "新华网", "https://www.xinhuanet.com/"},
        {"资讯 / 媒体", "人民网", "http://www.people.com.cn/"},
        {"资讯 / 媒体", "第一财经", "https://www.yicai.com/"},
        {"工具 / 实用", "有道翻译", "https://fanyi.youdao.com/"},
        {"工具 / 实用", "百度翻译", "https://fanyi.baidu.com/"},
        {"工具 / 实用", "草料二维码", "https://cli.im/"},
        {"工具 / 实用", "站长工具", "https://tool.chinaz.com/"},
        {"工具 / 实用", "Canva 可画", "https://www.canva.cn/"},
        {"工具 / 实用", "Unicode 字符表", "https://www.unicode.org/charts/"},
        {"官方 / 常用", "UC 浏览器", "https://www.uc.cn/"},
        {"官方 / 常用", "夸克网盘", "https://www.myquark.cn/"},
        {"官方 / 常用", "夸克浏览器", "https://www.quark.cn/"},
        {"官方 / 常用", "搜狗搜索", "https://www.sogou.com/"},
        {"官方 / 常用", "360 搜索", "https://www.so.com/"},
        {"官方 / 常用", "必应", "https://www.bing.com/"},
        {"官方 / 常用", "Google", "https://www.google.com/"},
        {"官方 / 常用", "DuckDuckGo", "https://duckduckgo.com/"},
        {"官方 / 常用", "元宝搜索", "https://so.qq.com/"},
        {"官方 / 常用", "字节跳动", "https://www.bytedance.com/"},
        {"官方 / 常用", "华为", "https://www.huawei.com/cn/"},
        {"官方 / 常用", "小米", "https://www.mi.com/"},
        {"官方 / 常用", "OPPO", "https://www.oppo.com/cn/"},
        {"官方 / 常用", "vivo", "https://www.vivo.com.cn/"},
        {"官方 / 常用", "阿里云盘", "https://www.alipan.com/"},
        {"官方 / 常用", "115 网盘", "https://115.com/"},
        {"官方 / 常用", "天翼云盘", "https://cloud.189.cn/"},
        {"官方 / 常用", "中国移动云盘", "https://yun.139.com/"},
        {"官方 / 常用", "网易云音乐", "https://music.163.com/"},
        {"官方 / 常用", "QQ 音乐", "https://y.qq.com/"},
        {"官方 / 常用", "酷狗音乐", "https://www.kugou.com/"},
        {"官方 / 常用", "哔哩哔哩漫画", "https://manga.bilibili.com/"},
        {"官方 / 常用", "起点中文网", "https://www.qidian.com/"},
        {"官方 / 常用", "晋江文学城", "https://www.jjwxc.net/"},
        {"官方 / 常用", "12306", "https://www.12306.cn/"},
        {"官方 / 常用", "国家企业信用信息公示系统", "https://www.gsxt.gov.cn/"},
        {"技术 / 文档", "知乎专栏", "https://zhuanlan.zhihu.com/"},
        {"技术 / 文档", "微信公众平台", "https://mp.weixin.qq.com/"},
        {"技术 / 文档", "百度文库", "https://wenku.baidu.com/"},
        {"技术 / 文档", "豆丁网", "https://www.docin.com/"},
        {"技术 / 文档", "道客巴巴", "https://www.doc88.com/"},
        {"技术 / 文档", "npm", "https://www.npmjs.com/"},
        {"技术 / 文档", "PyPI", "https://pypi.org/"},
        {"技术 / 文档", "Maven Repository", "https://mvnrepository.com/"},
        {"技术 / 文档", "Docker Hub", "https://hub.docker.com/"},
        {"技术 / 文档", "GitLab", "https://gitlab.com/"},
        {"技术 / 文档", "StackExchange", "https://stackexchange.com/"},
        {"技术 / 文档", "Dev.to", "https://dev.to/"},
        {"技术 / 文档", "Medium", "https://medium.com/"},
        {"技术 / 文档", "FreeCodeCamp", "https://www.freecodecamp.org/"},
        {"技术 / 文档", "LeetCode", "https://leetcode.cn/"},
        {"技术 / 文档", "牛客网", "https://www.nowcoder.com/"},
        {"技术 / 文档", "力扣", "https://leetcode.com/"},
        {"技术 / 文档", "Kaggle", "https://www.kaggle.com/"},
        {"技术 / 文档", "Hugging Face", "https://huggingface.co/"},
        {"技术 / 文档", "Papers with Code", "https://paperswithcode.com/"},
        {"技术 / 文档", "arXiv", "https://arxiv.org/"},
        {"技术 / 文档", "Google Scholar", "https://scholar.google.com/"},
        {"技术 / 文档", "Semantic Scholar", "https://www.semanticscholar.org/"},
        {"技术 / 文档", "Rust 文档", "https://doc.rust-lang.org/"},
        {"技术 / 文档", "Go 文档", "https://go.dev/doc/"},
        {"技术 / 文档", "Kotlin", "https://kotlinlang.org/"},
        {"技术 / 文档", "Swift", "https://swift.org/"},
        {"技术 / 文档", "TypeScript", "https://www.typescriptlang.org/"},
        {"技术 / 文档", "Spring", "https://spring.io/"},
        {"技术 / 文档", "Django", "https://www.djangoproject.com/"},
        {"技术 / 文档", "Flask", "https://flask.palletsprojects.com/"},
        {"技术 / 文档", "FastAPI", "https://fastapi.tiangolo.com/"},
        {"技术 / 文档", "Qt", "https://www.qt.io/"},
        {"视频 / 影音", "快手", "https://www.kuaishou.com/"},
        {"视频 / 影音", "AcFun", "https://www.acfun.cn/"},
        {"视频 / 影音", "好看视频", "https://haokan.baidu.com/"},
        {"视频 / 影音", "腾讯微视", "https://weishi.qq.com/"},
        {"视频 / 影音", "YouTube", "https://www.youtube.com/"},
        {"视频 / 影音", "Vimeo", "https://vimeo.com/"},
        {"视频 / 影音", "TED", "https://www.ted.com/"},
        {"视频 / 影音", "网易公开课", "https://open.163.com/"},
        {"视频 / 影音", "中国大学 MOOC", "https://www.icourse163.org/"},
        {"视频 / 影音", "Coursera", "https://www.coursera.org/"},
        {"视频 / 影音", "Khan Academy", "https://www.khanacademy.org/"},
        {"问答 / 社区", "Quora", "https://www.quora.com/"},
        {"问答 / 社区", "搜狗问问", "https://wenwen.sogou.com/"},
        {"问答 / 社区", "360 问答", "https://wenda.so.com/"},
        {"问答 / 社区", "Hacker News", "https://news.ycombinator.com/"},
        {"问答 / 社区", "Product Hunt", "https://www.producthunt.com/"},
        {"问答 / 社区", "百度经验", "https://jingyan.baidu.com/"},
        {"百科 / 知识", "搜狗百科", "https://baike.sogou.com/"},
        {"百科 / 知识", "MBA 智库", "https://wiki.mbalib.com/"},
        {"百科 / 知识", "中国大百科全书", "https://www.zgbk.com/"},
        {"百科 / 知识", "百度学术", "https://xueshu.baidu.com/"},
        {"百科 / 知识", "中国知网", "https://www.cnki.net/"},
        {"百科 / 知识", "RFC Editor", "https://www.rfc-editor.org/"},
        {"百科 / 知识", "arXiv", "https://arxiv.org/"},
        {"百科 / 知识", "Nature", "https://www.nature.com/"},
        {"资讯 / 媒体", "澎湃新闻", "https://www.thepaper.cn/"},
        {"资讯 / 媒体", "界面新闻", "https://www.jiemian.com/"},
        {"资讯 / 媒体", "钛媒体", "https://www.tmtpost.com/"},
        {"资讯 / 媒体", "第一财经", "https://www.yicai.com/"},
        {"资讯 / 媒体", "新华网", "https://www.xinhuanet.com/"},
        {"资讯 / 媒体", "人民网", "http://www.people.com.cn/"},
        {"资讯 / 媒体", "央视网", "https://www.cctv.com/"},
        {"资讯 / 媒体", "BBC 中文", "https://www.bbc.com/zhongwen/simp"},
        {"资讯 / 媒体", "Reuters", "https://www.reuters.com/"},
        {"资讯 / 媒体", "The Verge", "https://www.theverge.com/"},
        {"资讯 / 媒体", "Ars Technica", "https://arstechnica.com/"},
        {"资讯 / 媒体", "Engadget", "https://www.engadget.com/"},
        {"工具 / 实用", "百度图片", "https://image.baidu.com/"},
        {"工具 / 实用", "有道词典", "https://dict.youdao.com/"},
        {"工具 / 实用", "百度地图", "https://map.baidu.com/"},
        {"工具 / 实用", "腾讯地图", "https://map.qq.com/"},
        {"工具 / 实用", "Google 翻译", "https://translate.google.com/"},
        {"工具 / 实用", "DeepL", "https://www.deepl.com/translator"},
        {"工具 / 实用", "草料二维码", "https://cli.im/"},
        {"工具 / 实用", "TinyPNG", "https://tinypng.com/"},
        {"工具 / 实用", "Canva 可画", "https://www.canva.cn/"},
        {"工具 / 实用", "ProcessOn", "https://www.processon.com/"},
        {"工具 / 实用", "Excalidraw", "https://excalidraw.com/"},
        {"工具 / 实用", "CodePen", "https://codepen.io/"},
        {"工具 / 实用", "JSFiddle", "https://jsfiddle.net/"},
        {"工具 / 实用", "StackBlitz", "https://stackblitz.com/"},
        {"工具 / 实用", "regex101", "https://regex101.com/"},
        {"工具 / 实用", "JSON.cn", "https://www.json.cn/"},
        {"工具 / 实用", "站长工具", "https://tool.chinaz.com/"},
        {"工具 / 实用", "IP 查询", "https://www.ip138.com/"},
        {"工具 / 实用", "Archive.org", "https://archive.org/"},
        {"工具 / 实用", "Wayback Machine", "https://web.archive.org/"},
        {"工具 / 实用", "Common Crawl", "https://index.commoncrawl.org/"},
        {"工具 / 实用", "Windy 风场", "https://www.windy.com/"},
        {"工具 / 实用", "Zoom Earth", "https://zoom.earth/"},
        {"工具 / 实用", "地球天气", "https://www.ventusky.com/"},
        {"官方 / 常用", "凤凰网", "https://www.ifeng.com/"},
        {"官方 / 常用", "中华网", "https://www.china.com/"},
        {"官方 / 常用", "观察者网", "https://www.guancha.cn/"},
        {"官方 / 常用", "虎嗅", "https://www.huxiu.com/"},
        {"官方 / 常用", "爱范儿", "https://www.ifanr.com/"},
        {"官方 / 常用", "什么值得买", "https://www.smzdm.com/"},
        {"官方 / 常用", "淘宝", "https://www.taobao.com/"},
        {"官方 / 常用", "京东", "https://www.jd.com/"},
        {"官方 / 常用", "拼多多", "https://www.pinduoduo.com/"},
        {"官方 / 常用", "唯品会", "https://www.vip.com/"},
        {"官方 / 常用", "苏宁易购", "https://www.suning.com/"},
        {"官方 / 常用", "美团", "https://www.meituan.com/"},
        {"官方 / 常用", "大众点评", "https://www.dianping.com/"},
        {"官方 / 常用", "携程", "https://www.ctrip.com/"},
        {"官方 / 常用", "去哪儿", "https://www.qunar.com/"},
        {"官方 / 常用", "飞猪", "https://www.fliggy.com/"},
        {"官方 / 常用", "高德地图", "https://www.amap.com/"},
        {"官方 / 常用", "百度地图", "https://map.baidu.com/"},
        {"官方 / 常用", "腾讯地图", "https://map.qq.com/"},
        {"官方 / 常用", "中国政府网", "https://www.gov.cn/"},
        {"官方 / 常用", "国家统计局", "https://www.stats.gov.cn/"},
        {"官方 / 常用", "工信部", "https://www.miit.gov.cn/"},
        {"官方 / 常用", "教育部", "http://www.moe.gov.cn/"},
        {"官方 / 常用", "中国人民银行", "http://www.pbc.gov.cn/"},
        {"官方 / 常用", "中央气象台", "https://www.nmc.cn/"},
        {"官方 / 常用", "中国天气网", "https://www.weather.com.cn/"},
        {"官方 / 常用", "Windy", "https://www.windy.com/"},
        {"官方 / 常用", "中央广播电视总台", "https://www.cctv.com/"},
        {"官方 / 常用", "学习强国", "https://www.xuexi.cn/"},
        {"百科 / 知识", "万方数据", "https://www.wanfangdata.com.cn/"},
        {"百科 / 知识", "维普", "https://www.cqvip.com/"},
        {"百科 / 知识", "超星", "https://www.chaoxing.com/"},
        {"百科 / 知识", "读秀", "https://www.duxiu.com/"},
        {"百科 / 知识", "Google Books", "https://books.google.com/"},
        {"百科 / 知识", "Project Gutenberg", "https://www.gutenberg.org/"},
        {"百科 / 知识", "IEEE Xplore", "https://ieeexplore.ieee.org/"},
        {"百科 / 知识", "ACM Digital Library", "https://dl.acm.org/"},
        {"百科 / 知识", "SpringerLink", "https://link.springer.com/"},
        {"百科 / 知识", "Wiley Online", "https://onlinelibrary.wiley.com/"},
        {"百科 / 知识", "ScienceDirect", "https://www.sciencedirect.com/"},
        {"百科 / 知识", "PubMed", "https://pubmed.ncbi.nlm.nih.gov/"},
        {"百科 / 知识", "CrossRef", "https://search.crossref.org/"},
        {"百科 / 知识", "ORCID", "https://orcid.org/"},
        {"百科 / 知识", "Internet Archive Scholar", "https://scholar.archive.org/"},
        {"百科 / 知识", "CORE", "https://core.ac.uk/"},
        {"百科 / 知识", "OPENALEX", "https://openalex.org/"},
        {"百科 / 知识", "NASA", "https://www.nasa.gov/"},
        {"百科 / 知识", "NOAA", "https://www.noaa.gov/"},
        {"百科 / 知识", "ESA", "https://www.esa.int/"},
        {"百科 / 知识", "National Geographic", "https://www.nationalgeographic.com/"},
        {"百科 / 知识", "ScienceDaily", "https://www.sciencedaily.com/"},
        {"百科 / 知识", "Phys.org", "https://phys.org/"},
        {"百科 / 知识", "丁香园", "https://www.dxy.cn/"},
        {"技术 / 文档", "驱动之家", "https://www.mydrivers.com/"},
        {"技术 / 文档", "太平洋电脑网", "https://www.pconline.com.cn/"},
        {"技术 / 文档", "中关村在线", "https://www.zol.com.cn/"},
        {"技术 / 文档", "IT168", "https://www.it168.com/"},
        {"技术 / 文档", "TesterHome", "https://testerhome.com/"},
        {"技术 / 文档", "V2EX", "https://www.v2ex.com/"},
        {"技术 / 文档", "Android Developers", "https://developer.android.com/"},
        {"技术 / 文档", "Apple Developer", "https://developer.apple.com/"},
        {"技术 / 文档", "Microsoft Learn", "https://learn.microsoft.com/"},
        {"技术 / 文档", "Google Developers", "https://developers.google.com/"},
        {"技术 / 文档", "Cloudflare Docs", "https://developers.cloudflare.com/"},
        {"技术 / 文档", "Nginx 文档", "https://nginx.org/en/docs/"},
        {"技术 / 文档", "PostgreSQL 文档", "https://www.postgresql.org/docs/"},
        {"技术 / 文档", "MySQL 文档", "https://dev.mysql.com/doc/"},
        {"技术 / 文档", "Redis 文档", "https://redis.io/docs/"},
        {"技术 / 文档", "Elasticsearch", "https://www.elastic.co/guide/"},
        {"视频 / 影音", "凤凰视频", "https://v.ifeng.com/"},
        {"视频 / 影音", "央视影音", "https://ysp.cctv.cn/"},
        {"视频 / 影音", "梨视频", "https://www.pearvideo.com/"},
        {"问答 / 社区", "百度经验", "https://jingyan.baidu.com/"},
        {"问答 / 社区", "宝宝知道", "https://baobao.baidu.com/"},
        {"问答 / 社区", "V2EX", "https://www.v2ex.com/"},
        {"工具 / 实用", "站酷", "https://www.zcool.com.cn/"},
        {"工具 / 实用", "Behance", "https://www.behance.net/"},
        {"工具 / 实用", "Dribbble", "https://dribbble.com/"},
        {"工具 / 实用", "Unsplash", "https://unsplash.com/"},
        {"工具 / 实用", "Pexels", "https://www.pexels.com/"},
        {"工具 / 实用", "Pixabay", "https://pixabay.com/"},
        {"工具 / 实用", "Figma", "https://www.figma.com/"},
        {"工具 / 实用", "稿定设计", "https://www.gaoding.com/"},
        {"工具 / 实用", "百度脑图", "https://naotu.baidu.com/"},
        {"工具 / 实用", "墨刀", "https://modao.cc/"},
        {"工具 / 实用", "腾讯问卷", "https://wj.qq.com/"},
        {"工具 / 实用", "石墨文档", "https://shimo.im/"},
        {"工具 / 实用", "飞书", "https://www.feishu.cn/"},
        {"工具 / 实用", "钉钉", "https://www.dingtalk.com/"},
        {"工具 / 实用", "企业微信", "https://work.weixin.qq.com/"},
        {"工具 / 实用", "Zoom Earth", "https://zoom.earth/"},
        {"工具 / 实用", "Ventusky", "https://www.ventusky.com/"},
        {"工具 / 实用", "Meteologix", "https://meteologix.com/"},
        {"工具 / 实用", "Timeanddate", "https://www.timeanddate.com/"},
        {"工具 / 实用", "Wolfram Alpha", "https://www.wolframalpha.com/"},
        {"工具 / 实用", "OEIS", "https://oeis.org/"},
        {"工具 / 实用", "Have I Been Pwned", "https://haveibeenpwned.com/"},
        {"工具 / 实用", "VirusTotal", "https://www.virustotal.com/"},
        {"工具 / 实用", "URLScan", "https://urlscan.io/"},
        {"工具 / 实用", "GTmetrix", "https://gtmetrix.com/"},
        {"工具 / 实用", "PageSpeed Insights", "https://pagespeed.web.dev/"},
        /* 0.37：提速不以砍源为代价 —— 172 个第三方源 / 137 内容站一条没动，网址大全继续补 */
        {"工具 / 实用", "Windy 天气图", "https://www.windy.com/"},
        {"工具 / 实用", "Windy API", "https://api.windy.com/"},
        {"工具 / 实用", "中央气象台", "http://www.nmc.cn/"},
        {"工具 / 实用", "Earth 风场", "https://earth.nullschool.net/"},
        {"开发 / 代码", "GitHub Explore", "https://github.com/explore"},
        {"开发 / 代码", "GitHub Raw", "https://raw.githubusercontent.com/"},
        {"开发 / 代码", "GitHub Gist", "https://gist.github.com/"},
        {"开发 / 代码", "MDN Web Docs", "https://developer.mozilla.org/"},
        {"开发 / 代码", "StackOverflow", "https://stackoverflow.com/"},
        {"开发 / 代码", "npmjs", "https://www.npmjs.com/"},
        {"开发 / 代码", "PyPI", "https://pypi.org/"},
        {"开发 / 代码", "Gitee", "https://gitee.com/"},
        {"阅读 / 百科", "百度百科", "https://baike.baidu.com/"},
        {"阅读 / 百科", "知乎", "https://www.zhihu.com/"},
        {"阅读 / 百科", "少数派", "https://sspai.com/"},
        {"阅读 / 百科", "InfoQ", "https://www.infoq.cn/"},
        {"阅读 / 百科", "36氪", "https://36kr.com/"},
        {"视频 / 音乐", "哔哩哔哩", "https://www.bilibili.com/"},
        {"视频 / 音乐", "西瓜视频", "https://www.ixigua.com/"},
        {"生活 / 服务", "飞常准", "https://www.variflight.com/"},
        {"生活 / 服务", "12306", "https://www.12306.cn/"}
    };

    /** 别名 → 标准词：搜「B站」也能拿到「哔哩哔哩」那条官网卡 */
    private static final String[][] ALIASES = {
        { "b站", "哔哩哔哩" }, { "b 站", "哔哩哔哩" }, { "bilibili", "哔哩哔哩" },
        { "wechat", "微信" }, { "weixin", "微信" }, { "qq浏览器", "qq浏览器" },
        { "qq browser", "qq浏览器" }, { "元宝", "元宝" }, { "yuanbao", "元宝" },
        { "taobao", "淘宝" }, { "jd", "京东" }, { "jingdong", "京东" },
        { "alipay", "支付宝" }, { "douyin", "抖音" }, { "tiktok", "抖音" },
        { "csdn", "csdn" }, { "juejin", "掘金" }, { "zhihu", "知乎" },
        { "github", "github" }, { "gitee", "gitee" }, { "google", "谷歌" },
        { "microsoft", "微软" }, { "apple", "苹果" }, { "huawei", "华为" },
        { "xiaomi", "小米" }, { "windy", "windy" }, { "万维局", "万维局" },
        { "wwj", "万维局" }, { "飞盘", "小飞机网盘" }, { "feijipan", "小飞机网盘" }
    };
    /** 把一个检索词展开成「原词 + 别名标准词」，用于官网卡匹配 */
    public static String[] expand(String q) {
        String s = q == null ? "" : q.trim().toLowerCase(Locale.US);
        List<String> out = new ArrayList<String>();
        out.add(s);
        for (String[] a : ALIASES) if (a[0].equals(s) && !out.contains(a[1])) out.add(a[1]);
        return out.toArray(new String[0]);
    }

    /**
     * 本地权威官网表，纯静态数据，不是接口。
     * 键是常见检索词（小写），值是 {显示名, 官网地址, 说明}。
     */
    private static final String[][] OFFICIALS = {
        { "qq",       "QQ 官网",              "https://im.qq.com/",            "腾讯 QQ · 即时通讯官方站" },
        { "微信",     "微信官网",             "https://weixin.qq.com/",       "腾讯微信官方站" },
        { "wechat",   "微信官网",             "https://weixin.qq.com/",       "腾讯微信官方站" },
        { "腾讯",     "腾讯官网",             "https://www.tencent.com/",     "腾讯公司官方站" },
        { "百度",     "百度官网",             "https://www.baidu.com/",       "百度官方站" },
        { "淘宝",     "淘宝官网",             "https://www.taobao.com/",      "阿里巴巴淘宝官方站" },
        { "京东",     "京东官网",             "https://www.jd.com/",          "京东官方站" },
        { "支付宝",   "支付宝官网",           "https://www.alipay.com/",      "蚂蚁集团支付宝官方站" },
        { "抖音",     "抖音官网",             "https://www.douyin.com/",      "抖音官方站" },
        { "哔哩哔哩", "哔哩哔哩官网",         "https://www.bilibili.com/",    "B站官方站" },
        { "bilibili", "哔哩哔哩官网",         "https://www.bilibili.com/",    "B站官方站" },
        { "b站",      "哔哩哔哩官网",         "https://www.bilibili.com/",    "B站官方站" },
        { "知乎",     "知乎官网",             "https://www.zhihu.com/",       "知乎官方站" },
        { "csdn",     "CSDN 官网",            "https://www.csdn.net/",        "CSDN 官方站" },
        { "掘金",     "掘金官网",             "https://juejin.cn/",           "稀土掘金官方站" },
        { "微博",     "微博官网",             "https://weibo.com/",           "新浪微博官方站" },
        { "网易",     "网易官网",             "https://www.163.com/",         "网易官方站" },
        { "github",   "GitHub 官网",          "https://github.com/",          "GitHub 官方站" },
        { "gitee",    "Gitee 官网",           "https://gitee.com/",           "码云 Gitee 官方站" },
        { "谷歌",     "Google 官网",          "https://www.google.com/",      "Google 官方站" },
        { "google",   "Google 官网",          "https://www.google.com/",      "Google 官方站" },
        { "微软",     "Microsoft 官网",       "https://www.microsoft.com/",   "微软官方站" },
        { "microsoft","Microsoft 官网",       "https://www.microsoft.com/",   "微软官方站" },
        { "苹果",     "Apple 官网",           "https://www.apple.com.cn/",    "Apple 中国官方站" },
        { "apple",    "Apple 官网",           "https://www.apple.com.cn/",    "Apple 中国官方站" },
        { "华为",     "华为官网",             "https://www.huawei.com/cn/",   "华为中国官方站" },
        { "小米",     "小米官网",             "https://www.mi.com/",          "小米官方站" },
        { "windy",    "Windy 官网",           "https://www.windy.com/",       "Windy · 全球风场与天气可视化" },
        { "元宝",     "腾讯元宝官网",         "https://yuanbao.tencent.com/", "腾讯元宝 AI 助手官方站" },
        { "qq浏览器", "QQ 浏览器官网",        "https://browser.qq.com/",      "腾讯 QQ 浏览器官方站" },
        { "万维局",   "万维局浏览器",         "https://share.feijipan.com/s/XcyGO4fr", "作者的作品 · 置顶" },
        // ---- 0.12 扩充 ----
        { "腾讯视频", "腾讯视频官网",         "https://v.qq.com/",            "腾讯视频官方站" },
        { "爱奇艺",   "爱奇艺官网",           "https://www.iqiyi.com/",       "爱奇艺官方站" },
        { "优酷",     "优酷官网",             "https://www.youku.com/",       "优酷官方站" },
        { "芒果tv",   "芒果 TV 官网",         "https://www.mgtv.com/",        "芒果 TV 官方站" },
        { "西瓜视频", "西瓜视频官网",         "https://www.ixigua.com/",      "西瓜视频官方站" },
        { "小红书",   "小红书官网",           "https://www.xiaohongshu.com/", "小红书官方站" },
        { "豆瓣",     "豆瓣官网",             "https://www.douban.com/",      "豆瓣官方站" },
        { "贴吧",     "百度贴吧",             "https://tieba.baidu.com/",     "百度贴吧官方站" },
        { "搜狐",     "搜狐官网",             "https://www.sohu.com/",        "搜狐官方站" },
        { "新浪",     "新浪官网",             "https://www.sina.com.cn/",     "新浪官方站" },
        { "网易新闻", "网易新闻官网",         "https://news.163.com/",        "网易新闻官方站" },
        { "澎湃",     "澎湃新闻官网",         "https://www.thepaper.cn/",     "澎湃新闻官方站" },
        { "36氪",     "36氪官网",             "https://36kr.com/",            "36氪官方站" },
        { "虎嗅",     "虎嗅官网",             "https://www.huxiu.com/",       "虎嗅官方站" },
        { "少数派",   "少数派官网",           "https://sspai.com/",           "少数派官方站" },
        { "简书",     "简书官网",             "https://www.jianshu.com/",     "简书官方站" },
        { "博客园",   "博客园官网",           "https://www.cnblogs.com/",     "博客园官方站" },
        { "51cto",    "51CTO 官网",           "https://www.51cto.com/",       "51CTO 官方站" },
        { "infoq",    "InfoQ 官网",           "https://www.infoq.cn/",        "InfoQ 官方站" },
        { "开源中国", "开源中国官网",         "https://www.oschina.net/",     "开源中国官方站" },
        { "segmentfault", "SegmentFault 官网", "https://segmentfault.com/",   "SegmentFault 官方站" },
        { "v2ex",     "V2EX 官网",            "https://www.v2ex.com/",        "V2EX 官方站" },
        { "stackoverflow", "Stack Overflow 官网", "https://stackoverflow.com/", "Stack Overflow 官方站" },
        { "mdn",      "MDN Web Docs",         "https://developer.mozilla.org/zh-CN/", "Mozilla 开发者文档" },
        { "w3c",      "W3C 官网",             "https://www.w3.org/",          "万维网联盟官方站" },
        { "菜鸟教程", "菜鸟教程官网",         "https://www.runoob.com/",      "菜鸟教程官方站" },
        { "w3school", "W3School 中文站",      "https://www.w3school.com.cn/", "W3School 中文官方站" },
        { "python",   "Python 官网",          "https://www.python.org/",      "Python 官方站" },
        { "nodejs",   "Node.js 官网",         "https://nodejs.org/",          "Node.js 官方站" },
        { "vue",      "Vue.js 官网",          "https://cn.vuejs.org/",        "Vue.js 中文官方站" },
        { "react",    "React 官网",           "https://react.dev/",           "React 官方站" },
        { "android",  "Android 开发者",       "https://developer.android.google.cn/", "Android 官方开发者站" },
        { "腾讯云",   "腾讯云官网",           "https://cloud.tencent.com/",   "腾讯云官方站" },
        { "阿里云",   "阿里云官网",           "https://www.aliyun.com/",      "阿里云官方站" },
        { "华为云",   "华为云官网",           "https://www.huaweicloud.com/", "华为云官方站" },
        { "天猫",     "天猫官网",             "https://www.tmall.com/",       "天猫官方站" },
        { "拼多多",   "拼多多官网",           "https://www.pinduoduo.com/",   "拼多多官方站" },
        { "美团",     "美团官网",             "https://www.meituan.com/",     "美团官方站" },
        { "滴滴",     "滴滴官网",             "https://www.didiglobal.com/",  "滴滴官方站" },
        { "携程",     "携程官网",             "https://www.ctrip.com/",       "携程官方站" },
        { "12306",    "中国铁路 12306",       "https://www.12306.cn/",        "铁路官方购票站" },
        { "知网",     "中国知网",             "https://www.cnki.net/",        "中国知网官方站" },
        { "百度学术", "百度学术",             "https://xueshu.baidu.com/",    "百度学术官方站" },
        { "果壳",     "果壳官网",             "https://www.guokr.com/",       "果壳官方站" },
        { "高德",     "高德地图",             "https://www.amap.com/",        "高德地图官方站" },
        { "天气",     "中国天气网",           "https://www.weather.com.cn/",  "中国气象局官方天气站" },
        { "腾讯文档", "腾讯文档",             "https://docs.qq.com/",         "腾讯文档官方站" },
        { "小飞机网盘", "小飞机网盘",         "https://share.feijipan.com/",  "小飞机网盘官方站" },
        { "youtube",  "YouTube 官网",         "https://www.youtube.com/",     "YouTube 官方站" },
        { "reddit",   "Reddit 官网",          "https://www.reddit.com/",      "Reddit 官方站" },
        { "wikipedia","维基百科",             "https://zh.wikipedia.org/",    "维基百科中文站" },
        { "openstreetmap", "OpenStreetMap",   "https://www.openstreetmap.org/", "开放街图官方站" },
        { "chatgpt",  "ChatGPT 官网",         "https://chatgpt.com/",         "OpenAI ChatGPT 官方站" },
        { "openai",   "OpenAI 官网",          "https://openai.com/",          "OpenAI 官方站" },
        { "uc",       "UC 浏览器官网",        "https://www.uc.cn/",           "UC 浏览器官方站" },
        { "夸克",     "夸克官网",             "https://www.quark.cn/",        "夸克官方站" },
        { "夸克网盘", "夸克网盘",             "https://www.myquark.cn/",      "夸克网盘官方站" },
        { "搜狗",     "搜狗搜索",             "https://www.sogou.com/",       "搜狗搜索官方站" },
        { "360搜索",  "360 搜索",             "https://www.so.com/",          "360 搜索官方站" },
        { "必应",     "必应搜索",             "https://www.bing.com/",        "微软必应官方站" },
        { "bing",     "Bing 官网",            "https://www.bing.com/",        "微软 Bing 官方站" },
        { "duckduckgo","DuckDuckGo 官网",     "https://duckduckgo.com/",      "DuckDuckGo 官方站" },
        { "元宝搜索", "元宝搜索",             "https://so.qq.com/",           "腾讯元宝搜索官方站" },
        { "oppo",     "OPPO 官网",            "https://www.oppo.com/cn/",     "OPPO 官方站" },
        { "vivo",     "vivo 官网",            "https://www.vivo.com.cn/",     "vivo 官方站" },
        { "字节",     "字节跳动官网",         "https://www.bytedance.com/",   "字节跳动官方站" },
        { "阿里云盘", "阿里云盘",             "https://www.alipan.com/",      "阿里云盘官方站" },
        { "115",      "115 网盘",             "https://115.com/",             "115 官方站" },
        { "天翼云盘", "天翼云盘",             "https://cloud.189.cn/",        "天翼云盘官方站" },
        { "网易云音乐","网易云音乐官网",       "https://music.163.com/",       "网易云音乐官方站" },
        { "qq音乐",   "QQ 音乐官网",          "https://y.qq.com/",            "QQ 音乐官方站" },
        { "起点",     "起点中文网",           "https://www.qidian.com/",      "起点官方站" },
        { "晋江",     "晋江文学城",           "https://www.jjwxc.net/",       "晋江官方站" },
        { "leetcode", "力扣官网",             "https://leetcode.cn/",         "力扣官方站" },
        { "牛客",     "牛客网",               "https://www.nowcoder.com/",    "牛客官方站" },
        { "arxiv",    "arXiv 官网",           "https://arxiv.org/",           "arXiv 官方站" },
        { "huggingface","Hugging Face 官网",  "https://huggingface.co/",      "Hugging Face 官方站" },
        { "kaggle",   "Kaggle 官网",          "https://www.kaggle.com/",      "Kaggle 官方站" },
        { "npm",      "npm 官网",             "https://www.npmjs.com/",       "npm 官方站" },
        { "pypi",     "PyPI 官网",            "https://pypi.org/",            "PyPI 官方站" },
        { "docker",   "Docker 官网",          "https://www.docker.com/",      "Docker 官方站" },
        { "gitlab",   "GitLab 官网",          "https://gitlab.com/",          "GitLab 官方站" },
        { "kubernetes","Kubernetes 官网",     "https://kubernetes.io/",       "Kubernetes 官方站" },
        { "flutter",  "Flutter 官网",         "https://flutter.dev/",         "Flutter 官方站" },
        { "typescript","TypeScript 官网",     "https://www.typescriptlang.org/", "TypeScript 官方站" },
        { "rust",     "Rust 官网",            "https://www.rust-lang.org/",   "Rust 官方站" },
        { "go",       "Go 官网",              "https://go.dev/",              "Go 官方站" },
        { "spring",   "Spring 官网",          "https://spring.io/",           "Spring 官方站" },
        { "中国大学mooc","中国大学 MOOC",     "https://www.icourse163.org/",  "中国大学 MOOC 官方站" },
        { "coursera", "Coursera 官网",        "https://www.coursera.org/",    "Coursera 官方站" },
        { "ted",      "TED 官网",             "https://www.ted.com/",         "TED 官方站" },
        { "archive",  "Internet Archive",     "https://archive.org/",         "互联网档案馆官方站" },
        { "凤凰网",   "凤凰网官网",           "https://www.ifeng.com/",       "凤凰新媒体官方站" },
        { "观察者",   "观察者网",             "https://www.guancha.cn/",      "观察者网官方站" },
        { "爱范儿",   "爱范儿",               "https://www.ifanr.com/",       "爱范儿官方站" },
        { "什么值得买","什么值得买",           "https://www.smzdm.com/",       "值友官方站" },
        { "中国政府网","中国政府网",           "https://www.gov.cn/",          "国务院官方站" },
        { "国家统计局","国家统计局",           "https://www.stats.gov.cn/",    "国家统计局官方站" },
        { "工信部",   "工业和信息化部",       "https://www.miit.gov.cn/",     "工信部官方站" },
        { "教育部",   "教育部",               "http://www.moe.gov.cn/",       "教育部官方站" },
        { "央行",     "中国人民银行",         "http://www.pbc.gov.cn/",       "央行官方站" },
        { "中央气象台","中央气象台",           "https://www.nmc.cn/",          "中央气象台官方站" },
        { "中国天气", "中国天气网",           "https://www.weather.com.cn/",  "中国气象局官方站" },
        { "nasa",     "NASA 官网",            "https://www.nasa.gov/",        "NASA 官方站" },
        { "noaa",     "NOAA 官网",            "https://www.noaa.gov/",        "NOAA 官方站" },
        { "esa",      "ESA 官网",             "https://www.esa.int/",         "欧洲航天局官方站" },
        { "gutenberg","Project Gutenberg",    "https://www.gutenberg.org/",   "古腾堡计划官方站" },
        { "ieee",     "IEEE 官网",            "https://www.ieee.org/",        "IEEE 官方站" },
        { "acm",      "ACM 官网",             "https://www.acm.org/",         "ACM 官方站" },
        { "pubmed",   "PubMed",               "https://pubmed.ncbi.nlm.nih.gov/", "PubMed 官方站" },
        { "万方",     "万方数据",             "https://www.wanfangdata.com.cn/", "万方官方站" },
        { "丁香园",   "丁香园",               "https://www.dxy.cn/",          "丁香园官方站" },
        { "站酷",     "站酷",                 "https://www.zcool.com.cn/",    "站酷官方站" },
        { "figma",    "Figma 官网",           "https://www.figma.com/",       "Figma 官方站" },
        { "飞书",     "飞书官网",             "https://www.feishu.cn/",       "飞书官方站" },
        { "钉钉",     "钉钉官网",             "https://www.dingtalk.com/",    "钉钉官方站" },
        { "企业微信", "企业微信",             "https://work.weixin.qq.com/",  "企业微信官方站" },
        { "石墨",     "石墨文档",             "https://shimo.im/",            "石墨官方站" },
        { "mobike",   "美团单车",             "https://www.meituan.com/",     "美团官方站" },
        { "unsplash", "Unsplash 官网",        "https://unsplash.com/",        "Unsplash 官方站" },
        { "pexels",   "Pexels 官网",          "https://www.pexels.com/",      "Pexels 官方站" },
        { "pixabay",  "Pixabay 官网",         "https://pixabay.com/",         "Pixabay 官方站" },
        { "dribbble", "Dribbble 官网",        "https://dribbble.com/",        "Dribbble 官方站" },
        { "wolfram",  "Wolfram Alpha",        "https://www.wolframalpha.com/", "Wolfram 官方站" },
        { "virustotal","VirusTotal",          "https://www.virustotal.com/",  "VirusTotal 官方站" },
        { "pagespeed","PageSpeed Insights",   "https://pagespeed.web.dev/",   "Google PageSpeed 官方站" },
        { "zoom",     "Zoom 官网",            "https://zoom.us/",             "Zoom 官方站" },
        { "notion",   "Notion 官网",          "https://www.notion.so/",       "Notion 官方站" },
        { "obsidian", "Obsidian 官网",        "https://obsidian.md/",         "Obsidian 官方站" },
        { "todoist",  "Todoist 官网",         "https://todoist.com/",         "Todoist 官方站" },
        { "trello",   "Trello 官网",          "https://trello.com/",          "Trello 官方站" },
        { "slack",    "Slack 官网",           "https://slack.com/",           "Slack 官方站" },
        { "discord",  "Discord 官网",         "https://discord.com/",         "Discord 官方站" },
        { "telegram", "Telegram 官网",        "https://telegram.org/",        "Telegram 官方站" },
        // 0.31：16 款应用直达里官网表缺的四条，搜名字也能出蓝底官网卡
        { "飞常准",   "飞常准官网",           "https://www.variflight.com/",  "航班动态官方站" },
        { "keep",     "Keep 官网",            "https://www.gotokeep.com/",    "运动训练官方站" },
        { "饿了么",   "饿了么官网",           "https://www.ele.me/",          "外卖点餐官方站" },
        { "百度地图", "百度地图官网",         "https://map.baidu.com/",       "地图导航官方站" },
    };

    public static final class Item {
        public String title, url, snippet, source;
        public int kind;
        public double score;
        public boolean local;
        Item(String t, String u, String s, String src, int k, boolean l) {
            title = t; url = u; snippet = s; source = src; kind = k; local = l;
        }
    }
    public static final class Out {
        public final List<Item> items = new ArrayList<Item>();
        public final List<Item> officials = new ArrayList<Item>();
        public int localDocs = 0, crawledSites = 0, indexed = 0;
        public long ms = 0;
        public String note = "";
        public boolean fresh = false;   // 本轮是否真的抓到了新内容
        public boolean skippedCrawl = false;  // 0.19 起恒 false：不再自作主张跳过抓站（保留字段兼容）
    }

    /* ================================================================
     * 主入口：抓取 → 自建索引 → 自己 BM25 排序 → 分区
     * ================================================================ */
    public static Out query(Context c, String q, boolean crawl, int maxSites) {
        Out out = new Out();
        long t0 = System.currentTimeMillis();
        String ql = q == null ? "" : q.trim().toLowerCase(Locale.US);
        if (ql.length() == 0) { out.ms = System.currentTimeMillis() - t0; return out; }

        // ① 官网卡：本地表 + 自己算匹配分
        addOfficials(out, ql, q);

        // ② 自己抓站内页 → 自己解析 → 写进自己的索引
        // 0.19：删掉 0.17 的「本地索引 >= 10 条就跳过抓站」。
        // 按版本需求调整（注释已中性化，不收录对话原文）
        // 90 篇旧本地条目当了主力，第三方 42 源只剩 12 可用 / 5 条，结果少得可怜。
        // 现在 crawl 由调用方决定：混合模式只查索引不抓（把并发全让给第三方），
        // 纯自研模式 / 用户手动「扩充索引」才真的抓。绝不自作主张判定「够了」。
        if (crawl) crawlIntoIndex(c, q, maxSites, out);

        // ③ 查自己的索引（分词 + 倒排 + BM25，全在 Index 里）
        try {
            Index.Result lr = Index.search(c, q);
            out.localDocs = lr.docs;
            if (lr.note.length() > 0 && lr.hits.isEmpty()) out.note = lr.note;
            for (Index.Hit h : lr.hits) {
                String host = h.host == null ? Index.hostOfCompat(h.url) : h.host;
                Site st = siteOf(host);
                int kind = st == null ? WEB : st.kind;
                String src = st == null ? (host.length() > 0 ? host : "本地索引") : st.name;
                Item it = new Item(h.title, h.url, h.snippet, src, kind, true);
                it.score = Math.log(1 + Math.max(0, h.score)) * 6.0 + 4.0;
                out.items.add(it);
            }
        } catch (Throwable e) {
            if (out.note.length() == 0) out.note = "本地索引查询失败：" + e.getClass().getSimpleName();
        }

        // ④ 自算加权：短语命中 / 来源权重 / 类型权重 / 官网降权避免刷屏
        String qt = q == null ? "" : q.trim().toLowerCase(Locale.US);
        for (Item it : out.items) {
            String t = it.title == null ? "" : it.title.toLowerCase(Locale.US);
            String s = it.snippet == null ? "" : it.snippet.toLowerCase(Locale.US);
            if (qt.length() > 1 && t.contains(qt)) it.score *= 1.45;
            else if (qt.length() > 1 && s.contains(qt)) it.score *= 1.15;
            if (it.kind == ARTICLE) it.score *= 1.10;
            if (it.kind == VIDEO) it.score *= 1.06;
            if (it.kind == QA) it.score *= 1.02;
        }
        Collections.sort(out.items, new Comparator<Item>() {
            public int compare(Item a, Item b) { return Double.compare(b.score, a.score); }
        });

        // ⑤ 去重（URL + 标题），官网链接从普通结果里剔除（已在官网卡里）
        Set<String> seenU = new HashSet<String>(), seenT = new HashSet<String>();
        for (Item o : out.officials) { seenU.add(canon(o.url)); seenT.add(key(o.title)); }
        List<Item> keep = new ArrayList<Item>();
        for (Item it : out.items) {
            if (!it.url.startsWith("http")) continue;
            if (Guard.isAdResult(it.title, it.url, it.snippet)) continue;
            if (!seenU.add(canon(it.url))) continue;
            String tk = key(it.title);
            if (tk.length() > 4 && !seenT.add(tk)) continue;
            keep.add(it);
            if (keep.size() >= 100) break;
        }
        out.items.clear(); out.items.addAll(keep);

        // 官网卡也参与总分展示，但单独置顶
        if (out.officials.isEmpty() && out.items.isEmpty())
            out.note = "没找到结果。点「扩充索引」加网址，或检查网络后再搜。";
        else if (crawl && !out.fresh && !out.items.isEmpty())
            out.note = "本轮站点没抓到新内容，结果来自已建好的本地自研索引。";
        // 0.19：混合模式 crawl=false（只查索引不抓站）时不写任何「没抓到」提示，
        // 避免让用户以为本地索引是主力、第三方没跑。
        out.ms = System.currentTimeMillis() - t0;
        return out;
    }

    /* ---------------- 官网卡 ---------------- */
    private static void addOfficials(Out out, String ql, String raw) {
        String[] keys = expand(raw);                 // 原词 + 别名标准词（B站 → 哔哩哔哩）
        Map<String, Object[]> best = new LinkedHashMap<String, Object[]>();
        for (int ki = 0; ki < keys.length; ki++) {
            String kw = keys[ki];
            for (String[] row : OFFICIALS) {
                String k = row[0].toLowerCase(Locale.US);
                double s = 0;
                if (kw.equals(k)) s = 100;
                else if (kw.startsWith(k) && kw.length() - k.length() <= 6) s = 72;
                else if (k.startsWith(kw) && kw.length() >= 2) s = 55;
                else if (kw.contains(k) && k.length() >= 2) s = 34;
                if (s <= 0) continue;
                if (ki > 0) s *= 0.9;               // 别名命中略低于原词直命中
                String id = row[2];                  // 按官网 URL 去重
                Object[] prev = best.get(id);
                if (prev == null || s > ((Double) prev[0]).doubleValue())
                    best.put(id, new Object[] { Double.valueOf(s), row });
            }
        }
        List<Object[]> hits = new ArrayList<Object[]>(best.values());
        Collections.sort(hits, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) { return Double.compare(((Double) b[0]).doubleValue(), ((Double) a[0]).doubleValue()); }
        });
        int n = Math.min(3, hits.size());
        for (int i = 0; i < n; i++) {
            String[] row = (String[]) hits.get(i)[1];
            Item it = new Item(row[1], row[2], row[3], "官方站点 · 本地权威表", OFFICIAL, true);
            it.score = ((Double) hits.get(i)[0]).doubleValue();
            out.officials.add(it);
        }
        // 没命中表时不硬造官网，交给自建索引出普通结果
    }

    /* ---------------- 网址大全 / 输入联想 ---------------- */
    public static List<String> catalogGroups() {
        List<String> g = new ArrayList<String>();
        for (String[] r : CATALOG) if (!g.contains(r[0])) g.add(r[0]);
        return g;
    }
    public static List<String[]> catalogOf(String group) {
        List<String[]> out = new ArrayList<String[]>();
        for (String[] r : CATALOG) if (r[0].equals(group)) out.add(r);
        return out;
    }
    public static String[][] catalogAll() { return CATALOG; }
    /** 0.31 单测/状态页用：官网权威表规模与是否收录某个词 */
    public static int officialCount() { return OFFICIALS.length; }
    public static boolean hasOfficial(String key) {
        if (key == null) return false;
        String k = key.toLowerCase(Locale.US);
        for (String[] r : OFFICIALS) if (r[0].toLowerCase(Locale.US).equals(k)) return true;
        return false;
    }

    /** 输入联想：本地静态表 + 站点表，零网络请求 */
    public static List<String> suggest(String q, int limit) {
        List<String> out = new ArrayList<String>();
        String s = q == null ? "" : q.trim().toLowerCase(Locale.US);
        if (s.length() == 0) return out;
        for (String[] row : OFFICIALS) {
            String k = row[0].toLowerCase(Locale.US);
            String name = row[1];
            if ((k.contains(s) || name.toLowerCase(Locale.US).contains(s))
                    && !out.contains(name)) { out.add(name); if (out.size() >= limit) return out; }
        }
        for (String[] r : CATALOG) {
            String name = r[1];
            if (name.toLowerCase(Locale.US).contains(s) && !out.contains(name)) {
                out.add(name); if (out.size() >= limit) return out;
            }
        }
        for (Site t : SITES) if (t.name.toLowerCase(Locale.US).contains(s) && !out.contains(t.name)) {
            out.add(t.name); if (out.size() >= limit) return out;
        }
        return out;
    }

    /* ---------------- 抓取 + 自建索引 ---------------- */
    private static void crawlIntoIndex(final Context c, final String q, int maxSites, final Out out) {
        final List<Site> sites = pickSites(Math.max(1, maxSites));
        final CountDownLatch latch = new CountDownLatch(sites.size());
        final List<Raw> bucket = Collections.synchronizedList(new ArrayList<Raw>());
        final int[] ok = { 0 };

        for (int i = 0; i < sites.size(); i++) {
            final Site st = sites.get(i);
            new Thread(new Runnable() {
                public void run() {
                    try {
                        String u = st.searchTpl.replace("{q}", URLEncoder.encode(Query.core(q), "UTF-8"));
                        Net.Page p = Net.fetch(u, 4500);
                        String html = Util.decode(p.data);
                        List<Raw> got = parse(html, p.finalUrl == null ? u : p.finalUrl, st, q);
                        if (!got.isEmpty()) {
                            synchronized (ok) { ok[0]++; }
                            bucket.addAll(got);
                        }
                    } catch (Throwable e) { /* 单站失败不影响其它站 */ }
                    finally { latch.countDown(); }
                }
            }, "ownsearch-" + st.name).start();
        }
        try { latch.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) {}
        out.crawledSites = ok[0];

        // 去重后写进自己的 SQLite 倒排索引
        Set<String> seen = new HashSet<String>();
        for (Raw r : bucket) {
            if (r.url == null || !r.url.startsWith("http")) continue;
            if (!seen.add(canon(r.url))) continue;
            try {
                Index.Doc d = new Index.Doc(r.url, r.title, r.snippet, r.source + "|" + r.kind);
                Index.put(c, d);
                out.indexed++;
            } catch (Throwable e) { /* 单条入库失败跳过 */ }
            if (out.indexed >= 60) break;
        }
        out.fresh = out.indexed > 0;
        if (out.crawledSites == 0)
            out.note = "各站这一轮都没返回可解析内容（反爬 / 需 JS / 网络），已用已有本地索引出结果。";
    }

    /**
     * 按「文章 / 视频 / 问答 / 网页」轮转取样。
     * 旧版是顺序取 SITES 前 N 个，而前 N 个恰好全是技术文章站，
     * 结果 B站 / 知乎 / 百度百科永远轮不到 —— 这正是「搜不到视频和百科」的原因。
     */
    /** 每类里用户最常搜的站优先；未列出的保持站点表原顺序（稳定排序） */
    private static final String[] PRIORITY = {
        "知乎", "百度知道", "百度贴吧", "SegmentFault", "V2EX", "豆瓣", "StackOverflow",
        "百度百科", "维基百科", "百度学术", "GitHub", "微博",
        "CSDN", "掘金", "博客园", "51CTO", "InfoQ", "简书", "少数派", "36氪",
        "哔哩哔哩", "抖音", "西瓜视频", "优酷", "爱奇艺"
    };
    private static int rank(String name) {
        for (int i = 0; i < PRIORITY.length; i++) if (PRIORITY[i].equals(name)) return i;
        return 1000;
    }

    public static List<Site> pickSites(int n) {
        List<List<Site>> byKind = new ArrayList<List<Site>>();
        for (int k = 0; k <= WEB; k++) byKind.add(new ArrayList<Site>());
        for (Site s : SITES) byKind.get(s.kind).add(s);
        for (int k = 0; k < byKind.size(); k++) {
            Collections.sort(byKind.get(k), new Comparator<Site>() {
                public int compare(Site a, Site b) {
                    int d = rank(a.name) - rank(b.name);
                    return d != 0 ? d : 0;   // 稳定排序，未列出的保持原序
                }
            });
        }
        List<Site> out = new ArrayList<Site>();
        int guard = 0;
        while (out.size() < n && guard++ < 400) {
            boolean added = false;
            for (int k = 0; k < byKind.size() && out.size() < n; k++) {
                List<Site> g = byKind.get(k);
                int idx = countKind(out, k);
                if (idx < g.size()) { out.add(g.get(idx)); added = true; }
            }
            if (!added) break;
        }
        return out;
    }
    private static int countKind(List<Site> l, int k) {
        int n = 0;
        for (Site s : l) if (s.kind == k) n++;
        return n;
    }

    public static final class Raw {
        public String title, url, snippet, source; public int kind;
        Raw(String t, String u, String s, String src, int k) {
            title = t; url = u; snippet = s; source = src; kind = k;
        }
    }

    /* ---------------- 自写 HTML 抽取器 ---------------- */
    private static final Pattern A = Pattern.compile(
        "(?is)<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern WS = Pattern.compile("\\s+");

    static List<Raw> parse(String html, String base, Site st, String q) {
        List<Raw> out = new ArrayList<Raw>();
        if (html == null || html.length() < 80) return out;
        Matcher m = A.matcher(html);
        int guard = 0;
        String ql = q.toLowerCase(Locale.US);
        while (m.find() && guard++ < 600 && out.size() < 18) {
            String href = m.group(1).trim();
            String inner = m.group(2);
            String title = clean(TAG.matcher(inner).replaceAll(" "));
            if (title.length() < 6 || title.length() > 110) continue;
            if (title.startsWith("http") || title.matches("^[\\d\\s\\-|:·/]+$")) continue;
            String u = abs(base, href);
            if (u == null || !u.startsWith("http")) continue;
            String host = Index.hostOfCompat(u);
            // 同站内容优先；外链只有命中查询词才收
            boolean own = host.endsWith(st.host) || st.host.endsWith(host);
            String tl = title.toLowerCase(Locale.US);
            if (!own && !(tl.contains(ql) && ql.length() > 1)) continue;
            // 明显导航词过滤
            if (isNav(title)) continue;
            // 摘要：取锚点后一小段可见文本
            int from = Math.min(html.length(), m.end());
            String tail = clean(TAG.matcher(html.substring(from, Math.min(html.length(), from + 420))).replaceAll(" "));
            if (tail.length() > 130) tail = tail.substring(0, 130);
            if (tail.length() < 8) tail = title;
            // 0.12：推广 / 赞助 / 广告联盟条目直接丢，不进自建索引
            if (Guard.isAdResult(title, u, tail)) continue;
            String src = own ? st.name : (host.length() > 0 ? host : st.name);
            int kind = own ? st.kind : WEB;
            out.add(new Raw(title, u, tail, src, kind));
        }
        return out;
    }

    private static boolean isNav(String t) {
        String s = t.toLowerCase(Locale.US).trim();
        String[] bad = { "登录", "注册", "下载app", "打开app", "首页", "更多", "下一页", "上一页",
            "意见反馈", "隐私", "帮助中心", "关于作者们", "广告", "推广", "立即下载", "扫码",
            "sign in", "log in", "home", "next", "previous", "cookie", "terms", "privacy",
            "设置", "返回", "分享到", "举报", "收藏", "关注", "全部", "筛选",
            "赞助", "推广", "广告", "商务合作", "联系作者们", "加入作者们", "客户端下载",
            "app下载", "扫码下载", "立即打开", "打开客户端", "查看更多", "换一换",
            "热门推荐", "猜作者喜欢", "相关推荐", "友情链接", "版权所有", "备案" };
        for (String b : bad) if (s.equals(b) || (s.length() < 8 && s.contains(b))) return true;
        return false;
    }
    static String clean(String s) {
        if (s == null) return "";
        String t = Util.strip(s);
        t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
             .replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'");
        return WS.matcher(t).replaceAll(" ").trim();
    }
    static String abs(String base, String href) {
        if (href == null || href.length() == 0) return null;
        String h = href.trim();
        if (h.startsWith("javascript:") || h.startsWith("#") || h.startsWith("mailto:")) return null;
        try {
            if (h.startsWith("//")) return "https:" + h;
            if (h.startsWith("http")) return h;
            return new URL(new URL(base), h).toString();
        } catch (Exception e) { return null; }
    }
    public static String canon(String u) {
        if (u == null) return "";
        int h = u.indexOf('#'); if (h >= 0) u = u.substring(0, h);
        int q = u.indexOf('?');
        // 保留查询词（很多文章页靠 id 查询），只去掉常见追踪参数
        if (q > 0) {
            String base = u.substring(0, q);
            String qs = u.substring(q + 1).replaceAll("(?i)(utm_[^&=]+|from|spm|share_[a-z]+|ref)=[^&]*&?", "");
            u = base + (qs.length() > 0 ? "?" + qs : "");
        }
        return u.toLowerCase(Locale.US).replaceAll("/+$", "");
    }
    static String key(String t) {
        if (t == null) return "";
        return t.replaceAll("\\s+", "").replaceAll("[·|\\-—_/]", "").toLowerCase(Locale.US);
    }
    public static Site siteOf(String host) {
        if (host == null) return null;
        String h = host.toLowerCase(Locale.US);
        for (Site s : SITES) if (h.equals(s.host) || h.endsWith("." + s.host)) return s;
        return null;
    }
}

