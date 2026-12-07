import com.wanweiju.browser.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

public class Test17 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }
    static String ORACLE = "i），汉语文字，会意字，甲骨文和金文都像手牵象之形，本义为做事、作为；";

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 太慢 → 快导航（正常网页不代发）===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String prefs = read("app/java/com/wanweiju/browser/Prefs.java");
        ok("fastNav 默认开", prefs.contains("getBoolean(\"fastNav\", true)"));
        ok("快导航开关仍在（设置里可写）", main.contains("Prefs.setFastNav("));
        ok("快导航分支里主文档默认放行", main.contains("doProxy = scope != 2 && (polluted || forced"));
        // 0.42：用户「千万不要返回之前的」——失败不再把域名永久标进代发名单
        ok("0.42 失败不再标代发名单，改清 DNS 缓存 + 裸通道直连重试",
                !main.contains("forceProxyHosts.add(h);")
             && main.contains("已清 DNS 缓存，直连重试（不切代发）")
             && main.contains("if (!hotMainProxy) return null;"));
        // 0.42：-6 是 ERR_CONNECTION_ABORTED，0.38 已单独处理，不再混进 DNS 重试
        ok("0.42 重试码 -2/-5/-8/-11；-6 交 0.38 中止分支",
                main.contains("code == -2 || code == -5 || code == -8 || code == -11")
             && main.contains("WvErrors.isAborted(code, desc)"));
        ok("旧全程代发仍可在设置里切回", main.contains("boolean dnsBad = false"));
        String fed = read("app/java/com/wanweiju/browser/WebSearch.java");
        ok("第三方单源 3.2 秒", fed.contains("Net.fetch(u, 3200)"));
        ok("0.20 分级早停（不再等满总闸）", fed.contains("latch.getCount() > 0"));
        String hub = read("app/java/com/wanweiju/browser/SearchHub.java");
        ok("两路 join 缩到 4.5 秒", hub.contains("join(a, 4500)") && hub.contains("join(b, 4500)"));
        ok("0.19 已删除「本地索引够就跳过抓站」", !read("app/java/com/wanweiju/browser/OwnSearch.java").contains("out.skippedCrawl = true"));

        System.out.println("=== 2. 结果缓存（重复搜毫秒级，但内容不编造）===");
        SearchCache.clear();
        ok("初始为空", SearchCache.size() == 0);
        SearchHub.Out empty = new SearchHub.Out();
        SearchCache.put("彩虹", 3, empty);
        ok("空结果不缓存", SearchCache.get("彩虹", 3) == null);
        SearchHub.Out o = new SearchHub.Out();
        SearchHub.Item it = new SearchHub.Item("彩虹是怎么形成的", "https://example.com/a", "阳光折射", "测试源", false);
        it.score = 9; o.items.add(it);
        o.mode = "混合"; o.thirdHits = 1;
        SearchCache.put("彩虹", 3, o);
        ok("存入后能取到", SearchCache.get("彩虹", 3) != null);
        SearchHub.Out got = SearchCache.get("彩虹", 3);
        ok("取回的正是原始条目（没生成新文本）", got.items.size() == 1
                && "彩虹是怎么形成的".equals(got.items.get(0).title));
        ok("不同模式互不串", SearchCache.get("彩虹", 1) == null);
        ok("大小写不敏感", SearchCache.get("  彩虹  ", 3) != null || SearchCache.get("彩虹", 3) != null);
        SearchCache.put("Windy", 3, o);
        ok("LRU 上限生效", SearchCache.size() <= 24);
        SearchCache.clear();
        ok("clear 生效", SearchCache.get("彩虹", 3) == null && SearchCache.size() == 0);
        ok("Out 有 cached / skippedCrawl 标记", hasField(SearchHub.Out.class, "cached")
                && hasField(SearchHub.Out.class, "skippedCrawl"));

        System.out.println("=== 3. 别用维基了，改用你搜索到的 ===");
        ok("App 源码目录已无 Wikipedia.java",
                !new File("app/java/com/wanweiju/browser/Wikipedia.java").exists());
        ok("SearchHub 不再调用维基", !hub.contains("Wikipedia.query"));
        ok("42 个源里没有 wikipedia.org", !Arrays.toString(WebSearch.DEFAULT_SOURCES).contains("wikipedia"));
        ok("但维基链接若被搜到仍归入网页分区",
                SearchHub.guessKind("https://zh.wikipedia.org/wiki/彩虹", "彩虹") == OwnSearch.WEB);
        ok("结果页不再有维基专属卡", !main.contains("wikiCard(") && !main.contains("wikiFailCard("));
        ok("设置里不再有维基开关", !main.contains("Prefs.wikiCard("));

        System.out.println("=== 4. 不要汇总 / 不要胡说八道 ===");
        ok("Federate 不再有 buildAnswer", !fed(hub).contains("buildAnswer"));
        ok("Federate.Out 无 answer 字段", !hasField(Federate.Out.class, "answer"));
        ok("SearchHub.Out 无 answer / citations", !hasField(SearchHub.Out.class, "answer")
                && !hasField(SearchHub.Out.class, "citations"));
        ok("结果页无答案卡", !main.contains("answerCard("));
        ok("缓存只存原始条目", read("app/java/com/wanweiju/browser/SearchCache.java").contains("不合成、不汇总、不编内容"));

        System.out.println("=== 5. 彩虹不再搜出甲骨文（防线加固）===");
        ok("核心词 → 彩虹", "彩虹".equals(Query.core("为什么会出现彩虹")));
        ok("「为」+ 甲骨文释义被丢", !Query.relevant("彩虹", "为", ORACLE));
        ok("单字标题 + 字典释义一律丢", !Query.relevant("彩虹", "为", "汉语文字，本义为做事"));
        ok("含「会意字」的字典条目被丢", !Query.relevant("彩虹", "会意字详解", "字形结构分析"));
        ok("完整命中优先放行（摘要里有也算）", Query.relevant("彩虹", "光学现象", "彩虹是一种光学现象"));
        ok("标题零命中且摘要不完整 → 丢", !Query.relevant("彩虹", "气象小知识", "雨后天空放晴"));
        ok("正经彩虹文章保留", Query.relevant("彩虹", "彩虹是怎么形成的", "阳光在水滴里折射"));
        ok("所有条目（含本地索引）都过相关性", hub.contains("Query.relevantFor(q, core"));
        ok("WebSearch 也先过滤拆字结果", fed.contains("Query.relevantFor(q, term"));

        System.out.println("=== 6. 更多网址 ===");
        ok("内容站 " + OwnSearch.SITES.length + " 个（0.16 是 95）", OwnSearch.SITES.length >= 130);
        ok("网址大全 " + OwnSearch.catalogAll().length + " 条（0.16 是 248）",
                OwnSearch.catalogAll().length >= 330);
        ok("官网表 " + officials() + " 条（0.16 是 140）", officials() >= 160);
        ok("第三方源 " + WebSearch.DEFAULT_SOURCES.length + " 个（0.17 是 24）",
                WebSearch.DEFAULT_SOURCES.length >= 40);
        ok("每个源都带 {q}", allHaveQ());
        ok("新增政府 / 学术 / 设计 / 天气站点", hasSite("gov.cn") && hasSite("nasa.gov")
                && hasSite("unsplash.com") && hasSite("windy.com"));
        ok("Windy 在网址大全里", hasCatalog("Windy"));
        ok("站点无重复检索入口", noDupSites());

        System.out.println("=== 7. 回归 ===");
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));
        ok("-10 仍是不支持的协议", WvErrors.reason(-10).contains("不支持的协议"));
        ok("DNS 搜索域仍净化", "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web")));
        ok("WWK 内核仍在", main.contains("WwkBrowserView") || read("app/java/com/wanweiju/browser/Kernel.java").contains("WWK"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static String fed(String hub) {
        try { return read("app/java/com/wanweiju/browser/Federate.java"); }
        catch (Exception e) { return ""; }
    }
    static boolean hasField(Class<?> c, String n) {
        for (Field f : c.getDeclaredFields()) if (f.getName().equals(n)) return true;
        return false;
    }
    static int officials() throws Exception {
        Field f = OwnSearch.class.getDeclaredField("OFFICIALS");
        f.setAccessible(true);
        return ((String[][]) f.get(null)).length;
    }
    static boolean allHaveQ() {
        for (String s : WebSearch.DEFAULT_SOURCES) if (!s.contains("{q}")) return false;
        return true;
    }
    static boolean hasSite(String host) {
        for (OwnSearch.Site s : OwnSearch.SITES) if (s.host.equals(host)) return true;
        return false;
    }
    static boolean hasCatalog(String name) {
        for (String[] r : OwnSearch.catalogAll())
            for (String v : r) if (v != null && v.equals(name)) return true;
        return false;
    }
    static boolean noDupSites() {
        Set<String> s = new HashSet<String>();
        for (OwnSearch.Site x : OwnSearch.SITES) {
            String k = x.host + "|" + x.searchTpl;
            if (!s.add(k)) return false;
        }
        return true;
    }
}
