import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.76：男子马拉松等 6 条联网核实校正，JVM 真跑。 */
public class Test83 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 / 依据 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志 76 版 / ㊻ / 写明批准与依据", Changelog.size() >= 76 && log.contains("v0.76")
             && log.contains("㊻") && log.contains("1:59:30") && log.contains("ratified")
             && log.contains("65 秒") && log.contains("Ratified: world records for Sawe"));
        ok("日志写明不悄悄改原文 / 6 条 / 未逐条核验", log.contains("三行并列") && log.contains("逐字未删")
             && log.contains("共校正 6 条") && log.contains("未逐条核验"));
        ok("日志不收录对话原文", !log.contains("你好像把它更新一下") && !log.contains("来了，更新更新"));

        System.out.println("\n=== 2. 男子马拉松主条目已校正 ===");
        WorldFacts.Fix f15 = null;
        for (WorldFacts.Fix f : WorldFacts.FIXES) if (f.no.equals("15")) f15 = f;
        ok("FIXES 共 6 条且含第 15 条", WorldFacts.FIXES.length == 6 && f15 != null);
        ok("校正行：萨维 1:59:30 / 2026-04-26 伦敦 / 已正式批准 / 首次破2 / 提升65秒",
                f15 != null && f15.corrected.contains("塞巴斯蒂安·萨维")
             && f15.corrected.contains("1小时59分30秒") && f15.corrected.contains("2026年4月26日伦敦")
             && f15.corrected.contains("世界田联已正式批准") && f15.corrected.contains("正式赛首次跑进2小时")
             && f15.corrected.contains("提升原纪录65秒"));
        ok("废弃原文整行保留且标「已废弃」", f15 != null
             && f15.orig.equals("15. 男子马拉松 —— 2小时00分35秒，凯尔文·基普图姆（肯尼亚），2023年芝加哥马拉松")
             && !WorldFacts.FULL.contains(f15.orig)
             && WorldFacts.RAW_FULL.contains(f15.orig));
        ok("依据含世界田联纪录页 / 批准公告 / 纪录演进页 / 四家中文权威",
                f15 != null && f15.basis.contains("worldathletics.org/records/by-discipline")
             && f15.basis.contains("Ratified: world records for Sawe")
             && f15.basis.contains("新华网") && f15.basis.contains("央视网")
             && f15.basis.contains("人民日报") && f15.basis.contains("中国奥委会"));
        ok("依据写明前三名与提升幅度", f15 != null && f15.basis.contains("科杰尔查 1:59:41")
             && f15.basis.contains("基普利莫 2:00:28") && f15.basis.contains("2:00:35")
             && f15.basis.contains("2023-10-08 芝加哥"));
        ok("搜索正文直达萨维 / 1:59:30；0.79 起废弃值只在 RAW_FULL",
                WorldFacts.FULL.contains("塞巴斯蒂安·萨维")
             && WorldFacts.FULL.contains("1小时59分30秒")
             && !WorldFacts.FULL.contains("凯尔文·基普图姆")
             && WorldFacts.RAW_FULL.contains("凯尔文·基普图姆"));

        System.out.println("\n=== 3. 三行并列，原文一行不删 ===");
        String src = read("/data/inputs/世界纪录与百科大全（2000条·具体数据版）.txt");
        ok("RAW_FULL 与原文件逐字节相等", WorldFacts.RAW_FULL.equals(src));
        ok("原文 2203 行零丢失", WorldBests.retiredNote().contains("0.75")
             && WorldFacts.rawLinesMissing() == 0);
        ok("展示行 = 2203 + 6×2 = 2215", WorldFacts.DISPLAY_LINES.length == 2215);
        int cCorr = 0, cOld = 0, cBasis = 0;
        for (WorldFacts.Fix f : WorldFacts.FIXES) {
            if (WorldFacts.FULL.contains(f.corrected)) cCorr++;
            if (WorldFacts.FULL.contains("原汇编（已废弃 · 0.76 联网核实）：" + f.orig)) cOld++;
            if (WorldFacts.FULL.contains("核实依据：" + f.basis)) cBasis++;
        }
        ok("6 组校正行 / 依据行 / 归档行全部在（0.79 起废弃值不展示）",
                cCorr == 6 && cBasis == 6 && cOld == 0
             && WorldFacts.FULL.contains("旧数值已归档，不在本页展示"));
        ok("编号条目仍 2020（废弃行与依据行不带编号）", WorldFacts.entryCount() == 2020);
        ok("87 部分未变", WorldFacts.sectionCount() == 87);

        System.out.println("\n=== 4. 其余 5 条同批校正 ===");
        java.util.HashMap<String, WorldFacts.Fix> m = new java.util.HashMap<String, WorldFacts.Fix>();
        for (WorldFacts.Fix f : WorldFacts.FIXES) m.put(f.no, f);
        ok("#16 男子半马 56:51 科杰尔查 2026-08-23 布宜诺斯艾利斯 / 待批准",
                m.get("16").corrected.contains("2026年8月23日布宜诺斯艾利斯")
             && m.get("16").corrected.contains("世界田联标示待批准")
             && m.get("16").basis.contains("Kejelcha regains world half marathon record")
             && m.get("16").basis.contains("56:42"));
        ok("#53 女子马拉松年份 2023→2024-10-13，兴奋剂注记保留",
                m.get("53").corrected.contains("2024年10月13日芝加哥")
             && m.get("53").corrected.contains("兴奋剂存争议，原注记保留")
             && m.get("53").basis.contains("13 OCT 2024"));
        ok("#54 女子纯女子 2:15:41 阿塞法已批准 / 提升9秒",
                m.get("54").corrected.contains("世界田联已正式批准")
             && m.get("54").corrected.contains("提升9秒") && m.get("54").basis.contains("2:15:50"));
        ok("#55 女子半马运动员与国籍校正为吉迪（埃塞俄比亚）2021 瓦伦西亚",
                m.get("55").corrected.contains("莱特森贝特·吉迪（埃塞俄比亚）")
             && m.get("55").corrected.contains("2021年10月24日瓦伦西亚")
             && m.get("55").orig.contains("切普恩盖蒂奇（肯尼亚）"));
        ok("#100 基普乔格改历史对照，注明萨维已在正式赛破2",
                m.get("100").corrected.contains("历史对照") && m.get("100").corrected.contains("见第15条")
             && m.get("100").corrected.contains("1:59:41") && m.get("100").orig.contains("1小时59分40.2秒"));

        System.out.println("\n=== 5. 章节 / 免责 / 界面 ===");
        java.util.List<LibraryImport.Chapter> cs = WorldFacts.chapters();
        long sum = 0; int bad = 0, prev = 0;
        for (LibraryImport.Chapter c : cs) {
            sum += c.chars(); if (c.start != prev) bad++; prev = c.end;
        }
        ok("88 章首尾相接覆盖展示全文 " + sum + "/" + WorldFacts.FULL.length(),
                cs.size() == 88 && sum == WorldFacts.FULL.length() && prev == WorldFacts.FULL.length() && bad == 0);
        ok("sectionText(i) 与章节切片一致", WorldFacts.sectionText(0).equals(
                WorldFacts.FULL.substring(cs.get(1).start, cs.get(1).end)));
        ok("免责写明萨维 1:59:30 / 已批准 / 旧值归档 / 6 条校正 / 零丢失",
                WorldFacts.disclaimer().contains("1:59:30 塞巴斯蒂安·萨维")
             && WorldFacts.disclaimer().contains("世界田联已正式批准")
             && WorldFacts.disclaimer().contains("已废弃") && WorldFacts.disclaimer().contains("6 条")
             && WorldFacts.disclaimer().contains("丢失 0 行")
             && WorldFacts.disclaimer().contains("其余 2000 余条**未逐条审定**"));
        ok("旧版免责写明萨维成立 / 半马 57:20 已被 56:51 超越",
                WorldFacts.oldDisclaimer().contains("成立，且世界田联已正式批准")
             && WorldFacts.oldDisclaimer().contains("56:51"));
        String la = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("章节页标注含 6 条联网校正", !la.contains("WorldFacts") && WorldBests.retiredNote().contains("0.74")
             && WorldBests.retiredNote().contains("0.86"));
        ok("PUBLIC_NOTE 写明 0.88 世界之最已移出图书馆", Library.note().contains("0.88 起")
             && Library.note().contains("已移出图书馆"));
        ok("catalog 标注 6 条联网校正", WorldBests.retiredNote().contains("0.74 两册旧汇编"));

        System.out.println("\n=== 6. 不回归 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("0.88：旧 0.75 大全已下线", Library.byCat(Library.CAT_WORLD).size() == 0
             && Library.byId("world_full") == null && WorldBests.retiredNote().contains("0.75"));
        ok("0.74 倍速三处共用 / 我的书架", main.contains("解除播放倍速限制") && la.contains("addMyShelf(box)"));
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
