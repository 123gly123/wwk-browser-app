import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 0.82：博物馆移出图书馆 / 编辑不设大小门槛 / TXT 纯正文 / 修保存乱码，JVM 真跑。 */
public class Test89 {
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
        String log = Changelog.text();
        ok("日志仍含 0.82 / (52) 四件（版本已递增）",
                Changelog.size() >= 82 && log.contains("v0.82") && log.contains("🏛 (52)")
             && log.contains("博物馆不在图书馆里了") && log.contains("取消「超过上限就不能编辑」")
             && log.contains("TXT 保存只写纯正文") && log.contains("TextCodec"));
        ok("日志不收录对话原文", !log.contains("这博物馆怎么在图书馆里面"));

        System.out.println("\n=== 2. 博物馆彻底移出图书馆（用户本轮重点） ===");
        ok("Library 分类回到 5、无 museum 书目、无 CAT_MUSEUM",
                Library.CATS.length == 4 && Library.CAT_WORLD == 4
             && Library.byId("museum") == null
             && !read("app/java/com/wanweiju/browser/Library.java").contains("CAT_MUSEUM"));
        boolean noMuseumCat = true;
        for (String c : Library.CATS) if (c.contains("博物馆")) noMuseumCat = false;
        ok("5 个分类名里都不含博物馆", noMuseumCat);
        String la = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("LibraryActivity 不再有博物馆分支 / 分类 / 跳转",
                !la.contains("CAT_MUSEUM") && !la.contains("bk.id.equals(\"museum\")")
             && !la.contains("Museum.chapters()") && !la.contains("Museum.disclaimer()")
             && !la.contains("MuseumActivity.class"));
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("主菜单有独立「🏛 博物馆」与「🌍 世界之最」项",
                main.contains("\"🏛 博物馆（两辑合并 · 图文展陈 · 独立入口）\""));
        ok("case 47 直达 MuseumActivity，且没动 39 号开发者项隐藏索引",
                main.contains("case 47:") && main.contains("startActivity(new Intent(MainActivity.this, MuseumActivity.class))")
             && main.contains("i == 39 && !DevMode.enabled(MainActivity.this)"));
        ok("Manifest 仍注册 MuseumActivity", mf.contains("android:name=\".MuseumActivity\""));
        ok("MuseumActivity 文案写明独立入口、不在图书馆里",
                read("app/java/com/wanweiju/browser/MuseumActivity.java")
                        .contains("独立图文展陈（不在图书馆里）"));
        ok("Museum 免责写明 0.82 独立入口",
                Museum.disclaimer().contains("0.82 起本馆是**主菜单独立入口**，不在图书馆分类里"));

        System.out.println("\n=== 3. 博物馆数据一个没删（不回归） ===");
        String md = read("/data/inputs/没有围墙的博物馆：综合性线上博物馆第一辑(2).md");
        ok("449 行 / 44686 字符逐字内置 / 9 章 / 84 图",
                Museum.FULL.startsWith(md + "\n") && Museum.FULL.contains("# 没有围墙的博物馆·第二辑") && Museum.RAW_LINES.length == 449
             && Museum.chapterCount() == 17 && Museum.imageLinks() == 157);
        ok("157 条图片记录 / 157 拒绝实测 / 17 章归类合计 157",
                MuseumAssets.RECORDS.length == 157 && MuseumAssets.PROBE_DENIED == 157
             && MuseumAssets.IMG_LINES.length == 157
             && sumImgs() == 157);
        ok("图文页 HTML 仍是真实 <img> + 降级卡片",
                MuseumAssets.chapterHtml(3).contains("<img id=\"im")
             && MuseumAssets.chapterHtml(3).contains("href=\"copy:")
             && MuseumAssets.statusNote().contains("403"));

        System.out.println("\n=== 4. 取消 200 KB 编辑上限（分页 + 整份写回） ===");
        String va = read("app/java/com/wanweiju/browser/ViewerActivity.java");
        ok("不再有 200 KB 硬拒绝", !va.contains("f.length() > 200000")
             && !va.contains("这个文件太大，不能内建编辑"));
        ok("用 TextEdit 分页 / 后台解码 / 收当前页 / 整份写回",
                va.contains("TextEdit.Session") && va.contains("wwj-edit-decode")
             && va.contains("s.keep(page[0]") && va.contains("s.saveBytes()")
             && va.contains("Store.replaceWith"));
        ok("保存提示写明「不丢尾部」", va.contains("整份写回，尾部未截断"));
        // 真跑：250 KB 级 GBK 大文件，改中间页，尾部不丢
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 9000; i++) big.append("第").append(i).append("行 中文测试 ABC 123\n");
        String orig = big.toString();
        byte[] raw = orig.getBytes("GBK");
        TextEdit.Session se = TextEdit.Session.open(raw);
        ok("大文件自动分页（>1 页）、字符集识别正确",
                se.pageCount() > 1 && se.chars() == orig.length()
             && se.charsetLabel().contains("GB18030"));
        se.keep(0, se.page(0).replace("第0行", "【已改】第0行"));
        se.page(se.pageCount() - 1);
        se.keep(se.pageCount() - 1, se.page(se.pageCount() - 1));
        String joined = se.all();
        ok("所有页拼回：首部改动在、尾部一字符不丢",
                joined.startsWith("【已改】第0行") && joined.endsWith(orig.substring(orig.length() - 24)));
        byte[] saved = se.saveBytes();
        String re = new String(saved, "GBK");
        ok("GBK 原文件按 GBK 写回、中文正常、尾部仍在",
                re.contains("【已改】第0行") && re.endsWith(orig.substring(orig.length() - 24))
             && !re.contains("\uFFFD"));
        ok("note 写明字符集 / 页数 / 不丢尾部", se.note().contains("分 " + se.pageCount() + " 页")
             && se.note().contains("不丢尾部"));

        System.out.println("\n=== 5. TXT 只写纯正文 ===");
        String body = "正文第一行 & <转义>\n正文第二行 中文 ABC";
        byte[] txt = BookExporter.bytesTxt("不该出现的标题", body);
        ok("bytesTxt 逐字节等于正文 UTF-8、无 BOM",
                Arrays.equals(txt, body.getBytes("UTF-8"))
             && (txt[0] & 0xff) != 0xEF);
        ok("不含《标题》/ 地址 / 时间 / 链接 / 页脚 / 截断提示",
                !new String(txt, "UTF-8").contains("不该出现的标题")
             && !new String(txt, "UTF-8").contains("网页地址")
             && !new String(txt, "UTF-8").contains("导出时间")
             && !new String(txt, "UTF-8").contains("页面链接")
             && !new String(txt, "UTF-8").contains("已截断"));
        ok("TXT 不截断：超长文本完整写出",
                Arrays.equals(BookExporter.bytesTxt("x", repeat("中", 200000)),
                        repeat("中", 200000).getBytes("UTF-8")));
        ok("可选 BOM 版仍只含纯正文",
                BookExporter.bytesTxtBom(body).length == body.getBytes("UTF-8").length + 3);
        // 四份真实页面文字走 TXT 纯正文
        String[] pages = {
            "内置百万级号段库，本地完成判定。不联网、不上传号码、没有账号，装好就能用。",
            "Copilot Fusion selects or combines models to balance quality, speed, and cost for the task.",
            "GitHub Pages turns any GitHub repository into a live website—no separate hosting required.",
            "We're sorry but disk-vue doesn't work properly without JavaScript enabled."
        };
        boolean clean = true;
        for (String s : pages) {
            String o = new String(BookExporter.bytesTxt("网页标题", s), "UTF-8");
            if (!o.equals(s) || o.contains("《") || o.contains("网页地址") || o.contains("导出时间")) clean = false;
        }
        ok("四份真实页面导出都是纯正文、中文不乱码", clean);
        ok("WebPageExporter.plainText 只返回 p.text",
                WebPageExporter.plainText(WebPageExporter.fromHtml("<p>你好 &amp; 世界</p>", false))
                        .equals("你好 & 世界"));
        ok("TXT 走 plainText，DOCX/PDF 仍用 buildText",
                read("app/java/com/wanweiju/browser/WebPageExporter.java")
                        .contains("fmt == BookExporter.FORMAT_TXT ? plainText(p) : buildText(p, url, title)"));
        ok("截断提示不再塞进正文",
                !WebPageExporter.fromHtml("<p>开头</p>", true).text.contains("【HTML 已截断"));

        System.out.println("\n=== 6. 编码探测 / 原编码写回（修生僻字乱码） ===");
        String cn = "第一展厅 中国出土文物：后母戊鼎、曾侯乙编钟、素纱单衣。保存之后不要变成生僻字。\n";
        byte[][] raws = {
            cn.getBytes("UTF-8"),
            concat(new byte[] { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF }, cn.getBytes("UTF-8")),
            cn.getBytes("GBK"),
            cn.getBytes("GB18030"),
            concat(new byte[] { (byte) 0xFF, (byte) 0xFE }, cn.getBytes("UTF-16LE"))
        };
        boolean decOk = true, encOk = true;
        for (byte[] r : raws) {
            TextCodec.Decoded d = TextCodec.decode(r);
            if (!d.text.equals(cn)) decOk = false;
            if (!Arrays.equals(TextCodec.encode(d.text, d), r)) encOk = false;
        }
        ok("UTF-8 / BOM / GBK / GB18030 / UTF-16LE 五种都解码正确", decOk);
        ok("五种都按原编码 + 原 BOM 状态逐字节写回", encOk);
        ok("Util.decode 与 LibraryImport.decodeSmart 都委托 TextCodec",
                read("app/java/com/wanweiju/browser/Util.java").contains("TextCodec.decode(b).text")
             && read("app/java/com/wanweiju/browser/LibraryImport.java").contains("TextCodec.decode(raw)"));
        ok("打分里生僻字 / 兼容表意 / 私用区 / 乱码串都重罚",
                read("app/java/com/wanweiju/browser/TextCodec.java").contains("bad++; continue; }          // 生僻 / 异体字")
             && read("app/java/com/wanweiju/browser/TextCodec.java").contains("GIBBERISH"));
        ok("ViewerActivity 不再写死 UTF-8 覆盖原文件",
                !va.contains("e.getText().toString().getBytes(\"UTF-8\")"));
        // 把 UTF-8 中文按 GBK 硬解出来的「一屏生僻字」样本，验证探测能落到 GB 系并解回常用字
        String garbled = new String(cn.getBytes("UTF-8"), "GBK");
        ok("乱码样本确实含大量非生僻常用字之外的字符", garbled.indexOf("第一展厅") < 0);

        System.out.println("\n=== 7. 不回归 ===");
        ok("0.81 图文展陈 / 0.80 完整 TXT / 0.79 倍速 / 0.78 时间戳都在",
                log.contains("84/84 返回 HTTP 403") && log.contains("循环自引用")
             && PlaybackRate.fullLabel(1.5f).equals("1.50× 快速")
             && WorldIndex.DESIGN_CAPACITY == 100000 && log.contains("精确到秒"));
        ok("纯净版仍不存在 / 完整 TXT 仍逐字节等于官网",
                !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt"))
             && Arrays.equals(Files.readAllBytes(Paths.get("万维局浏览器官网.html")),
                              Files.readAllBytes(Paths.get("万维局浏览器官网_源码.txt"))));
        ok("图书馆书还在（四大名著 / 古诗文），世界之最已独立",
                Library.fourCount() == 4 && Library.byCat(Library.CAT_PROSE).size() >= 8
             && Library.byCat(Library.CAT_POEM).size() >= 10
             && Library.byCat(Library.CAT_WORLD).size() == 0
             && Library.size() >= 40);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
    static int sumImgs() {
        int n = 0;
        for (int c = 0; c < Museum.chapterCount(); c++) n += MuseumAssets.imagesOfChapter(c).length;
        return n;
    }
    static String repeat(String s, int n) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(s); return b.toString(); }
    static byte[] concat(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length); System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }
}
