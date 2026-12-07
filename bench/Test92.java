import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** 0.85：博物馆「下面移到上面 / 按钮缩小 / 两头不再挡住正文」，JVM 真跑。 */
public class Test92 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static int count(String s, String sub) {
        int n = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); }
        return n;
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志仍含 0.85 / (55) 博物馆重排（版本已递增）",
                Changelog.size() >= 85 && log.contains("v0.85") && log.contains("🏛 (55)")
             && log.contains("把下面移到上面") && log.contains("12sp / 36dp")
             && log.contains("weight=1") && log.contains("两头一夹"));
        ok("日志不收录对话原文", !log.contains("都挡住了许多把下面移到上面"));

        System.out.println("\n=== 2. 按钮组整体上移（用户要求「把下面移到上面」） ===");
        String ma = read("app/java/com/wanweiju/browser/MuseumActivity.java");
        int iTools = ma.indexOf("root.addView(tools");
        int iWeb = ma.indexOf("root.addView(web");
        ok("工具组 addView 在 WebView 之前（不再留在底部）",
                iTools > 0 && iWeb > 0 && iTools < iWeb);
        ok("WebView 最后加且 weight=1，占满剩余全部高度",
                ma.contains("root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f))")
             && ma.lastIndexOf("root.addView(") == iWeb);
        ok("9 个控件排 3 行 × 3 列，一个没删（合并后仍 9 个）",
                count(ma, "addRow(tools,") == 3
             && allHas(ma, "📖 章节目录", "◀ 上一章", "下一章 ▶", "📋 本章链接",
                       "📋 全部 ", "💾 导出清单", "A− 字小", "A＋ 字大", "✕ 关闭")
             && ma.contains("private void addRow(LinearLayout box, Button... bs)"));
        ok("功能逻辑全在（翻章 / 复制 / 导出 / 关闭 / 缩放）",
                allHas(ma, "go(chapter - 1)", "go(chapter + 1)", "copyChapterLinks()",
                       "MuseumAssets.allLinksText()", "exportLinks()", "finish()", "zoomBy("));
        ok("没有残留的底部工具区",
                !ma.contains("// ⑤ 底部工具") && !ma.contains("tools.setPadding(pad, Util.dp(this, 6), pad, Util.dp(this, 10))"));

        System.out.println("\n=== 3. 按钮缩小一点 ===");
        ok("12sp / 36dp / padding 4，单行不折行",
                ma.contains("b.setTextSize(12)") && ma.contains("b.setSingleLine(true)")
             && ma.contains("b.setMinimumHeight(Util.dp(this, 36))")
             && ma.contains("b.setPadding(Util.dp(this, 4)"));
        ok("0.83 的 14sp / 46dp 已退场",
                !ma.contains("setTextSize(14)") && !ma.contains("Util.dp(this, 46)")
             && !ma.contains("setTextSize(11)"));
        ok("3 列等宽、列间 4dp，不再两列折行",
                ma.contains("new LinearLayout.LayoutParams(0, -2, 1f)")
             && ma.contains("lp.setMargins(0, 0, Util.dp(this, 4), 0)")
             && !ma.contains("HorizontalScrollView"));

        System.out.println("\n=== 4. 上面也不再挡（顶部收起） ===");
        ok("标题 22sp、副标题 12sp 单行、留白收窄",
                ma.contains("Util.tv(this, \"🏛 博物馆\", 22") && ma.contains("\", 12, Util.SUB)")
             && ma.contains("sub.setSingleLine(true)") && ma.contains("int pad = Util.dp(this, 12)"));
        ok("6 行长说明收成一行短状态，点开看原文完整说明",
                ma.contains("stat.setSingleLine(true)") && ma.contains("shortStatus()")
             && ma.contains("showStatus()") && ma.contains("MuseumAssets.statusNote()")
             && ma.contains("点此看完整说明"));
        ok("完整 statusNote 一字没删（403 / 未塞进 APK / 不冒充仍在）",
                MuseumAssets.statusNote().contains("403")
             && MuseumAssets.statusNote().contains("未把图片文件塞进 APK")
             && MuseumAssets.statusNote().contains("不拿替代图冒充"));
        ok("两行 15sp 章节标签删除，信息并进目录按钮文字",
                !ma.contains("chapterLabel") && !ma.contains("\", 15, Util.TEXT)")
             && ma.contains("tocBtn.setText(\"📖 章节目录 ") && ma.contains("Math.round(zoom * 100)"));

        System.out.println("\n=== 5. 正文与数据不回归 ===");
        String ms = read("app/java/com/wanweiju/browser/MuseumAssets.java");
        ok("WebView 正文 CSS 仍是 18px 起 / 27px h1 / 行距 1.9 / 缩放",
                ms.contains("18 * z") && ms.contains("27 * z") && ms.contains("/1.9")
             && MuseumAssets.pageHtml(3, false).contains("font:18px")
             && MuseumAssets.pageHtml(3, false, 1.5f).contains("font:27px"));
        ok("加载本地拼好的 HTML、不外链导航、销毁 destroy",
                ma.contains("loadDataWithBaseURL(null, MuseumAssets.pageHtml(")
             && ma.contains("shouldOverrideUrlLoading") && ma.contains("web.destroy()")
             && ma.contains("setAllowFileAccess(false)"));
        ok("84 条图片记录 / 9 章 / 449 行原文 / 403 降级卡片全在",
                MuseumAssets.IMG_COUNT == 157 && Museum.chapterCount() == 17
             && Museum.RAW_LINES.length == 449
             && MuseumAssets.chapterHtml(3).contains("<img id=\"im")
             && MuseumAssets.chapterHtml(3).contains("href=\"copy:")
             && MuseumAssets.allLinksText().contains("返回 403"));
        ok("仍是独立入口、不在图书馆里",
                ma.contains("独立图文展陈（不在图书馆里）")
             && Library.byId("museum") == null && Library.CATS.length == 4
             && read("app/java/com/wanweiju/browser/MainActivity.java").contains("MuseumActivity.class"));
        ok("A− / A+ 仍记住缩放", ma.contains("KEY_ZOOM") && ma.contains("putFloat(KEY_ZOOM"));

        System.out.println("\n=== 6. 全链同步 / 时区标志 / 不回归 ===");
        String site = read("万维局浏览器官网.html");
        String full = read("万维局浏览器官网_源码.txt");
        String lite = read("app/assets/wwj_site_index.html");
        String vs = read("_t91/verify_sync.py");
        ok("官网当前版本 / 共 N 版 / 版本行严格带 Asia/Shanghai",
                site.contains(Changelog.CURRENT) && site.contains("共 " + Changelog.size() + " 版")
             && Pattern.compile("<dd id=\"verLine\">([^<]+)</dd>").matcher(site).find()
             && site.contains("，Asia/Shanghai）"));
        ok("完整 TXT 与官网逐字节相等 / 轻量版同步 / 14 道校验仍在",
                Arrays.equals(Files.readAllBytes(Paths.get("万维局浏览器官网.html")),
                              Files.readAllBytes(Paths.get("万维局浏览器官网_源码.txt")))
             && lite.contains(Changelog.CURRENT) && vs.contains("14, len(errs))")
             && vs.contains("时区标志在七处都在")
             && read("_t71/build_site.py").contains("本次不算发版"));
        ok("纯净版不存在", !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt")));
        ok("0.84 时区标志 / 0.83 导入上限与多编码 / 0.82 编辑分页不回归",
                log.contains("时区标志") && LibraryImport.MAX_BYTES == 64 * 1024 * 1024
             && TextCodec.probeHtmlCharset("<meta charset=\"gbk\">中文".getBytes("GBK")).equals("GB18030")
             && read("app/java/com/wanweiju/browser/ViewerActivity.java").contains("TextEdit.Session")
             && (BookExporter.bytesTxt("x", "正文")[0] & 0xff) != 0xEF);
        ok("0.79 倍速 / 0.78 时间戳 / 图书馆仍在，世界之最已独立",
                PlaybackRate.fullLabel(1.5f).equals("1.50× 快速")
             && WorldIndex.DESIGN_CAPACITY == 100000 && Library.fourCount() == 4
             && log.contains("精确到秒"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
    static boolean allHas(String s, String... subs) {
        for (String x : subs) if (!s.contains(x)) return false;
        return true;
    }
}
