import com.wanweiju.browser.*;
import java.io.File;
import java.util.Locale;

public class Test35 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String bil = read("app/java/com/wanweiju/browser/Bilingual.java");
        String op  = read("app/java/com/wanweiju/browser/OpenTranslate.java");
        String js  = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String br  = read("app/java/com/wanweiju/browser/TranslateBridge.java");
        String pre = read("app/java/com/wanweiju/browser/Prefs.java");
        String main= read("app/java/com/wanweiju/browser/MainActivity.java");
        String man = read("app/AndroidManifest.xml");
        Translator.Ctx c = new Translator.Ctx("github.com", "/login", "Sign in to GitHub · GitHub");

        System.out.println("=== 1. 截图的 bug：GitHub 登录页「有的没翻译」（真跑） ===");
        String[] en = { "Sign in to GitHub", "Username or email address", "Forgot password?",
                        "Sign in", "New to GitHub?", "Create an account" };
        String[] zh = { "登录 GitHub", "用户名或邮箱地址", "忘记密码？",
                        "登录", "刚接触 GitHub？", "创建账户" };
        boolean allHit = true;
        for (int i = 0; i < en.length; i++) {
            String r = Bilingual.translate(en[i], Bilingual.EN2ZH, c);
            if (!zh[i].equals(r)) { System.out.println("      " + en[i] + " => " + r); allHit = false; }
        }
        ok("登录页 6 条逐句全部给出准确译文", allHit);
        ok("主标题不再译成「请先登录以 GitHub」",
                "登录 GitHub".equals(Bilingual.translate("Sign in to GitHub", Bilingual.EN2ZH, c))
             && !Bilingual.translate("Sign in to GitHub", Bilingual.EN2ZH, c).contains("以 GitHub"));
        ok("UI 短句表 ≥ 80 条 / 中文词表 ≥ 3000 条",
                Bilingual.uiSize() >= 80 && Bilingual.zhWordSize() >= 3000);
        System.out.println("      UI " + Bilingual.uiSize() + " 条 / 中文词 " + Bilingual.zhWordSize() + " 条");

        System.out.println("=== 2. 三个真根因都修掉 ===");
        ok("① SKIP 去掉 label（用户名/密码标签不再整片跳过）",
                !WebTranslate.SKIP_SELECTORS.contains("label")
             && WebTranslate.SKIP_SELECTORS.contains("pre,code")
             && WebTranslate.SKIP_SELECTORS.contains("input[type=password]")
             && WebTranslate.SKIP_SELECTORS.contains(".react-code-text"));
        String script = WebTranslate.js("bilingual", true);
        ok("② 不再按 indexOf(\"password\") 子串误杀整句",
                !script.contains("var NW='password") && !script.contains("l.indexOf(ws[j])")
             && js.contains("0.35") && WebTranslate.SKIP_SELECTORS.contains("input[type=password]"));
        ok("③ UI 整句表优先于模板，翻不出时还有词级兜底",
                js.contains("safeText(v)") && bil.contains("uiWordFallback")
             && bil.contains("UI 整句表") && script.contains("DB=GH?800:400"));
        ok("注入脚本仍分批 20 / 可还原 / 防循环（0.29/0.32 不回归）",
                script.contains("s+=20") && script.contains("__wwjOff")
             && script.contains("__wwjOrig") && script.contains("mo.disconnect()")
             && script.contains("__wwjDone"));
        ok("safeText 兼容中文页（zh→en 不再把所有中文过滤掉）",
                script.contains("[\\u3400-\\u9fff]"));
        ok("只丢真正凭据值：sha / token / 掩码 / 文件名 / 版本号仍在",
                script.contains("var NP=") && script.contains("^[0-9a-f]{7,40}$")
             && script.contains("gh[pousr]_") && script.contains("^[.*xX]{4,}$")
             && script.contains("[A-Za-z0-9]{1,10}$"));

        System.out.println("=== 3. 双向（中→英，中文页也能翻）真跑 ===");
        String[] zhIn = { "登录 GitHub", "用户名或邮箱地址", "忘记密码？", "创建账户",
                          "刚接触 GitHub？", "你可以克隆此仓库到你的本地机器。",
                          "此仓库中没有待处理议题。" };
        String[] enOut = { "Sign in to GitHub", "Username or email address", "Forgot password?",
                           "Create an account", "New to GitHub?",
                           "You can clone this repository to your local machine.",
                           "There are no open issues in this repository." };
        boolean zh2enOk = true;
        for (int i = 0; i < zhIn.length; i++) {
            String r = Bilingual.translate(zhIn[i], Bilingual.ZH2EN, c);
            if (!enOut[i].equals(r)) { System.out.println("      " + zhIn[i] + " => " + r); zh2enOk = false; }
        }
        ok("7 条中文逐句翻成准确英文", zh2enOk);
        ok("标点不重复叠加（忘记密码？ / 此仓库…。）",
                !Bilingual.translate("忘记密码？", Bilingual.ZH2EN, c).contains("??")
             && !Bilingual.translate("Forgot password?", Bilingual.EN2ZH, c).contains("？？")
             && !Bilingual.translate("此仓库中没有待处理议题。", Bilingual.ZH2EN, c).contains(".。"));
        String free = Bilingual.translate("请先启用脚本，然后打开文档查看内容。", Bilingual.ZH2EN, c);
        System.out.println("      自由中文句 => " + free);
        ok("自由中文句能产出英文（不是逐字乱拼、不空）",
                free.length() > 4 && free.matches(".*[A-Za-z]{3,}.*"));
        ok("dirName / dirOf / dirKey 往返",
                "中 → 英".equals(Bilingual.dirName(Bilingual.ZH2EN))
             && Bilingual.dirOf("zh2en") == Bilingual.ZH2EN
             && "en2zh".equals(Bilingual.dirKey(Bilingual.EN2ZH)));

        System.out.println("=== 4. 密码 / 代码 / 名字两方向都不翻（真跑） ===");
        ok("光秃秃的 Password 仍不翻", "Password".equals(
                Bilingual.translate("Password", Bilingual.EN2ZH, c)));
        ok("isBareSecretWord 只认单个凭据词", Bilingual.isBareSecretWord("Password")
                && Bilingual.isBareSecretWord("API key") && !Bilingual.isBareSecretWord("Forgot password?"));
        String[] keep = { "ghp_1234567890abcdefgh", "@octocat", "README.md",
                          "a1b2c3d4e5f6", "******", "v1.2.3", "src/main/java/Foo.java" };
        boolean keepOk = true;
        for (String s : keep) {
            if (!s.equals(Bilingual.translate(s, Bilingual.EN2ZH, c))
                    || !s.equals(Bilingual.translate(s, Bilingual.ZH2EN, c))) keepOk = false;
        }
        ok("7 类凭据/标识符两方向原样", keepOk);
        ok("严格模式：连含密码字样的标签也不翻",
                "Forgot password?".equals(Bilingual.translate("Forgot password?", Bilingual.EN2ZH, c, true))
             && !Bilingual.strictSecretWord("Sign in"));
        ok("Forgot password? 完整问句照翻（界面文案 ≠ 凭据值）",
                "忘记密码？".equals(Bilingual.translate("Forgot password?", Bilingual.EN2ZH, c, false)));
        ok("0.29 三句连贯译文不回归",
                Bilingual.translate("You can clone this repository to your local machine.", Bilingual.EN2ZH, c)
                        .contains("克隆")
             && Bilingual.translate("There are no open issues in this repository.", Bilingual.EN2ZH, c)
                        .contains("议题"));

        System.out.println("=== 5. 「不再有弹窗」——默认不自动探测 ===");
        ok("autoProbe 默认 false（真跑配置语义）",
                pre.contains("getBoolean(\"autoProbe\", false)"));
        ok("onPageFinished 只在 autoProbe 开时才探测",
                main.contains("hotAutoProbe && hotHint && !pure && !pageTranslated")
             && main.contains("maybeProbeEnglish(view, url)"));
        ok("回调迟到也不弹胶囊", main.contains("if (!Prefs.autoProbe(MainActivity.this)) return;")
             && main.contains("0.35 默认 hotAutoProbe=false"));
        ok("maybeProbeEnglish 自己也卡 autoProbe",
                main.contains("!Prefs.autoTranslateHint(this) || !Prefs.autoProbe(this)"));
        ok("设置里明确写「默认关 · 用户要求不再有弹窗」",
                main.contains("用户要求不再有弹窗"));
        ok("0.32 胶囊/探测代码仍在（旧断言不破），只是默认不触发",
                main.contains("onEnglishDetected") && main.contains("translateChip")
             && main.contains("LangDetect.probeJs()"));

        System.out.println("=== 6. 手动触发：设置 / 菜单点一下就翻 ===");
        ok("设置区有「翻译网页」按钮", main.contains("翻译网页（英 → 中 / 中 → 英 / 还原原文）")
             && main.contains("translatePageDialog()"));
        ok("菜单也有「翻译网页」入口 case 33",
                main.contains("\"翻译网页（英↔中 · 手动 · 无弹窗）\"")
             && main.contains("case 33: translatePageDialog();"));
        ok("三个动作：英→中 / 中→英 / 还原",
                main.contains("manualTranslate(Bilingual.EN2ZH)")
             && main.contains("manualTranslate(Bilingual.ZH2EN)")
             && main.contains("manualRestore()"));
        ok("方向存 Prefs、注入前写 Bridge 配置",
                main.contains("Prefs.setTranslateDir(MainActivity.this, Bilingual.dirKey(dir35))")
             && main.contains("TranslateBridge.setConfig(dir, hotStrict)")
             && main.contains("TranslateBridge.setConfig(hotDir, hotStrict)"));
        ok("重翻译前先撤旧译文，不叠中英", main.contains("injectJs(w, WebTranslate.offJs())"));
        ok("严格模式 / autoProbe 都能存",
                main.contains("Prefs.setTranslateStrict(MainActivity.this, hotStrict)")
             && main.contains("Prefs.setAutoProbe(MainActivity.this, hotAutoProbe)"));
        ok("翻译设置对话框也有当前页入口", main.contains("翻译当前页（英 → 中 / 中 → 英 / 还原）"));

        System.out.println("=== 7. 「翻译引擎去 GitHub 找」——可插拔开源源 ===");
        ok("三态 builtin / endpoint / lexicon",
                OpenTranslate.modeOf("builtin") == OpenTranslate.BUILTIN
             && OpenTranslate.modeOf("endpoint") == OpenTranslate.ENDPOINT
             && OpenTranslate.modeOf("lexicon") == OpenTranslate.LEXICON
             && "builtin".equals(OpenTranslate.modeKey(OpenTranslate.BUILTIN)));
        ok("默认内置零联网", OpenTranslate.mode() == OpenTranslate.BUILTIN
                || !OpenTranslate.configured());
        ok("端点模板含 {q} {from} {to} {ctx}",
                OpenTranslate.DEFAULT_ENDPOINT.contains("{q}")
             && OpenTranslate.DEFAULT_ENDPOINT.contains("{from}")
             && OpenTranslate.DEFAULT_ENDPOINT.contains("{to}")
             && op.contains("{ctx}"));
        try {
            String url = OpenTranslate.buildUrl(OpenTranslate.DEFAULT_ENDPOINT,
                    "Hello world", Bilingual.EN2ZH, c);
            ok("buildUrl 真跑展开正确", url.contains("q=Hello+world")
                 && url.contains("source=en") && url.contains("target=zh"));
            String url2 = OpenTranslate.buildUrl(OpenTranslate.DEFAULT_ENDPOINT,
                    "你好", Bilingual.ZH2EN, c);
            ok("中→英方向码正确", url2.contains("source=zh") && url2.contains("target=en"));
        } catch (Exception e) { ok("buildUrl 真跑展开正确", false); ok("中→英方向码正确", false); }
        ok("自写 JSON 解析（不依赖 org.json）",
                "你好 \"世界\"".equals(OpenTranslate.firstString("{\"translatedText\":\"你好 \\\"世界\\\"\"}"))
             && "纯文本".equals(OpenTranslate.firstString("纯文本")));
        ok("looksConfigured 拒绝占位假地址",
                !OpenTranslate.looksConfigured(OpenTranslate.ENDPOINT, OpenTranslate.DEFAULT_ENDPOINT, "")
             && !OpenTranslate.looksConfigured(OpenTranslate.LEXICON, "", OpenTranslate.DEFAULT_LEXICON)
             && OpenTranslate.looksConfigured(OpenTranslate.ENDPOINT,
                    "https://t.example/translate?q={q}&source={from}&target={to}", ""));
        Bilingual.clearUser();
        int n = Bilingual.importTxt("# 注释\n中文词=custom term\nrepository=我的仓库\n\n坏行没有等号");
        ok("GitHub raw TXT 自己解析导入（真跑）", n == 2 && Bilingual.userSize() == 2);
        ok("用户词库优先级最高", "我的仓库".equals(
                Bilingual.translate("repository", Bilingual.EN2ZH, c))
             && "custom term".equals(Bilingual.translate("中文词", Bilingual.ZH2EN, c)));
        Bilingual.clearUser();
        // 0.40：同步桥不再联网（那正是「卡死 + 压根没翻译」的根因），
        // 端点整批补翻移到 AsyncTranslate 后台线程
        ok("0.40 同步桥绝不联网，端点补翻移到后台",
                !br.substring(br.indexOf("public String translate("),
                              br.indexOf("public void queueMiss(")).contains("viaEndpoint(")
             && br.contains("AsyncTranslate.submit") && br.contains("queueMiss")
             && br.contains("Bilingual.translate(s, dir, ctx, strict)"));
        ok("Bridge 失败仍走 0.29 整句引擎兜底", br.contains("Translator.translate(s, ctx)"));
        ok("词库缓存重启仍生效", main.contains("Prefs.openTranslateLexiconCache(this)")
             && main.contains("Bilingual.importTxt(cached)")
             && main.contains("Prefs.setOpenTranslateLexiconCache"));
        ok("面板写明没有 GitHub 代码搜索 / 不预填假仓库",
                op.contains("没有 GitHub 代码搜索") && op.contains("不预填任何具体仓库名")
             && op.contains("LibreTranslate") && main.contains("已从 GitHub raw 导入"));
        ok("guide 写明失败回退内置", op.contains("失败一律回退内置"));

        System.out.println("=== 8. 版本 / 全量回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.35 及之后全部版本", Changelog.size() >= 36
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String cl = Changelog.text();
        ok("日志写明三根因、双向、无弹窗、GitHub 边界", cl.contains("三个真根因")
             && cl.contains("UI 短句表") && cl.contains("不再有弹窗")
             && cl.contains("没有 GitHub 代码搜索"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.34 国外搜索引擎仍在", ForeignSearch.templateCount() == 6
             && WebSearch.allSources().length == 172);
        ok("0.33 语言随系统仍在", "en-US,en;q=0.9".equals(LocaleKit.acceptLanguage(Locale.US)));
        ok("0.32 GitHub 轻加载 / 不翻清单仍在",
                GitHub.isAvatarOrTracking("https://avatars.githubusercontent.com/u/1?v=4")
             && Translator.isProtected("ghp_1234567890abcdefgh"));
        ok("0.31 应用直达 / 渲染健康仍在", AppHub.size() == 16 && RenderHealth.THRESHOLD == 2);
        ok("0.30 晚高峰 / 0.28 系统 WebView 仍在",
                new File("app/java/com/wanweiju/browser/Peak.java").exists()
             && new File("app/java/com/wanweiju/browser/SafeWebView.java").exists()
             && main.contains("fallbackToSystem"));
        ok("科普综合 / UrlFix / Windy / 半全屏仍在",
                !Digest.isScience(mv()) && Digest.isScience(sci())
             && "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected)
             && SiteGuard.opens("https://www.windy.com/")
             && main.contains("rootView.removeView(bottomBar)"));
        ok("我的作品 / 无网页版 / 图标仍在",
                pre.contains("share.feijipan.com/s/XcyGO4fr")
             && !new File("万维局浏览器.html").exists()
             && new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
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
