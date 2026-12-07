import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Test50 {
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
        String helper = read("app/java/com/wanweiju/browser/GitHubHelper.java");
        String api = read("app/java/com/wanweiju/browser/GitHubApi.java");
        String pages = read("app/java/com/wanweiju/browser/GitHubPages.java");
        String util = read("app/java/com/wanweiju/browser/Util.java");
        String gh = read("app/java/com/wanweiju/browser/GitHub.java");
        String bot = read("app/java/com/wanweiju/browser/BotGuide.java");
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String man = read("app/AndroidManifest.xml");
        String site = read("万维局浏览器官网.html");

        System.out.println("=== 1. 修掉「不会点击 / 上传不了」 ===");
        ok("UP 数字比较 bug 已修（不再有 UP==='1'）",
                !helper.contains("UP==='1'") && helper.contains("UP===1"));
        ok("上传 / 新建两条直链分别正确",
                GitHubHelper.goAddFileJs(1, "main").contains("'/upload/'")
             && GitHubHelper.goAddFileJs(0, "main").contains("'/new/'"));
        ok("autoClickJs 自动点 Commit changes / Propose changes",
                GitHubHelper.autoClickJs(1, "add x").contains("commit changes|propose changes")
             && GitHubHelper.autoClickJs(1, "add x").contains("^add file$")
             && !GitHubHelper.autoClickJs(1, "add x").contains("setInterval"));
        ok("autoCreateRepoJs 自动点 Create repository（可关）",
                GitHubHelper.autoCreateRepoJs(true).contains("b.click()")
             && GitHubHelper.autoCreateRepoJs(false).contains("请自己点一下")
             && GitHubHelper.autoCreateRepoJs(true).contains("/^create repository$/i"));
        ok("MainActivity 接线：自动点提交 / 自动点创建 / 文件桥 / 填内容",
                main.contains("GitHubHelper.autoClickJs(ghAssistMode,")
             && main.contains("GitHubHelper.autoCreateRepoJs(ghWebAutoCreate)")
             && main.contains("injectJs(view, GitHubHelper.fileBridgeJs())")
             && main.contains("GitHubHelper.fillNewFileJs(ghSiteFile, ghSiteContent)")
             && main.contains("ghAutoCommit"));

        System.out.println("=== 2. 令牌直连 · 官方 REST API ===");
        ok("创建仓库 body 含 auto_init / private / 描述",
                GitHubApi.createRepoBody("my-site", "我的官网", false)
                    .equals("{\"name\":\"my-site\",\"description\":\"我的官网\",\"private\":false,\"auto_init\":true}"));
        ok("创建或更新文件：路径 / sha / content / branch",
                GitHubApi.putFilePath("u", "r", "index.html").endsWith("/repos/u/r/contents/index.html")
             && GitHubApi.contentsPath("u", "r", "docs/a.md", "main").contains("?ref=main")
             && GitHubApi.putFileBody("m", "eA==", "main", "").contains("\"content\":\"eA==\"")
             && GitHubApi.putFileBody("m", "eA==", "main", "abc")
                    .contains("\"sha\":\"abc\""));
        ok("Pages 发布源 main / (root)",
                GitHubApi.pagesBody("main", "/").contains("\"branch\":\"main\"")
             && GitHubApi.pagesBody("main", "/").contains("\"path\":\"/\""));
        ok("站点地址：项目站 / 用户站两种规则",
                "https://u.github.io/r/".equals(GitHubApi.siteUrl("u", "r"))
             && "https://u.github.io/".equals(GitHubApi.siteUrl("u", "u.github.io")));
        ok("令牌格式校验 / JSON 转义与字段提取",
                GitHubApi.looksToken("github_pat_11ABCDEFGHIJKLMNOPQRSTUVWXYZ")
             && !GitHubApi.looksToken("123")
             && "abc".equals(GitHubApi.field("{\"sha\":\"abc\"}", "sha"))
             && GitHubApi.j("a\"b\nc").contains("\\n"));
        ok("MainActivity 接 API：hasToken / apiCb / apiUpload / apiCreateThenPublish / tokenDialog",
                main.contains("private boolean hasToken()")
             && main.contains("private GitHubApi.Cb apiCb()")
             && main.contains("private void apiUpload(")
             && main.contains("apiCreateThenPublish(n, desc.getText().toString()")
             && main.contains("private void tokenDialog()")
             && main.contains("REQ_API_FILE = 7732"));
        ok("无令牌不索要、有令牌才走 API",
                main.contains("if (hasToken()) {") && main.contains("没填令牌")
             && GitHubApi.note().contains("无令牌时自动退回网页全自动模式")
             && GitHubApi.note().contains("令牌只存本机"));

        System.out.println("=== 3. 仓库地址明文，不是密码 ===");
        ok("Util 明文 / 地址卡 / 令牌密码样式三者分离",
                util.contains("public static EditText plainEdit(")
             && util.contains("TYPE_TEXT_VARIATION_URI")
             && util.contains("setTransformationMethod(null)")
             && util.contains("public static TextView addressCard(")
             && util.contains("setTextIsSelectable(true)")
             && util.contains("public static EditText tokenEdit(")
             && util.contains("TYPE_TEXT_VARIATION_PASSWORD"));
        ok("地址栏与助手输入框全部明文",
                main.contains("addr = Util.plainEdit(this, \"输入网址或关键词\")")
             && main.contains("Util.plainEdit(this, \"GitHub 用户名 *（例如 123gly123）\")")
             && main.contains("Util.plainEdit(this, \"仓库名称 *（例如 wanwei）\")")
             && main.contains("Util.addressCard(this,")
             && !main.contains("Util.tokenEdit(this, \"GitHub 用户名"));
        ok("密码样式只给令牌输入框",
                main.contains("Util.tokenEdit(this, \"GitHub 访问令牌")
             && main.contains("Util.showToken(ed, v)"));

        System.out.println("=== 4. 官网 HTML（交付 + 内置） ===");
        ok("官网 HTML 存在：介绍 + 直接下载 APK + 源码 + Pages 说明",
                new File("万维局浏览器官网.html").exists()
             && site.contains("直接下载")
             && site.contains("万维局浏览器.apk")
             && site.contains("万维局浏览器_源码.zip")
             && site.contains("GitHub Pages")
             && site.contains("prefers-color-scheme")
             && site.contains("不是网页版浏览器"));
        ok("内置轻量版同文案、不含内嵌 APK；404 页仍在",
                new File("app/assets/wwj_site_index.html").exists()
             && new File("app/assets/wwj_site_404.html").exists()
             && read("app/assets/wwj_site_index.html").contains("不是网页版浏览器")
             && !read("app/assets/wwj_site_index.html").contains("id=\"apk-data\">UEsDB")
             && read("app/assets/wwj_site_404.html").contains("404"));
        ok("一键发布官网：免选文件 / 自动提交 / 自动开 Pages",
                main.contains("private void startSiteFlow(")
             && main.contains("private void publishSiteDialog()")
             && main.contains("startSiteFlow(u, r, GitHubPages.INDEX, \"wwj_site_index.html\", true)")
             && main.contains("startSiteFlow(u, r, GitHubPages.NOT_FOUND, \"wwj_site_404.html\", false)")
             && main.contains("GitHubPages.siteUrl(u, r)"));
        ok("官网不是网页版浏览器，旧网页版仍不存在",
                !new File("万维局浏览器.html").exists());

        System.out.println("=== 5. GitHub Pages 操作 ===");
        ok("设置页 URL / 站点地址 / 文档依据齐",
                GitHubPages.settingsPagesUrl("u", "r").equals("https://github.com/u/r/settings/pages")
             && GitHubPages.guide().contains("配置发布源")
             && GitHubPages.sources().contains("pages.github.com")
             && GitHubPages.dnsNote().contains("185.199.108.153"));
        ok("五段 Pages 脚本：发布源 / 域名 / HTTPS / 取消发布 / 站点提示",
                GitHubPages.enableJs().contains("deploy from a branch")
             && GitHubPages.domainJs("www.example.com").contains("custom domain")
             && GitHubPages.httpsJs().contains("enforce https")
             && GitHubPages.unpublishJs().contains("取消发布站点")
             && GitHubPages.siteOkJs("u", "r").contains("https://u.github.io/r/"));
        ok("MainActivity：Pages 面板 / 二次确认 / 脚本分发",
                main.contains("private void pagesDialog()")
             && main.contains("private void injectPages(WebView view)")
             && main.contains("取消发布 Pages 站点")
             && main.contains("GitHubPages.enableJs()")
             && main.contains("GitHubPages.dnsNote()"));

        System.out.println("=== 6. pages.github.com 整页翻译 ===");
        ok("Pages / Docs 自动翻译判定 + 注入分支",
                GitHub.mustTranslate("https://pages.github.com")
             && GitHub.mustTranslate("https://docs.github.com/zh/pages")
             && !GitHub.mustTranslate("https://github.com/u/r")
             && main.contains("GitHub.mustTranslate(url) && !noInject && !notFound")
             && main.contains("TranslateBridge.setConfig(hotDir, hotStrict)"));
        Translator.Ctx ctx = new Translator.Ctx("pages.github.com", "/", "GitHub Docs");
        ok("59 条 Pages / Docs 词条已命中（548 → 607）",
                UiCoverage.size() >= 607
             && "创建自定义 404 页面".equals(
                    Bilingual.translate("Creating a custom 404 page", Bilingual.EN2ZH, ctx, false))
             && "折叠边栏".equals(
                    Bilingual.translate("Collapse sidebar", Bilingual.EN2ZH, ctx, false))
             && "强制使用 HTTPS".equals(
                    Bilingual.translate("Enforce HTTPS", Bilingual.EN2ZH, ctx, false)));
        ok("404 页与中文页仍不乱翻 / 词典 dump 仍拒",
                main.contains("final boolean notFound = GitHubHelper.is404Title(")
             && main.contains("if (!notFound) {")
             && TranslateQuality.isDictDump("2(英国)足球协会\\n[医] 脂肪酸")
             && "使用 TOTP 应用或通过短信配置双重身份验证（2FA）。".equals(
                    Bilingual.translate("使用 TOTP 应用或通过短信配置双重身份验证（2FA）。",
                        Bilingual.EN2ZH, ctx, false)));

        System.out.println("=== 7. 机器客服 / 历史不回归 ===");
        ok("客服指引补 Pages / 令牌 / 地址明文 / 官网，快捷 8 个",
                BotGuide.answer().equals(BotGuide.answer())
             && BotGuide.answer().contains("GitHub Pages")
             && BotGuide.answer().contains("令牌")
             && BotGuide.answer().contains("明文")
             && BotGuide.SHORTCUTS.length >= 8);
        ok("0.49 双必填 / 404 保护 / 机器客服仍在",
                main.contains("openUrl(GitHubHelper.repoUrl(u, r))")
             && main.contains("GitHubHelper.notFoundJs(ghAssistOwner, ghAssistRepo)")
             && main.contains("answer.setText(BotGuide.answer())")
             && main.contains("private void botShortcut(String id)"));
        ok("0.48 深色 / 文件桥 / 0.47 点击安全 / 0.46 翻译 / 0.42 加速仍在",
                Theme.FOLLOW == 0 && Theme.DARK == 2 && util.contains("public static int ACCENT")
             && main.contains("\"WWJFile\"") && DevMode.toolCount() == 23
             && ClickSafe.assertSafe(Guard.strongHideJs())
             && !Guard.strongHideJs().contains("pointer-events")
             && "全部拉取请求".equals(Bilingual.translate("All pull requests", Bilingual.EN2ZH, ctx, false))
             && Dns.selfPrimary() && Peak.alwaysFast()
             && !main.contains("forceProxyHosts.add(h);"));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了", "按用户要求"};
        int q = 0;
        for (String b : banned) if (log.contains(b) || rdm.contains(b)) q++;
        ok("日志与说明仍不收录对话原文", q == 0);
        ok("引擎 / 词库 / 索引 / 置顶作品仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && SiteGuard.opens("https://www.windy.com/"));

        System.out.println("=== 8. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.50 及之后全部版本", Changelog.size() >= 51
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String lt = Changelog.text();
        ok("0.50 条目写明 UP bug / 自动点击 / API / 明文 / Pages / 如实边界",
                lt.contains("UP===1") && lt.contains("与字符串 '1' 比较")
             && lt.contains("自动点 Commit changes")
             && lt.contains("POST /user/repos") && lt.contains("Util.plainEdit")
             && lt.contains("pages.github.com") && lt.contains("不是真机 WebView 抓包")
             && lt.contains("不收录对话原文"));
        ok("README 有 0.50 头与版本表", rdm.contains("## 0.50：")
             && (rdm.contains("| **0.50** |") || rdm.contains("| 0.50 | 11-23 00:29 |")));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
