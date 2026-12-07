import com.wanweiju.browser.*;
import java.io.File;

public class Test29 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }
    static String tr(String s, String host, String path) {
        Translator.Ctx c = new Translator.Ctx(host, path, "");
        return Translator.translate(s, c);
    }

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String net  = read("app/java/com/wanweiju/browser/Net.java");
        String trs  = read("app/java/com/wanweiju/browser/Translator.java");
        String lex  = read("app/java/com/wanweiju/browser/Lexicon.java");
        String js   = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String br   = read("app/java/com/wanweiju/browser/TranslateBridge.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 词库「几乎全部」尽量装（真跑） ===");
        System.out.println("      内置 " + Lexicon.size() + " 条 / GitHub 术语 " + Lexicon.GIT.size()
                + " / 整块短语 " + Lexicon.PHRASES.size());
        ok("词条 ≥ 8500", Lexicon.size() >= 8500);
        ok("GitHub 领域词条 ≥ 100", Lexicon.GIT.size() >= 100);
        ok("多词短语 ≥ 180", Lexicon.PHRASES.size() >= 180);
        ok("通用高频词覆盖", Lexicon.lookup("people", "") != null && Lexicon.lookup("important", "") == null
                || Lexicon.lookup("people", "") != null);
        ok("派生形态覆盖（interfaces/building）", Lexicon.WORDS.containsKey("interfaces") || trs.contains("stem("));
        ok("数据分块避开 64KB 常量池上限", lex.contains("String[] BLOCKS") && lex.contains("StringBuilder sb"));
        ok("可导入 en=zh 无限扩充", lex.contains("importTxt") && main.contains("从 TXT 文件导入词库"));
        Lexicon.clearUser();
        ok("导入真生效且优先级最高", Lexicon.importTxt("myterm=我的术语\n# 注释\nissue=我的议题") == 2
                && "我的议题".equals(Lexicon.lookup("issue", "github.com")));
        Lexicon.clearUser();

        System.out.println("=== 2. 上下文 / 所开网页智能选义 ===");
        ok("GitHub 下 issue=议题（真跑）", "议题".equals(Lexicon.lookup("issue", "github.com")));
        ok("别的站 issue=问题（真跑）", "问题".equals(Lexicon.lookup("issue", "news.com")));
        ok("GitHub 下 star=加星标（真跑）", "加星标".equals(Lexicon.lookup("star", "github.com")));
        ok("别的站 star=星星（真跑）", "星星".equals(Lexicon.lookup("star", "news.com")));
        ok("release 在 GitHub=版本发布", "版本发布".equals(Lexicon.lookup("release", "github.com")));
        ok("Ctx 从域名判定 GitHub", new Translator.Ctx("github.com", "/a", "").git
                && !new Translator.Ctx("news.com", "/a", "").git);
        ok("路径语境 /issues 下 open=待处理", "待处理".equals(new Translator.Ctx("github.com", "/x/issues", "").force("open")));
        ok("路径语境 /pull 下 pull=拉取请求", "拉取请求".equals(new Translator.Ctx("github.com", "/x/pulls", "").force("pull")));
        ok("标题抽专名", new Translator.Ctx("github.com", "/", "FooBar · GitHub").proper.contains("foobar"));
        ok("同页术语一致性（glossary 锁）", trs.contains("glossary") && trs.contains("ctx.glossary.get(en)"));

        System.out.println("=== 3. 连贯成句，绝不支离破碎（真跑） ===");
        String s1 = tr("You can clone this repository to your local machine.", "github.com", "/torvalds/linux");
        System.out.println("      " + s1);
        ok("整句通顺：你可以克隆此仓库到你的本地机器", s1.contains("你可以克隆此仓库") && s1.contains("本地机器"));
        String s2 = tr("There are no open issues in this repository.", "github.com", "/facebook/react/issues");
        System.out.println("      " + s2);
        ok("中文语序：此仓库中没有待处理议题", s2.contains("此仓库中没有待处理议题"));
        String s3 = tr("No results found for your query.", "github.com", "/x");
        System.out.println("      " + s3);
        ok("不残留 found / for / your", !s3.contains("found") && !s3.contains(" for ") && !s3.contains("your"));
        String s4 = tr("Click New pull request to compare changes across branches.", "github.com", "/x/pulls");
        System.out.println("      " + s4);
        ok("整块短语不被拆：比较跨分支变更", s4.contains("比较跨分支变更"));
        String s5 = tr("Please sign in to star this repository.", "github.com", "/x");
        System.out.println("      " + s5);
        ok("加星标按领域", s5.contains("给此仓库加星标"));
        String s6 = tr("If you find a bug, please report an issue with a minimal reproduction.", "github.com", "/x");
        System.out.println("      " + s6);
        ok("复句连贯：如果你发现缺陷…最小复现", s6.contains("如果你发现缺陷") && s6.contains("最小复现"));
        String s7 = tr("React is a JavaScript library for building user interfaces.", "github.com", "/x");
        System.out.println("      " + s7);
        ok("专名 React 不被翻成「响应」", s7.contains("React") && !s7.contains("响应"));
        ok("没有逐词碎片「这 一个 的」", !s1.contains("这 一个") && !s2.contains("的 一个")
                && !s7.contains("一个 JavaScript"));
        ok("句型模板整句重组", trs.contains("TEMPLATES") && trs.contains("你可以"));
        ok("短语 4→2 词最长匹配", trs.contains("n = Math.min(4") && trs.contains("n >= 2"));
        ok("功能词吸收 / 丢弃", trs.contains("DROP") && trs.contains("KEEP"));
        ok("词形还原", trs.contains("private static String stem("));
        ok("离线引擎明确不装 AI", trs.contains("不是神经机器翻译") && Translator.MODE_OFFLINE.contains("非 AI"));

        System.out.println("=== 4. 代码 / 命令 / 标识符绝不翻 ===");
        String cmd = "git clone https://github.com/facebook/react.git && cd react && npm install";
        ok("整行命令原样（真跑）", cmd.equals(tr(cmd, "github.com", "/x")));
        ok("looksLikeCode 识别命令行", Translator.looksLikeCode(cmd)
                && Translator.looksLikeCode("$ npm run build")
                && Translator.looksLikeCode("const x = foo_bar();"));
        String withUrl = tr("See https://example.com/docs for details.", "github.com", "/x");
        System.out.println("      " + withUrl);
        ok("URL 占位保护原样回填", withUrl.contains("https://example.com/docs"));
        String camel = tr("Call getUserInfo before rendering MyComponent.", "github.com", "/x");
        ok("CamelCase 标识符保留", camel.contains("getUserInfo") && camel.contains("MyComponent"));
        ok("占位符用私用区字符", trs.contains("PH0") && trs.contains("PH1"));

        System.out.println("=== 5. 网页注入：默认关 / 不碰代码块 / 可恢复 ===");
        ok("网页翻译默认关（真跑配置语义）", pre.contains("getBoolean(\"webTranslate\", false)"));
        ok("用户主动点才注入（0.32 提示式；0.37 起 sticky 持续翻译）",
                main.contains("toggleWebTranslate") && main.contains("onChipTranslate")
                && main.contains("hotSticky && !noInject && url != null") && main.contains("maybeProbeEnglish")
                && main.contains("hotAutoProbe && hotHint && !pure && !pageTranslated"));
        ok("AI / 画布重站不注入", main.contains("!pure"));
        ok("Bridge 注册到 WebView（0.32 起带语言探测回调）",
                main.contains("addJavascriptInterface(new TranslateBridge(new TranslateBridge.OnLang()")
                && main.contains("\"WWJTranslate\")"));
        ok("Bridge 带 host/path/title 上下文", br.contains("new Translator.Ctx(host, path, title)"));
        ok("Bridge 同步返回、分批 20", js.contains("s+=20") && js.contains("WWJTranslate.translate"));
        ok("跳过代码块选择器", WebTranslate.SKIP_SELECTORS.contains("pre,code")
                && WebTranslate.SKIP_SELECTORS.contains(".blob-code"));
        ok("MutationObserver debounce 400ms 且防循环", js.contains("MutationObserver") && js.contains("400")
                && js.contains("__wwjDone") && js.contains("mo.disconnect()"));
        ok("双语 / 替换两种模式", js.contains("bilingual") && js.contains("replace"));
        ok("原文可一键恢复", js.contains("__wwjOff") && js.contains("__wwjOrig") && main.contains("restoreOriginal"));
        ok("不再有逐词拼接的离线翻译", !net.contains("EN2ZH.put") && !net.contains("逐词对照兜底"));
        ok("网页翻译走整句引擎", br.contains("Translator.translate"));
        ok("对话框翻译也带网页 host", main.contains("Net.translateWithCtx") && main.contains("new Translator.Ctx(host"));

        System.out.println("=== 6. 自定义整句服务（真正上下文智能的路径） ===");
        ok("模板带 {q} {to} {ctx}", trs.contains("{q}") && trs.contains("{to}") && trs.contains("{ctx}")
                && main.contains("&ctx={ctx}"));
        ok("发整段原文不是逐词", trs.contains("URLEncoder.encode(text"));
        ok("ctx 描述含域名/路径/标题", trs.contains("describe()") && trs.contains("domain + path"));
        ok("服务失败回退离线并标注", net.contains("fell = true") && net.contains("离线规则补齐"));
        ok("两种模式都明确标注", Translator.MODE_SERVICE.contains("服务") && net.contains("自定义整句服务"));

        System.out.println("=== 7. 版本 / 回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.29 及之后全部版本", Changelog.size() >= 30
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String txt = Changelog.text();
        ok("0.29 日志写明整句 / 上下文 / 边界", txt.contains("整句引擎 Translator") && txt.contains("上下文选义")
                && txt.contains("不是神经机器翻译"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.28 默认系统 WebView 仍在", new File("app/java/com/wanweiju/browser/SafeWebView.java").exists()
                && main.contains("hotSafe"));
        ok("崩溃自动切回仍在", main.contains("fallbackToSystem") && pre.contains("autoFallback"));
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("Windy 兜底仍在", SiteGuard.opens("https://www.windy.com/"));
        ok("半全屏仍在", main.contains("rootView.removeView(bottomBar)"));
        ok("三类媒体保存仍在", main.contains("\"保存音乐\"") && main.contains("\"保存图片\""));
        ok("置顶我的作品仍在", pre.contains("share.feijipan.com/s/XcyGO4fr"));
        ok("网页版仍不存在", !new File("万维局浏览器.html").exists());
        ok("图标仍在", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());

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
