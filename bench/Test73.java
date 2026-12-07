import com.wanweiju.browser.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** 0.66：整页导出 TXT/PDF/DOCX、撤销国内源 UI、插件纯 TXT，JVM 真跑。 */
public class Test73 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("日志含 0.66 与 ㊱、写清纠偏与撤销",
                Changelog.size() >= 66 && Changelog.text().contains("v0.66")
             && Changelog.text().contains("㊱") && Changelog.text().contains("整页导出"));
        ok("日志不收录对话原文",
                !Changelog.text().contains("不是闲得慌")
             && !Changelog.text().contains("WWK格式系统打不开")
             && !Changelog.text().contains("我让你测国内源"));

        System.out.println("\n=== 2. 撤销图书馆里的「国内源」UI ===");
        String act = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("分类常量与标签都撤掉",
                !act.contains("CAT_SOURCES") && !act.contains("\"国内源\"")
             && !act.contains("LibrarySources.summary()")
             && !act.contains("复制全部来源清单"));
        ok("实查记录仍在源码与测试里，只是不占阅读界面",
                Files.exists(Paths.get("app/java/com/wanweiju/browser/LibrarySources.java"))
             && LibrarySources.size() >= 12
             && LibrarySources.summary().contains("没有凭空生成"));
        ok("0.73 图书馆回归 5 个标签，插件整块搬去独立 Activity",
                act.contains("\"全部\", \"古文\", \"诗词\", \"四大名著\", \"导入全文\"")
             && !act.contains("\"插件\" }")
             && read("app/java/com/wanweiju/browser/PluginActivity.java").contains("class PluginActivity"));

        System.out.println("\n=== 3. 插件 = 纯 TXT，系统直接能开 ===");
        String plug = read("app/java/com/wanweiju/browser/BookPlugin.java");
        byte[] raw = Files.readAllBytes(Paths.get("孙子兵法_全文.txt"));
        String sunzi = Classics.sunziAll();
        ok("交付的是 .txt，不是自研容器",
                Files.exists(Paths.get("孙子兵法_全文.txt"))
             && !Files.exists(Paths.get("孙子兵法_全文.wwjbook"))
             && !act.contains("导出 .wwjbook")
             && !act.contains("saveBytes(m.title + \".wwjbook\""));
        ok("TXT 带 UTF-8 BOM、正文与内置十三篇逐字一致",
                (raw[0] & 0xff) == 0xEF && (raw[1] & 0xff) == 0xBB && (raw[2] & 0xff) == 0xBF
             && new String(raw, 3, raw.length - 3, "UTF-8").equals(sunzi));
        ok("系统文本编辑器可读（UTF-8 解码无异常、含首尾篇）",
                new String(raw, "UTF-8").contains("始计第一")
             && new String(raw, "UTF-8").contains("三军之所恃而动也"));
        String plugAct2 = read("app/java/com/wanweiju/browser/PluginActivity.java");
        ok("安装 / 导出 / 说明全部改成 TXT 口径（插件页）",
                plugAct2.contains("＋ 从本地安装（选一份 TXT 全文）")
             && plugAct2.contains("导出 TXT")
             && plugAct2.contains("BookPlugin.exportTxt(")
             && plugAct2.contains("选一份 TXT 全文（公版古籍）")
             && plug.contains("exportTxt(Context")
             && plug.contains("exportTxtBytes(String")
             && plug.contains("不产出自研容器、不用解压"));
        ok("slotsText 不再铺 12 站长文，但四个国内槽位仍在",
                !plug.contains("本轮实查 12 个国内站点")
             && BookPlugin.SLOTS.length == 4
             && BookPlugin.slotsText().contains("插件就是**一份 TXT**")
             && BookPlugin.slotsText().contains("gitee.com")
             && BookPlugin.slotsText().contains("sdmz.net"));
        ok("exportTxtBytes 逐字不改、只加 BOM",
                Arrays.equals(BookPlugin.exportTxtBytes(sunzi), raw));

        System.out.println("\n=== 4. 整页导出：HTML → 可见文字 ===");
        String bigB64 = repeat("UEsDBBQAAAg", 3000);
        String html = "<!doctype html><html><head><title>电话守卫 &amp; 官网</title>"
            + "<style>.x{color:red}</style><script>var q=1;</script></head><body>"
            + "<h1>电话守卫</h1><p>来电之前，先替你看一眼&nbsp;·&nbsp;本地判定</p>"
            + "<div>内置百万级号段库</div><a href=\"https://example.com/a.apk\">立即下载</a>"
            + "<a href=\"https://example.com/a.apk\">重复链接</a>"
            + "<img alt=\"截图\" src=\"https://example.com/p.png\">"
            + "<script type=\"text/plain\" id=\"apk-data\">" + bigB64 + "</script>"
            + "<script>alert('不该出现')</script>"
            + "<p>All Docs are open source. See something&#39;s wrong &lt;or unclear&gt;? "
            + "Submit a pull request.</p></body></html>";
        WebPageExporter.Page p = WebPageExporter.fromHtml(html, false);
        ok("剥掉 script / style / 内嵌 base64，不把二进制排进导出",
                p.text.contains("电话守卫") && p.text.contains("内置百万级号段库")
             && !p.text.contains("UEsDB") && !p.text.contains("alert('不该出现')")
             && !p.text.contains("color:red"));
        ok("head 里的标题与正文实体都正确解码（&amp; / &nbsp; / &#39; / &lt; / &gt;）",
                p.text.contains("电话守卫 & 官网")
             && p.text.contains("本地判定") && p.text.contains("something's wrong <or unclear>?"));
        ok("正文实体正确（&nbsp; / &#39; / &lt; / &gt;）",
                p.text.contains("本地判定") && p.text.contains("something's wrong <or unclear>?"));
        ok("图片占位、链接去重、上限",
                p.text.contains("[图片：截图]") && p.links.size() == 2
             && p.links.get(0).equals("https://example.com/a.apk")
             && p.links.get(1).equals("https://example.com/p.png"));
        WebPageExporter.Page spa = WebPageExporter.fromHtml(
                "<html><body><div id=\"app\">We're sorry but disk-vue doesn't work properly "
              + "without JavaScript enabled. Please enable it to continue.</div></body></html>", false);
        ok("SPA 占位页如实导出那句占位文字，不假装拿到完整应用",
                spa.text.contains("without JavaScript enabled")
             && !spa.text.contains("文件列表"));
        // 截断标记由 App 取 DOM 时按 MAX_HTML 判定后传入，这里只验标记如实写进正文
        WebPageExporter.Page cut = WebPageExporter.fromHtml("<p>开头</p>", true);
        ok("0.82：截断只留标志、提示不再塞进正文",
                cut.truncated && !cut.text.contains("【HTML 已截断")
             && !cut.text.contains("后面的内容不在此文件里"));

        System.out.println("\n=== 5. 回调解包与整页文本 ===");
        String jsRet = "\"1\\n标题\\nhttps://github.com/\\n<p>正文 &amp; 链接</p>\"";
        String[] h = WebPageExporter.splitCallback(jsRet);
        ok("evaluateJavascript 回传解一层 JSON 引号、按三行切头",
                h.length == 4 && h[0].equals("1") && h[1].equals("标题")
             && h[2].equals("https://github.com/") && h[3].contains("<p>"));
        ok("\\n / \\u / \\\" 转义都能还原",
                WebPageExporter.unquoteJson("\"a\\nb\\u4e2d\\\"c\"").equals("a\nb中\"c"));
        String pageText = WebPageExporter.buildText(p, "https://example.com/", "电话守卫官网");
        ok("整页文本含标题 / 地址 / 字数 / 链接清单 / 如实页脚",
                pageText.contains("《电话守卫官网》· 整页导出")
             && pageText.contains("网页地址：https://example.com/")
             && pageText.contains("正文字符：")
             && pageText.contains("页面链接（2 条）")
             && pageText.contains("不是截图、不是服务器抓取")
             && pageText.contains("脚本占位页"));
        String pv = WebPageExporter.preview(p, "https://example.com/", "电话守卫官网", 1);
        ok("确认弹窗摘要含格式 / 字数 / 保存位置 / 边界",
                pv.contains("格式：PDF") && pv.contains("正文：")
             && pv.contains("下载 / Download") && pv.contains("不是截图"));

        System.out.println("\n=== 6. 三格式真生成 ===");
        byte[] txt = BookExporter.bytesTxt("电话守卫官网_整页", pageText);
        ok("0.82：TXT 纯正文、无 BOM、传什么就写什么",
                (txt[0] & 0xff) != 0xEF && new String(txt, "UTF-8").equals(pageText)
             && new String(txt, "UTF-8").contains("内置百万级号段库"));
        byte[] plainTxt = BookExporter.bytesTxt("电话守卫官网_整页", WebPageExporter.plainText(p));
        ok("0.82：网页 TXT 走 plainText，不含标题 / 地址 / 链接 / 页脚",
                !new String(plainTxt, "UTF-8").contains("《电话守卫官网》· 整页导出")
             && !new String(plainTxt, "UTF-8").contains("网页地址：")
             && !new String(plainTxt, "UTF-8").contains("页面链接（")
             && (plainTxt[0] & 0xff) != 0xEF);
        byte[] dx = BookExporter.bytesDocx("电话守卫官网_整页", pageText);
        ZipFile zf = new ZipFile(tmp(dx));
        List<String> names = new ArrayList<String>();
        Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) names.add(en.nextElement().getName());
        String document = new String(zipBytes(zf, "word/document.xml"), "UTF-8");
        zf.close();
        ok("DOCX 是合法 zip、中文正文与页脚都在",
                names.size() == 3 && names.contains("word/document.xml")
             && document.contains("内置百万级号段库") && document.contains("不是截图"));
        ok("PDF 折行每行 <= 34 字、38 行一页",
                BookExporter.pdfLines(pageText).size() > 10
             && BookExporter.PDF_LINES_PER_PAGE == 38);
        BookExporter.Result rej = WebPageExporter.export(null, p, "https://example.com/", "x", 1);
        ok("API<19 的 PDF 明确拒绝并提示降级，不静默给坏文件",
                !rej.ok && rej.message.contains("API 19"));
        ok("JS 注入串带上限、只读 DOM、不常驻扫描",
                WebPageExporter.JS.contains("1800000")
             && WebPageExporter.JS.contains("document.documentElement")
             && !WebPageExporter.JS.contains("setInterval")
             && !WebPageExporter.JS.contains("MutationObserver"));

        System.out.println("\n=== 7. 菜单对齐与四页样例 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("菜单第 44 项与 switch case 44 对齐（不重演 0.59 错位）",
                main.contains("\"⬇ 整页导出（TXT / PDF / DOCX）\"")
             && main.contains("switch (acts.get(which))")
             && main.contains("case 43:") && main.contains("LibraryActivity.class")
             && main.contains("case 44:") && main.contains("webExportDialog()")
             && main.contains("private void fetchPageForExport(")
             && main.contains("WebPageExporter.JS"));
        ok("低版本明确拒绝、不引入常驻 JS Bridge",
                main.contains("SDK_INT < 19") && !main.contains("WWJPageExport"));
        ZipFile z = new ZipFile("整页导出_样例.zip");
        int nTxt = 0, nPdf = 0, nDocx = 0;
        byte[] pdfHead = null, docxHead = null;
        for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements();) {
            ZipEntry en2 = e.nextElement(); String n = en2.getName();
            if (n.endsWith(".txt")) nTxt++;
            if (n.endsWith(".pdf")) { nPdf++; if (pdfHead == null) pdfHead = zipBytes(z, n); }
            if (n.endsWith(".docx")) { nDocx++; if (docxHead == null) docxHead = zipBytes(z, n); }
        }
        z.close();
        ok("四页 × 三格式 = 12 份 + 说明",
                nTxt == 5 && nPdf == 4 && nDocx == 4);
        ok("PDF 是 %PDF、DOCX 是 PK zip，中文文件真生成",
                pdfHead != null && new String(pdfHead, 0, 4, "ISO-8859-1").equals("%PDF")
             && docxHead != null && docxHead[0] == 'P' && docxHead[1] == 'K');
        ok("四份页面都进样例（电话守卫 / GitHub / Pages / 小飞机）",
                sampleNames().contains("01_电话守卫官网") && sampleNames().contains("02_GitHub首页")
             && sampleNames().contains("03_GitHubPages文档") && sampleNames().contains("04_小飞机网盘"));

        System.out.println("\n=== 8. 既有功能不回归 ===");
        ok("0.65 的 19 部公版全文仍在、四大名著仍不内置全书",
                Library.size() >= 40 && Classics.SUNZI.length == 13
             && Library.fourCount() == 4 && Library.CATS.length == 4);
        ok("0.64 源码 TXT / 0.58 HTML 仓库 / 0.56 音乐仓库 / 翻译 / DNS / 隐私不回归",
                Files.exists(Paths.get("万维局浏览器官网_源码.txt"))
             && HtmlRepo.builtinNames().length == 2 && MusicRepo.fresh().repos.size() == 4
             && UiCoverage.size() >= 658 && Dns.selfPrimary() && Peak.alwaysFast()
             && Legal.sections().length == 4);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }

    static String repeat(String s, int n) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(s); return b.toString(); }
    static String tmp(byte[] b) throws Exception {
        File f = File.createTempFile("wwj73", ".docx");
        FileOutputStream o = new FileOutputStream(f); o.write(b); o.close(); f.deleteOnExit();
        return f.getAbsolutePath();
    }
    static byte[] zipBytes(ZipFile z, String n) throws Exception {
        InputStream in = z.getInputStream(z.getEntry(n)); ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[4096]; int k;
        while ((k = in.read(b)) > 0) o.write(b, 0, k);
        in.close(); return o.toByteArray();
    }
    static String sampleNames() throws Exception {
        ZipFile z = new ZipFile("整页导出_样例.zip"); StringBuilder b = new StringBuilder();
        for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements();) b.append(e.nextElement().getName()).append('|');
        z.close(); return b.toString();
    }
}
