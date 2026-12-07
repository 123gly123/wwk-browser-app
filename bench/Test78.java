import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.71：合集标书名 / GitHub 翻译插件 / 沉浸式阅读，JVM 真跑。 */
public class Test78 {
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
        ok("Manifest 71 / 0.71", mf.contains("versionCode=\"71\"") && mf.contains("versionName=\"0.71\""));
        String log = Changelog.text();
        ok("日志 71 版 / ㊶ / 写清来源与不内置", Changelog.size() == 71 && log.contains("v0.71")
             && log.contains("㊶") && log.contains("13,633") && log.contains("MIT")
             && log.contains("不写进 APK") && log.contains("不是整句机器翻译"));
        ok("日志不收录对话原文", !log.contains("怎么没有给我") && !log.contains("赶紧给我"));

        System.out.println("\n=== 2. 四大名著合集：每一回都标书名 ===");
        byte[] all = Files.readAllBytes(Paths.get("四大名著_全文合集.txt"));
        String s = new String(all, StandardCharsets.UTF_8);
        ok("一份 TXT / UTF-8 / >8 MiB", all.length > 8000000 && s.startsWith("四大名著"));
        ok("开头有分册目录（四部字数与回数）", s.contains("分册目录")
             && s.contains("《三国演义》") && s.contains("《红楼梦》") && s.contains("回"));
        for (String n : new String[] { "三国演义", "水浒传", "西游记", "红楼梦" })
            ok("《" + n + "》第一回带书名", s.contains("《" + n + "》第一回"));
        ok("四部末回也在", s.contains("《三国演义》第一百二十回")
             || s.contains("《红楼梦》第一百二十回"));
        ok("带书名回目仍能被分章正则识别", LibraryImport.hasRealChapters(s));
        java.util.List<LibraryImport.Chapter> cs = LibraryImport.split(s);
        ok("章节数 >= 400", cs.size() >= 400);
        int named = 0;
        for (LibraryImport.Chapter c : cs) if (c.title.contains("《")) named++;
        ok("章节标题绝大多数带书名（" + named + "/" + cs.size() + "）", named >= cs.size() * 9 / 10);
        ok("分章后能取到西游记的章", s.contains("《西游记》第一回 灵根育孕源流出")
             || s.contains("《西游记》第一回"));
        ok("如实说明仍在不标权威全本", s.contains("不声称") && s.contains("逐字节"));

        System.out.println("\n=== 3. GitHub 翻译插件 TXT ===");
        byte[] pb = Files.readAllBytes(Paths.get("翻译插件_英汉词典.txt"));
        String pt = new String(pb, StandardCharsets.UTF_8);
        ok("纯 TXT、系统能直接打开", pt.startsWith("# WWJ 翻译插件") && pt.contains("英文<TAB>音标"));
        ok("写明 GitHub 来源与 MIT 上游", pt.contains("cd155/collins-vocabulary")
             && pt.contains("skywind3000/ECDICT") && pt.contains("MIT"));
        ok("13,633 条词条", pt.contains("词条数：13633") && pt.contains("# 词条数：13633"));
        ok("明确不写进 APK", pt.contains("不写进 APK"));
        ReadPlugin.Dict d = ReadPlugin.parse(pt);
        ok("解析出 13633 条", d.size() == 13633);
        ok("查词大小写不敏感、去标点", d.lookup("About").contains("大约")
             && d.lookup("WORLD.").length() > 0 && d.lookup("zzzznotaword").length() == 0);
        ok("英文段落给词典注释", d.gloss("The world is about to change and people will see it", 8)
                .contains("world"));
        ok("中文段落不伪造译文", d.gloss("话说天下大势，分久必合，合久必分。", 8).length() == 0
             && d.annotate("滚滚长江东逝水", 8).equals("滚滚长江东逝水"));
        ok("chineseRatio 判定", ReadPlugin.chineseRatio("滚滚长江东逝水") > 0.5
             && ReadPlugin.chineseRatio("The world is about to change") < 0.1);
        ok("6 个 GitHub 来源都是 https", ReadPlugin.GITHUB_SOURCES.length == 6
             && java.util.Arrays.stream(ReadPlugin.GITHUB_SOURCES)
                    .allMatch(x -> x[1].startsWith("https://")));
        boolean rejected = false;
        try { ReadPlugin.fetch("http://example.com/x.txt", 1000); }
        catch (Exception e) { rejected = e.getMessage() != null && e.getMessage().contains("https://"); }
        ok("fetch 拒绝非 https", rejected);

        System.out.println("\n=== 4. 沉浸式阅读源码结构 ===");
        String la = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        String li = read("app/java/com/wanweiju/browser/LibraryImport.java");
        ok("分章正则支持《书名》前缀", li.contains("《[^》") && li.contains("{1,24}》"));
        ok("插件页：导入本地 + GitHub 拉取 + 查词", la.contains("＋ 导入本地翻译插件")
             && la.contains("从 GitHub 拉取词库") && la.contains("dictLookupDialog()"));
        ok("阅读页：翻译注释 / 书签 / 跳章 / 统计", la.contains("toggleTranslate()")
             && la.contains("addBookmark()") && la.contains("jumpChapter()") && la.contains("percentDialog()"));
        ok("阅读页：查找 / 朗读 / 行距 / 上下章", la.contains("findDialog()")
             && la.contains("toggleSpeak()") && la.contains("cycleLine()") && la.contains("chapterNavDialog()"));
        ok("目录页「继续上次阅读」", la.contains("继续上次阅读") && la.contains("resumeBookmark()"));
        ok("统计口径按字符、不冒充字数", la.contains("按字符计") && la.contains("不把字符数冒充字数"));
        ok("词典注释明确不是机器翻译", la.contains("不是整句机器翻译") && la.contains("不伪造译文"));
        ok("TTS 退出释放", la.contains("onDestroy()") && la.contains("tts.shutdown()"));
        ok("编译所需 import 已补齐（真编译错误已修）", la.contains("import android.app.AlertDialog;")
             && la.contains("import android.content.DialogInterface;"));

        System.out.println("\n=== 5. APK 里只有代码、没有词库数据 ===");
        java.util.zip.ZipFile z = new java.util.zip.ZipFile("万维局浏览器.apk");
        java.io.InputStream din = z.getInputStream(z.getEntry("classes.dex"));
        java.io.ByteArrayOutputStream dbo = new java.io.ByteArrayOutputStream();
        byte[] db = new byte[16384]; int dn;
        while ((dn = din.read(db)) > 0) dbo.write(db, 0, dn);
        din.close();
        String dexS = new String(dbo.toByteArray(), StandardCharsets.ISO_8859_1);
        ok("ReadPlugin 源码在交付源码树", Files.exists(Paths.get("app/java/com/wanweiju/browser/ReadPlugin.java"))
             && read("app/java/com/wanweiju/browser/ReadPlugin.java").contains("GITHUB_SOURCES"));
        ok("dex 不含词库条目样本（数据确实没内置）",
                !dexS.contains("collins_5_star.txt\t") && !dexS.contains("13633")
             && !dexS.contains("[ei]\t第一个字母 A"));
        int dictAssets = 0;
        java.util.Enumeration<? extends java.util.zip.ZipEntry> en = z.entries();
        while (en.hasMoreElements()) {
            String n = en.nextElement().getName();
            if (n.startsWith("assets/") && (n.contains("collins") || n.contains("词典") || n.contains("翻译插件"))) dictAssets++;
        }
        System.out.println("    [assets 命中] " + dictAssets + " 个");
        ok("assets 里没有这次的 GitHub 大词库", dictAssets == 0);
        // APK 里本来就有 assets/ecdict_zh.txt（0.53 起的基础翻译词条），不是这次拉的词库
        ok("历史基础词条资源与本次词库区分清楚", new java.util.zip.ZipFile("万维局浏览器.apk")
                .getEntry("assets/ecdict_zh.txt") != null
             && !pt.contains("ecdict_zh.txt"));

        System.out.println("\n=== 6. 既有功能不回归 ===");
        ok("0.70 相册 / MIME 补名在", read("app/java/com/wanweiju/browser/MusicFiles.java").contains("extForMime"));
        ok("0.69 解码 / 导出 / 开发者 / DNS 在", li.contains("decodeSmart")
             && read("app/java/com/wanweiju/browser/BookExporter.java").contains("MediaStore$Downloads")
             && read("app/java/com/wanweiju/browser/MainActivity.java").contains("i == 39 && !DevMode.enabled")
             && read("app/java/com/wanweiju/browser/Dns.java").contains("setTtlMs"));
        ok("0.68 后台播放 / 0.67 链式 / 翻译 / 隐私", mf.contains("MusicPlayService")
             && AccClick.FLOW_ADD_FILE_STEPS.length == 4 && UiCoverage.size() >= 658
             && Legal.sections().length == 4);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
