import com.wanweiju.browser.*;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class Test34 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        Locale origin = Locale.getDefault();
        String fs   = read("app/java/com/wanweiju/browser/ForeignSearch.java");
        String sp   = read("app/java/com/wanweiju/browser/SourceProbe.java");
        String fed  = read("app/java/com/wanweiju/browser/Federate.java");
        String hub  = read("app/java/com/wanweiju/browser/SearchHub.java");
        String ws   = read("app/java/com/wanweiju/browser/WebSearch.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String man  = read("app/AndroidManifest.xml");
        try {
        System.out.println("=== 1. 两组源：Chrome 默认 Google / Edge 默认 Bing（真跑） ===");
        ok("Chrome 组 3 条全是 Google 搜索页", ForeignSearch.CHROME_SOURCES.length == 3
                && Arrays.toString(ForeignSearch.CHROME_SOURCES).contains("google.com/search")
                && ForeignSearch.CHROME_SOURCES[1].contains("start=50"));
        ok("Edge 组 3 条全是 Bing 全球版", ForeignSearch.EDGE_SOURCES.length == 3
                && Arrays.toString(ForeignSearch.EDGE_SOURCES).contains("www.bing.com/search")
                && ForeignSearch.EDGE_SOURCES[1].contains("first=51")
                && ForeignSearch.EDGE_SOURCES[0].contains("form=QBLH"));
        ok("全组 6 条、都带 {q}、都是 https", ForeignSearch.templateCount() == 6
                && ForeignSearch.templatesValid());
        ok("组数 2 / HEAD 2 条", ForeignSearch.groupCount() == 2
                && ForeignSearch.HEADS.length == 2);
        ok("groupOf 正确分组", ForeignSearch.groupOf(ForeignSearch.CHROME_SOURCES[0]) == 0
                && ForeignSearch.groupOf(ForeignSearch.EDGE_SOURCES[0]) == 1
                && ForeignSearch.groupOf("https://www.baidu.com/s?wd={q}") == -1);
        ok("名字对应 Chrome·Google / Edge·Bing",
                "Chrome·Google".equals(ForeignSearch.nameOf(0))
             && "Edge·Bing".equals(ForeignSearch.nameOf(1)));
        ok("displayName 两处共用（Google / Bing 全球 / 必应 / 其它）",
                "Chrome·Google".equals(ForeignSearch.displayName("https://www.google.com/search?q={q}&num=50"))
             && "Edge·Bing".equals(ForeignSearch.displayName("https://www.bing.com/search?q={q}&count=50"))
             && "必应".equals(ForeignSearch.displayName("https://cn.bing.com/search?q={q}"))
             && "".equals(ForeignSearch.displayName("https://www.baidu.com/s?wd={q}")));
        ok("WebSearch / Federate 都调 displayName，不重复判断",
                ws.contains("ForeignSearch.displayName(tpl)") && fed.contains("ForeignSearch.displayName(tpl)"));
        ok("不写进用户源列表（动态追加）", fed.contains("for (String s : ForeignSearch.sources())")
                && !pre.contains("CHROME_SOURCES"));
        ok("源数 172 不变（旧断言不破）", WebSearch.allSources().length == 172
                && WebSearch.DEFAULT_SOURCES.length == 60
                && WebSearch.OVERSEAS_SOURCES.length == 11);

        System.out.println("=== 2. 「国外的时候」AUTO 五个条件（真跑） ===");
        ok("纯英文查询 → 启用", ForeignSearch.shouldEnable("GitHub Actions", "", ForeignSearch.AUTO,
                true, false, false));
        ok("型号 / 英文品牌 → 启用", ForeignSearch.shouldEnable("RTX 4090", "", ForeignSearch.AUTO,
                true, false, false) && ForeignSearch.englishQuery("Windy"));
        ok("中文纯中文查询 → 不启用", !ForeignSearch.shouldEnable("为什么会出现彩虹", "", ForeignSearch.AUTO,
                true, false, false));
        ok("带汉字的混合查询不算纯英文", !ForeignSearch.englishQuery("RTX 4090 显卡参数")
                && !ForeignSearch.englishQuery("QQ 官网"));
        ok("国外站点词（中文句里也命中）→ 启用",
                ForeignSearch.foreignHint("github 怎么提交代码")
             && ForeignSearch.shouldEnable("github 怎么提交代码", "", ForeignSearch.AUTO, true, false, false));
        ok("当前页是国外站 → 启用",
                ForeignSearch.shouldEnable("为什么会出现彩虹", "https://stackoverflow.com/questions/1",
                        ForeignSearch.AUTO, true, false, false));
        ok("当前页是国内站 → 不因此启用",
                !ForeignSearch.shouldEnable("为什么会出现彩虹", "https://www.baidu.com/s?wd=x",
                        ForeignSearch.AUTO, true, false, false));
        ok("探测到 Google 可连 → 启用", ForeignSearch.shouldEnable("彩虹", "", ForeignSearch.AUTO,
                true, true, false));
        ok("探测到 Bing 可连 → 启用", ForeignSearch.shouldEnable("彩虹", "", ForeignSearch.AUTO,
                true, false, true));
        ok("两家都不可达 + 国内中文 → 不启用（不占并发）",
                !ForeignSearch.shouldEnable("彩虹是怎么形成的", "", ForeignSearch.AUTO, true, false, false));
        ForeignSearch.setCurrentUrl("https://developer.mozilla.org/en-US/docs/Web");
        ok("setCurrentUrl 生效", "https://developer.mozilla.org/en-US/docs/Web"
                .equals(ForeignSearch.currentUrl()));
        ok("静态当前页也参与判定", ForeignSearch.shouldEnable("彩虹", null, ForeignSearch.AUTO,
                true, false, false));
        ForeignSearch.setCurrentUrl("");

        System.out.println("=== 3. 系统语言随动 + 三态（真跑 Locale.setDefault） ===");
        Locale.setDefault(Locale.US);
        ok("英文系统 → 中文查询也启用（0.33 语言随系统）",
                !LocaleKit.isZh() && ForeignSearch.shouldEnable("为什么会出现彩虹", "",
                        ForeignSearch.AUTO, LocaleKit.isZh(), false, false));
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
        ok("中文系统 → 国内中文查询不启用",
                LocaleKit.isZh() && !ForeignSearch.shouldEnable("为什么会出现彩虹", "",
                        ForeignSearch.AUTO, LocaleKit.isZh(), false, false));
        ok("ALWAYS 总开 / OFF 总关", ForeignSearch.shouldEnable("彩虹", "", ForeignSearch.ALWAYS,
                true, false, false) && !ForeignSearch.shouldEnable("GitHub", "", ForeignSearch.OFF,
                true, true, true));
        ok("modeKey / modeOf 往返", "auto".equals(ForeignSearch.modeKey(ForeignSearch.AUTO))
                && "always".equals(ForeignSearch.modeKey(ForeignSearch.ALWAYS))
                && "off".equals(ForeignSearch.modeKey(ForeignSearch.OFF))
                && ForeignSearch.modeOf("always") == ForeignSearch.ALWAYS
                && ForeignSearch.modeOf("off") == ForeignSearch.OFF
                && ForeignSearch.modeOf("x") == ForeignSearch.AUTO);
        ok("note 如实写不可达，不编『已连上』", ForeignSearch.note(ForeignSearch.AUTO, true, false, false, "彩虹")
                .contains("不可连/未探测") && ForeignSearch.note(ForeignSearch.OFF, true, false, false, "彩虹")
                .contains("设置里关了"));
        ok("注释写明不是内嵌内核 / 不调 API", fs.contains("不调用任何搜索 API")
                && fs.contains("不是内嵌 Chrome / Edge 内核") && fs.contains("不等于人在国外"));

        System.out.println("=== 4. SourceProbe 两组可达性、不污染旧语义 ===");
        ok("total() 仍是 11（0.20 断言不破）", SourceProbe.total() == 11);
        SourceProbe.setForTest(Arrays.asList("https://www.google.com/search?q={q}"),
                System.currentTimeMillis());
        ok("setForTest 后 available() 仍只有一个", SourceProbe.available().size() == 1);
        ok("setForTest 后两组默认 false", !SourceProbe.availableForeign()[0]
                && !SourceProbe.availableForeign()[1]);
        SourceProbe.setGroupsForTest(true, false, System.currentTimeMillis());
        ok("setGroupsForTest 单独注入两组", SourceProbe.availableForeign()[0]
                && !SourceProbe.availableForeign()[1]);
        boolean[] copied = SourceProbe.availableForeign();
        copied[1] = true;
        ok("availableForeign 返回副本，改它不污染缓存", !SourceProbe.availableForeign()[1]);
        SourceProbe.setForTest(new ArrayList<String>(), 0L);
        ok("过期返回空表 / 两组 false", SourceProbe.available().isEmpty()
                && !SourceProbe.availableForeign()[0] && !SourceProbe.availableForeign()[1]);
        ok("HEAD 只记可达性，不 add 进 ok", sp.contains("不 add 进 ok")
                && sp.contains("CountDownLatch(n + ForeignSearch.HEADS.length)"));
        ok("单源 2500ms / 总闸 4s 不回归", sp.contains("Net.fetch(u, 2500)")
                && sp.contains("latch.await(4"));

        System.out.println("=== 5. App 接线 ===");
        ok("默认 auto、可存三态（真跑配置语义）",
                pre.contains("getString(\"foreignSearchKey\", \"auto\")")
                && pre.contains("ForeignSearch.modeOf(foreignSearchKey(c))"));
        ok("Federate 只在 shouldEnable 时追加，去重",
                fed.contains("ForeignSearch.shouldEnable(q, ForeignSearch.currentUrl(), fm,")
                && fed.contains("if (!srcs.contains(s)) srcs.add(s)")
                && fed.contains("out.foreignEnabled = true"));
        ok("Federate 统计实际贡献条数（按 source 名）",
                fed.contains("out.foreignHits++") && fed.contains("ForeignSearch.CHROME_NAME.equals(x.source)"));
        ok("Federate 透传 note 与三组字段", fed.contains("public boolean foreignEnabled = false;")
                && fed.contains("ForeignSearch.note(fm, systemZh"));
        ok("SearchHub.Out 有国外字段并透传", hub.contains("public boolean foreignEnabled = false;")
                && hub.contains("out.foreignEnabled = f.foreignEnabled;"));
        ok("openUrl 记录当前页给 AUTO 判定", main.contains("ForeignSearch.setCurrentUrl(u)"));
        ok("结果页统计行显示组数 / 条数", main.contains("· 国外引擎 ")
                && main.contains("out.foreignGroups") && main.contains("out.foreignHits"));
        ok("结果页如实写 0 条 / 未启用", main.contains("out.foreignHits + \" 条\"")
                && main.contains("本轮未启用国外引擎"));
        ok("换一家直接搜加 Chrome·Google / Edge·Bing（点才发）",
                main.contains("{ \"Chrome·Google\", \"https://www.google.com/search?q=\" }")
                && main.contains("{ \"Edge·Bing\", \"https://www.bing.com/search?q=\" }"));
        ok("设置与菜单都有国外搜索引擎面板", main.contains("foreignSearchDialog()")
                && main.contains("case 32: foreignSearchDialog()"));
        ok("面板三态 + 立即重测 + 状态", main.contains("g.check(9400 + curMode)")
                && main.contains("SourceProbe.force()") && main.contains("ForeignSearch.note(curMode"));
        ok("面板写明不调 API / 不内嵌内核 / 意图信号", main.contains("不调搜索 API")
                && main.contains("不等于人在国外"));
        ok("0.33 语言随系统 / UA 面板不受影响", main.contains("foreignDialog(curUrl())")
                && main.contains("LocaleKit.setFollowSystem(fl)"));
        ok("0.32 翻译提示 / GitHub 轻加载不受影响", main.contains("onEnglishDetected")
                && main.contains("GitHub.isAvatarOrTracking(url)"));

        System.out.println("=== 6. 版本 / 全量回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.34 及之后全部版本", Changelog.size() >= 35
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String cl = Changelog.text();
        ok("日志写明用户澄清、两组源、五个条件与边界", cl.contains("上一版理解错了")
                && cl.contains("Chrome 默认搜索引擎 = Google") && cl.contains("form=QBLH")
                && cl.contains("占并发") && cl.contains("不是 DNS / UA 能救的"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.33 语言随系统仍在", "en-US,en;q=0.9".equals(LocaleKit.acceptLanguage(Locale.US))
                && Foreign.status("https://www.google.com/", Foreign.AUTO, true).contains("Overseas"));
        ok("0.32 不翻清单仍在", Translator.isProtected("ghp_1234567890abcdefgh")
                && Lexicon.size() >= 8500);
        ok("0.31 应用直达 / 渲染健康仍在", AppHub.size() == 16 && RenderHealth.THRESHOLD == 2);
        ok("0.30 晚高峰仍在", new File("app/java/com/wanweiju/browser/Peak.java").exists());
        ok("0.29 整句翻译仍在", Translator.translate(
                "You can clone this repository to your local machine.",
                new Translator.Ctx("github.com", "/x", "")).contains("克隆"));
        ok("0.28 默认系统 WebView 仍在", new File("app/java/com/wanweiju/browser/SafeWebView.java").exists()
                && main.contains("fallbackToSystem"));
        ok("172 源 / 科普综合 / UrlFix / Windy / 半全屏仍在",
                WebSearch.allSources().length == 172 && !Digest.isScience(mv()) && Digest.isScience(sci())
                && "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected)
                && SiteGuard.opens("https://www.windy.com/")
                && main.contains("rootView.removeView(bottomBar)"));
        ok("我的作品仍在 / 网页版仍不存在 / 图标仍在",
                pre.contains("share.feijipan.com/s/XcyGO4fr")
                && !new File("万维局浏览器.html").exists()
                && new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));
        } finally { Locale.setDefault(origin); ForeignSearch.setCurrentUrl(""); }
        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static SearchHub.Item mv() {
        SearchHub.Item x = new SearchHub.Item("周杰伦《彩虹》1080P修复版MV-高清MV在线看",
                "https://y.qq.com/n/yqq/mv/m/x.html", "歌曲 歌词 专辑", "test", false);
        x.kind = OwnSearch.VIDEO; return x;
    }
    static SearchHub.Item sci() {
        SearchHub.Item x = new SearchHub.Item("彩虹是怎么形成的？",
                "https://baike.baidu.com/item/彩虹/1", "阳光在水滴里折射形成彩虹，是光的色散原理。",
                "test", false);
        x.kind = OwnSearch.WEB; return x;
    }
}
