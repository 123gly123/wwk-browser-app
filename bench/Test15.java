import com.wanweiju.browser.*;
import java.util.*;

public class Test15 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static final String BS = String.valueOf((char) 92);

    /** 构造一份像 MediaWiki API 的返回：extract 里故意放大括号、引号、unicode 转义 */
    static String sample() {
        String uni = BS + "u4E2D" + BS + "u6587";   // 中文（字面 \u4E2D\u6587）
        return "{\"batchcomplete\":true,\"query\":{\"pages\":["
          + "{\"pageid\":1,\"ns\":0,\"title\":\"QQ\",\"index\":1,"
          + "\"extract\":\"" + uni + "维基：QQ 是腾讯推出的即时通信软件 { 支持 " + BS + "\"文字" + BS + "\" 与视频 }。\","
          + "\"fullurl\":\"https://zh.wikipedia.org/wiki/QQ\"},"
          + "{\"pageid\":2,\"ns\":0,\"title\":\"QQ音乐\",\"index\":2,"
          + "\"extract\":\"QQ音乐是腾讯推出的在线音乐平台。\","
          + "\"fullurl\":\"https://zh.wikipedia.org/wiki/QQ%E9%9F%B3%E4%B9%90\"},"
          + "{\"pageid\":3,\"ns\":0,\"title\":\"Tencent\",\"index\":3,"
          + "\"extract\":\"Tencent is a Chinese technology company " + BS + "n founded in 1998.\","
          + "\"fullurl\":\"https://zh.wikipedia.org/wiki/Tencent\"}"
          + "]}}";
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 官方公开 API 的 URL 构造 ===");
        String zh = Wikipedia.apiUrl("太阳", "zh");
        String en = Wikipedia.apiUrl("Windy weather", "en");
        ok("中文走 zh.wikipedia.org", zh.startsWith("https://zh.wikipedia.org/w/api.php?"));
        ok("英文走 en.wikipedia.org", en.startsWith("https://en.wikipedia.org/w/api.php?"));
        ok("prop 的竖线已编码", zh.contains("prop=extracts%7Cinfo"));
        ok("查询词已编码（中文）", zh.contains("gsrsearch=%E5%A4%AA%E9%98%B3"));
        ok("查询词空格已编码", en.contains("Windy+weather"));
        ok("用 generator=search 而非搜索 API", zh.contains("action=query") && zh.contains("generator=search"));
        ok("formatversion=2 / 明文摘要", zh.contains("formatversion=2") && zh.contains("explaintext"));
        ok("两路语言不同", !zh.equals(en));

        System.out.println("=== 2. 自写 JSON 解析（不依赖 org.json）===");
        String body = sample();
        List<String> objs = Wikipedia.pageObjects(body);
        ok("扫出 3 个 page 对象", objs.size() == 3);
        ok("第 1 个对象含完整 extract（大括号没切断）", objs.get(0).contains("与视频 }"));
        ok("title 抽取", "QQ".equals(Wikipedia.field(objs.get(0), "title")));
        ok("fullurl 抽取", "https://zh.wikipedia.org/wiki/QQ".equals(
                Wikipedia.field(objs.get(0), "fullurl")));
        ok("Unicode 转义解码", Wikipedia.field(objs.get(0), "extract").startsWith("中文维基"));
        ok("转义引号解码", Wikipedia.field(objs.get(0), "extract").contains("\"文字\""));
        ok("换行转义解码", Wikipedia.field(objs.get(2), "extract").contains("\n"));
        ok("jsonString 单测：斜杠 / 反斜杠 / 制表", "a/b\\c\td".equals(
                Wikipedia.jsonString("a" + BS + "/b" + BS + BS + "c" + BS + "td")));
        ok("坏转义不抛异常", Wikipedia.jsonString("x" + BS + "uZZZZ").length() > 0);
        ok("空 / 坏 JSON 不炸", Wikipedia.parseApi("", "zh").isEmpty()
                && Wikipedia.parseApi("not json at all", "zh").isEmpty());
        ok("无 pageid 的 JSON 返回空", Wikipedia.parseApi("{\"query\":{\"pages\":[]}}", "zh").isEmpty());

        System.out.println("=== 3. 词条解析与降级 ===");
        List<Wikipedia.Hit> hits = Wikipedia.parseApi(body, "zh");
        ok("解析出 3 个词条", hits.size() == 3);
        ok("语言标记正确", "zh".equals(hits.get(0).lang));
        ok("摘要已截为纯文本（无 HTML 标签）", !hits.get(0).snippet.contains("<"));
        ok("摘要长度受限", hits.get(0).snippet.length() <= 421);

        String noUrl = "{\"query\":{\"pages\":[{\"pageid\":9,\"title\":\"太阳\",\"extract\":\"恒星。\"}]}}";
        List<Wikipedia.Hit> h2 = Wikipedia.parseApi(noUrl, "zh");
        ok("缺 fullurl 时自己拼词条 URL", h2.size() == 1
                && h2.get(0).url.startsWith("https://zh.wikipedia.org/wiki/"));
        ok("拼出的 URL 已编码", h2.get(0).url.contains("%E5%A4%AA%E9%98%B3"));
        String polluted = "{\"query\":{\"pages\":[{\"pageid\":1,\"title\":\"X\","
                + "\"fullurl\":\"https://zh.wikipedia.org.web/wiki/X\"}]}}";
        ok("词条 URL 也过 DNS 搜索域净化",
                Wikipedia.parseApi(polluted, "zh").get(0).url.equals("https://zh.wikipedia.org/wiki/X"));
        ok("语言标签可读", Wikipedia.langName("zh").contains("中文")
                && Wikipedia.langName("en").contains("英文"));
        ok("Card.ok() 边界", !new Wikipedia.Card().ok());

        System.out.println("=== 4. 与现有引擎的衔接 ===");
        ok("维基链接判定为「网页」分区",
                SearchHub.guessKind("https://zh.wikipedia.org/wiki/QQ", "QQ") == OwnSearch.WEB);
        ok("维基仍在内容站表", hasSite("wikipedia.org"));
        ok("维基仍在网址大全", hasCatalog("维基百科"));
        ok("维基仍在官网权威表", hasOfficial("维基百科"));
        ok("候选 URL 可被 canon 去重", OwnSearch.canon(hits.get(0).url).length() > 0);
        ok("两种语言都保留在候选里", Wikipedia.parseApi(body, "en").size() == 3);

        System.out.println("=== 5. 失败兜底口径 ===");
        ok("错误码表仍正确（-10 不是限流）", WvErrors.reason(-10).contains("不支持的协议"));
        ok("intent 分享链接仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static boolean hasSite(String host) throws Exception {
        for (OwnSearch.Site s : OwnSearch.SITES) if (s.host.equals(host)) return true;
        return false;
    }
    static boolean hasCatalog(String name) {
        for (String[] r : OwnSearch.catalogAll())
            for (String v : r) if (v != null && v.contains(name)) return true;
        return false;
    }
    static boolean hasOfficial(String name) throws Exception {
        java.lang.reflect.Field f = OwnSearch.class.getDeclaredField("OFFICIALS");
        f.setAccessible(true);
        for (String[] r : (String[][]) f.get(null))
            for (String v : r) if (v != null && v.contains(name)) return true;
        return false;
    }
}
