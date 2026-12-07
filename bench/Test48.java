import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Test48 {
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
        String util = read("app/java/com/wanweiju/browser/Util.java");
        String theme = read("app/java/com/wanweiju/browser/Theme.java");
        String gh = read("app/java/com/wanweiju/browser/GitHubHelper.java");
        String fb = read("app/java/com/wanweiju/browser/FileBridge.java");
        String dev = read("app/java/com/wanweiju/browser/DevMode.java");
        String prefs = read("app/java/com/wanweiju/browser/Prefs.java");
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String man = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 深色模式 ===");
        ok("Util 六个颜色改可写静态（去 final）",
                util.contains("public static int ACCENT") && util.contains("public static int BG")
             && !util.contains("public static final int ACCENT"));
        ok("Theme 三态 + 跟随系统 uiMode 判定",
                Theme.FOLLOW == 0 && Theme.LIGHT == 1 && Theme.DARK == 2
             && theme.contains("UI_MODE_NIGHT_MASK") && theme.contains("systemDark"));
        ok("深色调色板与浅色不同、蓝提亮",
                theme.contains("0xFF7FA6FF") && theme.contains("0xFF11151B")
             && theme.contains("0xFF3B6CF6"));
        ok("网页深色走反射、失败只改 App 界面",
                theme.contains("setForceDark") && theme.contains("return false")
             && Theme.note().contains("设备不支持"));
        ok("onCreate 最先 apply 主题",
                main.indexOf("Theme.apply(this);") > main.indexOf("super.onCreate(b)")
             && main.indexOf("Theme.apply(this);") < main.indexOf("Prefs.migrate(this)"));
        ok("菜单 / 设置 / 开发者模式三个入口齐",
                main.contains("case 38: themeDialog(); break;")
             && main.contains("\"外观：\" + Theme.label(this)")
             && dev.contains("浅色 / 深色 快速切换")
             && main.contains("Theme.setMode(this, m == Theme.FOLLOW"));
        ok("Prefs 通用字符串 / 布尔读写已接",
                prefs.contains("public static String raw(") && prefs.contains("setRaw(")
             && prefs.contains("rawBool(") && prefs.contains("setRawBool("));

        System.out.println("=== 2. UI 优化（不折叠） ===");
        ok("按钮 44dp 触摸目标 + 12dp 圆角",
                util.contains("setMinHeight(dp(c, 44))") && util.contains("dp(c, 12)")
             && util.contains("setMinimumWidth(dp(c, 64))"));
        ok("视觉分组标题存在，且没有恢复手风琴折叠",
                util.contains("public static TextView section(")
             && !main.contains("Accordion.wrap(this, box)")
             && !util.contains("setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggle"));
        ok("结果卡片配色跟随主题、圆角与间距统一",
                main.contains("Util.box(Util.CARD, Util.LINE, Util.dp(this, 12))")
             && main.contains("lp.bottomMargin = Util.dp(this, 9)")
             && main.contains("Util.tv(this, x.snippet, 12, Util.SUB)")
             && !main.contains("Util.tv(this, x.snippet, 12, 0xFF5B616B)"));

        System.out.println("=== 3. GitHub 助手：官方 URL 参数与直链 ===");
        String c1 = GitHubHelper.createRepoUrl("my-first-repo", "我的第一个项目", true, "");
        ok("/new 官方四参数：name / description / visibility / owner=@me",
                c1.startsWith("https://github.com/new?name=my-first-repo")
             && c1.contains("description=") && c1.contains("visibility=private")
             && c1.contains("owner=%40me"));
        String c2 = GitHubHelper.createRepoUrl("demo", "", false, "octocat");
        ok("空描述不产生空参数、owner 可指定",
                !c2.contains("description=") && c2.contains("visibility=public")
             && c2.contains("owner=octocat"));
        ok("仓库列表按最近更新排序",
                "https://github.com/123gly123?tab=repositories&sort=updated"
                    .equals(GitHubHelper.repoListUrl("123gly123")));
        ok("新建文件直链 /OWNER/REPO/new/main",
                "https://github.com/123gly123/wanwei/new/main"
                    .equals(GitHubHelper.newFileUrl("123gly123", "wanwei", "main"))
             && GitHubHelper.newFileUrl("a", "b", "").endsWith("/new/main"));
        ok("仓库名按官方规则校验（≤100 / ASCII 字母数字点横下划线）",
                GitHubHelper.validRepoName("a-b_1.md")
             && !GitHubHelper.validRepoName("有中文") && !GitHubHelper.validRepoName("")
             && !GitHubHelper.validRepoName("a".repeat(101)));
        ok("jsq 对引号 / 反斜杠 / 换行安全",
                GitHubHelper.jsq("a'b\\c\n\"d").contains("\\'")
             && GitHubHelper.jsq("a'b\\c\n\"d").contains("\\\\")
             && GitHubHelper.jsq("a'b\\c\n\"d").contains("\\n"));
        ok("依据写明官方文档与 2026 社区直链兜底",
                GitHubHelper.note().contains("Creating a new repository")
             && GitHubHelper.note().contains("Adding a file to a repository")
             && GitHubHelper.note().contains("@me")
             && GitHubHelper.sources().contains("#196219"));

        System.out.println("=== 4. 五段注入脚本：真跑语法 + 不代提交 ===");
        String[] js = {
            GitHubHelper.pickLatestJs(0, "main"), GitHubHelper.pickLatestJs(1, ""),
            GitHubHelper.createAssistJs(true),
            GitHubHelper.fillNewFileJs("notes.md", "# hi\n\"quote\""),
            GitHubHelper.fileBridgeJs()
        };
        // node 语法在构建校验里另跑；这里验证关键语义
        ok("取最新仓库脚本：只取第一个链接 + 直达 /new/ 或 /upload/",
                js[0].contains("sort") || js[0].contains("a[href]")
             && js[0].contains("'/new/'") && js[1].contains("'/upload/'")
             && js[0].contains("__wwjGhPick") && !js[0].contains("setInterval"));
        ok("创建脚本只勾 README / 描边滚动，**绝不自动点 Create repository**",
                js[2].contains("readme") && js[2].contains("scrollIntoView")
             && js[2].contains("outline") && !js[2].contains(".submit()")
             && !js[2].contains("createBtn.click"));
        ok("填写脚本三路编辑器尝试 + input 事件，不提交",
                js[3].contains("CodeMirror") && js[3].contains("textarea")
             && js[3].contains("contenteditable") && js[3].contains("dispatchEvent")
             && !js[3].contains("Commit"));
        ok("文件桥：真人点击 input[type=file] + DataTransfer 回填 + change",
                js[4].contains("e.isTrusted") && js[4].contains("new DataTransfer")
             && js[4].contains("inp.files=dt.files") && js[4].contains("'change'")
             && !js[4].contains("preventDefault"));
        ok("助手说明写明自动点击，且仍可改回自己点",
                GitHubHelper.webCreateNote().contains("App 自动点")
             && GitHubHelper.createNote().contains("POST /user/repos")
             && GitHubHelper.steps(0).contains("Commit changes"));

        System.out.println("=== 5. 接线与开发者模式 ===");
        ok("文件桥已 addJavascriptInterface，且只在助手模式注入 JS",
                main.contains("\"WWJFile\"") && fb.contains("@JavascriptInterface")
             && main.contains("maybeInjectGhAssist(view, url)")
             && main.contains("GitHubHelper.fileBridgeJs()"));
        ok("onActivityResult 分流 7730 / 7731，2MiB 上限",
                main.contains("REQ_WEB_FILE = 7730") && main.contains("REQ_GH_FILE = 7731")
             && main.contains("2 * 1024 * 1024") && main.contains("Base64.NO_WRAP")
             && main.contains("window.__wwjFileRecv"));
        ok("助手表单 / 创建表单 / 依据面板齐",
                main.contains("private void githubRepoDialog()")
             && main.contains("private void githubCreateDialog()")
             && main.contains("private void githubHubDialog()")
             && main.contains("GitHubHelper.sources()"));
        ok("开发者模式 20 → 23 项，危险项仍 7，关闭项挪到 case 22",
                DevMode.toolCount() == 23 && DevMode.dangerousCount() == 7
             && DevMode.panelTitle().contains("23 项")
             && main.contains("case 19: githubRepoDialog(); break;")
             && main.contains("case 20: githubCreateDialog(); break;")
             && main.contains("case 22:\n                    DevMode.setEnabled"));
        ok("菜单加两个入口、普通用户不必开开发者模式",
                main.contains("case 38: themeDialog(); break;")
             && main.contains("case 39: githubHubDialog(); break;")
             && main.contains("\"外观（浅色 / 深色 / 跟随系统）\""));

        System.out.println("=== 6. 不乱翻 / 点击安全 / 历史不回归 ===");
        Translator.Ctx ctx = new Translator.Ctx("github.com", "/notifications", "GitHub");
        ok("0.47 点击安全层仍在（无 pointer-events / 无宽泛子串）",
                ClickSafe.assertSafe(Guard.strongHideJs())
             && !Guard.strongHideJs().contains("pointer-events")
             && Guard.strongHideOnce().contains("__wwj_hide_once"));
        ok("0.46 抽屉翻译 / 0.45 词条 / 0.44 规则 / 0.42 加速仍在",
                "全部拉取请求".equals(Bilingual.translate("All pull requests", Bilingual.EN2ZH, ctx, false))
             && UiCoverage.size() >= 548 && Dns.selfPrimary()
             && PerSiteRules.isApk("https://x.com/a.apk?x=1", null, null)
             && !main.contains("forceProxyHosts.add(h);")
             && Peak.alwaysFast() && WarmConnect.extraCount("github.com") >= 17);
        ok("词典 dump / 半翻 / 中文页闸门仍全拒",
                TranslateQuality.isDictDump("2(英国)足球协会\\n[医] 脂肪酸")
             && "使用 TOTP 应用或通过短信配置双重身份验证（2FA）。".equals(
                    Bilingual.translate("使用 TOTP 应用或通过短信配置双重身份验证（2FA）。",
                        Bilingual.EN2ZH, ctx, false)));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了"};
        int q = 0;
        for (String b : banned) if (log.contains(b) || rdm.contains(b)) q++;
        ok("日志与说明仍不收录对话原文", q == 0);
        ok("引擎 / 词库 / 索引 / 无网页版 / 置顶作品仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && !new File("万维局浏览器.html").exists()
             && SiteGuard.opens("https://www.windy.com/"));

        System.out.println("=== 7. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.48 及之后全部版本", Changelog.size() >= 49
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String lt = Changelog.text();
        ok("0.48 条目写明官方参数 / 直链 / 不代提交 / 如实边界",
                lt.contains("name / description / visibility / owner") && lt.contains("/new/main")
             && lt.contains("**最后一步 Create repository 由用户自己点**")
             && lt.contains("不调 GitHub API") && lt.contains("不是真机 WebView 抓包")
             && lt.contains("不收录对话原文"));
        ok("README 有 0.48 头与版本表", rdm.contains("## 0.48：")
             && (rdm.contains("| **0.48** |") || rdm.contains("| 0.48 | 11-22 21:45 |")));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
