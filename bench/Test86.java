import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 0.79：倍速看得见 / 网页更快 / 世界之最 10 万条级引擎 + 2026 最新，JVM 真跑。 */
public class Test86 {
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
        ok("日志含 0.79 与 ㊾ / 写明五件与如实边界", Changelog.size() >= 79 && log.contains("v0.79")
             && log.contains("㊾") && log.contains("10 万条级") && log.contains("不编造")
             && log.contains("分块") && log.contains("直接清 DNS"));
        ok("日志不收录对话原文", !log.contains("倍速我感觉那个调了不明显") && !log.contains("用户汇编给我个"));

        System.out.println("\n=== 2. 倍速：名字 + 立刻生效 + 真应用（真跑） ===");
        ok("name 给中文名", PlaybackRate.name(0.5f).equals("慢速")
             && PlaybackRate.name(1.0f).equals("正常") && PlaybackRate.name(1.5f).equals("快速")
             && PlaybackRate.name(2.0f).equals("极速") && PlaybackRate.name(10f).equals("倍速暴走"));
        ok("fullLabel = 数值 + 名字", PlaybackRate.fullLabel(1.5f).equals("1.50× 快速"));
        ok("预设覆盖慢速到极速", PlaybackRate.PRESETS.length >= 7
             && PlaybackRate.PRESETS[0] == 0.3f && PlaybackRate.PRESETS[6] == 2.0f);
        String pr = read("app/java/com/wanweiju/browser/PlaybackRate.java");
        ok("apply 补 pitch / fallbackMode", pr.contains("setPitch") && pr.contains("setAudioFallbackMode"));
        ok("预设点完立刻 after.run() + Toast 带名字", pr.contains("after.run()")
             && pr.contains("Util.toast(a, \"倍速 \" + fullLabel(v))"));
        String mp = read("app/java/com/wanweiju/browser/MusicPlayer.java");
        ok("起播前先变速、start 后再确认", mp.indexOf("applyToMediaPlayer(x, rate)") < mp.indexOf("x.start()")
             && mp.split("applyToMediaPlayer\\(x, rate\\)", -1).length - 1 >= 2);
        String ma = read("app/java/com/wanweiju/browser/MusicActivity.java");
        ok("播放条摊开写曲名 + 倍速名 + 真实结果", ma.contains("PlaybackRate.fullLabel(MusicPlayer.rate())")
             && ma.contains("MusicPlayer.rateNote()") && ma.contains("MusicPlayer.title()"));
        String sv = read("app/java/com/wanweiju/browser/MusicPlayService.java");
        ok("通知栏也带倍速名", sv.contains("PlaybackRate.fullLabel(MusicPlayer.rate())"));
        ok("note 写明 0.79 档位名", PlaybackRate.note().contains("中文名"));

        System.out.println("\n=== 3. 官网下载更快（分块 + 缓存） ===");
        String lite = read("app/assets/wwj_site_index.html");
        ok("官网 JS 分块解码 + Blob 缓存", lite.contains("BLOB_CACHE") && lite.contains("262144")
             && lite.contains("setTimeout(chunk,0)") && lite.contains("正在还原"));
        ok("第二次点走缓存秒出", lite.contains("if(BLOB_CACHE[key])") && lite.contains("秒出"));
        ok("take 不再重复写「已发起」覆盖反馈", lite.contains("emit 内部负责全部反馈文案"));
        ok("静态版本条与当前版本对齐", lite.contains("当前版本 v" + Changelog.CURRENT)
             && lite.contains("共 " + Changelog.size() + " 版"));

        System.out.println("\n=== 4. 网页更快 / 直接清 DNS / 不卡低进度 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("openUrl 第一行就 Dns.clear()", main.contains("try { Dns.clear(); dnsCleanedAt")
             && main.indexOf("Dns.clear(); dnsCleanedAt") < main.indexOf("Dns.preheat(url)"));
        ok("smart 常量 1.6s / 0.9s / 35%", Interactive.SMART_STALL_MS == 1600
             && Interactive.SMART_CONNECT_MS == 900 && Interactive.SMART_STALL_PROGRESS == 35);
        ok("历史阈值 4s / 30% 保留给回归，不篡改旧断言", Interactive.STALL_MS == 4000
             && Interactive.STALL_PROGRESS == 30);
        ok("smartStalled 连接段 0.9s 介入、到 35% 不打扰",
                Interactive.smartStalled(10000L, 9100L, 10)
             && !Interactive.smartStalled(10000L, 9500L, 10)
             && !Interactive.smartStalled(10000L, 1000L, 40)
             && !Interactive.smartStalled(10000L, 0L, 10));
        ok("旧 stalled 仍是 4s / 30%", Interactive.stalled(10000L, 5000L, 10)
             && !Interactive.stalled(10000L, 7000L, 10) && !Interactive.stalled(10000L, 5000L, 30));
        ok("progressWatch 走 SMART + 进度在涨不打断", main.contains("Interactive.SMART_STALL_PROGRESS")
             && main.contains("Interactive.smartStalled") && main.contains("Interactive.SMART_CONNECT_MS + 120L")
             && main.contains("if (lastProgressSeen > atProgress)"));
        ok("救援 toast 改「低进度停滞」", main.contains("低进度停滞：已清 DNS 缓存"));
        ok("Interactive.describe 写明新阈值", Interactive.describe().contains("0.9")
             || Interactive.describe().contains("900"));

        System.out.println("\n=== 5. 世界之最：10 万条级引擎（真跑压测） ===");
        ok("设计容量 100000 / 每页 200", WorldIndex.DESIGN_CAPACITY == 100000 && WorldIndex.PAGE == 200);
        ok("pageCount(100000)=500 / 钳制", WorldIndex.pageCount(100000) == 500
             && WorldIndex.pageCount(0) == 0 && WorldIndex.pageCount(1) == 1);
        ok("pageRange 边界", Arrays.equals(WorldIndex.pageRange(100000, 0), new int[]{0, 200})
             && Arrays.equals(WorldIndex.pageRange(100000, 499), new int[]{99800, 100000})
             && Arrays.equals(WorldIndex.pageRange(100000, 99999), new int[]{99800, 100000}));
        ok("pageOf 正确", WorldIndex.pageOf(0) == 0 && WorldIndex.pageOf(200) == 1
             && WorldIndex.pageOf(99999) == 499);
        // 真造 10 万条合成压测样本（明确不是事实，只测引擎）
        List<String> big = new ArrayList<String>(100000);
        long t0 = System.nanoTime();
        for (int i = 0; i < 100000; i++) big.add("压测样本 " + i + " · 分类 " + (i % 87)
                + (i == 77777 ? " · 珠穆朗玛峰 8848.86" : ""));
        long buildMs = (System.nanoTime() - t0) / 1000000L;
        long t1 = System.nanoTime();
        int[] hits = WorldIndex.search(big, "珠穆朗玛峰", 5);
        long searchMs = (System.nanoTime() - t1) / 1000000L;
        ok("100000 条构建 " + buildMs + "ms / 搜索命中 " + searchMs + "ms（提前停）",
                big.size() == 100000 && hits.length == 1 && hits[0] == 77777);
        ok("pageText 只渲染一页 200 条", WorldIndex.pageText(big, 3).split("\n").length == 200
             && WorldIndex.pageText(big, 3).startsWith("601."));
        ok("chapterCount(100000)=500", WorldIndex.chapterCount(100000) == 500);
        ok("note 明说「容量不是事实」", WorldIndex.note().contains("不是 10 万条事实")
             && WorldIndex.note().contains("100000"));

        System.out.println("\n=== 6. 2026 最新 + 去掉 2023 废弃行 ===");
        ok("展示层不再有 2023 芝加哥废弃值", !WorldFacts.displayHasStale2023()
             && !WorldFacts.FULL.contains("2小时00分35秒"));
        ok("原文仍逐字保存在 RAW_FULL", WorldFacts.rawFullIntact() && WorldFacts.rawLinesMissing() == 0
             && WorldFacts.RAW_FULL.contains("2023年芝加哥马拉松"));
        ok("展示行仍 2215（每组 2 行结构不回归）", WorldFacts.DISPLAY_LINES.length == 2215);
        ok("编号条目仍 2020 / 87 部分", WorldFacts.entryCount() == 2020
             && WorldFacts.sectionCount() == 87);
        ok("2026 专卡至少 8 条且全是 2026", WorldFacts.UPDATES_2026.length >= 8
             && WorldFacts.updates2026Text().contains("1:59:30") && WorldFacts.updates2026Text().contains("6.31m")
             && WorldFacts.updates2026Text().contains("7:10.29") && WorldFacts.updates2026Text().contains("2026"));
        ok("免责写明 10 万条级容量 + 不编造 + 现行纪录",
                WorldFacts.disclaimer().contains("100000") && WorldFacts.disclaimer().contains("不编造")
             && WorldFacts.disclaimer().contains("1:59:30 塞巴斯蒂安·萨维"));
        ok("0.88：旧世界之最页已下线，独立入口在", main.contains("WorldIndex.note()") == false
             && !read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("WorldFacts") && main.contains("WorldActivity")
             && !read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("WorldIndex"));

        System.out.println("\n=== 7. 不再说回传 / 不回归 ===");
        String lib = read("app/java/com/wanweiju/browser/Library.java");
        String src = read("app/java/com/wanweiju/browser/LibrarySources.java");
        ok("界面与来源页改「公开汇编 / 自行导入」", !lib.contains("用户汇编") && !lib.contains("用户回传")
             && src.contains("自行导入") && !src.contains("回传给我即可内置")
             && !src.contains("用户回传"));
        ok("0.78 时间戳 / 0.77 微秒 / 0.76 萨维口径 / 0.74 倍速不回归",
                log.contains("精确到秒") && log.contains("⏱ " + Changelog.CURRENT_EPOCH_US + " μs")
             && log.contains("1:59:30") && WorldBests.exportTxt().contains("1:59:30") && Library.byCat(Library.CAT_WORLD).size() == 0
             && main.contains("解除播放倍速限制"));
        ok("0.73 默认全量 / 插件独立 / 朗读全文", main.contains("final boolean[] expanded = { true }")
             && Files.exists(Paths.get("app/java/com/wanweiju/browser/PluginActivity.java"))
             && read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("QUEUE_ADD"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
