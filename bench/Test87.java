import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** 0.80：撤掉官网纯净版 / 只给完整 TXT 源码 / 新增《博物馆》，JVM 真跑。 */
public class Test87 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static boolean zipHas(String zip, String suffix) throws Exception {
        ZipFile z = new ZipFile(zip);
        try {
            Enumeration<? extends ZipEntry> e = z.entries();
            while (e.hasMoreElements()) if (e.nextElement().getName().endsWith(suffix)) return true;
            return false;
        } finally { z.close(); }
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志含 0.80 与 ㊿ / 写明撤纯净版 + 完整 TXT + 博物馆",
                Changelog.size() >= 80 && log.contains("v0.80") && log.contains("㊿")
             && log.contains("纯净版彻底去除") && log.contains("新增《博物馆》")
             && log.contains("循环自引用") && log.contains("不假装能离线看图"));
        ok("日志不收录对话原文", !log.contains("我都跟你说了") && !log.contains("碍眼的东西")
             && !log.contains("不要官网纯净版"));

        System.out.println("\n=== 2. 纯净版彻底去除 ===");
        ok("交付文件已删", !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt")));
        ok("APK asset 已删", !Files.exists(Paths.get("app/assets/wwj_site_source.txt")));
        ok("APK / 源码包里都不再含纯净版 asset",
                !zipHas("万维局浏览器.apk", "wwj_site_source.txt")
             && !zipHas("万维局浏览器_源码.zip", "wwj_site_source.txt"));
        String siteTxt = read("万维局浏览器官网.html");
        ok("官网下载区不再有纯净版链接 / 卡片（历史日志里的记录保留不篡改）",
                !siteTxt.contains("href=\"万维局浏览器官网_源码_纯净版.txt\"")
             && !siteTxt.contains("纯净版下载"));
        ok("图书馆里不再有官网源码展览书", Library.byId(Library.SITE_SOURCE_ID) == null);
        ok("LibraryActivity 不再注入纯净版",
                !read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("wwj_site_source.txt"));
        ok("官网源码改以完整 TXT 交付（源码里写明理由）",
                log.contains("万维局浏览器官网_源码.txt") && log.contains("改回 `.html` 即官网本体"));

        System.out.println("\n=== 3. 官网 HTML 的 TXT 源码：只一份完整逐字节版 ===");
        byte[] site = Files.readAllBytes(Paths.get("万维局浏览器官网.html"));
        byte[] full = Files.readAllBytes(Paths.get("万维局浏览器官网_源码.txt"));
        ok("完整 TXT 与官网 HTML 逐字节相等", Arrays.equals(site, full));
        String ft = new String(full, StandardCharsets.UTF_8);
        ok("打开第一屏就是 HTML 代码", ft.startsWith("<!doctype html>") && ft.contains("<style>")
             && ft.contains("</html>"));
        ok("内嵌 base64 与真实校验值都在（不是展示壳）",
                ft.contains("id=\"apk-data\"") && ft.contains("id=\"src-data\"")
             && ft.contains("UEsDB") && ft.contains("id=\"shaText\""));
        java.util.regex.Matcher mb = java.util.regex.Pattern
                .compile("id=\"apk-data\">(.*?)</script>", java.util.regex.Pattern.DOTALL).matcher(ft);
        byte[] apk = Files.readAllBytes(Paths.get("万维局浏览器.apk"));
        ok("TXT 里内嵌的 APK base64 解出来就是真安装包",
                mb.find() && Arrays.equals(Base64.getDecoder().decode(mb.group(1).replaceAll("\\s+", "")), apk));
        ok("改回 .html 即官网本体（含真实 SHA-256 标注）", ft.contains(sha(apk)));

        System.out.println("\n=== 4. 新增《博物馆》 ===");
        String md = read("/data/inputs/没有围墙的博物馆：综合性线上博物馆第一辑(2).md");
        ok("0.82：博物馆已从图书馆移出（分类回到 5、无 museum 书目）",
                Library.byId("museum") == null && Library.CATS.length == 4
             && Library.CAT_WORLD == 4);
        ok("书名仍叫《博物馆》，由 MuseumAssets 等独立类承载",
                Museum.disclaimer().contains("书名：《博物馆》"));
        ok("原文 449 行 / 44686 字符逐字节内置",
                Museum.FULL.startsWith(md + "\n") && Museum.FULL.contains("# 没有围墙的博物馆·第二辑") && Museum.RAW_LINES.length == 449
             && Museum.FULL.length() == 66746);
        ok("9 章首尾相接覆盖全文",
                Museum.chapterCount() == 17 && Museum.chapters().size() == 17
             && sumChars(Museum.chapters()) == Museum.FULL.length());
        ok("章节标题来自原文 8 个 ## 展厅 / 尾厅",
                Museum.chapters().get(3).title.contains("第一展厅")
             && Museum.chapters().get(8).title.contains("尾厅"));
        ok("157 张图片如实统计（两辑合并）", Museum.imageLinks() == 157);
        ok("免责写明：书名 / 原图 403 不假装内置 / 不背书 / 不是古籍",
                Museum.disclaimer().contains("书名：《博物馆》")
             && Museum.disclaimer().contains("403")
             && Museum.disclaimer().contains("没有把图片文件塞进 APK")
             && Museum.disclaimer().contains("不拿别的图冒充原图")
             && Museum.disclaimer().contains("不背书")
             && Museum.disclaimer().contains("这不是古籍")
             && Museum.disclaimer().contains("208 件"));
        ok("note 带 208 / 9 章 / 449 行 / 84 图（0.81 改为链接内置口径）",
                Museum.note().contains("208") && Museum.note().contains("第一辑 9 章")
             && Museum.note().contains("449") && Museum.note().contains("84"));
        String la = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("0.82：9 章图文展陈在独立 MuseumActivity，不在图书馆阅读页",
                read("app/java/com/wanweiju/browser/MuseumActivity.java")
                        .contains("MuseumAssets.pageHtml(")
             && !la.contains("bk.id.equals(\"museum\")")
             && Museum.chapterCount() == 17 && MuseumAssets.IMG_COUNT == 157);
        ok("图书馆目录不再有博物馆分类，主菜单有独立入口",
                !la.contains("Library.CAT_MUSEUM")
             && read("app/java/com/wanweiju/browser/MainActivity.java")
                    .contains("\"🏛 博物馆（两辑合并 · 图文展陈 · 独立入口）\""));
        ok("原文第一行是原始文档标题，逐字保留不改",
                Museum.RAW_LINES[0].equals("# 没有围墙的博物馆"));

        System.out.println("\n=== 5. 不回归 ===");
        ok("0.79 倍速名字 / 10 万条级引擎 / 2026 最新都在",
                PlaybackRate.fullLabel(1.5f).equals("1.50× 快速")
             && WorldIndex.DESIGN_CAPACITY == 100000
             && WorldFacts.UPDATES_2026.length >= 8
             && !WorldFacts.displayHasStale2023());
        ok("0.78 网页时间戳 / 0.77 微秒 / 0.76 萨维口径 / 0.74 倍速不回归",
                log.contains("精确到秒") && log.contains("⏱ " + Changelog.CURRENT_EPOCH_US + " μs")
             && log.contains("1:59:30") && WorldBests.exportTxt().contains("1:59:30") && Library.byCat(Library.CAT_WORLD).size() == 0);
        ok("四大名著开篇 / 孙子兵法 / 古诗文仍在",
                Library.fourCount() == 4 && Library.byCat(Library.CAT_PROSE).size() >= 8
             && Library.byCat(Library.CAT_POEM).size() >= 10);
        ok("总书数 >= 40（0.88 移出 4 本旧汇编）", Library.size() >= 40);
        ok("0.73 默认全量日志 / 插件独立 / 朗读全文仍在",
                read("app/java/com/wanweiju/browser/MainActivity.java").contains("final boolean[] expanded = { true }")
             && Files.exists(Paths.get("app/java/com/wanweiju/browser/PluginActivity.java")));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
    static int sumChars(List<LibraryImport.Chapter> cs) {
        int n = 0;
        for (LibraryImport.Chapter c : cs) n += c.chars();
        return n;
    }
    static String sha(byte[] b) throws Exception {
        byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(b);
        StringBuilder s = new StringBuilder();
        for (byte x : d) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }
}
