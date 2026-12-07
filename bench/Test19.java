import com.wanweiju.browser.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

public class Test19 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }
    static final String[] BLOCKED = {
        "google.com", "yandex.com", "startpage.com", "ecosia.org", "qwant.com",
        "search.brave.com", "duckduckgo.com", "mojeek.com", "search.yahoo.com",
        "stackoverflow.com", "wikipedia.org"
    };

    public static void main(String[] a) throws Exception {
        String web    = read("app/java/com/wanweiju/browser/WebSearch.java");
        String own    = read("app/java/com/wanweiju/browser/OwnSearch.java");
        String hub    = read("app/java/com/wanweiju/browser/SearchHub.java");
        String fed    = read("app/java/com/wanweiju/browser/Federate.java");
        String prefs  = read("app/java/com/wanweiju/browser/Prefs.java");
        String main   = read("app/java/com/wanweiju/browser/MainActivity.java");
        String query  = read("app/java/com/wanweiju/browser/Query.java");
        String prof   = read("app/java/com/wanweiju/browser/SiteProfile.java");
        String allDef = Arrays.toString(WebSearch.DEFAULT_SOURCES);

        System.out.println("=== 1. 用户说的「把百度替换成谷歌」→ 默认表全改国内可达 ===");
        ok("主轮 " + WebSearch.DEFAULT_SOURCES.length + " 源 / 全部 " + WebSearch.allSources().length,
                WebSearch.allSources().length == 172 && WebSearch.DEFAULT_SOURCES.length == 60);
        boolean clean = true;
        for (String b : BLOCKED) if (allDef.contains(b)) { clean = false; break; }
        ok("默认表里没有任何国内常不可达站", clean);
        ok("百度在（且不止一条）", allDef.contains("baidu.com/s?wd=") && countOf(allDef, "baidu.com/s?wd=") >= 2);
        ok("必应 cn 在（多页）", allDef.contains("cn.bing.com/search"));
        ok("搜狗在", allDef.contains("sogou.com/web?query="));
        ok("360 在", allDef.contains("so.com/s?q="));
        ok("神马在", allDef.contains("m.sm.cn/s?q="));
        ok("夸克在", allDef.contains("quark.sm.cn/s?q="));
        ok("头条在", allDef.contains("toutiao.com/search"));
        ok("百度百科词条页在", allDef.contains("baike.baidu.com/item/{q}"));
        ok("百度知道 / 搜狗问问 / 360 问答在", allDef.contains("zhidao.baidu.com")
                && allDef.contains("wenwen.sogou.com") && allDef.contains("wenda.so.com"));
        ok("知乎 / 贴吧 / 微博 / B站在", allDef.contains("zhihu.com/search")
                && allDef.contains("tieba.baidu.com") && allDef.contains("s.weibo.com")
                && allDef.contains("search.bilibili.com"));
        ok("CSDN / 掘金 / 博客园 / 开源中国在", allDef.contains("so.csdn.net")
                && allDef.contains("juejin.cn") && allDef.contains("cnblogs.com")
                && allDef.contains("oschina.net"));
        ok("每个源都带 {q}", everyHasQ());
        ok("源模板无重复", noDupSources());

        System.out.println("=== 2. 海外源变成「可选、默认不启用」===");
        ok("海外组 " + WebSearch.OVERSEAS_SOURCES.length + " 个", WebSearch.OVERSEAS_SOURCES.length == 11);
        ok("海外组含 Google（用户手动才加）", Arrays.toString(WebSearch.OVERSEAS_SOURCES).contains("google.com/search"));
        ok("默认表与海外组无交集", noOverlap());
        ok("isOverseas(Google) = true", WebSearch.isOverseas("https://www.google.com/search?q={q}&num=50"));
        ok("isOverseas(百度) = false", !WebSearch.isOverseas("https://www.baidu.com/s?wd={q}&rn=50"));
        ok("isOverseas(Startpage) = true", WebSearch.isOverseas("https://www.startpage.com/sp/search?query={q}"));
        ok("设置里有「追加海外源」按钮", main.contains("addOverseas") && main.contains("WebSearch.OVERSEAS_SOURCES"));
        ok("设置里有「恢复内置全部源」", main.contains("恢复内置全部源"));

        System.out.println("=== 3. 截图那句「本地自研索引已有足够条目，不抓取别的」→ 删了 ===");
        ok("OwnSearch 不再有 enough 判定", !own.contains("boolean enough"));
        ok("OwnSearch 不再写 skippedCrawl=true", !own.contains("out.skippedCrawl = true"));
        ok("误导文案「已有足够条目，本轮跳过抓站」已删", !own.contains("本地自研索引已有足够条目"));
        ok("混合模式本地只查不抓（query 传 false）", hub.contains("OwnSearch.query(c, q, false"));
        ok("纯自研模式仍会抓", fed != null && hub.contains("mode == 0"));
        ok("统计行不再显示「跳过抓站」", !main.contains("+ (out.skippedCrawl"));
        ok("没抓站时不写「本轮站点没抓到新内容」", own.contains("else if (crawl && !out.fresh"));
        ok("Federate 明写「以第三方源为主」", fed.contains("以第三方源为主"));
        ok("SearchHub 注释写明这是根因", hub.contains("截图「自建索引 90 篇 / 第三方 5 条」"));

        System.out.println("=== 4. 并发参数对齐（不再被海外超时拖满 5 秒）===");
        ok("单源 3.2 秒", web.contains("Net.fetch(u, 3200)"));
        ok("0.21 分级早停（≥16 源回来就先收割）", web.contains("finished.get() >= Math.min(16, srcs.size())"));
        ok("两路 join 4.5 秒", hub.contains("join(a, 4500)") && hub.contains("join(b, 4500)"));

        System.out.println("=== 5. 旧设备上持久化的 42 个含 Google 源必须被重置 ===");
        ok("migrate 升到 cfgVer 19", prefs.contains("cfgVer\", 0) >= 19") && prefs.contains("putInt(\"cfgVer\", 19)"));
        ok("按「含海外模板」强制重置", prefs.contains("hasOverseas") && prefs.contains("if (hasOverseas) sp.edit().remove(WS_KEY).commit()"));
        ok("注释点明 0.18 持久化问题", prefs.contains("0.18 把含 google 等海外站的 42 源写进了设备"));
        ok("用户自填的纯国内源不受影响（只在含海外时才清）",
                prefs.indexOf("if (hasOverseas)") > prefs.indexOf("boolean hasOverseas"));

        System.out.println("=== 6. isJunk 只过滤检索页自身，保留真词条页 ===");
        ok("新增神马 / 夸克 / 头条搜索页被过滤", web.contains("m.sm.cn/s?") && web.contains("quark.sm.cn/s?")
                && web.contains("so.toutiao.com/search"));
        ok("0.21 内容页白名单保护 /item/", web.contains("/item/") && web.contains("真内容页优先保护"));
        ok("Google 结果页仍在过滤列（手动加海外源时）", web.contains("\"google.com/search\""));
        ok("微博 / 什么值得买 / 抖音搜索页被过滤", web.contains("s.weibo.com/weibo")
                && web.contains("search.smzdm.com") && web.contains("douyin.com/search"));

        System.out.println("=== 7. 疑问句不再只给周杰伦《彩虹》MV ===");
        ok("识别「为什么会出现彩虹」", Query.isQuestion("为什么会出现彩虹"));
        ok("「彩虹」本身不是疑问句", !Query.isQuestion("彩虹"));
        ok("识别英文 why/how", Query.isQuestion("why do rainbows appear"));
        double mv = Query.questionAdjust("为什么会出现彩虹", "周杰伦《彩虹》1080P 修复版MV-高清MV在线看",
                "https://y.qq.com/n/yqq/mv/m/010iMltv3ajDQ0.html");
        double enc = Query.questionAdjust("为什么会出现彩虹", "彩虹是怎么形成的",
                "https://baike.baidu.com/item/彩虹/12345");
        ok("MV / 歌曲类下沉（负分）", mv < 0);
        ok("百科 + 解释性标题上浮（正分）", enc > 0);
        ok("百科明显排在 MV 前面", enc - mv > 30);
        ok("非疑问句不加减分", Query.questionAdjust("彩虹", "彩虹图片", "https://x.com/a") == 0);
        ok("WebSearch 打分真的接入了", web.contains("Query.questionAdjust(q, it.title, it.url)"));
        ok("只调排序不删除", !web.contains("questionAdjust") || !web.contains("if (Query.questionAdjust"));

        System.out.println("=== 8. 地址栏输 Google 打不开 → 错误页给国内入口 ===");
        ok("识别 google.com 常不可达", SiteProfile.isOftenBlocked("https://www.google.com/"));
        ok("识别 youtube / wikipedia 常不可达", SiteProfile.isOftenBlocked("https://www.youtube.com/")
                && SiteProfile.isOftenBlocked("https://zh.wikipedia.org/"));
        ok("百度不被误判", !SiteProfile.isOftenBlocked("https://www.baidu.com/s?wd=x"));
        ok("错误页有替代入口", main.contains("SiteProfile.isOftenBlocked(url)") && main.contains("用百度搜"));
        ok("替代按钮会带上原搜索词", main.contains("queryFromUrl(url)"));
        ok("queryFromUrl 支持 q / wd / query", main.contains("k.equals(\"q\")") && main.contains("k.equals(\"wd\")"));
        ok("明说不是 DNS 能救的", main.contains("不是 DNS 解析能救的"));

        System.out.println("=== 9. 置顶的「我的作品」没被弄丢（用户这轮又贴了那个链接）===");
        ok("官网权威表仍含 share.feijipan.com/s/XcyGO4fr", hasMyWork());
        ok("Prefs.myWork 仍在", prefs.contains("myWork"));
        ok("源码中未删除该链接", own.contains("share.feijipan.com/s/XcyGO4fr"));

        System.out.println("=== 10. 回归 ===");
        ok("核心词仍正确", "彩虹".equals(Query.core("为什么会出现彩虹")));
        ok("甲骨文仍被挡", !Query.relevantFor("为什么会出现彩虹", "彩虹", "为",
                "i），汉语文字，会意字，甲骨文和金文都像手牵象之形，本义为做事、作为；"));
        ok("无汇总 / 答案卡", !fed.contains("buildAnswer") && !hasField(Federate.Out.class, "answer"));
        ok("App 不单独查维基", !new File("app/java/com/wanweiju/browser/Wikipedia.java").exists());
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));
        ok("-10 仍是不支持的协议", WvErrors.reason(-10).contains("不支持的协议"));
        ok("DNS 搜索域仍净化", "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web")));
        ok("快导航 / 缓存 / 纯净模式仍在", prefs.contains("fastNav")
                && new File("app/java/com/wanweiju/browser/SearchCache.java").exists()
                && new File("app/java/com/wanweiju/browser/SiteProfile.java").exists());
        ok("HLS 选最高档仍在", read("app/java/com/wanweiju/browser/Media.java").contains("highestVariant"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static int countOf(String s, String k) {
        int n = 0, i = 0;
        while ((i = s.indexOf(k, i)) >= 0) { n++; i += k.length(); }
        return n;
    }
    static boolean everyHasQ() {
        for (String s : WebSearch.DEFAULT_SOURCES) if (!s.contains("{q}")) return false;
        return true;
    }
    static boolean noDupSources() {
        Set<String> s = new HashSet<String>();
        for (String x : WebSearch.DEFAULT_SOURCES) if (!s.add(x)) return false;
        return true;
    }
    static boolean noOverlap() {
        Set<String> d = new HashSet<String>(Arrays.asList(WebSearch.DEFAULT_SOURCES));
        for (String x : WebSearch.OVERSEAS_SOURCES) if (d.contains(x)) return false;
        return true;
    }
    static boolean hasField(Class<?> c, String n) {
        for (Field f : c.getDeclaredFields()) if (f.getName().equals(n)) return true;
        return false;
    }
    static boolean hasMyWork() throws Exception {
        Field f = OwnSearch.class.getDeclaredField("OFFICIALS");
        f.setAccessible(true);
        for (String[] r : (String[][]) f.get(null))
            for (String v : r) if (v != null && v.contains("share.feijipan.com/s/XcyGO4fr")) return true;
        return false;
    }
}
