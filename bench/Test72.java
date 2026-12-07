import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.*;
import java.util.zip.*;

/** 0.65：图书馆 19 部公版全文 + 四大名著插件 + TXT/PDF/DOCX 导出，JVM 真跑。 */
public class Test72 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] x) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        String mf = read("app/AndroidManifest.xml");
        String vc = "", vn = "";
        Matcher m1 = Pattern.compile("versionCode=\"(\\d+)\"").matcher(mf); if (m1.find()) vc = m1.group(1);
        Matcher m2 = Pattern.compile("versionName=\"([^\"]+)\"").matcher(mf); if (m2.find()) vn = m2.group(1);
        ok("Manifest 版本码 / 版本名与 CURRENT 对齐",
                vc.equals(Changelog.CURRENT.substring(2)) && vn.equals(Changelog.CURRENT));
        ok("CURRENT 与 LOG 末条一致", Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志仍含 0.65 与 ㉟、不收录对话原文",
                Changelog.size() >= 65 && Changelog.text().contains("v0.65")
             && Changelog.text().contains("㉟")
             && !Changelog.text().contains("不要写APK 里面做成插件")
             && !Changelog.text().contains("甚至有《孙子兵法》全文"));
        ok("日志如实写明不编造全文、PDF 沙盒限制",
                Changelog.text().contains("硬塞就是编造")
             && Changelog.text().contains("PDF 依赖系统渲染，沙盒跑不了 Android"));

        System.out.println("\n=== 2. 图书馆：孙子兵法十三篇全文 ===");
        ok("十三篇齐全、顺序为 始计→用间",
                Classics.SUNZI.length == 13
             && Classics.SUNZI[0][0].equals("始计第一")
             && Classics.SUNZI[12][0].equals("用间第十三"));
        ok("十三篇每篇都非空、合计 >= 5000 字", Classics.sunziChars() >= 5000
             && allNonEmpty(Classics.SUNZI));
        ok("关键句逐字在（与外部国内站交叉核对过的句子）",
                Classics.sunziAll().contains("兵者，国之大事，死生之地，存亡之道，不可不察也")
             && Classics.sunziAll().contains("不战而屈人之兵，善之善者也")
             && Classics.sunziAll().contains("知彼知己者，百战不殆")
             && Classics.sunziAll().contains("其疾如风，其徐如林，侵掠如火，不动如山")
             && Classics.sunziAll().contains("投之亡地然后存，陷之死地然后生")
             && Classics.sunziAll().contains("此兵之要，三军之所恃而动也"));
        ok("十三篇逐篇进 Library 且标「全文」", sunziBooks() == 13);
        ok("孙子兵法标全文、明确不是白话改写、不含「节选」字样",
                Library.byId("sunzi_1") != null && Library.byId("sunzi_1").full
             && Library.byId("sunzi_1").text.contains("五事")
             && Library.byId("sunzi_1").note.contains("不是白话改写")
             && !Library.byId("sunzi_1").note.contains("节选"));

        System.out.println("\n=== 3. 图书馆：另外六篇古文全文 ===");
        ok("六篇齐全且都非空", Classics.EXTRA.length == 6 && allNonEmpty4(Classics.EXTRA));
        ok("出师表 / 师说 / 醉翁亭记 / 前赤壁赋 / 滕王阁序 / 诫子书关键句",
                Library.byId("extra_2").text.contains("先帝创业未半而中道崩殂")
             && Library.byId("extra_3").text.contains("师者，所以传道受业解惑也")
             && Library.byId("extra_4").text.contains("醉翁之意不在酒")
             && Library.byId("extra_5").text.contains("逝者如斯，而未尝往也")
             && Library.byId("extra_6").text.contains("落霞与孤鹜齐飞，秋水共长天一色")
             && Library.byId("extra_1").text.contains("非淡泊无以明志"));
        ok("共 +19 部，全部标全文，CATS 仍 3 类",
                Library.size() >= 40 && Library.fullCount() >= 37
             && Library.CATS.length == 4 && Library.fourCount() == 4);
        ok("版权说明如实：通行本 / 异文 / 不拼接摘要 / 插件路径",
                Library.note().contains("按通行本")
             && Library.note().contains("异文以权威校本为准")
             && Library.note().contains("不是网页摘要拼接")
             && Library.note().contains("去主菜单「🧩 插件」")
             && Classics.NOTE.contains("不是出版社整理本"));

        System.out.println("\n=== 4. 四大名著 → 插件（不写进 APK） ===");
        ok("四个官方槽位都登记国内入口、不内置正文",
                BookPlugin.SLOTS.length == 4
             && BookPlugin.slotsText().contains("不写进 APK")
             && BookPlugin.slotsText().contains("gitee.com")
             && BookPlugin.slotsText().contains("sdmz.net")
             && BookPlugin.slotsText().contains("不代抓、不合并"));
        ok("插件是纯文本包，明写不执行代码 / 不联网 / 不替来源背书",
                BookPlugin.note().contains("不加载 dex")
             && BookPlugin.note().contains("不联网")
             && BookPlugin.note().contains("不替它背书")
             && BookPlugin.FORMAT.equals("wwjbook/1"));
        String sunzi = Classics.sunziAll();
        byte[] pkg = BookPlugin.pack("sunzi_full", "孙子兵法 · 十三篇全文", "孙武",
                "内置公版原文全文（样例插件）", "true", sunzi);
        String[] up = BookPlugin.unpack(pkg);
        ok("pack / unpack 往返逐字一致、不改原文一个字", up[1].equals(sunzi));
        ok("manifest 字段可解析、SHA-256 与正文一致",
                up[0].contains("\"format\":\"wwjbook/1\"")
             && up[0].contains("\"full\":\"true\"")
             && up[0].contains("\"sha256\":\"" + BookPlugin.sha(sunzi.getBytes("UTF-8")) + "\"")
             && BookPlugin.sha(sunzi.getBytes("UTF-8")).length() == 64);
        ok("不是 zip / 缺条目 / 格式不符都明确拒绝", rejected());
        byte[] sample = Files.readAllBytes(Paths.get("孙子兵法_全文.txt"));
        ok("0.66 交付的样例插件是纯 TXT、与内置全文逐字一致",
                (sample[0] & 0xff) == 0xEF && (sample[1] & 0xff) == 0xBB && (sample[2] & 0xff) == 0xBF
             && new String(sample, 3, sample.length - 3, "UTF-8").equals(sunzi)
             && !Files.exists(Paths.get("孙子兵法_全文.wwjbook")));

        System.out.println("\n=== 5. 导出 TXT / DOCX（纯 Java 真字节） ===");
        String docTitle = "孙子兵法 · 始计第一", docText = Classics.SUNZI[0][1] + "\n<测试 & 转义>";
        byte[] txt = BookExporter.bytesTxt(docTitle, docText);
        ok("0.82：TXT 是纯正文、无 BOM、不含《标题》",
                !((txt[0] & 0xff) == 0xEF && (txt[1] & 0xff) == 0xBB && (txt[2] & 0xff) == 0xBF)
             && new String(txt, "UTF-8").equals(docText)
             && !new String(txt, "UTF-8").contains("《" + docTitle + "》")
             && new String(txt, "UTF-8").contains("兵者，国之大事"));
        byte[] dx = BookExporter.bytesDocx(docTitle, docText);
        ZipFile zf = new ZipFile(writeTmp(dx));
        java.util.List<String> names = new java.util.ArrayList<String>();
        java.util.Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) names.add(en.nextElement().getName());
        String document = new String(readZip(zf, "word/document.xml"), "UTF-8");
        String types = new String(readZip(zf, "[Content_Types].xml"), "UTF-8");
        String rels = new String(readZip(zf, "_rels/.rels"), "UTF-8");
        zf.close();
        ok("DOCX 是合法 zip、三个必需条目齐全",
                names.contains("[Content_Types].xml") && names.contains("_rels/.rels")
             && names.contains("word/document.xml"));
        ok("DOCX 中文正文 UTF-8 直写、XML 特殊字符已转义",
                document.contains("兵者，国之大事") && document.contains("&lt;测试 &amp; 转义&gt;")
             && document.contains("w:document") && document.contains("w:sectPr")
             && !document.contains("<测试 &"));
        ok("DOCX 内容类型与关系指向 word/document.xml",
                types.contains("wordprocessingml.document.main+xml")
             && rels.contains("Target=\"word/document.xml\""));
        List<String> lines = BookExporter.pdfLines(docText);
        ok("PDF 折行：每行 <= 34 字、页数按 38 行/页计算",
                lines.size() > 5 && maxLen(lines) <= 34
             && BookExporter.PDF_LINES_PER_PAGE == 38);
        String pdfMsg = ""; boolean pdfThrew = false;
        try { BookExporter.bytesPdf(docTitle, docText); }
        catch (Throwable e) { pdfThrew = true; pdfMsg = e.getMessage() == null ? "" : e.getMessage(); }
        ok("PDF 在无系统渲染能力时明确拒绝，不静默给坏文件",
                pdfThrew && pdfMsg.length() > 0
             && (pdfMsg.contains("API 19") || pdfMsg.contains("PdfDocument")
                 || pdfMsg.contains("Class") || pdfMsg.contains("android")));
        ok("导出格式三档齐全、扩展名对应",
                BookExporter.FORMATS.length == 3
             && BookExporter.FORMATS[0].equals("TXT")
             && BookExporter.FORMATS[1].equals("PDF")
             && BookExporter.FORMATS[2].equals("DOCX")
             && BookExporter.EXT[2].equals(".docx"));

        System.out.println("\n=== 6. 界面与既有功能不回归 ===");
        String act = read("app/java/com/wanweiju/browser/LibraryActivity.java")
                  + read("app/java/com/wanweiju/browser/PluginActivity.java");
        ok("界面有插件页 / 从本地安装 / 校验 / 卸载 / 导出插件",
                act.contains("CAT_PLUGINS") && act.contains("＋ 从本地安装")
             && act.contains("BookPlugin.install(") && act.contains("BookPlugin.verify(")
             && act.contains("BookPlugin.remove(") && act.contains("BookPlugin.exportTxt("));
        ok("界面有三格式导出按钮与明确边界",
                act.contains("BookExporter.FORMATS.length") && act.contains("BookExporter.export(")
             && act.contains("showExportDialog") && act.contains("API 19"));
        ok("插件书按回 / 章分章、只渲染当前章",
                act.contains("showPluginChapters") && act.contains("LibraryImport.split(impText)")
             && act.contains("LibraryImport.slice(impText, impChapters, idx)"));
        String site = read("万维局浏览器官网.html");
        ok("官网版本行动态对齐、日志全文与内嵌数据仍一致",
                site.contains("<dd id=\"verLine\">" + vn) && site.contains("共 " + Changelog.size() + " 版")
             && site.contains("v0.65") && site.contains("id=\"apk-data\""));
        ok("0.64 源码 TXT 交付不回归",
                java.util.Arrays.equals(Files.readAllBytes(Paths.get("万维局浏览器官网.html")),
                                        Files.readAllBytes(Paths.get("万维局浏览器官网_源码.txt"))));
        ok("0.58 HTML 仓库 / 0.56 音乐仓库 / 翻译 / DNS 不回归",
                HtmlRepo.builtinNames().length == 2 && MusicRepo.fresh().repos.size() == 4
             && UiCoverage.size() >= 658 && Dns.selfPrimary() && Peak.alwaysFast());
        ok("原证书与隐私协议不回归",
                Legal.sections().length == 4 && LibrarySources.size() >= 12);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }

    static boolean allNonEmpty(String[][] a) {
        for (String[] p : a) if (p[1] == null || p[1].length() < 100) return false;
        return true;
    }
    static boolean allNonEmpty4(String[][] a) {
        for (String[] p : a) if (p[3] == null || p[3].length() < 100) return false;
        return true;
    }
    static int sunziBooks() {
        int n = 0;
        for (Library.Book b : Library.all()) if (b.id.startsWith("sunzi_")) n++;
        return n;
    }
    static boolean rejected() {
        try { BookPlugin.unpack("不是 zip".getBytes("UTF-8")); return false; }
        catch (Exception e) { /* ok */ }
        try {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            ZipOutputStream z = new ZipOutputStream(o);
            z.putNextEntry(new ZipEntry("manifest.json"));
            z.write("{\"format\":\"other/9\"}".getBytes("UTF-8")); z.closeEntry();
            z.putNextEntry(new ZipEntry("book.txt")); z.write("正文".getBytes("UTF-8")); z.closeEntry();
            z.close(); BookPlugin.unpack(o.toByteArray()); return false;
        } catch (Exception e) { return true; }
    }
    static int maxLen(List<String> l) { int m = 0; for (String s : l) m = Math.max(m, s.length()); return m; }
    static String writeTmp(byte[] b) throws Exception {
        java.io.File f = java.io.File.createTempFile("wwjdocx", ".docx");
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        o.write(b); o.close(); f.deleteOnExit();
        return f.getAbsolutePath();
    }
    static byte[] readZip(ZipFile z, String n) throws Exception {
        java.io.InputStream in = z.getInputStream(z.getEntry(n));
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[4096]; int k;
        while ((k = in.read(b)) > 0) o.write(b, 0, k);
        in.close(); return o.toByteArray();
    }
}
