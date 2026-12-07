import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Test46 {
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
        String dns  = read("app/java/com/wanweiju/browser/Dns.java");
        String wt   = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String bi   = read("app/java/com/wanweiju/browser/Bilingual.java");
        String ui   = read("app/java/com/wanweiju/browser/UiCoverage.java");
        String log  = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm  = read("README.md");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 自研 DNS 默认开 + 解析池修复 ===");
        ok("默认主路径仍为自研 DNS（Prefs / Dns 双默认）",
                Dns.selfPrimary() && read("app/java/com/wanweiju/browser/Prefs.java")
                    .contains("getBoolean(\"selfDns\", true)"));
        ok("主解析池 10 线程 + 独立 2 线程预热池",
                dns.contains("newFixedThreadPool(10") && dns.contains("PREHEAT_POOL")
             && dns.contains("newFixedThreadPool(2"));
        ok("preheat 走 preheatLite，不再触发 selfRace",
                dns.contains("public static void preheat(final String urlOrHost) {")
             && dns.contains("preheatLite(urlOrHost);")
             && dns.contains("PREHEAT_POOL.submit"));
        ok("预热只发单上游、成功才写缓存、失败绝不写负缓存",
                dns.contains("dohTask(h, UPS[0])") && dns.contains("if (a != null && !a.ips.isEmpty()) {")
             && dns.contains("// 空结果：什么都不写"));
        ok("selfRace 只在有 IP 时写缓存（负缓存禁用）",
                dns.contains("if (!r.ips.isEmpty()) {") && dns.contains("失败结果**不写缓存**")
             && Dns.negativeCacheDisabled());
        ok("网络面板与说明写清职责边界",
                Dns.note().contains("默认开") && Dns.note().contains("主文档永远交还 WebView 直连")
             && Dns.poolStats().contains("预热独立池") && main.contains("Dns.poolStats()"));
        System.out.println("      " + Dns.poolStats());

        System.out.println("=== 2. GitHub 失败呈现：不再全屏遮盖 ===");
        ok("showError 对 GitHub 分流到轻量卡",
                main.contains("if (GithubGuard.isGithub(url)) { showGithubError(url, code, desc); return; }"));
        int s0 = main.indexOf("private void showGithubError");
        String cardBody = s0 > 0 ? main.substring(s0, Math.min(main.length(), s0 + 7000)) : "";
        ok("轻量卡是 WRAP_CONTENT + Gravity.BOTTOM，不是 MATCH_PARENT 全屏",
                main.contains("new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM)")
             && main.contains("页面仍可见可滑")
             && s0 > 0 && !cardBody.contains("new FrameLayout.LayoutParams(-1, -1)"));
        ok("诊断放后台线程，不卡 UI",
                main.contains("\"wwj-gh-diag\").start()") && main.contains("ui(new Runnable()"));
        ok("卡片四个出口齐",
                main.contains("\"重试\"") && main.contains("\"改试 www\"")
             && main.contains("\"用系统浏览器打开\"") && main.contains("\"撤掉提示，继续看页面\""));
        int a0 = main.indexOf("GithubGuard.isGithub(target) && !ghAltTried");
        String altBody = a0 > 0 ? main.substring(a0, Math.min(main.length(), a0 + 1600)) : "";
        ok("裸域只自动试一次 www，带预算、不 reload / stop / 代发名单",
                main.contains("ghAltTried") && main.contains("!ghAltTried")
             && main.contains("GithubGuard.altUrl(target)")
             && a0 > 0 && !altBody.contains("reload()") && !altBody.contains(".stop()")
             && !altBody.contains("forceProxyHosts.add"));

        System.out.println("=== 3. GithubGuard 真诊断 ===");
        ok("isGithub 认主域与资源域，不认别的站",
                GithubGuard.isGithub("https://github.com/notifications")
             && GithubGuard.isGithub("https://avatars.githubusercontent.com/u/1")
             && !GithubGuard.isGithub("https://www.baidu.com/"));
        ok("www 备选只给裸域，已是 www 不再给",
                "https://www.github.com/notifications".equals(
                    GithubGuard.altUrl("https://github.com/notifications"))
             && GithubGuard.altUrl("https://www.github.com/x") == null);
        ok("失败阶段四分类，不把连接问题甩给 DNS",
                GithubGuard.stage(-2, "net::ERR_NAME_NOT_RESOLVED").contains("解析阶段")
             && GithubGuard.stage(-6, "net::ERR_CONNECTION_ABORTED").contains("连接阶段")
             && GithubGuard.stage(-8, "net::ERR_CONNECTION_TIMED_OUT").contains("超时")
             && GithubGuard.stage(-11, "SSL handshake failed").contains("TLS"));
        ok("DoH 只读诊断不联网、不判死域名",
                GithubGuard.dohIps("github.com").contains("失败结果不缓存"));
        ok("说明写明真实域名 / 不编镜像",
                GithubGuard.note().contains("www.github.com") && GithubGuard.note().contains("不编造镜像"));

        System.out.println("=== 4. 抽屉导航 16 个条目真跑 ===");
        Translator.Ctx gh = new Translator.Ctx("github.com", "/notifications", "GitHub");
        String[][] w = {
            {"Home", "首页"}, {"Feed", "动态"}, {"All issues", "全部议题"},
            {"All pull requests", "全部拉取请求"}, {"All repositories", "全部仓库"},
            {"Projects", "项目"}, {"Discussions", "讨论"}, {"Codespaces", "云端代码空间"},
            {"Copilot", "编程助手 Copilot"}, {"Explore", "探索"},
            {"Marketplace", "应用市场"}, {"MCP registry", "MCP 注册中心"},
            {"Top repositories", "常用仓库"}, {"Inbox", "收件箱"},
            {"Starred", "已加星标"}, {"Saved", "已保存"}
        };
        int hit = 0;
        for (String[] c : w) {
            String r = Bilingual.translate(c[0], Bilingual.EN2ZH, gh, false);
            if (c[1].equals(r)) hit++;
            else System.out.println("      ✗ " + c[0] + " → " + r + "（期望 " + c[1] + "）");
        }
        System.out.println("      命中 " + hit + "/" + w.length);
        ok("16 条导航逐字一致", hit == w.length);
        ok("用户名 / 仓库名仍保护不翻",
                Translator.isProtected("123gly123/wanwei")
             && "123gly123/wanwei".equals(Bilingual.translate("123gly123/wanwei", Bilingual.EN2ZH, gh, false)));
        System.out.println("      词条 " + UiCoverage.size() + " 条 / 反向 " + UiCoverage.reverseSize());
        ok("词条 520 → 548 以上 / 76 条旧标签仍 100%",
                UiCoverage.size() >= 548 && UiCoverage.reverseSize() >= 513
             && UiCoverage.coverage(UiCoverage.SAMPLE_LABELS) >= 0.999);
        ok("术语表返回原文时不再挡词条表",
                bi.contains("if (dt != null && dt.equals(text.trim())) dt = null;"));
        String clickJs = "document.addEventListener('click',function(e){";
        int c0 = wt.indexOf(clickJs);
        String clickBody = c0 > 0 ? wt.substring(c0, Math.min(wt.length(), c0 + 300)) : "";
        ok("真人点击补翻一次：无常驻轮询、不改事件默认行为",
                c0 > 0 && clickBody.contains("if(e.isTrusted)rescanSoon();")
             && !clickBody.contains("preventDefault") && !clickBody.contains("setInterval")
             && !wt.contains("setInterval")
             && WebTranslate.js("replace", true, false).contains("isTrusted)rescanSoon()"));
        ok("SKIP 收窄：移除会误伤侧栏的宽泛 class 选择器",
                !WebTranslate.SKIP_SELECTORS.contains("[class*=token]")
             && !WebTranslate.SKIP_SELECTORS.contains("[class*=sha]"));

        System.out.println("=== 5. 不乱翻底线 + 日志口径不回归 ===");
        ok("词典 dump / 逐词拼接 / 半翻仍全拒",
                TranslateQuality.isDictDump("2(英国)足球协会\\n[医] 脂肪酸")
             && !TranslateQuality.accept("Verification code", "设备 Verification 代码", Bilingual.EN2ZH));
        ok("中文页英→中不翻、中→英照翻",
                "使用 TOTP 应用或通过短信配置双重身份验证（2FA）。".equals(
                    Bilingual.translate("使用 TOTP 应用或通过短信配置双重身份验证（2FA）。",
                        Bilingual.EN2ZH, gh, false))
             && "Sign in to GitHub".equals(Bilingual.translate("登录 GitHub", Bilingual.ZH2EN, gh, false)));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了"};
        int leak = 0;
        for (String b : banned) if (log.contains(b) || rdm.contains(b)) leak++;
        ok("0.45 立的规矩守住：日志与说明仍不收录对话原文", leak == 0);
        ok("0.44 按站点规则 / 0.43 Windy 快车道 / 0.42 全天加速仍在",
                new File("app/java/com/wanweiju/browser/PerSiteRules.java").exists()
             && PerSiteRules.isApk("https://x.com/a.apk?x=1", null, null)
             && SiteProfile.isFastLane("https://www.windy.com/")
             && main.contains("if (!hotMainProxy) return null;")
             && !main.contains("forceProxyHosts.add(h);")
             && Peak.alwaysFast() && DevMode.toolCount() >= 20);
        ok("引擎 / 词库 / 索引 / 无网页版 / 置顶作品仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && !new File("万维局浏览器.html").exists()
             && SiteGuard.opens("https://www.windy.com/"));

        System.out.println("=== 6. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.46 及之后全部版本", Changelog.size() >= 47
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String lt = Changelog.text();
        ok("0.46 条目写明池修复 / 贴底卡 / 真诊断 / 词条 / 如实边界",
                lt.contains("独立 2 线程预热池") && lt.contains("贴底轻量诊断卡")
             && lt.contains("不把连接被掐断甩锅给 DNS") && lt.contains("548")
             && lt.contains("不是真机抓包") && lt.contains("不收录对话原文"));
        ok("README 有 0.46 头与版本表", rdm.contains("## 0.46：")
             && (rdm.contains("| **0.46** |") || rdm.contains("| 0.46 | 11-22 18:18 |")));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
