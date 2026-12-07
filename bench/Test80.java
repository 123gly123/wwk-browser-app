import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.73：微秒时间戳 / 日志全量 / 插件独立 / 阅读紧凑与全文朗读，JVM 真跑。 */
public class Test80 {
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
        ok("日志含 0.73 与 ㊸ / 写清边界", Changelog.size() >= 73 && log.contains("v0.73")
             && log.contains("㊸") && log.contains("MicroLog") && log.contains("QUEUE_ADD")
             && log.contains("不落盘不上报"));
        ok("日志不收录对话原文", !log.contains("这都啥呀") && !log.contains("放小一点"));

        System.out.println("\n=== 2. MicroLog 微秒时间轴（真跑） ===");
        long t0 = MicroLog.begin();
        MicroLog.event("打开了 测试页");
        long t1 = MicroLog.begin();
        for (int i = 0; i < 5000; i++) { /* 让耗时 >0 */ }
        MicroLog.end(t1, "打开了 图书馆");
        ok("微秒基准 > 0 且 nowUs 单调不减", MicroLog.baseUs() > 0
             && MicroLog.nowUs() >= t0 && MicroLog.nowUs() >= t1);
        ok("至少 2 条记录", MicroLog.size() >= 2);
        String ml = MicroLog.text();
        ok("记录写明起止 / 耗时 / 打开了", ml.contains("μs") && ml.contains("耗时")
             && ml.contains("打开了 图书馆"));
        ok("由新到旧（最新在最前）", ml.indexOf("打开了 图书馆") < ml.indexOf("打开了 测试页"));
        ok("clock 是 HH:mm:ss.ffffff", MicroLog.clock(MicroLog.nowUs()).matches("\\d{2}:\\d{2}:\\d{2}\\.\\d{6}"));
        ok("recentText(2) 只给 2 条", MicroLog.recentText(2).split("\n").length == 2);
        long lo = t1, hi = MicroLog.nowUs();
        java.util.List<MicroLog.Rec> r = MicroLog.between(lo, hi);
        ok("区间查询命中且不越界", r.size() >= 1
             && java.util.Arrays.stream(r.toArray()).allMatch(x -> ((MicroLog.Rec)x).toUs >= lo));
        ok("越界区间返回空", MicroLog.between(hi + 1000000L, hi + 2000000L).isEmpty());
        ok("rangeText 写明区间与命中数", MicroLog.rangeText(lo, hi).contains("命中")
             && MicroLog.rangeText(lo, hi).contains("μs"));
        ok("note 写明口径", MicroLog.note().contains("nanoTime") && MicroLog.note().contains("重启清空"));

        System.out.println("\n=== 3. OpLog / LogCenter 联动 ===");
        OpLog.clear();
        OpLog.add("打开了 文件管理器");
        ok("OpLog.add 同步进微秒轴", MicroLog.text().contains("打开了 文件管理器"));
        String full = LogCenter.full("");
        ok("完整日志含微秒段但不塞全文", full.contains("【1.5】打开网页 · 微秒时间戳")
             && full.contains("最近 12 条") && full.contains("菜单「🕒 打开网页 · 微秒时间戳」"));
        ok("OpLog.note 指向微秒入口", OpLog.note().contains("微秒时间戳"));

        System.out.println("\n=== 4. 更新日志默认全量 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("App 对话框默认 expanded=true", main.contains("final boolean[] expanded = { true }")
             && main.contains("默认就是全部版本"));
        ok("仍保留收起按钮（不删功能）", main.contains("收起回最近 5 版"));
        String site = read("_t71/site_clean.html"), bs = read("_t71/build_site.py");
        ok("官网日志区默认 open + 全量", site.contains("id=\"logBox\" open")
             && site.contains("全部 {{LOG_TOTAL}} 版") && bs.contains("'{{LOG_HTML}}': allh"));
        ok("官网 JS 初始 logOpen=true", site.contains("logOpen=true"));

        System.out.println("\n=== 5. 插件独立，图书馆不再管插件 ===");
        ok("Manifest 注册 PluginActivity", mf.contains(".PluginActivity"));
        ok("主菜单两项 + case 45/46", main.contains("🧩 插件（翻译词库")
             && main.contains("🕒 打开网页 · 微秒时间戳") && main.contains("case 45:") && main.contains("case 46:"));
        String lib = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        String plug = read("app/java/com/wanweiju/browser/PluginActivity.java");
        ok("PluginActivity 管两类插件", plug.contains("翻译词库插件") && plug.contains("书籍全文插件")
             && plug.contains("githubDictDialog()") && plug.contains("BookPlugin.install"));
        ok("插件书点击跳图书馆章节页（不重复造阅读器）", plug.contains("openPlugin"));
        ok("图书馆目录无插件分类 / 无插件 dialog", !lib.contains("\"插件\" }")
             && !lib.contains("githubDictDialog()") && !lib.contains("pickDict()")
             && !lib.contains("CAT_PLUGINS) {"));
        ok("图书馆仍接 openPlugin 与翻译注释", lib.contains("openPlugin")
             && lib.contains("toggleTranslate()") && lib.contains("PluginActivity.class"));
        ok("插件页有微秒区间", plug.contains("MicroLog.end") && plug.contains("OpLog.add"));

        System.out.println("\n=== 6. 阅读页紧凑 / 倍速 / 全文朗读 ===");
        ok("tinyRow 小按钮 10sp / 28dp", lib.contains("tinyRow(") && lib.contains("setTextSize(10)")
             && lib.contains("Util.dp(this, 28)"));
        ok("全部原按钮保留（17 个）", java.util.Arrays.stream(new String[] {
             "← 章节", "A−", "A+", "⛶ 全屏", "复制", "🌐 注释", "🔖 书签", "📑 跳章",
             "％ 统计", "⏩ 倍速", "🔍 查找", "🔊 朗读", "≡ 行距", "⇄ 上/下章",
             "⬇ TXT", "⬇ PDF", "⬇ DOCX" }).allMatch(x -> lib.contains('"' + x + '"')));
        String rateSrc = read("app/java/com/wanweiju/browser/PlaybackRate.java");
        ok("0.74 倍速统一到 PlaybackRate：默认 0.3~2.0 / 解除 0.01 起", rateSrc.contains("MIN_LIMITED = 0.3f")
             && rateSrc.contains("MAX_LIMITED = 2.0f") && rateSrc.contains("MIN_FREE = 0.01f")
             && rateSrc.contains("ENGINE_GUARD = 1000.0f") && lib.contains("PlaybackRate.showDialog(this"));
        ok("设置页同一开关（0.74 改叫播放倍速）", main.contains("final CheckBox noLim")
             && main.contains("解除播放倍速限制"));
        ok("朗读全文分块队列、不再截 3000", lib.contains("QUEUE_ADD") && lib.contains("CHUNK = 1200")
             && !lib.contains("最长前 3000 字") && lib.contains("不截断"));
        ok("TTS 应用倍速、退出释放", lib.contains("setSpeechRate(ttsRate)") && lib.contains("tts.shutdown()"));

        System.out.println("\n=== 7. 开发者面板 DNS / Cookie ===");
        String dm = read("app/java/com/wanweiju/browser/DevMode.java");
        ok("工具 25 项，新增两项只读", DevMode.toolCount() == 25
             && dm.contains("DNS 查询记录") && dm.contains("Cookie 列表"));
        ok("devRun 顺移：22 DNS / 23 Cookie / 24 关闭", main.contains("case 22: devInfo(\"DNS 查询记录")
             && main.contains("case 23: devCookieDialog()") && main.contains("case 24:")
             && main.contains("DevMode.setEnabled(this, false)"));
        String dns = read("app/java/com/wanweiju/browser/Dns.java");
        ok("Dns 记录查询 / 耗时微秒 / 上游 / 结果", dns.contains("queryText()")
             && dns.contains("class QueryRec") && dns.contains("durUs")
             && dns.contains("完整查询（DoH + 系统兜底）") && dns.contains("缓存命中"));
        ok("DNS 记录只记域名等、不记正文", Dns.queryNote().contains("不记请求头"));
        ok("Cookie 只读不导出", main.contains("devCookieDialog()")
             && main.contains("不复制外发、不上传、不写回"));
        ok("微秒查看对话框有区间/全部/清空", main.contains("microLogDialog()")
             && main.contains("MicroLog.pageRangeText(a, b)") && main.contains("MicroLog.clear()"));

        System.out.println("\n=== 8. 不回归 ===");
        ok("0.72 双编码词典 / 合集 BOM", Files.exists(Paths.get("翻译插件_英汉词典.txt"))
             && Files.exists(Paths.get("翻译插件_英汉词典_GBK.txt"))
             && Files.readAllBytes(Paths.get("四大名著_全文合集.txt"))[0] == (byte)0xEF);
        ok("0.71 合集标书名 / 0.70 相册 / 0.69 解码", ReadPlugin.GITHUB_SOURCES.length == 6
             && LibraryImport.hasRealChapters(new String(Files.readAllBytes(
                     Paths.get("四大名著_全文合集.txt")), StandardCharsets.UTF_8))
             && read("app/java/com/wanweiju/browser/MusicFiles.java").contains("extForMime")
             && read("app/java/com/wanweiju/browser/LibraryImport.java").contains("decodeSmart"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
