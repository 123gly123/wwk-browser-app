import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.*;

/** 0.63：官网本体重做（不铺源码）+ 图书馆导入本地 TXT 全文，JVM 真跑。 */
public class Test71 {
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
        ok("Manifest 版本码 / 版本名与 CURRENT 对齐",
                !vc.isEmpty() && vc.equals(Changelog.CURRENT.substring(2))
             && vn.equals(Changelog.CURRENT));
        ok("CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含最新一版且不收录对话原文",
                Changelog.text().contains("v" + Changelog.CURRENT) && Changelog.LOG[Changelog.LOG.length - 1][2].length() > 500
             && Changelog.size() >= 64
             && !Changelog.text().contains("又不是那个呀")
             && !Changelog.text().contains("把全文都给塞进去"));
        ok("日志如实写明没编造全文", Changelog.text().contains("没有凭空生成或拼接")
             && Changelog.text().contains("取不到可信的公版全文文本"));

        System.out.println("\n=== 2. 官网本体：干净的单文件内嵌版 ===");
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        ok("官网不再铺源码（0 个平铺 srcfile / 0 个 srcCode 区）",
                site.split("<div class=\"srcfile\"", -1).length - 1 == 0
             && !site.contains("id=\"srcCode\"")
             && !site.contains("<pre class=\"srccode\">")
             && !site.contains("id=\"srcFilter\""));
        ok("写明源码不铺在本页、只以 ZIP / 直链提供",
                site.contains("源码<strong>不铺在本页</strong>")
             && site.contains("下载全部源码（ZIP）")
             && site.contains("这一页是官网，不是源码阅读器"));
        ok("电话守卫式结构齐全",
                site.contains("↓ 立即下载") && site.contains("下载方式")
             && site.contains("下载信息") && site.contains("它能做什么")
             && site.contains("做不到什么（不虚假宣传）")
             && site.contains("联网行为（逐项列明）") && site.contains("隐私与协议")
             && site.contains("更新日志") && site.contains("常见问题")
             && site.contains("部署提示"));
        ok("✓做到 / ✗做不到 两栏 + 明确不保证打开 GitHub",
                site.contains("class=\"yes\"") && site.contains("class=\"no\"")
             && site.contains("不能保证打开 GitHub") && site.contains("不是完全不联网")
             && site.contains("不代开系统无障碍") && site.contains("不是神经机器翻译"));
        ok("纯色兜底 / 深色跟随 / 移动端",
                site.contains("background:#0f1420") && site.contains("color:#e8eef8")
             && site.contains("prefers-color-scheme: light")
             && site.contains("viewport-fit=cover"));
        ok("更新日志默认最近 3 版、可展开全部版全文",
                site.contains("最近 3 版（共 " + Changelog.size() + " 版") && site.contains("logAll")
             && site.contains("v" + Changelog.CURRENT) && site.contains("收起回最近 3 版"));
        ok("隐私协议四份全文在页面里", site.contains("隐私政策（版本")
             && site.contains("用户协议") && site.contains("无障碍专项"));

        System.out.println("\n=== 3. 按钮响应与内嵌数据 ===");
        int js = site.indexOf("<!-- WWJ_MAINJS_START -->");
        int apkPos = site.indexOf("id=\"apk-data\"");
        ok("主 JS 排在全部可见内容之后、内嵌 base64 之前",
                js > 0 && js < apkPos && js > site.indexOf("</footer>"));
        ok("事件委托 + 有限等待 + 弹窗按钮也走委托",
                site.contains("document.addEventListener('click'")
             && site.contains("function waitEl(") && site.contains("tries++>160")
             && site.contains("case 'dlGo':") && site.contains("case 'btnData':"));
        ok("可执行文件 script 只有 1 个，数据块是 text/plain",
                site.split("<script>", -1).length - 1 == 1
             && site.contains("<script type=\"text/plain\" id=\"apk-data\"")
             && site.contains("<script type=\"text/plain\" id=\"src-data\""));
        ok("未替换占位符 0 个", !Pattern.compile("\\{\\{[A-Z_]+\\}\\}").matcher(site).find()
             && !Pattern.compile("\\{\\{[A-Z_]+\\}\\}").matcher(lite).find());
        java.nio.file.Path apkP = Paths.get("万维局浏览器.apk");
        java.nio.file.Path srcP = Paths.get("万维局浏览器_源码.zip");
        byte[] apkB = Files.readAllBytes(apkP), srcB = Files.readAllBytes(srcP);
        Matcher ma = Pattern.compile("id=\"apk-data\">(.*?)</script>", Pattern.DOTALL).matcher(site);
        Matcher ms = Pattern.compile("id=\"src-data\">(.*?)</script>", Pattern.DOTALL).matcher(site);
        ok("内嵌 APK 与最终 APK 逐字节一致",
                ma.find() && java.util.Arrays.equals(java.util.Base64.getDecoder().decode(ma.group(1)), apkB));
        ok("内嵌源码包与最终源码包逐字节一致",
                ms.find() && java.util.Arrays.equals(java.util.Base64.getDecoder().decode(ms.group(1)), srcB));
        ok("大小与 SHA-256 标注真实",
                site.contains(String.valueOf(apkB.length)) && site.contains(String.valueOf(srcB.length))
             && site.contains(sha(apkB)) && site.contains(sha(srcB)));
        ok("版本行与 Manifest / CURRENT_TIME 对齐",
                site.contains("<dd id=\"verLine\">" + vn + "（" + Changelog.CURRENT_TIME));
        ok("轻量版无内嵌 base64、版本同步、主 JS 也在数据块前",
                !lite.contains("UEsDB") && lite.contains("__LITE__")
             && lite.contains("<dd id=\"verLine\">" + vn)
             && lite.indexOf("<!-- WWJ_MAINJS_START -->") < lite.indexOf("id=\"apk-data\""));

        System.out.println("\n=== 4. 图书馆：导入本地 TXT 全文 ===");
        String demo = "第一回 灵根育孕源流出\n"
                    + "混沌未分天地乱，茫茫渺渺无人见。\n"
                    + "第二回 悟彻菩提真妙理\n"
                    + "显密圆通真妙诀，惜修生命无他说。\n"
                    + "第一百二十回 荐杜预老将献新谋\n"
                    + "三分归一统。";
        List<LibraryImport.Chapter> cs = LibraryImport.split(demo);
        ok("按中文数字回目切章（3 章）", cs.size() == 3);
        ok("章标题正确、正文边界不重叠",
                cs.get(0).title.startsWith("第一回") && cs.get(1).title.startsWith("第二回")
             && cs.get(2).title.startsWith("第一百二十回")
             && cs.get(0).end == cs.get(1).start && cs.get(1).end == cs.get(2).start
             && LibraryImport.slice(demo, cs, 0).contains("混沌未分天地乱")
             && LibraryImport.slice(demo, cs, 2).contains("三分归一统"));
        ok("识别到真实回目", LibraryImport.hasRealChapters(demo));
        String plain = "没有回目的纯文本。";
        StringBuilder sb = new StringBuilder(plain);
        for (int i = 0; i < 20000; i++) sb.append('甲');
        List<LibraryImport.Chapter> auto = LibraryImport.split(sb.toString());
        ok("无回目按长度自动分段并标清「自动分段」",
                !LibraryImport.hasRealChapters(sb.toString())
             && auto.size() > 1 && auto.get(0).title.contains("自动分段")
             && auto.get(0).chars() == LibraryImport.FALLBACK_CHARS);
        ok("safeName 防路径穿越 / 长度上限 / 补 .txt",
                LibraryImport.safeName("../../etc/passwd").equals(".._.._etc_passwd.txt")
             && LibraryImport.safeName("").equals("导入文本.txt")
             && LibraryImport.safeName("甲").length() > 0);
        ok("UTF-8 / GBK 解码都能读",
                LibraryImport.decode("陋室铭".getBytes(StandardCharsets.UTF_8)).contains("陋室铭")
             && LibraryImport.decode("三国演义".getBytes(java.nio.charset.Charset.forName("GBK"))).contains("三国演义"));
        ok("导入说明如实：不校验版权、不假装内置全文",
                LibraryImport.note().contains("不校验版权")
             && LibraryImport.note().contains("公有领域")
             && Library.note().contains("不把节选改标成全文"));
        ok("Library 导入 / 世界之最分类常量齐全（0.74 扩为 5 类）",
                Library.CAT_IMPORTED == 3 && Library.CAT_WORLD == 4 && Library.CATS.length == 4
             && Library.IMPORTED_LABEL.contains("导入的全文"));
        String libAct = read("app/java/com/wanweiju/browser/LibraryActivity.java");
        ok("界面有导入按钮 / 章节目录分页 / 按章渲染",
                libAct.contains("＋ 导入本地 TXT 全文") && libAct.contains("ACTION_GET_CONTENT")
             && libAct.contains("onActivityResult") && libAct.contains("CHAPTER_PAGE")
             && libAct.contains("LibraryImport.slice(") && libAct.contains("只渲染当前章"));
        ok("阅读页有 12 万字符上限，不把百万字一次塞进 TextView",
                libAct.contains("120000") && libAct.contains("已截断"));
        ok("图书馆不联网、不新建浏览器内核",
                !libAct.contains("HttpURLConnection") && !libAct.contains("WebView"));

        System.out.println("\n=== 5. 既有功能不回归 ===");
        ok("四大名著仍是 4 部开篇节选（没有伪装全文）",
                Library.fourCount() == 4 && !Library.byId("four_sanguo").full
             && Library.byId("four_sanguo").text.contains("分久必合"));
        ok("古文诗词全文仍 >= 18 部", Library.fullCount() >= 18
             && Library.byId("prose_loushi").text.contains("斯是陋室"));
        ok("0.62 图书馆 / 0.61 阅读 / 0.60 隐私与无障碍不回归",
                Legal.sections().length == 4
             && read("app/java/com/wanweiju/browser/MainActivity.java").contains("case 43:")
             && read("app/java/com/wanweiju/browser/MainActivity.java").contains("AccClick.diagnose(System.currentTimeMillis())"));
        ok("0.58 HTML 仓库 / 分片诊断 / 长域名修复仍在",
                HtmlRepo.builtinNames().length == 2
             && MediaDiag.siteNote("https://www.bilibili.com").contains("DASH")
             && "https://a.b.example.com:8443/x?q=1".equals(Net.normalize("a.b.example.com:8443/x?q=1")));
        ok("0.56 音乐仓库 / 翻译 ≥658 / 百分之 / 自研 DNS / 全天加速",
                MusicRepo.fresh().repos.size() == 4 && UiCoverage.size() >= 658
             && Percent.at("甲。乙。", 1).sChars == 2 && Dns.selfPrimary() && Peak.alwaysFast());


        System.out.println("\n=== 6. 官网源码 TXT 交付 + 国内多源实查（0.80 只留完整版） ===");
        ok("官网源码 TXT 是官网 HTML 的逐字节副本",
                java.util.Arrays.equals(Files.readAllBytes(Paths.get("万维局浏览器官网.html")),
                                        Files.readAllBytes(Paths.get("万维局浏览器官网_源码.txt"))));
        // 0.80：纯净版已按用户要求删除，只留完整逐字节 TXT
        String fullTxt = read("万维局浏览器官网_源码.txt");
        ok("0.80 纯净版已从交付删除，完整 TXT 含内嵌数据",
                !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt"))
             && fullTxt.startsWith("<!doctype html>") && fullTxt.contains("<style>")
             && fullTxt.contains("UEsDB") && fullTxt.contains("id=\"apk-data\""));
        ok("国内源清单 >= 12 站、如实写明没编造全文",
                LibrarySources.size() >= 12
             && LibrarySources.summary().contains("没有凭空生成")
             && LibrarySources.summary().contains("白话缩写")
             && LibrarySources.catalog().contains("gitee.com")
             && LibrarySources.catalog().contains("sdmz.net")
             && LibrarySources.catalog().contains("5000yan.com"));
        ok("如实标注哪些是白话缩写 / 需登录 / 现代整理本",
                LibrarySources.all().get(3).note.contains("白话缩写")
             && LibrarySources.all().get(0).needLogin
             && LibrarySources.summary().contains("现代点校"));
        ok("0.66 国内源分类页已撤，实查记录只留在源码与测试里",
                !libAct.contains("CAT_SOURCES") && !libAct.contains("LibrarySources.summary()")
             && !libAct.contains("\"国内源\"")
             && LibrarySources.size() >= 12
             && java.nio.file.Files.exists(java.nio.file.Paths.get(
                    "app/java/com/wanweiju/browser/LibrarySources.java")));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }

    static String sha(byte[] b) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(b);
        StringBuilder s = new StringBuilder();
        for (byte v : d) s.append(String.format("%02x", v & 0xff));
        return s.toString();
    }
}
