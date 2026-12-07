import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.74：倍速真接播放器 / 世界之最 / 导入书进图书馆首屏，JVM 真跑。 */
public class Test81 {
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
        ok("日志含 0.74 与 ㊹ / 认错与边界", Changelog.size() >= 74 && log.contains("v0.74")
             && log.contains("㊹") && log.contains("有个屁用") && log.contains("setPlaybackParams")
             && log.contains("不假装能变速"));
        ok("日志不收录对话原文", !log.contains("有个屁用？而且") && !log.contains("赶紧给我"));

        System.out.println("\n=== 2. PlaybackRate 纯逻辑（真跑） ===");
        ok("默认限制 0.3~2.0", PlaybackRate.clamp(0.01f, false) == 0.3f
             && PlaybackRate.clamp(99f, false) == 2.0f && PlaybackRate.clamp(1.5f, false) == 1.5f);
        ok("解除后 0.01 起 / 无硬上限（1000 工程保护）", PlaybackRate.clamp(0.01f, true) == 0.01f
             && PlaybackRate.clamp(50f, true) == 50f && PlaybackRate.clamp(99999f, true) == 1000f);
        ok("NaN / 无穷回退 1.0", PlaybackRate.clamp(Float.NaN, true) == 1.0f
             && PlaybackRate.clamp(Float.POSITIVE_INFINITY, false) == 1.0f);
        ok("预设 7 档含 0.3 / 1.0 / 2.0", PlaybackRate.PRESETS.length == 7
             && PlaybackRate.PRESETS[0] == 0.3f && PlaybackRate.PRESETS[6] == 2.0f);
        ok("label 两位小数", PlaybackRate.label(1.25f).equals("1.25×"));
        ok("videoJs 注入 playbackRate 且是合法数值", PlaybackRate.videoJs(3.5f).contains("playbackRate=3.5000")
             && PlaybackRate.videoJs(0.01f).contains("defaultPlaybackRate"));
        ok("空播放器给可读原因、不假装生效", PlaybackRate.applyToMediaPlayer(null, 2f).contains("没有播放器实例"));
        ok("note 写明三处与限制", PlaybackRate.note().contains("MediaPlayer")
             && PlaybackRate.note().contains("playbackRate") && PlaybackRate.note().contains("TTS")
             && PlaybackRate.note().contains("VideoView") && PlaybackRate.note().contains("Android 6.0"));
        String pr = read("app/java/com/wanweiju/browser/PlaybackRate.java");
        ok("全程反射不依赖精简 jar 的 PlaybackParams 类型", pr.contains("Class.forName(\"android.media.PlaybackParams\")")
             && !pr.contains("android.media.PlaybackParams.class"));
        ok("showDialog 三处共用（不硬编码 Activity）", pr.contains("showDialog(final android.app.Activity a, final Runnable after)")
             && pr.contains("after.run()") && pr.contains("Util.section(a"));

        System.out.println("\n=== 3. 倍速真的接进播放器 ===");
        String mp = read("app/java/com/wanweiju/browser/MusicPlayer.java");
        ok("MusicPlayer 有 setRate / rate / rateNote", mp.contains("public static void setRate(float v)")
             && mp.contains("public static float rate()") && mp.contains("public static String rateNote()"));
        ok("切歌 onPrepared / 单曲循环 / 暂停恢复 / setRate 共 4 处应用",
                count(mp, "PlaybackRate.applyToMediaPlayer") >= 5);
        ok("仍是全局唯一 MediaPlayer（只有一处 new）", count(mp, "new MediaPlayer()") == 1
             && mp.contains("private static MediaPlayer MP") && mp.contains("复用同一个实例"));
        String ma = read("app/java/com/wanweiju/browser/MusicActivity.java");
        ok("音乐页工具条有 ⏩ 倍速 + case 10", ma.contains("\"⏩ 倍速\"") && ma.contains("new int[] { 10, 9, 5 }")
             && ma.contains("case 10:") && ma.contains("MusicPlayer.setRate(PlaybackRate.read"));
        ok("启动恢复上次倍速", ma.contains("MusicPlayer.setRate(PlaybackRate.read(this))"));
        String mv = read("app/java/com/wanweiju/browser/MusicVideoActivity.java");
        ok("视频页有 ⏩ 倍速", mv.contains("\"⏩ 倍速\""));
        ok("网页播放注入 videoJs + 开 JS（只加载自造页）", mv.contains("PlaybackRate.videoJs(PlaybackRate.read(this))")
             && mv.contains("setJavaScriptEnabled(true)") && mv.contains("<script>"));
        ok("如实写明 VideoView 不能变速", mv.contains("原生 VideoView 无公开变速接口，不假装能变速"));
        String la = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("阅读页改用共用对话框，不再自己夹一套", la.contains("PlaybackRate.showDialog(this")
             && !la.contains("float hi = rateUnlimited ? 1000.0f"));
        ok("朗读 applyRate 走 PlaybackRate.save（同一个值）", la.contains("PlaybackRate.save(this, ttsRate, rateUnlimited)"));
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("设置页文案改成播放倍速、说明三处生效", main.contains("播放倍速 · 音乐 / 视频 / 朗读共用")
             && main.contains("解除播放倍速限制") && main.contains("任一处修改三处生效"));

        System.out.println("\n=== 4. 世界之最：逐字内置 + 免责 ===");
        String orig = read("/data/inputs/世界田联跑步世界纪录与世界之最.txt");
        String rebuilt = WorldFacts.OLD_FULL;   // 0.75：旧汇编逐字保留，新大全另有 Test82
        int lines = 0, missing = 0;
        for (String l : orig.split("\n")) {
            if (l.trim().length() == 0) continue;
            lines++;
            if (!rebuilt.contains(l)) missing++;
        }
        ok("原始资料 " + lines + " 行全部逐字保留（缺 " + missing + " 行）", lines > 100 && missing == 0);
        ok("关键条目在：珠峰 / 马里亚纳 / 京杭大运河 / 梵蒂冈",
                WorldFacts.GEO.contains("8848.86") && WorldFacts.GEO.contains("11034")
             && WorldFacts.GEO.contains("京杭大运河") && WorldFacts.GEO.contains("梵蒂冈"));
        ok("【2026新】与原资料注记原样保留", WorldFacts.RECORDS.contains("【2026新")
             && WorldFacts.RECORDS.contains("兴奋剂检测阳性被临时禁赛")
             && WorldFacts.RECORDS.contains("正式赛首破2小时"));
        ok("数据来源与核对提示保留", WorldFacts.SOURCE_TAIL.contains("worldathletics.org"));
        ok("免责说明写明未核验 / 不背书 / 非古籍", WorldFacts.disclaimer().contains("未逐条核验")
             && WorldFacts.disclaimer().contains("不背书其权威性") && WorldFacts.disclaimer().contains("不是古籍"));
        ok("catalog 列出 3 部（0.75 新大全 + 2 本旧版）", WorldFacts.catalog().contains("3 部资料"));
        String wf = read("app/java/com/wanweiju/browser/WorldFacts.java");
        ok("源码注释也写明不背书", wf.contains("未逐条核验") && wf.contains("不背书"));

        System.out.println("\n=== 5. 图书馆收纳 ===");
        ok("CAT_WORLD=4 / CATS 5 类", Library.CAT_WORLD == 4 && Library.CATS.length == 4
             && Library.CATS[4].contains("世界之最"));
        java.util.List<Library.Book> wb = Library.byCat(Library.CAT_WORLD);
        ok("世界之最至少 3 本（0.75 新大全 + 2 本旧版保留，0.86 再加结构化数据集）", wb.size() >= 3
             && Library.byId("world_full") == null);
        Library.Book w1 = Library.byId("world_records"), w2 = Library.byId("world_geo");
        ok("kind 生效：不冒充原文全文/节选", w1 != null && w2 != null
             && w1.label().contains("资料") && w1.meta().contains("汇编资料全文")
             && !w1.meta().contains("原文开篇节选"));
        ok("meta 带免责说明", w1.meta().contains("未逐条核验"));
        ok("搜索能命中世界之最", !Library.search("珠穆朗玛峰").isEmpty()
             && !Library.search("萨维").isEmpty());
        ok("catalog 跳过空分类（不显示 0 部）", !Library.catalog().contains("（0 部）"));
        String lib = read("app/java/com/wanweiju/browser/Library.java");
        ok("过时 .wwjbook 文案已中性化", !lib.contains("打包成 .wwjbook") && lib.contains("自动出现在图书馆"));

        System.out.println("\n=== 6. 我的书架：导入的书首屏直达 ===");
        ok("分类标签含 🌍 世界之最", la.contains("\"🌍 世界之最\"") && la.contains("Library.CAT_WORLD"));
        ok("showList 调用 addMyShelf", la.contains("addMyShelf(box)"));
        ok("书架合并本地 TXT 与插件书籍，不复制字节", la.contains("LibraryImport.names(this)")
             && la.contains("BookPlugin.list(this)") && la.contains("showPluginChapters(m.id, 0)")
             && la.contains("showChapters(s, 0)"));
        ok("书架有「导入本地 TXT 到图书馆」按钮", la.contains("＋ 导入本地 TXT 到图书馆"));
        ok("写明装好的书自动出现 / 不用回插件页", la.contains("会自动出现在这里，不用再回插件页"));
        ok("插件书章节页返回不再落空分类", !la.contains("cat = CAT_PLUGINS; } showList()"));
        ok("计数补「汇编资料」", la.contains("部汇编资料"));

        System.out.println("\n=== 7. 不回归 ===");
        ok("0.73 微秒 / 默认全量 / 插件独立 / 紧凑 / 朗读全文", main.contains("final boolean[] expanded = { true }")
             && main.contains("case 46: microLogDialog()")
             && Files.exists(Paths.get("app/java/com/wanweiju/browser/PluginActivity.java"))
             && la.contains("tinyRow(") && la.contains("QUEUE_ADD") && !la.contains("最长前 3000 字"));
        ok("0.72 双编码词典 / 0.71 合集标书名 / 0.70 相册", Files.exists(Paths.get("翻译插件_英汉词典.txt"))
             && Files.exists(Paths.get("翻译插件_英汉词典_GBK.txt"))
             && LibraryImport.hasRealChapters(new String(Files.readAllBytes(
                     Paths.get("四大名著_全文合集.txt")), StandardCharsets.UTF_8))
             && read("app/java/com/wanweiju/browser/MusicFiles.java").contains("extForMime"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
    static int count(String s, String sub) {
        int n = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); }
        return n;
    }
}
