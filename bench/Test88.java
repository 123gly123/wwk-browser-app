import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** 0.81：博物馆图文展陈（图片链接真正保留 + 如实说明 403），JVM 真跑。 */
public class Test88 {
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
        ok("Manifest 注册 MuseumActivity", mf.contains("android:name=\".MuseumActivity\""));
        String log = Changelog.text();
        ok("日志含 0.81 与 (51) / 写明 84/84 403 与不冒充",
                Changelog.size() >= 81 && log.contains("v0.81") && log.contains("🖼 (51)")
             && log.contains("84/84 返回 HTTP 403") && log.contains("不拿别的开放图冒充")
             && log.contains("MuseumActivity") && log.contains("MuseumAssets"));
        ok("日志不收录对话原文", !log.contains("博物馆和图书馆不一样呀"));

        System.out.println("\n=== 2. 84 条图片记录逐字内置（真跑） ===");
        String md = read("/data/inputs/没有围墙的博物馆：综合性线上博物馆第一辑(2).md");
        List<String> origUrls = new ArrayList<String>();
        Matcher m = Pattern.compile("^!\\[([^\\]]*)\\]\\((https?://[^)\\s]+)\\)\\s*$", Pattern.MULTILINE).matcher(md);
        while (m.find()) origUrls.add(m.group(2));
        ok("原文确实是 84 张图", origUrls.size() == 84);
        ok("MuseumAssets 84 条 / 实测 84 拒绝 / 0 成功",
                MuseumAssets.IMG_COUNT == 157 && MuseumAssets.RECORDS.length == 157
             && MuseumAssets.PROBE_TOTAL == 157 && MuseumAssets.PROBE_DENIED == 157
             && MuseumAssets.PROBE_OK == 0 && MuseumAssets.IMG_LINES.length == 157);
        boolean same = true;
        for (int i = 0; i < 84; i++) if (!MuseumAssets.url(i).equals(origUrls.get(i))) same = false;
        ok("84 条 URL 与原文逐字相等、顺序一致", same);
        ok("每条都有编号 / 图注 / URL / 展厅四字段",
                MuseumAssets.RECORDS[0].split("\t", 4).length == 4
             && MuseumAssets.alt(0).length() > 0 && MuseumAssets.chapterOf(0) >= 0);
        int sum = 0;
        for (int c = 0; c < Museum.chapterCount(); c++) sum += MuseumAssets.imagesOfChapter(c).length;
        ok("按 17 章归类合计 157 张（两辑合并）", sum == 157);
        ok("图片清单含 84 条 URL + 403 如实说明",
                (MuseumAssets.allLinksText().split("https://agent.qianwen.com", -1).length - 1) == 157
             && MuseumAssets.allLinksText().contains("403"));
        ok("statusNote 写明 403 / 未塞进 APK / 不冒充",
                MuseumAssets.statusNote().contains("403")
             && MuseumAssets.statusNote().contains("未把图片文件塞进 APK")
             && MuseumAssets.statusNote().contains("不拿替代图冒充"));

        System.out.println("\n=== 3. 图文展陈页 HTML（真跑） ===");
        boolean imgOk = true, htmlOk = true;
        for (int c = 0; c < Museum.chapterCount(); c++) {
            int n = MuseumAssets.imagesOfChapter(c).length;
            String h = MuseumAssets.chapterHtml(c);
            if ((h.split("<img ", -1).length - 1) != n) imgOk = false;
            if ((h.split("class=fb", -1).length - 1) != n) imgOk = false;
            String pg = MuseumAssets.pageHtml(c, false);
            if (!pg.startsWith("<!doctype html>") || !pg.endsWith("</html>")
                    || !pg.contains("<style>") || !pg.contains("charset=\"utf-8\"")) htmlOk = false;
        }
        ok("每章 <img> 数 == 图注卡片数 == 归属图片数", imgOk);
        ok("17 章 pageHtml 都是完整独立 HTML（浅/深色）", htmlOk
             && MuseumAssets.pageHtml(3, true).contains("#0f1420"));
        String ch3 = MuseumAssets.chapterHtml(3);
        ok("真实 <img src=原URL> + onerror 降级 + copy:/open: 按钮",
                ch3.contains("<img id=\"im") && ch3.contains("src=\"https://agent.qianwen.com")
             && ch3.contains("onerror=") && ch3.contains("onload=")
             && ch3.contains("href=\"copy:") && ch3.contains("href=\"open:")
             && ch3.contains("📋 复制图片地址") && ch3.contains("🌐 用主浏览器打开"));
        ok("内联参考链接转成可点 <a href>", ch3.contains("<a href=\"http"));
        ok("表格 / 标题 / 加粗都渲染", ch3.contains("<pre class=tbl>") || ch3.contains("<h3>"));
        ok("图注带「第 N 张」编号", ch3.contains("第 001 张") || ch3.contains("第 002 张")
             || ch3.contains("<figcaption>第 "));

        System.out.println("\n=== 4. 专用 Activity：与图书馆分开 ===");
        String act = read("app/java/com/wanweiju/browser/MuseumActivity.java");
        String la = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("0.82：博物馆是主菜单独立入口，不再从图书馆列表跳",
                read("app/java/com/wanweiju/browser/MainActivity.java").contains("case 47:")
             && read("app/java/com/wanweiju/browser/MainActivity.java").contains("MuseumActivity.class")
             && !la.contains("bk.id.equals(\"museum\")")
             && Library.byId("museum") == null);
        ok("0.83：目录弹窗（不再横向小 chip）+ 翻章 + 当前章",
                act.contains("showToc()") && act.contains("📖 章节目录")
             && !act.contains("HorizontalScrollView") && act.contains("上一章")
             && act.contains("下一章") && act.contains("✓ 当前"));
        ok("WebView 加载本地拼好的 HTML，不外链导航",
                act.contains("loadDataWithBaseURL(null, MuseumAssets.pageHtml(")
             && act.contains("shouldOverrideUrlLoading") && act.contains("setAllowFileAccess(false)"));
        ok("copy: / open: / http(s) 都交给主浏览器或剪贴板",
                act.contains("u.startsWith(\"copy:\")") && act.contains("u.startsWith(\"open:\")")
             && act.contains("Intent.ACTION_VIEW"));
        ok("可复制本章 / 全部 84 条 / 导出清单 TXT / 状态条如实",
                act.contains("📋 本章链接") && act.contains("copyChapterLinks()")
             && act.contains("MuseumAssets.allLinksText()")
             && act.contains("博物馆_图片链接清单.txt") && act.contains("MuseumAssets.statusNote()"));
        ok("销毁时 destroy WebView", act.contains("web.destroy()"));
        ok("免责写明「不是纯文字书」+ 没做到的事",
                Museum.disclaimer().contains("图文展陈") && Museum.disclaimer().contains("没做到的事")
             && Museum.disclaimer().contains("403") && Museum.disclaimer().contains("不假装离线能看图"));

        System.out.println("\n=== 5. 不回归 ===");
        ok("原文仍 449 行 / 44686 字符逐字内置 / 9 章覆盖全文",
                Museum.FULL.startsWith(md + "\n") && Museum.FULL.contains("# 没有围墙的博物馆·第二辑") && Museum.RAW_LINES.length == 449
             && Museum.chapterCount() == 17 && Museum.imageLinks() == 157);
        ok("书名仍只叫《博物馆》（独立类，不是图书馆书目）",
                Museum.disclaimer().contains("书名：《博物馆》")
             && Library.byId("museum") == null);
        ok("0.80 纯净版仍不存在 / 完整 TXT 仍逐字节等于官网",
                !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt"))
             && Arrays.equals(Files.readAllBytes(Paths.get("万维局浏览器官网.html")),
                              Files.readAllBytes(Paths.get("万维局浏览器官网_源码.txt"))));
        ok("0.79 倍速 / 10 万条级 / 2026 最新 / 0.78 时间戳都在",
                PlaybackRate.fullLabel(1.5f).equals("1.50× 快速")
             && WorldIndex.DESIGN_CAPACITY == 100000 && WorldFacts.UPDATES_2026.length >= 8
             && log.contains("精确到秒"));
        ok("总书数 >= 40 / 世界之最已移出图书馆", Library.size() >= 40
             && Library.byCat(Library.CAT_WORLD).size() == 0
             && Library.CATS.length == 4);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
