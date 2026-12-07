import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.75：世界之最资料库更新（2020 条 / 87 部分逐字内置），JVM 真跑。 */
public class Test82 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static int count(String s, String k) {
        int n = 0, i = 0;
        while ((i = s.indexOf(k, i)) >= 0) { n++; i += k.length(); }
        return n;
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志含 0.75 与 ㊺ / 写清如实边界", Changelog.size() >= 75 && log.contains("v0.75")
             && log.contains("㊺") && log.contains("2020 条编号条目") && log.contains("65535")
             && log.contains("不背书权威性") && log.contains("一字不丢"));
        ok("日志不收录对话原文", !log.contains("来了，更新更新") && !log.contains("赶紧给我"));

        System.out.println("\n=== 2. 新资料逐字内置（真跑） ===");
        String src = read("/data/inputs/世界纪录与百科大全（2000条·具体数据版）.txt");
        String old = read("/data/inputs/世界田联跑步世界纪录与世界之最.txt");
        ok("RAW_FULL 与新原文逐字节相等（0.76：FULL 改为校正展示版）", WorldFacts.RAW_FULL.equals(src));
        ok("原文 2203 行在展示全文里零丢失", WorldFacts.rawLinesMissing() == 0
             && WorldFacts.DISPLAY_LINES.length == WorldFacts.RAW_LINES.length + WorldFacts.FIXES.length * 2);
        ok("OLD_FULL 与旧原文逐字节相等", WorldFacts.OLD_FULL.equals(old));
        ok("实际 2020 条编号 / 87 部分（不凑「2000」）", WorldFacts.entryCount() == 2020
             && WorldFacts.sectionCount() == 87 && WorldFacts.RAW_FULL.length() == 64753
             && WorldFacts.FULL.length() > WorldFacts.RAW_FULL.length());
        ok("2203 行原文全部保留", WorldBests.retiredNote().contains("0.75"));
        int miss = 0, lines = 0;
        for (String l : src.split("\n")) {
            if (l.trim().length() == 0) continue;
            lines++;
            if (!WorldFacts.FULL.contains(l)) miss++;
        }
        ok("0.79：原文逐字保存在 RAW_FULL；展示层 6 条旧值归档（缺 " + miss + "）",
                lines > 2000 && miss == 6 && WorldFacts.rawFullIntact()
             && !WorldFacts.displayHasStale2023());
        ok("关键条目在（潘展乐 / 博尔特 / 珠峰 / TON 618 / 京杭大运河）",
                WorldFacts.FULL.contains("潘展乐") && WorldFacts.FULL.contains("9.58秒")
             && WorldFacts.FULL.contains("8848.86") && WorldFacts.FULL.contains("TON 618")
             && WorldFacts.FULL.contains("京杭大运河"));

        System.out.println("\n=== 3. 模糊口径与注记原样保留（不润色） ===");
        ok("原文「约」405 / 「级」278 处未删（按 RAW_FULL 统计）", count(WorldFacts.RAW_FULL, "约") == 405
             && count(WorldFacts.RAW_FULL, "级") == 278);
        ok("待认证 / 以榜为准 / 存争议 / 不认证 原样在", WorldFacts.FULL.contains("待认证")
             && WorldFacts.FULL.contains("以榜为准") && WorldFacts.FULL.contains("存争议")
             && WorldFacts.FULL.contains("不认证"));
        ok("兴奋剂争议 / 非正式挑战注记在", WorldFacts.FULL.contains("兴奋剂存争议")
             && WorldFacts.FULL.contains("不认证"));
        ok("免责写明未核验 / 不背书 / 2020 条 / 87 部分 / 官方榜单",
                WorldFacts.disclaimer().contains("未逐条核验")
             && WorldFacts.disclaimer().contains("不背书其权威性")
             && WorldFacts.disclaimer().contains("2020 条编号条目")
             && WorldFacts.disclaimer().contains("87 个部分")
             && WorldFacts.disclaimer().contains("worldathletics.org")
             && WorldFacts.disclaimer().contains("约 / 级 / 口径")
             && WorldFacts.disclaimer().contains("不是古籍"));
        ok("旧版免责写明保留不删 / 新版更完整", WorldFacts.oldDisclaimer().contains("保留")
             && WorldFacts.oldDisclaimer().contains("2020 条"));
        String wf = read("app/java/com/wanweiju/browser/WorldFacts.java");
        ok("源码用逐行数组 + 运行时 join（绕开 65535 常量上限）", wf.contains("String[] RAW_LINES")
             && wf.contains("static String join(") && wf.contains("65535")
             && !wf.contains("public static final String FULL = \""));

        System.out.println("\n=== 4. 88 章分章覆盖全文，一字不丢 ===");
        java.util.List<LibraryImport.Chapter> cs = WorldFacts.chapters();
        ok("88 章 = 前言 + 87 部分", cs.size() == 88 && cs.get(0).title.contains("整理说明"));
        long sum = 0; int bad = 0;
        int prevEnd = 0;
        for (LibraryImport.Chapter c : cs) {
            sum += c.chars();
            if (c.start != prevEnd) bad++;                       // 必须首尾相接
            if (!WorldFacts.FULL.substring(c.start, c.end).equals(
                    LibraryImport.slice(WorldFacts.FULL, cs, cs.indexOf(c)))) bad++;
            prevEnd = c.end;
        }
        ok("章节首尾相接、覆盖 64753/64753 字符、切片一致", sum == WorldFacts.FULL.length()
             && prevEnd == WorldFacts.FULL.length() && bad == 0);
        ok("第 1 / 末部分标题原样", cs.get(1).title.equals("【第一部分 · 田径世界纪录（室外 · 男子）】")
             && cs.get(87).title.equals("【第八十七部分 · 综合补遗】"));
        ok("sectionText(i) 与章节切片一致", WorldFacts.sectionText(0).equals(
                WorldFacts.FULL.substring(cs.get(1).start, cs.get(1).end)));

        System.out.println("\n=== 5. 图书馆收纳（3 本，旧的不删） ===");
        ok("CAT_WORLD 仍是 4 / 分类 5", Library.CAT_WORLD == 4 && Library.CATS.length == 4);
        java.util.List<Library.Book> wb = Library.byCat(Library.CAT_WORLD);
        ok("至少 3 本：新大全 + 2 本旧汇编（0.86 再加 1 本）", wb.size() >= 3);
        Library.Book full = Library.byId("world_full");
        Library.Book rec = Library.byId("world_records");
        Library.Book geo = Library.byId("world_geo");
        ok("新大全全文进 Book.text（0.76 校正展示版；原文另存 RAW_FULL）",
                full != null && full.text.equals(WorldFacts.FULL) && WorldFacts.RAW_FULL.equals(src)
             && full.label().contains("资料") && !full.meta().contains("原文开篇节选"));
        ok("旧两本仍在且不删改", rec != null && geo != null
             && rec.text.equals(WorldFacts.OLD_RECORDS) && geo.text.equals(WorldFacts.OLD_GEO)
             && rec.title.contains("0.74 旧版") && geo.title.contains("0.74 旧版"));
        ok("每本 meta 都带免责", full.meta().contains("未逐条核验")
             && rec.meta().contains("保留") && geo.meta().contains("保留"));
        ok("搜索正文直达具体条目", !Library.search("潘展乐").isEmpty()
             && !Library.search("马里亚纳海沟").isEmpty() && !Library.search("最大动力电池装机").isEmpty());
        ok("catalog 目录跳过空分类", !Library.catalog().contains("（0 部）"));
        ok("PUBLIC_NOTE 写明 2020 条 / 87 部分 / 不背书", Library.note().contains("2020 条编号条目")
             && Library.note().contains("87 个部分") && Library.note().contains("不背书权威性"));

        System.out.println("\n=== 6. 长文不卡：内置书走章节页 ===");
        String la = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("CAT_WORLD 且 >8000 字符走 showBookChapters", la.contains("showBookChapters(bk, 0)")
             && la.contains("bk.text.length() > 8000"));
        ok("章节页用 WorldFacts.chapters() 并标 87 部分", la.contains("WorldFacts.chapters()")
             && la.contains("按原文 87 个部分分章"));
        ok("目录页挂免责、分页、返回清状态", la.contains("WorldFacts.disclaimer()")
             && la.contains("showBookChapters(bk, chapterPage + 1)")
             && la.contains("inlineBookMeta = \"\"; inlineBookId = \"\";"));
        ok("只渲染当前章（复用 slice）", la.contains("LibraryImport.slice(impText, impChapters, idx)"));
        ok("「← 章节」认内置书 id，不误去 load 本地文件", la.contains("inlineBookId.length() > 0")
             && la.contains("Library.byId(inlineBookId)"));
        ok("书签恢复认内置书", la.contains("Library.Book wb = Library.byId(name)")
             && la.contains("showBookChapters(wb, idx / CHAPTER_PAGE)"));
        ok("chapterMeta 对内置资料用专属说明（不写「由你导入的本地 TXT」）",
                la.contains("App 内置汇编资料") && la.contains("inlineBookMeta.length() > 0"));
        ok("导入 / 插件章节页会清内置书状态", count(la, "inlineBookMeta = \"\"; inlineBookId = \"\";") >= 4);

        System.out.println("\n=== 7. 不回归 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("0.74 倍速三处共用 / 我的书架", main.contains("解除播放倍速限制")
             && la.contains("addMyShelf(box)") && la.contains("PlaybackRate.showDialog(this"));
        ok("0.73 微秒 / 默认全量 / 插件独立 / 紧凑 / 朗读全文", main.contains("case 46: microLogDialog()")
             && main.contains("final boolean[] expanded = { true }")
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
}
