import com.wanweiju.browser.*;
import java.lang.reflect.*;
import java.util.*;

public class Test14 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    @SuppressWarnings("unchecked")
    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 截图里那条 intent:// 分享链接 ===");
        String shot = "intent://www.uc.cn/b20b84fd735a8dd3f7541129bacc4e9a"
            + "?src_ch=kk@product_wangpan_share6&action=open_url"
            + "&url=https%3A%2F%2Fwww.myquark.cn%2F%3Fentry%3Dbuwang_others%26qk_tech%3Dflutter"
            + "%26qk_biz%3Dcloud_disk%26qk_module%3D%252Fclouddrive%252Fmain";
        ok("识别为非网页 scheme", IntentUrl.isAppScheme(shot));
        String real = IntentUrl.resolve(shot);
        ok("解出夸克真实网页", real != null && real.startsWith("https://www.myquark.cn/"));
        ok("真实页参数完整解出", real != null && real.contains("qk_tech=flutter"));
        ok("不再含 intent:// 前缀", real != null && !real.contains("intent:"));

        String hash = "intent://share/#Intent;package=com.quark;S.browser_fallback_url="
            + "https%3A%2F%2Fwww.myquark.cn%2Fs%2Fabc;end";
        String r2 = IntentUrl.resolve(hash);
        ok("#Intent 形式也能解", r2 != null && r2.equals("https://www.myquark.cn/s/abc"));
        ok("带 ;end 不会吃进 URL", r2 != null && !r2.contains(";end"));

        String multi = "intent://x?url=https%253A%252F%252Fwww.windy.com%252Fmap";
        String r3 = IntentUrl.resolve(multi);
        ok("双重编码可解", r3 != null && r3.equals("https://www.windy.com/map"));

        ok("无 fallback 返回 null", IntentUrl.resolve("intent://open/#Intent;package=com.foo;end") == null);
        ok("普通 http 不当 intent", !IntentUrl.isAppScheme("https://www.qq.com/"));
        ok("http 里的 ?url= 包裹也解开",
                "https://a.com/x".equals(IntentUrl.resolve("https://jump.example/?url=https%3A%2F%2Fa.com%2Fx")));
        ok("intent + DNS 搜索域一起净化",
                "https://www.sogou.com/x".equals(IntentUrl.resolve(
                    "intent://go?url=https%3A%2F%2Fwww.sogou.com.web%2Fx")));
        ok("描述可读", IntentUrl.describe(shot).contains("intent"));

        System.out.println("=== 2. WebView 错误码表（上一版 -10 写错了）===");
        ok("-10 是不支持的协议、不是限流", WvErrors.reason(-10).contains("不支持的协议")
                && WvErrors.isUnsupportedScheme(-10));
        ok("-15 才是限流", WvErrors.reason(-15).contains("限流"));
        ok("-2 是 DNS", WvErrors.reason(-2).contains("DNS"));
        ok("-6 是连不上", WvErrors.reason(-6).contains("连不上"));
        ok("-11 是 HTTPS 握手", WvErrors.reason(-11).contains("HTTPS"));
        ok("-12 是 BAD_URL", WvErrors.reason(-12).contains("BAD_URL"));
        ok("-9 是重定向循环", WvErrors.reason(-9).contains("重定向循环"));
        ok("-14 是文件不存在", WvErrors.reason(-14).contains("文件不存在"));
        ok("-16 是不安全资源", WvErrors.reason(-16).contains("不安全"));
        ok("16 个码互不重复", distinctCodes() == 16);
        ok("未知码回退到 desc", WvErrors.reason(-99, "自定义描述").contains("自定义描述"));

        System.out.println("=== 3. 网址 / 第三方源数量（用户要「更多」）===");
        ok("内容站 " + OwnSearch.SITES.length + " 个（0.13 是 38）", OwnSearch.SITES.length >= 90);
        ok("网址大全 " + OwnSearch.catalogAll().length + " 条（0.13 是 128）",
                OwnSearch.catalogAll().length >= 240);
        ok("官网表 >= 130 条", countOfficials() >= 130);
        ok("第三方源 " + WebSearch.DEFAULT_SOURCES.length + " 个（0.13 是 6）",
                WebSearch.DEFAULT_SOURCES.length >= 15);
        ok("每个第三方源都带 {q}",
                allHaveQ(WebSearch.DEFAULT_SOURCES));
        ok("0.19：默认源全是国内可达（必应/百度/搜狗/360/神马/夸克/头条），海外站移出默认",
                joinedSources().contains("bing.com") && joinedSources().contains("baidu.com")
                && joinedSources().contains("sogou.com") && joinedSources().contains("so.com")
                && joinedSources().contains("sm.cn") && joinedSources().contains("toutiao.com")
                && !joinedSources().contains("google.com/search")
                && !joinedSources().contains("duckduckgo")
                && Arrays.toString(WebSearch.OVERSEAS_SOURCES).contains("google.com/search"));
        ok("含垂直源 知乎/B站/CSDN/掘金",
                joinedSources().contains("zhihu.com") && joinedSources().contains("bilibili.com")
                && joinedSources().contains("csdn.net") && joinedSources().contains("juejin.cn"));

        System.out.println("=== 4. 混合模式与分区判定 ===");
        ok("B站 → 视频", SearchHub.guessKind("https://www.bilibili.com/video/BV1", "x") == OwnSearch.VIDEO);
        ok("知乎问题 → 问答", SearchHub.guessKind("https://www.zhihu.com/question/123", "x") == OwnSearch.QA);
        ok("维基 → 网页", SearchHub.guessKind("https://zh.wikipedia.org/wiki/QQ", "x") == OwnSearch.WEB);
        ok("CSDN → 文章", SearchHub.guessKind("https://blog.csdn.net/a/1", "x") == OwnSearch.ARTICLE);
        ok("官网表仍能命中 QQ", hitOfficial("QQ"));
        ok("官网表仍能命中 夸克网盘", hitOfficial("夸克网盘"));

        System.out.println("=== 5. 0.17：汇总 / 答案生成已整体删除 ===");
        ok("Federate 不再有 buildAnswer", noMethod(Federate.class, "buildAnswer"));
        ok("Federate.Out 无 answer 字段", noField(Federate.Out.class, "answer"));
        ok("Federate.Out 无 citations 字段", noField(Federate.Out.class, "citations"));
        ok("SearchHub.Out 无 answer 字段", noField(SearchHub.Out.class, "answer"));
        ok("第三方结果仍是原始条目", new Federate.Out().items.isEmpty());

        System.out.println("=== 6. 「从第三方抓取更多的第三方」过滤 ===");
        Method bad = Federate.class.getDeclaredMethod("badLink", String.class);
        bad.setAccessible(true);
        ok("排除结果页自身域名", (Boolean) bad.invoke(null, "https://www.bing.com/search?q=x"));
        ok("排除广告联盟", (Boolean) bad.invoke(null, "https://pos.baidu.com/ad.js"));
        ok("排除图片", (Boolean) bad.invoke(null, "https://x.com/a.png"));
        ok("放行普通第三方站点", !(Boolean) bad.invoke(null, "https://www.ithome.com/0/123.htm"));
        ok("独立域名计数", Federate.hostCount(Arrays.asList(
                "https://a.com/1", "https://a.com/2", "https://b.org/3")) == 2);

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static boolean noMethod(Class<?> c, String n) {
        for (java.lang.reflect.Method m : c.getDeclaredMethods()) if (m.getName().equals(n)) return false;
        return true;
    }
    static boolean noField(Class<?> c, String n) {
        for (java.lang.reflect.Field f : c.getDeclaredFields()) if (f.getName().equals(n)) return false;
        return true;
    }
    static WebSearch.Item mk(String t, String u, String s) {
        WebSearch.Item i = new WebSearch.Item(t, u, s, "测试源");
        i.score = 10;
        return i;
    }
    static String joinedSources() {
        return Arrays.toString(WebSearch.DEFAULT_SOURCES);
    }
    static boolean allHaveQ(String[] srcs) {
        for (String s : srcs) if (!s.contains("{q}")) return false;
        return true;
    }
    static int distinctCodes() {
        Set<String> s = new HashSet<String>();
        for (int c = -1; c >= -16; c--) s.add(WvErrors.reason(c));
        return s.size();
    }
    @SuppressWarnings("unchecked")
    static int countOfficials() throws Exception {
        Field f = OwnSearch.class.getDeclaredField("OFFICIALS");
        f.setAccessible(true);
        return ((String[][]) f.get(null)).length;
    }
    @SuppressWarnings("unchecked")
    static boolean hitOfficial(String q) throws Exception {
        Method m = OwnSearch.class.getDeclaredMethod("addOfficials",
                OwnSearch.Out.class, String.class, String.class);
        m.setAccessible(true);
        OwnSearch.Out o = new OwnSearch.Out();
        m.invoke(null, o, q.toLowerCase(Locale.US), q);
        return !o.officials.isEmpty();
    }
}
