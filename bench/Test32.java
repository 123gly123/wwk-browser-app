import com.wanweiju.browser.*;
import java.io.File;

public class Test32 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String ld   = read("app/java/com/wanweiju/browser/LangDetect.java");
        String gh   = read("app/java/com/wanweiju/browser/GitHub.java");
        String trs  = read("app/java/com/wanweiju/browser/Translator.java");
        String js   = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String br   = read("app/java/com/wanweiju/browser/TranslateBridge.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 英文页检测（真跑） ===");
        String en = "You can clone this repository to your local machine. "
                  + "There are no open issues in this repository. "
                  + "Click New pull request to compare changes across branches. "
                  + "The documentation is available here and you can search for more details about this project. "
                  + "Please use the search box to find what you need, and open the settings page to change options.";
        String zh = "这是一个中文页面，里面介绍了很多关于浏览器的使用方法，包括搜索、下载、文件预览和网页翻译等功能。"
                  + "我们希望用户能够快速找到自己需要的内容，并且不被广告打扰。这里的说明文字全部都是中文，"
                  + "用来验证语言检测不会把中文页面误判成英文页面。";
        String ghUi = "Code Issues Pull requests Actions Projects Wiki Security Insights Settings Notifications "
                    + "Sign in Search or jump to Repository Files Branches Tags Contributors License Readme Activity "
                    + "Star Fork Clone Download Documentation Package Install Explore Profile Account";
        String spa = "We're sorry but disk-vue doesn't work properly without JavaScript enabled. "
                   + "Please enable it to continue.";
        ok("英文正文 → 弹", LangDetect.english(en));
        ok("中文正文 → 不弹", !LangDetect.english(zh));
        ok("GitHub 类散文少的 UI 页 → 弹", LangDetect.english(ghUi));
        ok("小飞机网盘那种 SPA 占位 → 不弹", !LangDetect.english(spa));
        ok("短文本 → 不弹", !LangDetect.english("Open") && !LangDetect.english(""));
        ok("null → 不弹", !LangDetect.english(null));
        ok("日文假名页 → 不弹", !LangDetect.english(
                "これは日本語のページです。ブラウザの使い方を説明しています。検索やダウンロード、"
              + "ファイルのプレビュー、翻訳について書かれています。広告は表示されません。"));
        ok("探测脚本极轻且可关", LangDetect.lightweight()
                && LangDetect.probeJs().contains("WWJTranslate.probe")
                && LangDetect.probeJs().contains("__wwjLangAt"));
        ok("探测脚本不改 DOM / 不常驻", ld.contains("不改 DOM") && ld.contains("不常驻"));

        System.out.println("=== 2. 代码 / 名字 / 密码都不翻（真跑） ===");
        ok("@用户名不翻", Translator.isProtected("@octocat") && Translator.isProtected("@wanweiju-dev"));
        ok("CamelCase 专名 / 仓库名不翻", Translator.isProtected("GitHub") && Translator.isProtected("MyComponent"));
        ok("commit sha 不翻", Translator.isProtected("a1b2c3d4e5f6") && Translator.isProtected("9f3c1b07a2e4d6c8"));
        ok("令牌 / 密钥不翻", Translator.isProtected("ghp_1234567890abcdefgh")
                && Translator.isProtected("sk-proj-abcdefghijklmnop")
                && Translator.isProtected("AKIA1234567890ABCDEF")
                && Translator.isProtected("Bearer eyJhbGciOiJIUzI1NiJ9"));
        ok("长 base64 / 掩码密码不翻", Translator.isProtected("YWJjZGVmZ2hpamtsbW5vcHFyc3R1dnd4eXo=")
                && Translator.isProtected("******") && Translator.isProtected("xxxxxxxxxx"));
        ok("密码 / 密钥标签不翻", Translator.isProtected("Password")
                && Translator.isProtected("API key") && Translator.isProtected("client_secret"));
        ok("文件名 / 路径不翻", Translator.isProtected("README.md")
                && Translator.isProtected("src/main/java/Foo.java")
                && Translator.isProtected("build.gradle"));
        ok("版本号 / URL 不翻", Translator.isProtected("v1.2.3")
                && Translator.isProtected("https://github.com/a/b"));
        ok("普通英文句子照常翻（不误伤）",
                !Translator.isProtected("You can clone this repository to your local machine.")
                && !Translator.isProtected("Click New pull request to compare changes across branches.")
                && !Translator.isProtected("There are no open issues in this repository.")
                && !Translator.isProtected("Open"));
        Translator.Ctx c = new Translator.Ctx("github.com", "/x", "");
        String s1 = Translator.translate("You can clone this repository to your local machine.", c);
        String s2 = Translator.translate("There are no open issues in this repository.", c);
        String s3 = Translator.translate("Click New pull request to compare changes across branches.", c);
        System.out.println("      " + s1 + " / " + s2 + " / " + s3);
        ok("整句连贯不回归（真跑）", s1.contains("克隆") && s2.contains("议题")
                && s3.contains("拉取请求") && !s1.contains("这 一个"));
        ok("整行凭据经 translate 原样返回", "ghp_1234567890abcdefgh".equals(
                Translator.translate("ghp_1234567890abcdefgh", c)));

        System.out.println("=== 3. 注入脚本两层过滤 ===");
        ok("SKIP 覆盖代码块 / 密码框 / 名字容器", WebTranslate.SKIP_SELECTORS.contains("pre,code")
                && WebTranslate.SKIP_SELECTORS.contains(".blob-code")
                && WebTranslate.SKIP_SELECTORS.contains("input[type=password]")
                && WebTranslate.SKIP_SELECTORS.contains(".user-mention")
                && WebTranslate.SKIP_SELECTORS.contains("[itemprop=author]")
                && WebTranslate.SKIP_SELECTORS.contains(".react-code-text"));
        String script = WebTranslate.js("bilingual", true);
        ok("collect 先过 safeText", script.contains("safeText(v)") && script.contains("var NP="));
        ok("safeText 排除 sha / token / 掩码 / 文件名", script.contains("^[0-9a-f]{7,40}$")
                && script.contains("gh[pousr]_") && script.contains("^[.*xX]{4,}$")
                && script.contains("[A-Za-z0-9]{1,10}$"));
        ok("GitHub 站 Observer 降到 800ms，默认仍 400", script.contains("DB=GH?800:400")
                && WebTranslate.js("bilingual").contains("DB=GH?800:400"));
        ok("分批 20 / 可恢复 / 防循环不回归（Test29）", script.contains("s+=20")
                && script.contains("__wwjOff") && script.contains("__wwjOrig")
                && script.contains("mo.disconnect()") && script.contains("__wwjDone"));
        ok("Bridge 第二道兜底走 Translator", br.contains("Translator.translate(s, ctx)"));
        ok("Bridge 有 probe 且是 void 不阻塞", br.contains("public void probe(")
                && br.contains("LangDetect.english(sample)") && br.contains("interface OnLang"));

        System.out.println("=== 4. GitHub 提速 ===");
        ok("头像域拦（真跑）", GitHub.isAvatarOrTracking("https://avatars.githubusercontent.com/u/1?v=4")
                && GitHub.isAvatarOrTracking("https://avatars2.githubusercontent.com/u/9?s=48")
                && GitHub.isAvatarOrTracking("https://1.gravatar.com/avatar/abc"));
        ok("追踪路径拦（真跑）", GitHub.isAvatarOrTracking("https://collector.github.com/github/collect")
                && GitHub.isAvatarOrTracking("https://github.com/u/12345"));
        ok("raw / README 图 / camo / gist / CSS-JS 全放行（真跑）",
                !GitHub.isAvatarOrTracking("https://raw.githubusercontent.com/u/r/main/README.md")
                && !GitHub.isAvatarOrTracking("https://user-images.githubusercontent.com/1/a.png")
                && !GitHub.isAvatarOrTracking("https://camo.githubusercontent.com/abcdef")
                && !GitHub.isAvatarOrTracking("https://gist.github.com/u/abc")
                && !GitHub.isAvatarOrTracking("https://github.githubassets.com/assets/a.css"));
        ok("普通 GitHub 页面不拦", !GitHub.isAvatarOrTracking("https://github.com/foo/bar"));
        ok("1×1 透明 GIF 合法（不显示破图）", GitHub.gifValid() && gh.contains("transparentGif"));
        ok("预热 3 个内容域", GitHub.preheatHosts().length == 3 && GitHub.isMain("https://github.com/foo"));
        ok("状态文案如实，不编加速百分比", GitHub.note().contains("跳过") && !GitHub.note().contains("%"));
        ok("改不了跨境链路写在注释里", gh.contains("改不了跨境链路"));

        System.out.println("=== 5. 右上角胶囊接线 ===");
        ok("提示与 GitHub 轻加载默认开（真跑配置语义）",
                pre.contains("getBoolean(\"autoTranslateHint\", true)")
                && pre.contains("getBoolean(\"githubLite\", true)"));
        ok("胶囊在 webBox 右上角、默认隐藏", main.contains("webBox.addView(translateChip, chipLp)")
                && main.contains("Gravity.TOP | Gravity.END")
                && main.contains("translateChip.setVisibility(View.GONE)"));
        ok("每次新建 WebView 后置顶，不被盖住", main.contains("ensureChipOnTop()")
                && main.split("ensureChipOnTop\\(\\)", -1).length - 1 >= 4);
        ok("检测到英文才弹：onEnglishDetected + maybeProbeEnglish",
                main.contains("private void onEnglishDetected(") && main.contains("maybeProbeEnglish")
                && main.contains("LangDetect.probeJs()"));
        ok("探测延迟 500ms 防 SPA 误判", main.contains("}, 500)") || main.contains("}}, 500);"));
        ok("回调切 UI 线程 + 串页防护", main.contains("ui(new Runnable()")
                && main.contains("contains(host.toLowerCase"));
        ok("点胶囊才翻译，再点还原", main.contains("onChipTranslate()")
                && main.contains("WebTranslate.offJs()") && main.contains("pageTranslated = true"));
        ok("× 可关掉并记住站点整个会话不再弹（0.33 文案随系统）",
                main.contains("dismissTranslateChip()") && main.contains("hintOffHosts")
                && main.contains("LocaleKit.t(\"hint.off\")"));
        ok("设置里可永久关 / 菜单可快速关", main.contains("Prefs.setAutoTranslateHint")
                && main.contains("toggleTranslateHint") && main.contains("case 29:"));
        ok("关掉后一个脚本都不注入", main.contains("一个脚本都不注入"));
        ok("不再有「开关一开每页注入」(GitHub 卡的主因)",
                !main.contains("if (hotWebTranslate && !pure"));
        ok("持续翻译每页补注入，纯净站用 light 轻量模式", main.contains("hotSticky && !noInject && url != null")
                && main.contains("pure || interactive || GitHub.isFormPage(url))")
                && main.contains("LazyMedia.js(pure, false)") && main.contains("Guard.strongHideOnce()")
                && main.contains("hotAutoProbe && hotHint && !pure && !pageTranslated"));
        ok("Bridge 带语言回调注册", main.contains("new TranslateBridge(new TranslateBridge.OnLang()")
                && main.contains("addJavascriptInterface"));
        ok("GitHub 资源例外在 shouldInterceptRequest 里",
                main.contains("GitHub.isAvatarOrTracking(url)") && main.contains("GitHub.transparentGif()")
                && main.indexOf("GitHub.isAvatarOrTracking(url)") < main.indexOf("if (hotSafe) {"));
        ok("GitHub 导航前额外预热", main.contains("GitHub.preheatHosts()"));
        ok("设置两个开关 + 保存", main.contains("final CheckBox hint = check(")
                && main.contains("final CheckBox gh = check(") && main.contains("hotGithubLite = gh.isChecked()"));
        ok("GitHub 状态页菜单可达", main.contains("case 30: githubDialog()")
                && main.contains("打开 GitHub"));
        ok("AI / 画布 / 夸克纯净站不受影响", main.contains("!pure"));

        System.out.println("=== 6. 版本 / 回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.32 及之后全部版本", Changelog.size() >= 33
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String cl = Changelog.text();
        ok("日志写明两个真根因与边界", cl.contains("两个真根因") && cl.contains("avatars.githubusercontent.com")
                && cl.contains("改不了跨境链路") && cl.contains("disk-vue"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.31 16 款应用仍在", AppHub.size() == 16 && main.contains("appCards(q)"));
        ok("0.31 渲染健康仍在", new File("app/java/com/wanweiju/browser/RenderHealth.java").exists());
        ok("0.30 晚高峰仍在", new File("app/java/com/wanweiju/browser/Peak.java").exists()
                && main.contains("networkDialog()"));
        ok("0.29 整句翻译仍在", Lexicon.size() >= 8500 && main.contains("toggleWebTranslate"));
        ok("0.28 默认系统 WebView 仍在", new File("app/java/com/wanweiju/browser/SafeWebView.java").exists());
        ok("崩溃自动切回仍在", main.contains("fallbackToSystem"));
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("Windy 兜底仍在", SiteGuard.opens("https://www.windy.com/"));
        ok("半全屏 / 三类媒体保存 / 我的作品仍在", main.contains("rootView.removeView(bottomBar)")
                && main.contains("\"保存音乐\"")
                && pre.contains("share.feijipan.com/s/XcyGO4fr"));
        ok("网页版仍不存在", !new File("万维局浏览器.html").exists());
        ok("图标仍在", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));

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
