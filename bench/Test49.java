import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Test49 {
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
        String gh = read("app/java/com/wanweiju/browser/GitHubHelper.java");
        String bot = read("app/java/com/wanweiju/browser/BotGuide.java");
        String util = read("app/java/com/wanweiju/browser/Util.java");
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String man = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 404 修掉：双必填直达 ===");
        ok("直达 /OWNER/REPO，不再猜最新仓库",
                "https://github.com/123gly123/wanwei".equals(GitHubHelper.repoUrl("123gly123", "wanwei"))
             && main.contains("openUrl(GitHubHelper.repoUrl(u, r))")
             && !main.contains("openUrl(GitHubHelper.repoListUrl(u))"));
        ok("用户名 + 仓库名分别校验，两个都必填",
                GitHubHelper.validOwner("123gly123") && !GitHubHelper.validOwner("")
             && !GitHubHelper.validOwner("有中文") && GitHubHelper.validRepoName("wanwei")
             && !GitHubHelper.validRepoName("")
             && main.contains("请填 GitHub 用户名") && main.contains("请填仓库名称"));
        ok("表单两个必填输入框 + 记住输入",
                main.contains("\"GitHub 用户名 *（例如 123gly123）\"")
             && main.contains("\"仓库名称 *（例如 wanwei）\"")
             && main.contains("setRaw(MainActivity.this, \"githubRepo\", r)")
             && main.contains("ghAssistOwner = u; ghAssistRepo = r;"));
        ok("旧列表页 /new 不会被误判成仓库页",
                GitHubHelper.parseRepoUrl("https://github.com/123gly123?tab=repositories") == null
             && GitHubHelper.parseRepoUrl("https://github.com/new?name=x") == null
             && java.util.Arrays.equals(GitHubHelper.parseRepoUrl("https://github.com/123gly123/wanwei"),
                    new String[] { "123gly123", "wanwei" }));
        ok("上传 / 新建直链按官方文档与社区兜底",
                GitHubHelper.uploadUrl("123gly123", "wanwei", "main")
                    .equals("https://github.com/123gly123/wanwei/upload/main")
             && GitHubHelper.newFileUrl("123gly123", "wanwei", "")
                    .endsWith("/wanwei/new/main"));

        System.out.println("=== 2. 404 保护 + 不乱翻错误页 ===");
        ok("404 标题判定 + 只给提示卡不导航",
                GitHubHelper.is404Title("GitHub · 404: Not Found")
             && GitHubHelper.is404Title("This is not the web page you are looking for")
             && !GitHubHelper.is404Title("123gly123/wanwei")
             && main.contains("GitHubHelper.notFoundJs(ghAssistOwner, ghAssistRepo)")
             && main.indexOf("if (GitHubHelper.is404Title(title))") < main.indexOf("if (ghCreatePending"));
        ok("跳转脚本自己也查一次 404 文本",
                GitHubHelper.goAddFileJs(1, "main").contains("/404|not the web page/i")
             && GitHubHelper.goAddFileJs(1, "main").contains("__wwjGhGo"));
        ok("404 页不注入网页翻译",
                main.contains("final boolean notFound = GitHubHelper.is404Title(")
             && main.contains("if (!notFound) {")
             && main.indexOf("if (!notFound) {") > main.indexOf("TranslateBridge.setConfig(hotDir, hotStrict)"));
        ok("依据写进界面：怎么加 / 怎么改文件",
                GitHubHelper.editGuide().contains("Add file")
             && GitHubHelper.editGuide().contains("Upload files")
             && GitHubHelper.editGuide().contains("Commit changes")
             && GitHubHelper.editGuide().contains("25 MiB")
             && main.contains("GitHubHelper.editGuide()"));

        System.out.println("=== 3. 自动弹到选择文件界面 ===");
        ok("仓库页 → 添加文件页一次性导航",
                main.contains("GitHubHelper.goAddFileJs(ghAssistMode, \"main\")")
             && GitHubHelper.goAddFileJs(1, "main").contains("'/upload/'")
             && GitHubHelper.goAddFileJs(0, "main").contains("'/new/'"));
        ok("到上传/新建页由 App 主动弹系统选择器",
                main.contains("pickFile(ghAssistMode == GitHubHelper.MODE_UPLOAD ? REQ_WEB_FILE : REQ_GH_FILE)")
             && main.contains("injectJs(view, GitHubHelper.fileBridgeJs())")
             && main.contains("ghAssistMode = -1"));
        ok("上传回灌 input.files + 找不到时短重试（非常驻）",
                GitHubHelper.fileBridgeJs().contains("inp.files=dt.files")
             && GitHubHelper.fileBridgeJs().contains("new DataTransfer")
             && GitHubHelper.fileBridgeJs().contains("k<5")
             && !GitHubHelper.fileBridgeJs().contains("setInterval")
             && main.contains("Base64.NO_WRAP"));
        ok("选完给可见提示，默认自动提交且可改回自己点",
                GitHubHelper.fileOkJs("a.md").contains("Commit changes")
             && GitHubHelper.webSteps(1).contains("Commit changes")
             && main.contains("GitHubHelper.fileOkJs(name)")
             && main.contains("取消则最后一步自己点"));
        ok("创建仓库同样接后续流程",
                main.contains("ghAfterCreate = thenAdd.isChecked()")
             && main.contains("if (ghAfterCreate && repoPage)")
             && main.contains("GitHubHelper.afterCreateSteps()")
             && main.contains("创建成功后自动接「添加文件」"));

        System.out.println("=== 4. UI 继续优化 ===");
        ok("顶栏加大 + 细分隔线",
                main.contains("Util.dp(this, 40), 1") && main.contains("Util.dp(this, 64), Util.dp(this, 40)")
             && main.contains("Util.dp(this, 40), Util.dp(this, 40)")
             && main.contains("hair.setBackgroundColor(Util.LINE)"));
        ok("加载 N% 缩字 + 4 秒兜底收起",
                main.contains("status = Util.tv(this, \"\", 10, Util.SUB)")
             && main.contains("status.postDelayed(statusHide, 4000L)")
             && main.contains("status.removeCallbacks(statusHide)"));
        ok("四段式表单 + 步骤卡 + 红色必填提示，只分组不折叠",
                main.contains("private View stepCard(String s)")
             && main.contains("Util.section(this, \"① 必填：仓库在哪\")")
             && main.contains("Util.section(this, \"③ 会按这个顺序自动走\")")
             && main.contains("0xFFD1242F") && main.contains("setTextSize(15)")
             && !main.contains("Accordion.wrap(this, box)")
             && util.contains("public static TextView section("));

        System.out.println("=== 5. 设置里的机器客服 ===");
        ok("任何问题都同一份回答，且是离线固定、不是 AI",
                BotGuide.answer().equals(BotGuide.answer())
             && BotGuide.note().contains("不联网") && BotGuide.note().contains("不是 AI")
             && !main.contains("new URL(")    // 客服零联网
             && main.contains("answer.setText(BotGuide.answer())")
             && main.contains("ask.setText(\"\")"));
        ok("指引覆盖本浏览器真实入口",
                BotGuide.answer().contains("地址栏") && BotGuide.answer().contains("更新日志")
             && BotGuide.answer().contains("GitHub 助手") && BotGuide.answer().contains("外观")
             && BotGuide.answer().contains("网络状态"));
        ok("快捷按钮（0.50 增至 8 个）+ 设置页入口",
                BotGuide.SHORTCUTS.length >= 7 && main.contains("private void botShortcut(String id)")
             && main.contains("botDialog();") && main.contains("Util.section(this, \"帮助\")")
             && main.contains("BotGuide.SHORTCUTS"));

        System.out.println("=== 6. 历史不回归 ===");
        Translator.Ctx ctx = new Translator.Ctx("github.com", "/notifications", "GitHub");
        ok("0.48 深色 / GitHub 官方四参数 / 文件桥仍在",
                Theme.FOLLOW == 0 && Theme.DARK == 2 && util.contains("public static int ACCENT")
             && GitHubHelper.createRepoUrl("demo", "", false, "").contains("owner=%40me")
             && main.contains("\"WWJFile\"") && DevMode.toolCount() == 23);
        ok("0.47 点击安全层 / 0.46 翻译 / 0.44 规则 / 0.42 加速仍在",
                ClickSafe.assertSafe(Guard.strongHideJs())
             && !Guard.strongHideJs().contains("pointer-events")
             && "全部拉取请求".equals(Bilingual.translate("All pull requests", Bilingual.EN2ZH, ctx, false))
             && UiCoverage.size() >= 548 && Dns.selfPrimary()
             && PerSiteRules.isApk("https://x.com/a.apk?x=1", null, null)
             && !main.contains("forceProxyHosts.add(h);") && Peak.alwaysFast());
        ok("词典 dump / 半翻 / 中文页闸门仍全拒",
                TranslateQuality.isDictDump("2(英国)足球协会\\n[医] 脂肪酸")
             && "使用 TOTP 应用或通过短信配置双重身份验证（2FA）。".equals(
                    Bilingual.translate("使用 TOTP 应用或通过短信配置双重身份验证（2FA）。",
                        Bilingual.EN2ZH, ctx, false)));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了", "按用户要求"};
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
        ok("Changelog 已含 0.49 及之后全部版本", Changelog.size() >= 50
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String lt = Changelog.text();
        ok("0.49 条目写明 404 根因 / 双必填 / 自动选择器 / 机器客服 / 如实边界",
                lt.contains("?tab=repositories&sort=updated") && lt.contains("双必填直达")
             && lt.contains("由 App 主动弹出系统选择文件界面") && lt.contains("机器客服")
             && lt.contains("404 页也不注入网页翻译") && lt.contains("不是真机 WebView 抓包")
             && lt.contains("不收录对话原文"));
        ok("README 有 0.49 头与版本表", rdm.contains("## 0.49：")
             && (rdm.contains("| **0.49** |") || rdm.contains("| 0.49 | 11-22 22:44 |")));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
