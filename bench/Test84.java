import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.77：时间戳改成网页打开记录 + 更新日志微秒时间戳，JVM 真跑。 */
public class Test84 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志含 0.77 与 ㊼ / 写明两处改动与如实边界", Changelog.size() >= 77 && log.contains("v0.77")
             && log.contains("㊼") && log.contains("打开网页") && log.contains("微秒时间戳")
             && log.contains("不编造") && log.contains("q-signature"));
        ok("日志不收录对话原文", !log.contains("时间戳更改为你打开一个网页") && !log.contains("更新日志也是"));

        System.out.println("\n=== 2. 更新日志改微秒时间戳（真跑） ===");
        ok("CURRENT_TIME 是本地时钟 6 位微秒", Changelog.isMicroTime(Changelog.CURRENT_TIME)
             && Changelog.CURRENT_TIME.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{6}"));
        ok("CURRENT_EPOCH_US 是 16~17 位 epoch 微秒", Changelog.CURRENT_EPOCH_US.matches("\\d{16,17}"));
        ok("isMicroTime 认得微秒、不认分钟/日期/非法尾缀", Changelog.isMicroTime("2026-11-27 12:56:05.221203")
             && !Changelog.isMicroTime("2026-11-27 12:36") && !Changelog.isMicroTime("2026-11-18")
             && !Changelog.isMicroTime("2026-11-27 12:56:05.22120x"));
        ok("0.77 标题行带 epoch 绝对微秒", log.contains("v0.77")
             && log.contains("⏱ " + Changelog.CURRENT_EPOCH_US + " μs"));
        ok("0.76 历史行标「当时未采微秒，不编造」", log.contains("v0.76")
             && log.contains("分钟级历史记录（当时未采微秒，不编造）"));
        ok("0.01 早期行标「日期级历史记录」", log.contains("v0.01") && log.contains("日期级历史记录"));
        ok("microNote 写明口径与本版 epoch 微秒", Changelog.microNote().contains("0.01–0.76")
             && Changelog.microNote().contains("0.77 起") && Changelog.microNote().contains(Changelog.CURRENT_EPOCH_US));
        ok("App 对话框 recent() 也带微秒说明", Changelog.recent(3).contains("⏱")
             && Changelog.recent(3).contains(Changelog.CURRENT_EPOCH_US));
        String cj = read("app/java/com/wanweiju/browser/Changelog.java");
        ok("历史条目时间原样保留（不补假微秒）", cj.contains("{ \"0.76\", \"2026-11-27 12:36\"")
             && cj.contains("{ \"0.01\", \"2026-11-18\""));
        ok("官网全文由 text() 导出", Files.exists(Paths.get("_t51/changelog_full.txt")));

        System.out.println("\n=== 3. 网页打开微秒记录（真跑） ===");
        MicroLog.clear();
        String u1 = "https://github.com/openai/whisper?tab=readme";
        long t1 = MicroLog.pageOpen(u1);
        long same = MicroLog.pageOpenIfNew(u1);
        ok("同 URL 重复 onPageStarted 不刷屏", same == t1 && MicroLog.pageCount() == 1);
        long t2 = MicroLog.pageOpenIfNew("https://worldathletics.org/records?x=1");
        ok("重定向 / 页内跳转新 URL 另记一条", t2 >= t1 && MicroLog.pageCount() == 2);
        MicroLog.pageFinish(u1);
        String pt = MicroLog.pageText();
        ok("记录含 URL / μs / 耗时 / 相对启动", pt.contains("github.com") && pt.contains("μs")
             && pt.contains("耗时") && pt.contains("相对启动") && pt.contains("打开网页"));
        ok("未完成页标「加载中 / 未完成」", pt.contains("加载中 / 未完成"));
        ok("由新到旧", pt.indexOf("worldathletics.org") < pt.indexOf("github.com"));
        ok("pageRecentText(1) 只 1 条（0.78 起每条两行）", MicroLog.pageRecentText(1).split("↳").length == 2);
        java.util.List<MicroLog.PageRec> r = MicroLog.pageBetween(t1, t2);
        ok("pageBetween 区间命中且不越界", r.size() == 2
             && MicroLog.pageBetween(t2 + 1000000L, t2 + 2000000L).isEmpty());
        ok("pageRangeText 写明区间与命中次数", MicroLog.pageRangeText(t1, t2).contains("命中 2 次网页打开")
             && MicroLog.pageRangeText(-1, -1).contains("μs"));
        boolean hostOk = false;
        for (MicroLog.PageRec x : MicroLog.pageList()) if (x.host.contains("worldathletics.org")) hostOk = true;
        ok("hostOf 取域名", hostOk);
        ok("note 仍写明 nanoTime / 重启清空 / 网页记录口径", MicroLog.note().contains("nanoTime")
             && MicroLog.note().contains("重启清空") && MicroLog.note().contains("打开网页"));
        MicroLog.clear();
        ok("clear 同时清两层（网页 + 通用轴）", MicroLog.pageCount() == 0 && MicroLog.size() == 0);

        System.out.println("\n=== 4. URL 令牌脱敏（真跑） ===");
        String secret = "https://x/y.html?q-sign-algorithm=sha1&q-ak=AKIDDMTk0KZdUSL21"
              + "&q-signature=b070834d4c9861ac368abc232e7bfe31ec59f17a&token=abc123&page=2";
        String cleaned = MicroLog.cleanUrl(secret);
        ok("q-ak / q-signature / token 值打码", cleaned.contains("q-ak=[已隐藏]")
             && cleaned.contains("q-signature=[已隐藏]") && cleaned.contains("token=[已隐藏]"));
        ok("普通参数与非敏感参数保留", cleaned.contains("q-sign-algorithm=sha1")
             && cleaned.contains("page=2") && cleaned.contains("https://x/y.html"));
        ok("打码后不含真实令牌片段", !cleaned.contains("AKIDDMTk0KZdUSL21")
             && !cleaned.contains("b070834d4c9861ac368abc232e7bfe31ec59f17a"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 400; i++) sb.append('a');
        ok("过长 URL 截断并标省略号", MicroLog.cleanUrl("https://x/" + sb).endsWith("…"));

        System.out.println("\n=== 5. 挂钩 / 菜单 / 查看器 / 日志中心 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("openUrl 在 load 之前记微秒网页打开", main.contains("MicroLog.pageOpen(target)")
             && main.indexOf("MicroLog.pageOpen(target)") < main.indexOf("bv.load(target)"));
        ok("onPageStarted 只在换 URL 时补记", main.contains("MicroLog.pageOpenIfNew(url)"));
        ok("onPageFinished 补完成时间（0.78 起带标题）", main.contains("MicroLog.pageFinish(url, view.getTitle())"));
        ok("菜单第 46 项改名「打开网页 · 微秒时间戳」", main.contains("🕒 打开网页 · 微秒时间戳")
             && main.contains("case 46: microLogDialog(); break;"));
        ok("查看器默认只列网页打开记录", main.contains("out = Util.tv(this, MicroLog.pageText()")
             && main.contains("MicroLog.pageRangeText(a, b)") && main.contains("内部时间轴"));
        ok("查看器标题 / 计数用 pageCount", main.contains("MicroLog.pageCount()")
             && main.contains("setTitle(\"打开网页 · 时间戳（精确到秒）\")"));
        String lc = read("app/java/com/wanweiju/browser/LogCenter.java");
        ok("日志中心【1.5】改成网页记录且仍写最近 12 条", lc.contains("【1.5】打开网页 · 微秒时间戳")
             && lc.contains("最近 12 条") && lc.contains("MicroLog.pageRecentText(12)"));
        ok("OpLog 指向新入口", OpLog.note().contains("打开网页 · 微秒时间戳"));
        String full = LogCenter.full("");
        ok("LogCenter.full 含网页段与菜单指向", full.contains("【1.5】打开网页 · 微秒时间戳")
             && full.contains("菜单「🕒 打开网页 · 微秒时间戳」"));

        System.out.println("\n=== 6. 不回归 ===");
        ok("0.73 通用时间轴 event/span/between/clock 全在", MicroLog.begin() > 0
             && MicroLog.clock(MicroLog.nowUs()).matches("\\d{2}:\\d{2}:\\d{2}\\.\\d{6}")
             && MicroLog.between(-1, -1) != null);
        ok("0.76 萨维校正口径保留 / 旧三本资料已下线 / 0.74 倍速与书架",
                log.contains("1:59:30") && WorldBests.exportTxt().contains("1:59:30") && Library.byCat(Library.CAT_WORLD).size() == 0
             && main.contains("解除播放倍速限制")
             && read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("addMyShelf(box)"));
        ok("0.73 默认全量 / 插件独立 / 紧凑 / 朗读全文", main.contains("final boolean[] expanded = { true }")
             && Files.exists(Paths.get("app/java/com/wanweiju/browser/PluginActivity.java"))
             && read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("QUEUE_ADD"));
        ok("0.72 双编码词典 / 0.71 合集标书名 / 0.70 相册", Files.exists(Paths.get("翻译插件_英汉词典.txt"))
             && Files.exists(Paths.get("翻译插件_英汉词典_GBK.txt"))
             && LibraryImport.hasRealChapters(new String(Files.readAllBytes(
                     Paths.get("四大名著_全文合集.txt")), StandardCharsets.UTF_8)));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
