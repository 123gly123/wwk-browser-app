import com.wanweiju.browser.*;
import java.io.*;
import java.util.*;

public class Test20 {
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
        String probe = read("app/java/com/wanweiju/browser/SourceProbe.java");
        String fed   = read("app/java/com/wanweiju/browser/Federate.java");
        String prefs = read("app/java/com/wanweiju/browser/Prefs.java");
        String main  = read("app/java/com/wanweiju/browser/MainActivity.java");
        String hub   = read("app/java/com/wanweiju/browser/SearchHub.java");

        System.out.println("=== 1. 搜索太慢 → 分级早停 ===");
        ok("单源 4.0 → 3.2 秒", web.contains("Net.fetch(u, 3200)"));
        ok("总闸 4.2 秒", web.contains("el >= 4200"));
        ok("2.4 秒且 ≥16 源回来就先收割", web.contains("el >= 2400 && finished.get() >= Math.min(16, srcs.size())"));
        ok("不再等 latch 满 6 秒", !web.contains("latch.await(6, TimeUnit.SECONDS)"));
        ok("Out 有 early 标记", web.contains("public boolean early"));
        ok("慢源迟到结果写 LATE 槽位", web.contains("lateSlot") && web.contains("LATE.put(lateKey, lateSlot)"));
        ok("上一轮迟到结果这轮吃掉", web.contains("final List<Item> prior = LATE.remove(lateKey)"));
        ok("下轮越用越全（all.addAll(prior)）", web.contains("all.addAll(prior)"));
        ok("两路 join 6.5 → 4.5 秒", hub.contains("join(a, 4500)") && hub.contains("join(b, 4500)"));
        ok("LATE 有上限不会涨爆", web.contains("return size() > 24"));
        ok("可清空迟到缓存", web.contains("public static void clearLate()"));
        WebSearch.clearLate();
        ok("clearLate 生效", WebSearch.lateSize() == 0);

        System.out.println("=== 2. 「Chrome / Edge 在国内也能打开」→ 能连的海外源自动启用 ===");
        ok("SourceProbe 类存在", probe.length() > 1000);
        ok("探测完全后台、不阻塞", probe.contains("new Thread") && probe.contains("compareAndSet(false, true)"));
        ok("单源探测 2.5 秒 / 总闸 4 秒", probe.contains("Net.fetch(u, 2500)") && probe.contains("latch.await(4"));
        ok("只收真的取回 HTML 的源", probe.contains("p.data.length > 200"));
        ok("结果缓存 10 分钟", probe.contains("10 * 60 * 1000L"));
        ok("可强制重测", probe.contains("public static void force()"));
        ok("available() 返回副本", probe.contains("new ArrayList<String>(okSources)"));
        ok("默认开关开", prefs.contains("getBoolean(\"autoOverseas\", true)"));
        ok("Federate 自动触发探测", fed.contains("SourceProbe.kick()"));
        ok("只把可连的追加进并发", fed.contains("for (String s : SourceProbe.available()) if (!srcs.contains(s)) srcs.add(s)"));
        ok("开关可关（关了回纯国内源）", fed.contains("if (Prefs.autoOverseas(c))"));
        ok("设置里有开关", main.contains("Prefs.setAutoOverseas(MainActivity.this, autoOv.isChecked())"));
        ok("设置里有「立即重测」", main.contains("SourceProbe.force()") && main.contains("立即重测海外源"));
        ok("设置里显示探测结果", main.contains("SourceProbe.available().size()"));
        // 缓存逻辑脱网单测
        SourceProbe.setForTest(Arrays.asList("https://www.google.com/search?q={q}"),
                System.currentTimeMillis());
        ok("setForTest 后可连表生效", SourceProbe.available().size() == 1);
        SourceProbe.setForTest(new ArrayList<String>(), 0L);
        ok("过期/未探测返回空表", SourceProbe.available().isEmpty());
        ok("海外源总数 11", SourceProbe.total() == 11);

        System.out.println("=== 3. 默认表仍是国内可达（0.19 成果不回退）===");
        String defs = Arrays.toString(WebSearch.DEFAULT_SOURCES);
        ok("0.21 主轮 60 源 / 全部 172 源",
                WebSearch.DEFAULT_SOURCES.length == 60 && WebSearch.allSources().length == 172);
        ok("默认表不含 google/ddg/yandex", !defs.contains("google.com/search")
                && !defs.contains("duckduckgo") && !defs.contains("yandex.com"));
        ok("百度 / 必应 / 搜狗 / 360 / 神马 / 夸克都在", defs.contains("baidu.com/s?wd=")
                && defs.contains("cn.bing.com") && defs.contains("sogou.com/web")
                && defs.contains("so.com/s") && defs.contains("m.sm.cn") && defs.contains("quark.sm.cn"));
        ok("混合模式仍以第三方为主（不抓站）", hub.contains("OwnSearch.query(c, q, false"));
        ok("不再有「跳过抓站」提示", !read("app/java/com/wanweiju/browser/OwnSearch.java").contains("已有足够条目"));

        System.out.println("=== 网页版已移除（0.24）===");
        ok("交付物里不再有 万维局浏览器.html", !new File("万维局浏览器.html").exists());
        ok("App 文案不再提「单 HTML」", !main.contains("单 HTML"));

        System.out.println("=== 5. 回归 ===");
        ok("核心词仍正确", "彩虹".equals(Query.core("为什么会出现彩虹")));
        ok("甲骨文仍被挡", !Query.relevantFor("为什么会出现彩虹", "彩虹", "为",
                "i），汉语文字，会意字，甲骨文和金文都像手牵象之形，本义为做事、作为；"));
        ok("疑问加权仍在", Query.questionAdjust("为什么会出现彩虹", "彩虹是怎么形成的",
                "https://baike.baidu.com/item/彩虹/1") > 0);
        ok("无汇总 / 答案卡", !fed.contains("buildAnswer"));
        ok("App 不单独查维基", !new File("app/java/com/wanweiju/browser/Wikipedia.java").exists());
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa")
                .equals("https://www.myquark.cn/s/a"));
        ok("-10 仍是不支持的协议", WvErrors.reason(-10).contains("不支持的协议"));
        ok("DNS 净化 / 快导航 / 缓存 / 纯净模式 / 画质 / GPU 仍在",
                "m.sogou.com".equals(Dns.cleanHost("m.sogou.com.web"))
                && prefs.contains("fastNav")
                && new File("app/java/com/wanweiju/browser/SearchCache.java").exists()
                && new File("app/java/com/wanweiju/browser/SiteProfile.java").exists()
                && !read("app/java/com/wanweiju/browser/Media.java").contains("gpuBoostJs"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
