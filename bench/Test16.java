import com.wanweiju.browser.*;
import java.util.*;

public class Test16 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static final String ORACLE = "i），汉语文字，会意字，甲骨文和金文都像手牵象之形，会劳作之意，本义为做事、作为；";

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 截图那句「为什么会出现彩虹」的核心词 ===");
        ok("→ 彩虹", "彩虹".equals(Query.core("为什么会出现彩虹")));
        ok("彩虹是怎么形成的 → 彩虹", "彩虹".equals(Query.core("彩虹是怎么形成的")));
        ok("为什么会有彩虹 → 彩虹", "彩虹".equals(Query.core("为什么会有彩虹")));
        ok("彩虹形成的原因是什么 → 彩虹", "彩虹".equals(Query.core("彩虹形成的原因是什么")));
        ok("请问彩虹是怎么产生的呢 → 彩虹", "彩虹".equals(Query.core("请问彩虹是怎么产生的呢")));
        ok("QQ 不被剥", "QQ".equals(Query.core("QQ")));
        ok("Windy 不被剥", "Windy".equals(Query.core("Windy")));
        ok("英文长句 → rainbows", "rainbows".equals(Query.core("why do rainbows appear")));
        ok("英文多词", "rainbow formation".equals(Query.core("what is rainbow formation")));
        ok("空串不炸", Query.core("").length() == 0 && Query.core(null).length() == 0);
        ok("不为纯疑问句返回空", Query.core("为什么会").length() >= 2);

        System.out.println("=== 2. 甲骨文垃圾必须被挡住 ===");
        ok("「为」字甲骨文释义不相关", !Query.relevant("彩虹", "为", ORACLE));
        ok("含彩虹的标题相关", Query.relevant("彩虹", "为什么会出现彩虹", "阳光在水滴中折射"));
        ok("摘要里出现彩虹也相关", Query.relevant("彩虹", "光学现象", "彩虹是气象中的一种光学现象"));
        ok("完全不相关的条目被丢", !Query.relevant("彩虹", "甲骨文", "殷商时期的文字"));
        ok("单字核心词不过滤（避免全丢）", Query.relevant("为", "为", ORACLE));
        ok("英文复数/单数仍相关", Query.relevant("rainbows", "Rainbow", "A rainbow is an optical phenomenon"));
        ok("核心词命中加权", Query.boost("彩虹", "彩虹是怎么形成的") > 0);
        ok("短语包装可用于引号检索", "\"彩虹\"".equals(Query.phrase("彩虹")));

        System.out.println("=== 3. 维基百科 4 端点（核心词，不是整句）===");
        String api = Wikipedia.apiUrl("彩虹", "zh");
        ok("api.php 用核心词", api.contains("gsrsearch=%E5%BD%A9%E8%99%B9"));
        ok("不再把整句塞给维基", !api.contains("%E4%B8%BA%E4%BB%80%E4%B9%88"));
        ok("REST summary 端点 URL 合法",
                Wikipedia.summaryUrl("彩虹").startsWith("https://zh.wikipedia.org/api/rest_v1/page/summary/"));
        ok("REST 端点已编码", Wikipedia.summaryUrl("彩虹").contains("%E5%BD%A9%E8%99%B9"));
        ok("搜索页兜底 URL 合法", Wikipedia.searchUrl("彩虹")
                .startsWith("https://zh.wikipedia.org/w/index.php?search="));
        ok("4 个端点常量", Wikipedia.ENDPOINT_COUNT == 4);

        System.out.println("=== 4. REST summary 与 HTML 兜底都能自己解析 ===");
        String rest = "{\"type\":\"standard\",\"title\":\"彩虹\",\"displaytitle\":\"彩虹\","
            + "\"extract\":\"彩虹，又称天虹，是气象中的一种光学现象。\","
            + "\"content_urls\":{\"desktop\":{\"page\":\"https://zh.wikipedia.org/wiki/彩虹\"}}}";
        Wikipedia.Hit h = Wikipedia.parseSummary(rest, "zh");
        ok("REST 解出词条", h != null && "彩虹".equals(h.title));
        ok("REST 解出摘要", h != null && h.snippet.contains("光学现象"));
        ok("REST 解出 URL", h != null && h.url.contains("zh.wikipedia.org/wiki"));
        ok("REST 结果通过相关性", h != null && Query.relevant("彩虹", h.title, h.snippet));
        ok("错误页（只有 title 无 extract）不算词条",
                Wikipedia.parseSummary("{\"title\":\"Not found\"}", "zh") == null);
        ok("空响应不炸", Wikipedia.parseSummary("", "zh") == null);

        String html = "<div class=\"mw-search-result\"><a href=\"/wiki/彩虹\" title=\"彩虹\">彩虹</a>"
            + "<a href=\"/wiki/光的色散\">光的色散</a>"
            + "<a href=\"/wiki/Special:搜索\">忽略</a>"
            + "<a href=\"/wiki/File:X.jpg\">忽略</a></div>";
        List<Wikipedia.Hit> hh = Wikipedia.parseSearchHtml(html, "zh");
        ok("HTML 兜底抽出 2 个词条", hh.size() == 2);
        ok("跳过 Special / File", !hh.toString().contains("Special")
                && !hh.toString().contains("File:"));
        ok("URL 补全为绝对地址", hh.get(0).url.startsWith("https://zh.wikipedia.org/wiki/"));
        ok("空 HTML 不炸", Wikipedia.parseSearchHtml("", "zh").isEmpty());

        System.out.println("=== 5. 失败时给的不是一句干话 ===");
        Wikipedia.Out o = new Wikipedia.Out();
        o.term = "彩虹"; o.fallbackUrl = Wikipedia.searchUrl("彩虹");
        ok("兜底入口可直接点开", o.fallbackUrl.startsWith("https://zh.wikipedia.org/w/index.php?search="));
        ok("Card.ok 边界", !new Wikipedia.Card().ok());
        ok("维基仍标在网页分区", SearchHub.guessKind("https://zh.wikipedia.org/wiki/彩虹", "彩虹") == OwnSearch.WEB);

        System.out.println("=== 6. 前面几版的回归 ===");
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));
        ok("-10 仍是不支持的协议", WvErrors.reason(-10).contains("不支持的协议"));
        ok("DNS 搜索域仍净化", "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web")));
        ok("0.21 内置源共 172 个（主轮 60 + 长尾 112）", WebSearch.allSources().length == 172);
        ok("站点表已扩到 130+", OwnSearch.SITES.length >= 130);

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
