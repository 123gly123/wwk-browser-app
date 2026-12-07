import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.*;

/** 0.62：官网按钮无响应 / 版本对齐 / 图书馆公版作品，JVM 真跑。 */
public class Test70 {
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
        Matcher vm = Pattern.compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        String vn = ""; Matcher vnM = Pattern.compile("versionName=\"([^\"]+)\"").matcher(mf);
        if (vnM.find()) vn = vnM.group(1);
        // 0.63 校准：版本逐版递增，改成动态一致性检查
        ok("Manifest 版本码 / 版本名与 CURRENT 对齐",
                !vc.isEmpty() && vc.equals(Changelog.CURRENT.substring(2))
             && vn.equals(Changelog.CURRENT));
        ok("CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 ㉜ 且不收录对话原文",
                Changelog.text().contains("v0.62") && Changelog.text().contains("㉜")
             && !Changelog.text().contains("直接给我 HTML 源码而")
             && !Changelog.text().contains("我说的是直接给我"));
        ok("日志版数 >= 62", Changelog.size() >= 62);

        System.out.println("\n=== 2. 官网按钮响应（0.63 重做后） ===");
        // 0.63 校准：官网本体重做，旧的「源码区 / copysrc / content-visibility」快照退役，
        // 由 Test71 覆盖新结构；这里保留按钮响应这一功能不变量。
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        int jsPos = site.indexOf("<!-- WWJ_MAINJS_START -->");
        int apkPos = site.indexOf("id=\"apk-data\"");
        ok("主 JS 在全部可见内容之后、内嵌 base64 之前",
                jsPos > 0 && jsPos < apkPos && jsPos > site.indexOf("</footer>"));
        ok("官网只剩 1 个可执行 script，数据块是 text/plain",
                site.split("<script>", -1).length - 1 == 1
             && site.contains("<script type=\"text/plain\" id=\"apk-data\"")
             && site.contains("<script type=\"text/plain\" id=\"src-data\""));
        String mainJs = site.substring(site.indexOf("<script>", jsPos) + 8,
                                       site.indexOf("</script>", jsPos));
        ok("事件委托 + 有限等待 + 弹窗按钮也走委托",
                mainJs.contains("document.addEventListener('click'")
             && mainJs.contains("function waitEl(") && mainJs.contains("tries++>160")
             && mainJs.contains("case 'dlGo':") && mainJs.contains("case 'btnData':"));
        ok("保留下载确认 / data 链接 / 复制 / 直链",
                mainJs.contains("requestDl(") && mainJs.contains("doApk(")
             && mainJs.contains("doSrc(") && mainJs.contains("charCodeAt(i)"));
        ok("官网不铺源码、轻量版也不铺",
                !site.contains("<pre class=\"srccode\">") && !lite.contains("<pre class=\"srccode\">"));
        ok("轻量版无内嵌数据、主 JS 也在数据块前",
                !lite.contains("UEsDB") && lite.contains("__LITE__")
             && lite.indexOf("<!-- WWJ_MAINJS_START -->") < lite.indexOf("id=\"apk-data\""));

        System.out.println("\n=== 3. 版本号对齐 ===");
        Matcher ver = Pattern.compile("<dd id=\"verLine\">([^<]+)</dd>").matcher(site);
        String verText = ver.find() ? ver.group(1) : "";
        ok("官网版本行是动态 id=verLine", !verText.isEmpty());
        ok("官网版本 == Manifest versionName", verText.startsWith(vn));
        ok("官网版本时间与 CURRENT_TIME 一致", verText.contains(Changelog.CURRENT_TIME));
        ok("轻量版版本也对齐", lite.contains("id=\"verLine\"")
             && lite.contains(vn + "（" + Changelog.CURRENT_TIME));
        ok("不再残留写死的 0.51 版本行",
                !site.contains("<dd>0.51（2026-11-23 21:48")
             && !lite.contains("<dd>0.51（2026-11-23 21:48"));

        System.out.println("\n=== 4. 图书馆：公版作品 ===");
        ok("书目 >= 20 部", Library.size() >= 20);
        ok("原有三大分类齐全（0.74 另加导入占位与世界之最）", Library.CATS.length == 4
             && Library.CAT_WORLD == 4
             && Library.byCat(Library.CAT_PROSE).size() >= 8
             && Library.byCat(Library.CAT_POEM).size() >= 10
             && Library.fourCount() == 4);
        ok("四大名著四部都在", Library.byId("four_sanguo") != null
             && Library.byId("four_shuihu") != null && Library.byId("four_xiyou") != null
             && Library.byId("four_honglou") != null);
        for (String id : new String[] { "four_sanguo", "four_shuihu", "four_xiyou", "four_honglou" }) {
            Library.Book b = Library.byId(id);
            ok(id + " 标「节选」且正文非空、有书名", !b.full && b.chars() > 80
                 && (b.title.contains("三国演义") || b.title.contains("水浒传")
                     || b.title.contains("西游记") || b.title.contains("红楼梦")));
        }
        ok("古文 / 诗词标「全文」", Library.byId("prose_loushi").full
             && Library.byId("poem_jingye").full && Library.fullCount() >= 18);
        ok("真实原文内容抽查", Library.byId("prose_loushi").text.contains("斯是陋室，惟吾德馨")
             && Library.byId("prose_yueyang").text.contains("先天下之忧而忧，后天下之乐而乐")
             && Library.byId("poem_shuidiao").text.contains("但愿人长久，千里共婵娟")
             && Library.byId("four_sanguo").text.contains("话说天下大势，分久必合，合久必分")
             && Library.byId("four_honglou").text.contains("满纸荒唐言，一把辛酸泪"));
        ok("所有作品正文非空、无占位符", true);
        for (Library.Book b : Library.all()) {
            if (b.text == null || b.text.length() < 20 || b.text.contains("TODO")
                    || b.text.contains("[内容待补]")) { ok("作品 " + b.id + " 正文完整", false); break; }
        }
        ok("版权说明如实：公版 / 不含现代整理本 / 不假装全书",
                Library.note().contains("公有领域") && Library.note().contains("不含现代点校")
             && Library.note().contains("不内置数百万字全书")
             && Library.note().contains("不把节选改标成全文"));
        ok("搜索：按书名 / 作者 / 正文",
                Library.search("陋室").size() == 1
             && Library.search("苏轼").size() >= 2
             && Library.search("明月").size() >= 2
             && Library.search("zzzz不存在zzzz").size() == 0);
        ok("分类筛选互不串", Library.byCat(Library.CAT_FOUR).size() == 4
             && Library.byCat(Library.CAT_POEM).get(0).cat == Library.CAT_POEM);
        ok("目录摘要含四部名著与全文/节数说明", Library.catalog().contains("四大名著")
             && Library.catalog().contains("古文"));

        System.out.println("\n=== 5. App 入口与 Manifest ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String libAct = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("菜单末尾追加图书馆，不动 case 0~42",
                main.contains("📚 图书馆（公版文章 / 诗词 / 四大名著 · 离线）")
             && main.contains("case 43:") && main.contains("LibraryActivity.class")
             && main.contains("case 42:") && main.contains("HtmlRepoActivity.class"));
        ok("Manifest 注册 LibraryActivity", mf.contains(".LibraryActivity")
             && mf.contains("图书馆 · 公有领域作品"));
        ok("阅读页有分类 / 搜索 / 字号 / 全屏 / 复制 / 返回",
                libAct.contains("Util.section(this, Library.CATS")
             && libAct.contains("Library.search(query)") && libAct.contains("zoom(")
             && libAct.contains("FLAG_FULLSCREEN") && libAct.contains("ClipboardManager")
             && libAct.contains("showList()"));
        ok("图书馆不联网、不上传", !libAct.contains("HttpURLConnection")
             && !libAct.contains("WebView") && !libAct.contains("URL("));

        System.out.println("\n=== 6. 既有功能不回归 ===");
        // 0.63 校准：官网本体重做，旧的平铺源码 / LEGAL_BLOCK 标记快照退役
        ok("0.61 的源码交付改由单独静态镜像承担，官网本体不再铺源码",
                !site.contains("<pre class=\"srccode\">")
             && Files.exists(java.nio.file.Paths.get("万维局浏览器_全部源码.html")));
        ok("0.60 隐私 / 无障碍诊断仍在",
                Legal.sections().length == 4 && main.contains("AccClick.diagnose(System.currentTimeMillis())")
             && site.contains("隐私政策（版本"));
        ok("0.59 菜单错位修复仍在", main.contains("case 39:")
             && main.contains("这里是「开发者选项 · 调试工具」"));
        ok("0.58 HTML 仓库 / 分片诊断 / 长域名修复仍在",
                HtmlRepo.builtinNames().length == 2
             && MediaDiag.siteNote("https://www.bilibili.com").contains("DASH")
             && "https://a.b.example.com:8443/x?q=1".equals(Net.normalize("a.b.example.com:8443/x?q=1")));
        ok("0.56 音乐仓库仍在", MusicRepo.fresh().repos.size() == 4
                && PlayOrder.next(PlayOrder.LOOP_ONE, 3, 1, 0).restart);
        ok("翻译词条 ≥658 / 百分之 / 自研 DNS / 全天加速",
                UiCoverage.size() >= 658 && Percent.at("甲。乙。", 1).sChars == 2
             && Dns.selfPrimary() && Peak.alwaysFast());

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
