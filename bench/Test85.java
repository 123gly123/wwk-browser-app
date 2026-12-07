import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.78：网页时间戳补网站名称 / 精确到秒 / 版本显示排查，JVM 真跑。 */
public class Test85 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 / 静态版本条 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志含 0.78 与 ㊽ / 写明三件反馈与排查结论", Changelog.size() >= 78 && log.contains("v0.78")
             && log.contains("㊽") && log.contains("网站名称") && log.contains("精确到秒")
             && log.contains("版本") && log.contains("运行的就不是那次交付的包"));
        ok("日志不收录对话原文", !log.contains("为什么我随便打开一个网站") && !log.contains("精确到秒可以吗"));
        ok("latestSummary 含当前版本与本版改动", Changelog.latestSummary().startsWith("v" + Changelog.CURRENT)
             && Changelog.latestSummary().length() > 20);
        String lite = read("app/assets/wwj_site_index.html");
        ok("轻量版更新日志标题下纯静态版本条（不折叠、不依赖 JS）",
                lite.contains("当前版本 v" + Changelog.CURRENT) && lite.contains("共 " + Changelog.size() + " 版")
             && lite.contains("本版：v" + Changelog.CURRENT) && lite.contains("纯静态版本条")
             && lite.indexOf("当前版本 v0.78") < lite.indexOf("id=\"logBox\""));
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("关于页顶部直接写版本号 / 时间 / 版数 / 本版摘要",
                main.contains("当前版本 v\" + Changelog.CURRENT") && main.contains("Changelog.latestSummary()"));

        System.out.println("\n=== 2. 精确到秒 + 修假精度（真跑） ===");
        long fake = 1795756957487000L + 221L;   // us 余量 = 221
        String clk = MicroLog.clock(fake);
        ok("clock 仍是 HH:mm:ss.6位 但末三位是真实微秒，不再恒 000",
                clk.matches("\\d{2}:\\d{2}:\\d{2}\\.\\d{6}") && clk.endsWith("221"));
        String dt = MicroLog.dateTime(fake);
        ok("dateTime 是 yyyy-MM-dd HH:mm:ss.SSSuuu（精确到秒，带微秒）",
                dt.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{6}") && dt.endsWith("221"));
        ok("second 只到秒", MicroLog.second(fake).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"));
        ok("nowUs 单调不减", MicroLog.nowUs() >= MicroLog.baseUs()
             && MicroLog.nowUs() <= MicroLog.nowUs() + 1000L);

        System.out.println("\n=== 3. 网站名称 / 标题 / 记录格式（真跑） ===");
        MicroLog.clear();
        String gh = "https://github.com/openai/whisper?tab=readme";
        long t1 = MicroLog.pageOpen(gh);
        MicroLog.pageFinish(gh, "openai/whisper: Robust Speech Recognition · GitHub");
        String wa = "https://worldathletics.org/records?x=1";
        long t2 = MicroLog.pageOpen(wa);
        MicroLog.pageFinish(wa, null);
        String pt = MicroLog.pageText();
        ok("首行是完整日期到秒 + 【网站名称】", pt.contains("【openai/whisper")
             && pt.matches("(?s).*\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{6}\\s+【.*"));
        ok("拿不到标题时用域名兜底", pt.contains("【worldathletics.org】"));
        ok("第二行给 URL / 起止绝对微秒 / 耗时 / 相对启动", pt.contains("↳ https://github.com")
             && pt.contains("μs") && pt.contains("耗时") && pt.contains("相对启动"));
        ok("由新到旧", pt.indexOf("worldathletics.org") < pt.indexOf("openai/whisper"));
        ok("pageFinish 写入标题字段", MicroLog.pageList().get(0).name().contains("openai/whisper"));
        ok("未完成页标加载中", MicroLog.pageOpen("https://example.com/a") > 0
             && MicroLog.pageText().contains("加载中 / 未完成"));
        ok("pageRecentText(1) 只 1 条记录", MicroLog.pageRecentText(1).split("↳").length == 2);
        ok("pageRangeText 仍可按微秒筛", MicroLog.pageRangeText(t1, t2).contains("命中")
             && MicroLog.pageRangeText(t1, t2).contains("μs"));

        System.out.println("\n=== 4. 漏记修复：所有 load 入口 + 兜底 ===");
        int hooks = main.split("MicroLog\\.pageOpenIfNew\\(", -1).length - 1;
        ok("不走 openUrl 的 load / loadUrl 入口补记 >= 17 处（实测 " + hooks + "）", hooks >= 17);
        ok("openUrl 主入口 pageOpen 在 bv.load 之前", main.contains("MicroLog.pageOpen(target)")
             && main.indexOf("MicroLog.pageOpen(target)") < main.indexOf("bv.load(target)"));
        ok("onPageStarted 只在换 URL 时补记", main.contains("MicroLog.pageOpenIfNew(url)"));
        ok("onPageFinished 传页面标题", main.contains("MicroLog.pageFinish(url, view.getTitle())"));
        ok("自研内核回落 nv.load 也补记", main.contains("MicroLog.pageOpenIfNew(url); nv.load(url)"));
        ok("intent / 代理 / 重试 / GitHub 助手等 loadUrl 都补记",
                main.contains("pageOpenIfNew(real)") && main.contains("pageOpenIfNew(retry)")
             && main.contains("pageOpenIfNew(clean)") && main.contains("pageOpenIfNew(target)")
             && main.contains("pageOpenIfNew(alt)") && main.contains("pageOpenIfNew(ru)"));
        MicroLog.clear();
        MicroLog.pageRestore("https://github.com/");
        ok("查看器空表时补记当前页且明确标 [补记 · 非真实打开时刻]",
                MicroLog.pageCount() == 1 && MicroLog.pageText().contains("[补记 · 非真实打开时刻]"));
        ok("兜底写在 microLogDialog 里、且只在空表时触发", main.contains("if (MicroLog.pageCount() == 0)")
             && main.contains("MicroLog.pageRestore(u)"));
        MicroLog.pageRestore("https://github.com/");
        ok("补记不会重复", MicroLog.pageCount() == 1);

        System.out.println("\n=== 5. 查看器 / 日志中心 / 隐私 / 不回归 ===");
        ok("查看器标题改为「精确到秒」", main.contains("setTitle(\"打开网页 · 时间戳（精确到秒）\")"));
        ok("查看器主表仍是网页记录 + 区间查询 + 内部时间轴", main.contains("MicroLog.pageText()")
             && main.contains("MicroLog.pageRangeText(a, b)") && main.contains("内部时间轴"));
        String lc = read("app/java/com/wanweiju/browser/LogCenter.java");
        ok("日志中心【1.5】仍是网页记录最近 12 条", lc.contains("pageRecentText(12)"));
        String secret = "https://x/y.html?q-ak=AKIDDMTk0KZdUSL21&q-signature=b070834d&token=abc&page=2";
        String cl = MicroLog.cleanUrl(secret);
        ok("URL 令牌仍打码", cl.contains("q-ak=[已隐藏]") && cl.contains("q-signature=[已隐藏]")
             && cl.contains("token=[已隐藏]") && cl.contains("page=2"));
        ok("note 仍写明 nanoTime / 重启清空 / 不落盘", MicroLog.note().contains("nanoTime")
             && MicroLog.note().contains("重启清空") && MicroLog.note().contains("不落盘"));
        ok("0.77 微秒化日志 / 0.76 萨维口径 / 0.75 大全已下线 / 0.74 倍速不回归",
                log.contains("⏱ " + Changelog.CURRENT_EPOCH_US + " μs") && log.contains("1:59:30")
             && Library.byCat(Library.CAT_WORLD).size() == 0 && main.contains("解除播放倍速限制"));
        ok("0.73 通用时间轴仍在", MicroLog.begin() > 0 && MicroLog.between(-1, -1) != null);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
