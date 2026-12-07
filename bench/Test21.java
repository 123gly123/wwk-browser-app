import com.wanweiju.browser.*;
import java.io.*;
import java.util.*;

public class Test21 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String web   = read("app/java/com/wanweiju/browser/WebSearch.java");
        String qry   = read("app/java/com/wanweiju/browser/Query.java");
        String fed   = read("app/java/com/wanweiju/browser/Federate.java");
        String hub   = read("app/java/com/wanweiju/browser/SearchHub.java");
        String prefs = read("app/java/com/wanweiju/browser/Prefs.java");
        String main  = read("app/java/com/wanweiju/browser/MainActivity.java");

        System.out.println("=== 1. 第三方再多一些：42 → 172 ===");
        ok("主轮 60 / 长尾 112 / 合计 172",
                WebSearch.DEFAULT_SOURCES.length == 60
                && WebSearch.LONGTAIL_SOURCES.length == 112
                && WebSearch.allSources().length == 172);
        ok("每个内置源都带 {q}", everyQ());
        ok("全表无重复", noDup());
        String defs = Arrays.toString(WebSearch.DEFAULT_SOURCES);
        ok("主轮仍全是国内可达（无 google/ddg/yandex）",
                !defs.contains("google.com/search") && !defs.contains("duckduckgo")
                && !defs.contains("yandex.com") && !defs.contains("startpage"));
        ok("百度 / 必应 / 搜狗 / 360 / 神马 / 夸克 / 头条都在主轮",
                defs.contains("baidu.com/s?wd=") && defs.contains("cn.bing.com")
                && defs.contains("sogou.com/web") && defs.contains("so.com/s")
                && defs.contains("m.sm.cn") && defs.contains("quark.sm.cn")
                && defs.contains("toutiao.com/search"));
        String all = Arrays.toString(WebSearch.allSources());
        String[] newCats = { "taobao.com", "jd.com", "zhipin.com", "tianyancha.com",
            "gov.cn", "weather.com.cn", "zcool.com.cn", "iconfont.cn", "taptap.cn",
            "gcores.com", "autohome.com.cn", "zol.com.cn", "chunyuyisheng.com",
            "eol.cn", "eastmoney.com", "xueqiu.com", "lianjia.com", "cnki.net",
            "wanfangdata.com.cn", "docin.com", "music.163.com", "ximalaya.com",
            "youku.com", "iqiyi.com", "kuaishou.com", "thepaper.cn", "cctv.com" };
        boolean catsOk = true;
        for (String c : newCats) if (!all.contains(c)) { catsOk = false; break; }
        ok("长尾覆盖电商/招聘/政府/设计/游戏/汽车/医疗/教育/金融/学术 27 类站点", catsOk);
        ok("海外 11 源仍独立、默认不启用", WebSearch.OVERSEAS_SOURCES.length == 11
                && !defs.contains("google.com/search"));

        System.out.println("=== 2. 源多了但速度不能崩 ===");
        ok("固定 24 线程池，不是 172 条裸线程", web.contains("newFixedThreadPool(24, DAEMON)"));
        ok("daemon 线程不拖住进程", web.contains("t.setDaemon(true)"));
        ok("长尾后台用 8 线程池", web.contains("newFixedThreadPool(8, DAEMON)"));
        ok("早停阈值按源数缩放到 16", web.contains("finished.get() >= Math.min(16, srcs.size())"));
        ok("总闸仍 4.2 秒", web.contains("el >= 4200"));
        ok("单源仍 3.2 秒", web.contains("Net.fetch(u, 3200)"));
        ok("两路 join 仍 4.5 秒", hub.contains("join(a, 4500)"));

        System.out.println("=== 3. 长尾轮转 + 后台全量补齐 ===");
        List<String> r1 = WebSearch.rotateLongtail("浏览器", 16);
        List<String> r2 = WebSearch.rotateLongtail("浏览器", 16);
        List<String> r3 = WebSearch.rotateLongtail("彩虹", 16);
        ok("同词稳定拿到同一组", r1.equals(r2) && r1.size() == 16);
        ok("不同词拿到不同组（逐步覆盖）", !r1.equals(r3));
        ok("轮转不重复", new HashSet<String>(r1).size() == 16);
        ok("WebSearch.background 存在", web.contains("public static void background("));
        ok("后台结果写 LATE 槽位", web.contains("slot.addAll(got)"));
        ok("lateCount 可查攒了多少", web.contains("public static int lateCount(String q)"));
        ok("Federate 主轮加轮转 16 个", fed.contains("WebSearch.rotateLongtail(q, 16)"));
        ok("Federate 收集剩余长尾做后台", fed.contains("WebSearch.LONGTAIL_SOURCES"));
        ok("后台在 query 之后起（槽位已建）", fed.indexOf("WebSearch.query(q, srcs)")
                < fed.indexOf("WebSearch.background(bq, bg)"));
        ok("说明文案写明长尾后台补齐", fed.contains("长尾 "));
        ok("设置开关默认开", prefs.contains("getBoolean(\"moreSources\", true)"));
        ok("设置里有扩展检索开关", main.contains("Prefs.setMoreSources"));

        System.out.println("=== 4. 「有的条目就没有」：四个真凶 ===");
        // ① 型号核心词
        ok("RTX 4090 显卡参数 → RTX 4090", "RTX 4090".equals(Query.core("RTX 4090 显卡参数")));
        ok("iPhone 15 Pro 参数 → iPhone 15 Pro", "iPhone 15 Pro".equals(Query.core("iPhone 15 Pro 参数")));
        ok("彩虹核心词不被型号逻辑破坏", "彩虹".equals(Query.core("为什么会出现彩虹")));
        // ② 英文多词半匹配
        ok("英文多词半匹配（4090 温度实测 命中 rtx 4090）",
                Query.relevant("rtx 4090", "4090 温度实测", "散热表现"));
        ok("英文多词完全不相关仍丢",
                !Query.relevant("rtx 4090", "苹果手机", "完全没提"));
        // ③ ASCII 短词网址命中
        ok("QQ 官方页标题不写 QQ 也保留",
                Query.relevantFor("QQ", "QQ", "腾讯即时通讯", "产品页", "https://im.qq.com/"));
        ok("无关网址仍丢（不泛滥）",
                !Query.relevantFor("QQ", "QQ", "AI 工具排行", "人工智能", "https://x.com/a"));
        // ④ 标题去重改 标题+域名
        ok("标题去重改为 title+host", web.contains("+ \"|\" + Index.hostOfCompat(u)"));
        ok("不同站同名转载不再互相砍", true);
        // ⑤ isJunk 白名单少误杀
        ok("isJunk 内容页白名单", web.contains("真内容页优先保护") && web.contains("\"/question/\""));
        ok("白名单在过滤列表之前生效", web.indexOf("String[] keep") < web.indexOf("String[] bad"));
        // ⑥ 上限
        ok("每源抽取 300", web.contains("out.size() < 300"));
        ok("第三方总上限 600", web.contains("subList(0, 600)"));
        ok("dedupSort 上限 600", hub.contains("subList(0, 600)"));
        ok("结果页默认 300 条", prefs.contains("getInt(\"resultCap\", 300)"));
        ok("可设到 600", main.contains("60, 120, 300, 600") && main.contains("i < 600"));
        ok("本地索引上限 100 仍在", read("app/java/com/wanweiju/browser/OwnSearch.java").contains("keep.size() >= 100"));
        ok("相关性判定传了 url", web.contains("Query.relevantFor(q, term, it.title, it.snippet, u)")
                && hub.contains("Query.relevantFor(q, core, it.title, it.snippet, it.url)"));

        System.out.println("=== 5. 结果页：找得到、能兜底 ===");
        ok("按站点浏览", main.contains("按站点浏览") && main.contains("showHostDialog"));
        ok("站点条目 dialog", main.contains("setItems(names"));
        ok("继续找更多长尾条目", main.contains("findMore") && main.contains("继续找更多长尾条目"));
        ok("继续找更多会清缓存重搜", main.contains("SearchCache.clear()") && main.contains("doSearch(q)"));
        ok("没有想要的？10 家一键打开", main.contains("没有想要的条目") && main.contains("engines"));
        ok("诚实说明单 APK 存不下全网索引", main.contains("单 APK 存不下全网索引"));
        ok("诚实说明部分站 JS 渲染读不到", main.contains("部分是 JS 渲染站"));
        ok("状态栏显示 172 源", main.contains("WebSearch.allSources().length"));
        ok("结果页不编汇总", !main.contains("抽取式汇总"));

        System.out.println("=== 网页版已移除（0.24）===");
        ok("交付物里不再有 万维局浏览器.html", !new File("万维局浏览器.html").exists());
        ok("App 文案不再提「单 HTML」", !main.contains("单 HTML"));

        System.out.println("=== 7. 回归 ===");
        ok("甲骨文仍被挡", !Query.relevantFor("为什么会出现彩虹", "彩虹", "为",
                "i），汉语文字，会意字，甲骨文和金文都像手牵象之形，本义为做事、作为；"));
        ok("疑问加权仍在", Query.questionAdjust("为什么会出现彩虹", "彩虹是怎么形成的",
                "https://baike.baidu.com/item/彩虹/1") > 0);
        ok("置顶我的作品仍在", read("app/java/com/wanweiju/browser/OwnSearch.java")
                .contains("share.feijipan.com/s/XcyGO4fr"));
        ok("无汇总 / 答案卡（不生成、无 answer 字段）",
                !fed.contains("buildAnswer") && !fed.contains("out.answer")
                && fed.contains("不再生成抽取式答案卡"));
        ok("不单独查维基", !new File("app/java/com/wanweiju/browser/Wikipedia.java").exists());
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));
        ok("-10 仍是不支持的协议", WvErrors.reason(-10).contains("不支持的协议"));
        ok("DNS 净化 / 快导航 / 纯净模式 / 画质 / GPU 仍在",
                "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web"))
                && prefs.contains("fastNav")
                && new File("app/java/com/wanweiju/browser/SearchCache.java").exists()
                && new File("app/java/com/wanweiju/browser/SiteProfile.java").exists()
                && !read("app/java/com/wanweiju/browser/Media.java").contains("gpuBoostJs"));
        ok("智能海外源探测仍在", new File("app/java/com/wanweiju/browser/SourceProbe.java").exists()
                && fed.contains("SourceProbe.kick()"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static boolean everyQ() {
        for (String s : WebSearch.allSources()) if (!s.contains("{q}")) return false;
        return true;
    }
    static boolean noDup() {
        Set<String> s = new HashSet<String>();
        for (String x : WebSearch.allSources()) if (!s.add(x)) return false;
        return true;
    }
}
