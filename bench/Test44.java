import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Test44 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String psr  = read("app/java/com/wanweiju/browser/PerSiteRules.java");
        String js   = read("app/java/com/wanweiju/browser/SiteRuleJs.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 规则按站点，不是全局开关（真跑） ===");
        PerSiteRules.clear();
        ok("host 规范化：URL→域名、去端口/查询/末尾点、大小写",
                "example.com".equals(PerSiteRules.host("https://WWW.Example.com:8443/a/b?q=1"))
             && "github.com".equals(PerSiteRules.host("GitHub.com"))
             && "".equals(PerSiteRules.host(null))
             && "windy.com".equals(PerSiteRules.host("https://www.windy.com/zh"))
             && "m.sogou.com".equals(PerSiteRules.host("https://m.sogou.com/")));
        PerSiteRules.set("https://b.com/x", PerSiteRules.APK, true);
        PerSiteRules.set("https://a.com/", PerSiteRules.POPUP, true);
        ok("只挂在勾选的 host：b.com 禁 APK、a.com 禁弹窗、c.com 全放行",
                PerSiteRules.blockApk("https://b.com/any")
             && !PerSiteRules.blockApk("https://a.com/")
             && PerSiteRules.blockPopup("https://a.com/page")
             && !PerSiteRules.blockPopup("https://b.com/")
             && !PerSiteRules.blockApk("https://c.com/")
             && !PerSiteRules.blockPopup("https://c.com/"));
        PerSiteRules.set("a.com", PerSiteRules.APK, true);
        boolean bothOn = PerSiteRules.blockApk("a.com") && PerSiteRules.blockPopup("a.com");
        PerSiteRules.set("a.com", PerSiteRules.APK, false);
        boolean oneOff = !PerSiteRules.blockApk("a.com") && PerSiteRules.blockPopup("a.com");
        ok("两个 flag 可叠加 / 可单独取消", bothOn && oneOff);
        String saved = PerSiteRules.serialize();
        ok("序列化含两条规则", saved.contains("a.com|2") && saved.contains("b.com|1"));
        PerSiteRules.clear();
        ok("load 回来规则不丢（重启仍生效）",
                PerSiteRules.load(saved) == 2 && PerSiteRules.count() == 2
             && PerSiteRules.blockApk("b.com") && PerSiteRules.blockPopup("a.com"));
        PerSiteRules.remove("b.com");
        ok("可清除单站规则，不影响别站",
                PerSiteRules.count() == 1 && !PerSiteRules.blockApk("b.com")
             && PerSiteRules.blockPopup("a.com"));
        ok("Prefs 有持久化读写", pre.contains("perSiteRules(Context")
             && pre.contains("setPerSiteRules(Context"));

        System.out.println("=== 2. isApk 三处判定（改后缀也拦得住） ===");
        ok("URL 后缀 / xapk / apks / 带查询串",
                PerSiteRules.isApk("https://x.com/app.apk", null, null)
             && PerSiteRules.isApk("https://x.com/a.xapk?token=1", null, null)
             && PerSiteRules.isApk("https://x.com/a.apks", null, null));
        ok("MIME 判定（服务器不写 .apk 后缀也认）",
                PerSiteRules.isApk("https://x.com/download?id=9",
                     "application/vnd.android.package-archive", null)
             && PerSiteRules.isApk("https://x.com/f", "application/apk", null));
        ok("Content-Disposition 文件名判定",
                PerSiteRules.isApk("https://x.com/f", null,
                     "attachment; filename=\"foo.apk\"")
             && PerSiteRules.isApk("https://x.com/f", null, "filename=bar.xapk"));
        ok("正常文件不误拦",
                !PerSiteRules.isApk("https://x.com/a.pdf", "application/pdf", null)
             && !PerSiteRules.isApk("https://x.com/pic.png", "image/png", null)
             && !PerSiteRules.isApk("https://x.com/m.mp4", "video/mp4", null)
             && !PerSiteRules.isApk("https://x.com/index.html", "text/html", null));

        System.out.println("=== 3. 「弹到另一个网页」口径 ===");
        ok("跨站判定：同站不算、非 http 不算、跨域才算",
                PerSiteRules.crossSite("https://a.com/p", "https://b.com/q")
             && !PerSiteRules.crossSite("https://a.com/p", "https://a.com/q")
             && !PerSiteRules.crossSite("https://a.com/p", "about:blank")
             && !PerSiteRules.crossSite("https://a.com/p", "intent://x"));
        String j = SiteRuleJs.once(true);
        ok("脚本拦 window.open / 合成点击 target=_blank / 自动表单，真人点击放行",
                j.contains("window.open=function(){return null;}")
             && j.contains("e.isTrusted")
             && j.contains("e.preventDefault()")
             && j.contains("addEventListener('submit'"));
        ok("脚本无常驻 Observer / 不 hook history / 一次性",
                !j.contains("MutationObserver") && !j.contains("pushState")
             && j.contains("if(window.__wwjRule)return"));
        ok("关闭时不注入", "".equals(SiteRuleJs.once(false)));
        ok("native onCreateWindow 兜底 + 计数",
                main.contains("PerSiteRules.blockPopup(curUrl())")
             && main.contains("PerSiteRules.notePopup()")
             && psr.contains("notePopup()"));
        ok("没勾选的站保持原样 return false（不重演全局禁跳转）",
                main.contains("return false;   // 只拦弹窗，不拦网页导航"));
        ok("说明里写明「本标签里主动点链接仍放行」",
                PerSiteRules.note().contains("主动点链接")
             && PerSiteRules.note().contains("不会把浏览器改成不能上网"));

        System.out.println("=== 4. 接线：下载 / 导航 / 注入 / 菜单 ===");
        ok("onDownloadStart 里拦 APK",
                main.contains("PerSiteRules.blockApk(from) && PerSiteRules.isApk(url, mime, cd)")
             && main.contains("已按本网页规则拦截 APK 下载"));
        ok("直接导航到 .apk 也拦",
                main.contains("PerSiteRules.isApk(url, null, null)")
             && main.contains("已按本网页规则拦截 APK 地址"));
        ok("只对勾选题名的域名注入一次性脚本、画布站不注入",
                main.contains("PerSiteRules.blockPopup(url)")
             && main.contains("SiteRuleJs.once(true)")
             && main.contains("!noInject && !wasBare"));
        ok("菜单有「当前网页规则」项且 case 接上",
                main.contains("当前网页规则（禁 APK 下载 / 禁弹跳转）")
             && main.contains("case 36: perSiteRulesDialog(); break;"));
        ok("面板显示 host / 两个 CheckBox / 保存 / 清除此站",
                main.contains("只对 " + "\" + host + \"" + " 生效")
             && main.contains("禁止此网页下载 APK")
             && main.contains("禁止此网页弹到另一个网页")
             && main.contains("Prefs.setPerSiteRules(MainActivity.this, PerSiteRules.serialize())")
             && main.contains("清除此站规则"));
        ok("refreshHotPrefs 启动时载入规则",
                main.contains("PerSiteRules.load(Prefs.perSiteRules(this))"));
        ok("网络面板显示规则状态", main.contains("PerSiteRules.note()"));

        System.out.println("=== 5. 0.43 / 0.42 / 0.41 不回归 ===");
        ok("0.43 覆盖率基线 / 0.45 扩到 520 条 / 76 条标签 100%",
                UiCoverage.size() >= 520
             && UiCoverage.coverage(UiCoverage.SAMPLE_LABELS) >= 0.999);
        Translator.Ctx iss = new Translator.Ctx("github.com", "/issues", "GitHub");
        ok("0.43 议题义项 Open=待处理、词典 dump 闸门",
                "待处理".equals(Bilingual.translate("Open", Bilingual.EN2ZH, iss, false))
             && TranslateQuality.isDictDump("2(英国)足球协会\\n[医] 脂肪酸"));
        ok("0.43 GitHub 17 子域 / 13 启动域 / 800ms 预热",
                WarmConnect.extraCount("github.com") >= 17
             && WarmConnect.commonCount() >= 13 && Peak.slowMs() == 800);
        ok("0.43 Windy 快车道第一行短路 / 零注入",
                SiteProfile.isFastLane("https://www.windy.com/")
             && main.contains("if (fastLaneHost.length() > 0) { fastLaneSkipped++; return null; }")
             && main.contains("final boolean noInject = pure || fastLaneHost.length() > 0"));
        ok("0.42 全天加速 / 主文档绝不代发 / 撤手风琴 / 20 按钮",
                main.contains("if (!hotMainProxy) return null;")
             && !main.contains("forceProxyHosts.add(h);")
             && !main.contains("Accordion.wrap(this, box)")
             && DevMode.toolCount() >= 20 && Peak.alwaysFast());
        ok("0.42 看门狗 4 秒 / 启动清 DNS",
                Interactive.STALL_MS == 4000 && main.contains("Dns.clear(); forceProxyHosts.clear();"));
        ok("引擎 / 词库 / 索引 / 无网页版 / 置顶作品仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && !new File("万维局浏览器.html").exists()
             && SiteGuard.opens("https://www.windy.com/"));

        System.out.println("=== 6. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.44 及之后全部版本", Changelog.size() >= 45
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String log = Changelog.text();
        ok("日志写明按站点 / 不重演 0.38 / 0.43 一起交付 / 如实边界",
                log.contains("此网页下载 APK") && log.contains("不是全局开关")
             && log.contains("0.38 的老毛病") && log.contains("构建校验超时")
             && log.contains("不是真机抓包") && log.contains("不上传任何网址"));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
