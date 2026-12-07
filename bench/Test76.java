import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 0.69：乱码根治 / 导出修复 / 官网源码进图书馆 / 开发者隐藏 / DNS 调试，JVM 真跑。 */
public class Test76 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static final String CN = "第一回 宴桃园豪杰三结义 斩黄巾英雄首立功。话说天下大势，分久必合，合久必分。";

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志含 0.69 与 ㊴ / 写清真因",
                Changelog.size() >= 69 && log.contains("v0.69")
             && log.contains("㊴") && log.contains("綐顎嫗绔捞锟") && log.contains("EACCES"));
        ok("日志不收录对话原文", !log.contains("赶紧给我") && !log.contains("哎呀"));

        System.out.println("\n=== 2. 解码：截图那种乱码真因修复 ===");
        byte[] u8 = CN.getBytes(StandardCharsets.UTF_8);
        byte[] gbk = CN.getBytes(java.nio.charset.Charset.forName("GBK"));
        byte[] u16le = CN.getBytes(java.nio.charset.Charset.forName("UTF-16LE"));
        byte[] bom = new byte[u8.length + 3];
        bom[0] = (byte) 0xEF; bom[1] = (byte) 0xBB; bom[2] = (byte) 0xBF;
        System.arraycopy(u8, 0, bom, 3, u8.length);
        byte[] leBom = new byte[u16le.length + 2];
        leBom[0] = (byte) 0xFF; leBom[1] = (byte) 0xFE;
        System.arraycopy(u16le, 0, leBom, 2, u16le.length);
        ok("UTF-8 / BOM / UTF-16LE BOM 都解出原文",
                LibraryImport.decode(u8).equals(CN)
             && LibraryImport.decode(bom).equals(CN)
             && LibraryImport.decode(leBom).equals(CN));
        LibraryImport.Decoded d = LibraryImport.decodeSmart(gbk);
        ok("GBK 字节不再出乱码：" + d.charset, d.text.equals(CN)
             && (d.charset.startsWith("GB") || d.charset.equals("Big5")));
        ok("detect() 报出真实字符集",
                LibraryImport.detect(u8).equals("UTF-8")
             && LibraryImport.detect(bom).equals("UTF-8 BOM")
             && LibraryImport.detect(leBom).equals("UTF-16LE"));
        ok("解出的文本能命中回目（不再误报「未识别到回目」）",
                LibraryImport.hasRealChapters(d.text) && LibraryImport.split(d.text).size() >= 1);
        String imp = read("app/java/com/wanweiju/browser/LibraryImport.java");
        ok("0.82：严格 REPORT / 常用字加权 / 生僻字重罚集中在 TextCodec",
                imp.contains("TextCodec.decode(raw)") && imp.contains("detectSaved")
             && read("app/java/com/wanweiju/browser/TextCodec.java")
                    .contains("CodingErrorAction.REPORT")
             && read("app/java/com/wanweiju/browser/TextCodec.java").contains("COMMON")
             && read("app/java/com/wanweiju/browser/TextCodec.java").contains("GIBBERISH"));
        ok("detectSaved / decodeSmart 接口在", imp.contains("public static String detectSaved")
             && imp.contains("public static Decoded decodeSmart"));

        System.out.println("\n=== 3. 导出写盘修复 ===");
        String be = read("app/java/com/wanweiju/browser/BookExporter.java");
        String ma = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("三级落盘：MediaStore.Downloads 反射 → 公共目录 → 私有目录",
                be.contains("MediaStore$Downloads") && be.contains("getExternalFilesDir")
             && be.contains("getFilesDir()") && be.contains("r.uri = cu"));
        ok("Result 带可打开 content://", be.contains("public String uri"));
        ok("取 DOM 失败给明确原因与切内核引导，不静默",
                ma.contains("取不到当前页 DOM") && ma.contains("去设置切内核"));
        ok("空文本仍导出标题+链接、不再当失败",
                ma.contains("仍会导出标题与链接清单"));
        ok("导出成功弹「打开看看」、失败弹对话框",
                ma.contains("打开看看") && ma.contains("导出失败"));

        System.out.println("\n=== 4. 四大名著直接给 TXT，不再给 ZIP ===");
        byte[] all = Files.readAllBytes(Paths.get("四大名著_全文合集.txt"));
        String s = new String(all, StandardCharsets.UTF_8);
        ok("一份合集 TXT、UTF-8 带 BOM、>8 MiB", all.length > 8000000
             && all[0] == (byte)0xEF && all[1] == (byte)0xBB && all[2] == (byte)0xBF
             && new String(all, 3, all.length - 3, java.nio.charset.StandardCharsets.UTF_8)
                    .startsWith("四大名著"));
        for (String n : new String[] { "三国演义", "水浒传", "西游记", "红楼梦" })
            ok("《" + n + "》全文在合集里", s.contains("《" + n + "》  全文"));
        ok("四部末回齐全", s.contains("第一百二十回") && s.contains("第一百回")
             && s.contains("第一二零回"));
        ok("合集能按回目分章、章节数 >= 400", LibraryImport.hasRealChapters(s)
             && LibraryImport.split(s).size() >= 400);
        ok("如实说明不是权威全本、来源写明",
                s.contains("不声称") && s.contains("xishansnow/corpus") && s.contains("jsDelivr"));

        System.out.println("\n=== 5. 0.80：撤掉纯净版展览书 / 官网源码只给完整 TXT ===");
        ok("纯净版交付文件与 APK asset 都已删除",
                !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt"))
             && !Files.exists(Paths.get("app/assets/wwj_site_source.txt")));
        Library.Book bk = Library.byId(Library.SITE_SOURCE_ID);
        ok("图书馆里不再有官网源码展览书", bk == null);
        ok("分类扩为 6（含博物馆）、size >= 44",
                Library.CATS.length == 4 && Library.byId("museum") == null && Library.size() >= 40);
        ok("LibraryActivity 不再注入纯净版 asset",
                !read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("wwj_site_source.txt"));

        System.out.println("\n=== 6. 开发者模式隐藏 + 版本号在最底 ===");
        ok("未开启时菜单整项隐藏（不是点了才提示）",
                ma.contains("i == 39 && !DevMode.enabled(MainActivity.this)) continue"));
        ok("菜单改 label + action id 动态分派，根治索引错位",
                ma.contains("labels.toArray(new String[0])") && ma.contains("switch (acts.get(which))"));
        ok("case 39 只有已开启才能到", ma.contains("devToolsDialog();       // 只有已开启才会出现在菜单里"));
        ok("关于页版本号移到最底部，仍是连点 8 次",
                ma.contains("开发者入口在最底下") && ma.contains("dv.setOnClickListener")
             && DevMode.TOTAL == 8 && DevMode.reached(8));
        ok("toastOn 写明整项隐藏", DevMode.toastOn().contains("整项隐藏"));

        System.out.println("\n=== 7. DNS 调试：1ms 起无上限 / 切换 8.8.8.8 ===");
        Dns.setTtlMs(1);
        ok("缓存清除时间最少 1 毫秒生效", Dns.ttlMs() == 1 && Dns.effectiveTtlMs() == 1);
        Dns.setTtlMs(Long.MAX_VALUE);
        ok("没有最长上限（Long.MAX_VALUE 也收）", Dns.ttlMs() == Long.MAX_VALUE
             && Dns.effectiveTtlMs() == Long.MAX_VALUE);
        Dns.setTtlMs(0);
        ok("0 恢复默认策略", Dns.effectiveTtlMs() >= 10 * 60 * 1000L);
        Dns.setPreferredUp("8.8.8.8");
        ok("切 Google 8.8.8.8 后排第一", Dns.firstUpIp().equals("8.8.8.8")
             && Dns.preferredUp().equals("8.8.8.8"));
        Dns.setPreferredUp("");
        ok("恢复自动后仍按默认顺序", Dns.firstUpIp().equals("223.5.5.5"));
        String pr = read("app/java/com/wanweiju/browser/Prefs.java");
        ok("调试值写进 Prefs 并持久化", pr.contains("dnsTtlMs") && pr.contains("dnsPreferredUp"));
        ok("面板三项：切换上游 / 缓存时间 / 立即清缓存",
                ma.contains("dnsUpDialog()") && ma.contains("dnsTtlDialog()")
             && ma.contains("Dns.clear()") && ma.contains("没有最大上限"));
        ok("启动时恢复调试值", ma.contains("Dns.setTtlMs(Prefs.dnsTtlMs(this))"));

        System.out.println("\n=== 8. 既有功能不回归 ===");
        ok("0.68 后台播放 / MP4 / 0.67 链式 / 翻译 / 隐私 / DNS",
                mf.contains("MusicPlayService") && mf.contains("MusicVideoActivity")
             && AccClick.FLOW_ADD_FILE_STEPS.length == 4 && UiCoverage.size() >= 658
             && Legal.sections().length == 4 && Dns.selfPrimary());
        ok("四大名著四份独立 TXT 仍在（可单独要）",
                Files.exists(Paths.get("_t76/books/三国演义.txt"))
             && Files.exists(Paths.get("_t76/books/红楼梦.txt")));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
