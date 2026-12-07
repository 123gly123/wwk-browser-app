import com.wanweiju.browser.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 0.83：博物馆放大 / 官网每次同步 / 导入不失败 / 不只 UTF-8，JVM 真跑。 */
public class Test90 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static byte[] bin(String p) throws Exception { return Files.readAllBytes(Paths.get(p)); }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志仍含 0.83 / (53) 四件（版本已递增）",
                Changelog.size() >= 83 && log.contains("v0.83") && log.contains("🏛 (53)")
             && log.contains("博物馆字太小") && log.contains("每次更新都同步官网")
             && log.contains("导入官网显示失败") && log.contains("不只是 UTF-8"));
        ok("日志不收录对话原文", !log.contains("这么小，这博物馆这么小"));

        System.out.println("\n=== 2. 博物馆界面放大（截图问题） ===");
        String ma = read("app/java/com/wanweiju/browser/MuseumActivity.java");
        String ms = read("app/java/com/wanweiju/browser/MuseumAssets.java");
        ok("0.85：顶部压缩（标题 22sp / 说明与状态 12sp 单行 / 章节信息并进目录按钮）",
                ma.contains("Util.tv(this, \"🏛 博物馆\", 22") && ma.contains("\", 12, Util.SUB)")
             && ma.contains("stat.setSingleLine(true)") && ma.contains("shortStatus()")
             && !ma.contains("\", 15, Util.TEXT)"));
        ok("章节导航改弹窗，不再横向 11sp chip",
                ma.contains("showToc()") && ma.contains("AlertDialog.Builder(this).setTitle(\"📖 章节目录")
             && !ma.contains("setTextSize(11)") && !ma.contains("HorizontalScrollView"));
        ok("0.85：按钮缩小到 12sp / 36dp，且工具组整体上移到 WebView 之前",
                ma.contains("b.setTextSize(12)") && ma.contains("b.setSingleLine(true)")
             && ma.contains("b.setMinimumHeight(Util.dp(this, 36))")
             && ma.contains("private void addRow(LinearLayout box, Button... bs)")
             && ma.indexOf("root.addView(tools") < ma.indexOf("root.addView(web")
             && ma.contains("root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f))"));
        ok("A− / A+ 字号调节且记住",
                ma.contains("A− 字小") && ma.contains("A＋ 字大")
             && ma.contains("KEY_ZOOM") && ma.contains("putFloat(KEY_ZOOM"));
        ok("WebView 正文 18px 起、h1 27px、行距 1.9、留白 18",
                ms.contains("18 * z") && ms.contains("27 * z") && ms.contains("/1.9")
             && ms.contains("pad = Math.round(18 * z)") && ms.contains("padding:\" + pad"));
        ok("pageHtml 三参 zoom 生效、两参重载保留",
                ms.contains("public static String pageHtml(int ch, boolean dark, float zoom)")
             && ms.contains("public static String pageHtml(int ch, boolean dark)")
             && MuseumAssets.pageHtml(3, false).contains("font:18px")
             && MuseumAssets.pageHtml(3, false, 1.5f).contains("font:27px")
             && !MuseumAssets.pageHtml(3, false, 1.5f).contains("font:18px"));
        ok("0.81/0.82 图文展陈数据一个没删",
                Museum.FULL.startsWith(read("/data/inputs/没有围墙的博物馆：综合性线上博物馆第一辑(2).md") + "\n") && Museum.FULL.contains("# 没有围墙的博物馆·第二辑")
             && Museum.chapterCount() == 17 && MuseumAssets.IMG_COUNT == 157
             && MuseumAssets.chapterHtml(3).contains("<img id=\"im")
             && MuseumAssets.chapterHtml(3).contains("href=\"copy:")
             && MuseumAssets.statusNote().contains("403"));
        ok("仍是独立入口、不在图书馆里",
                ma.contains("独立图文展陈（不在图书馆里）")
             && Library.byId("museum") == null && Library.CATS.length == 4);

        System.out.println("\n=== 3. 每次更新官网也更新（写进构建流程） ===");
        String bs = read("_t71/build_site.py"), vs = read("_t91/verify_sync.py");
        ok("build_site.py full 自动写完整 TXT 源码", bs.contains("万维局浏览器官网_源码.txt', 'w'")
             && bs.contains("_t91/verify_sync.py"));
        ok("校验不齐就非零退出、不算发版", bs.contains("sys.exit(rc)")
             && vs.contains("sys.exit(1)") && bs.contains("本次不算发版"));
        ok("verify_sync 校验七处 + 内嵌数据 + SHA",
                vs.contains("完整 TXT 与官网逐字节相等") && vs.contains("内置轻量版含当前版本")
             && vs.contains("APK 内轻量版") && vs.contains("源码包内官网副本")
             && vs.contains("README 有本版条目") && vs.contains("内嵌 APK 与实际逐字节一致")
             && vs.contains("标注 APK / 源码包真实 SHA"));
        ok("官网 / 完整 TXT / 轻量版当前确实对齐",
                bin("万维局浏览器官网.html").length > 10000000
             && Arrays.equals(bin("万维局浏览器官网.html"), bin("万维局浏览器官网_源码.txt")));
        ok("纯净版仍不存在", !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt")));

        System.out.println("\n=== 4. 导入官网不再失败（上限 + 边界 + 不重复编码） ===");
        ok("书籍 / 词库上限提到 64 / 32 MiB",
                LibraryImport.MAX_BYTES == 64 * 1024 * 1024
             && BookPlugin.MAX_BYTES == 64 * 1024 * 1024
             && ReadPlugin.MAX_BYTES == 32 * 1024 * 1024);
        byte[] site = bin("万维局浏览器官网_源码.txt");
        LibraryImport.Loaded ld = LibraryImport.readDecoded(new ByteArrayInputStream(site));
        ok("13 MB 官网整份导入不截断、首尾完整、判 UTF-8",
                !ld.truncated && ld.bytes == site.length && ld.charset.equals("UTF-8")
             && ld.text.startsWith("<!doctype html>") && ld.text.trim().endsWith("</html>")
             && ld.text.contains("id=\"apk-data\""));
        ok("readDecoded 一次解码、界面显示字符集与字节数",
                read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("按 \" + ld.charset + \" 解码")
             && !read("app/java/com/wanweiju/browser/LibraryActivity.java").contains("txt.getBytes(\"UTF-8\").length"));
        ok("截断回退到完整 UTF-8 边界（不会切出半个汉字）",
                read("app/java/com/wanweiju/browser/LibraryImport.java").contains("utf8Boundary"));
        ok("插件超限提示写明文件多大 / 上限多大",
                read("app/java/com/wanweiju/browser/PluginActivity.java").contains("超过本类插件上限"));
        ok("按原编码保存导入副本",
                read("app/java/com/wanweiju/browser/LibraryImport.java")
                        .contains("TextCodec.encode(d.text, d.charset)"));

        System.out.println("\n=== 5. 不只是 UTF-8（全链路多编码） ===");
        String cn = "第一展厅 中国出土文物：后母戊鼎、曾侯乙编钟。\n";
        byte[] u8 = cn.getBytes("UTF-8"), gbk = cn.getBytes("GBK");
        byte[] u16 = cn.getBytes("UTF-16LE");
        byte[] u16b = new byte[u16.length + 2];
        u16b[0] = (byte)0xFF; u16b[1] = (byte)0xFE; System.arraycopy(u16, 0, u16b, 2, u16.length);
        boolean dec = true;
        for (byte[] r : new byte[][] { u8, gbk, u16b }) {
            LibraryImport.Loaded d = LibraryImport.readDecoded(new ByteArrayInputStream(r));
            if (!d.text.equals(cn)) dec = false;
        }
        ok("导入 UTF-8 / GBK / UTF-16LE(BOM) 都解出原文", dec);
        ok("Big5 无 meta 也能判对（补了繁体常用字）",
                LibraryImport.readDecoded(new ByteArrayInputStream(
                        "這為說國來個們時於後裡過還將對開關".getBytes("Big5"))).charset.equals("Big5"));
        ok("HTML meta charset 探测 UTF-8 / gb2312 / gbk / big5",
                TextCodec.probeHtmlCharset("<!doctype html><meta charset=\"utf-8\">中文".getBytes("UTF-8")).equals("UTF-8")
             && TextCodec.probeHtmlCharset("<meta charset=\"gb2312\">中文".getBytes("GBK")).equals("GB18030")
             && TextCodec.probeHtmlCharset("<meta charset=\"gbk\">中文".getBytes("GBK")).equals("GB18030")
             && TextCodec.probeHtmlCharset("<meta charset=\"big5\">中文".getBytes("Big5")).equals("Big5"));
        ok("无 meta 的 UTF-8 / GBK 也能判对",
                TextCodec.probeHtmlCharset("<html><body>中文测试</body></html>".getBytes("UTF-8")).equals("UTF-8")
             && TextCodec.probeHtmlCharset("<html><body>中文测试</body></html>".getBytes("GBK")).equals("GB18030"));
        String hr = read("app/java/com/wanweiju/browser/HtmlRepoFiles.java");
        String hv = read("app/java/com/wanweiju/browser/HtmlViewActivity.java");
        ok("HTML 仓库导入写 .wwjcharset、删除时一并删",
                hr.contains("CHARSET_SUFFIX = \".wwjcharset\"") && hr.contains("probeHtmlCharset")
             && hr.contains("CHARSET_SUFFIX).delete()"));
        ok("独立 WebView 按真实编码渲染、状态条写明",
                hv.contains("setDefaultTextEncodingName(enc)") && hv.contains("final String enc = cs") && hv.contains("不只 UTF-8")
             && hv.contains("charsetOf(item.path)"));
        ok("导入界面显示实际解码字符集",
                read("app/java/com/wanweiju/browser/HtmlRepoActivity.java").contains("按 \" + (r.length > 2 ? r[2] : \"UTF-8\")"));
        ok("Util.decode / LibraryImport / BookPlugin / ReadPlugin 都走 TextCodec",
                read("app/java/com/wanweiju/browser/Util.java").contains("TextCodec.decode(b).text")
             && read("app/java/com/wanweiju/browser/LibraryImport.java").contains("TextCodec.decode(raw)")
             && read("app/java/com/wanweiju/browser/BookPlugin.java").contains("LibraryImport.decode(raw)")
             && read("app/java/com/wanweiju/browser/ReadPlugin.java").contains("LibraryImport.decodeSmart"));

        System.out.println("\n=== 6. 不回归 ===");
        ok("0.82 编辑分页 / TXT 纯正文 / 修乱码都在",
                read("app/java/com/wanweiju/browser/ViewerActivity.java").contains("TextEdit.Session")
             && BookExporter.bytesTxt("x", "正文").length == "正文".getBytes("UTF-8").length
             && (BookExporter.bytesTxt("x", "正文")[0] & 0xff) != 0xEF
             && TextCodec.decode(u8).text.equals(cn));
        ok("0.79 倍速 / 0.78 时间戳 / 0.76 萨维",
                PlaybackRate.fullLabel(1.5f).equals("1.50× 快速")
             && WorldIndex.DESIGN_CAPACITY == 100000 && log.contains("精确到秒")
             && WorldBests.exportTxt().contains("萨维"));
        ok("图书馆书还在、四大名著 / 全文导出，世界之最已独立",
                Library.fourCount() == 4 && Library.byCat(Library.CAT_WORLD).size() == 0
             && Library.size() >= 40 && HtmlRepo.builtinNames().length == 2);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
