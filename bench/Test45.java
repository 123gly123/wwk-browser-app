import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Test45 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String bi  = read("app/java/com/wanweiju/browser/Bilingual.java");
        String ui  = read("app/java/com/wanweiju/browser/UiCoverage.java");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String man = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 更新日志不再收录对话原文 ===");
        String[] banned = {
            "用户原话", "用户三句", "用户四句", "用户这一轮", "用户澄清", "用户截图",
            "用户中途追加", "用户问「", "用户当时原话", "按用户要求", "按用户本轮要求",
            "怎么不动了", "叽里咕噜", "你是不是有病", "做得跟屎一样", "个屁",
            "千万不要返回之前的", "狂点八次", "口风琴", "喂，", "哎呀", "哎，"
        };
        int leak = 0;
        for (String b : banned) {
            if (log.contains(b) || rdm.contains(b)) { leak++; System.out.println("      残留: " + b); }
        }
        ok("Changelog + README 里 20 类口语引用/转述全部清零", leak == 0);
        ok("保留的「用户」只剩功能术语（@用户名 / 用户名密码标签）",
                !log.contains("用户主动") && !log.contains("用户点")
             && !log.contains("用户数据") && !log.contains("用户自填"));
        ok("README 引用块里不再有「> 用户：」", !rdm.contains("> 用户：")
             && !rdm.contains("> 诉求："));
        ok("改用中性功能描述（做了什么 + 为什么）",
                log.contains("本版目标") && log.contains("现象：")
             && log.contains("更新日志从此只记录版本改动与技术原因"));

        System.out.println("=== 2. 词条补齐：405 → 520 ===");
        System.out.println("      实测 UiCoverage " + UiCoverage.size() + " 条 / 反向 " + UiCoverage.reverseSize());
        ok("词条 ≥ 520 / 反向 ≥ 487", UiCoverage.size() >= 520 && UiCoverage.reverseSize() >= 487);
        ok("76 条旧标签覆盖率仍 100%", UiCoverage.coverage(UiCoverage.SAMPLE_LABELS) >= 0.999);
        ok("新增长整句 / 分段工具在代码里",
                ui.contains("splitKeep(String text)") && ui.contains("w(\"Sign in to GitHub to continue.\"")
             && bi.contains("translateBySegments"));
        ok("fullReplace 上限放宽但所有实词命中的硬条件仍在",
                ui.contains("s.length() > 100") && ui.contains("words > 12 || content > 8")
             && ui.contains("if (zh == null) return null"));
        ok("含逗号多短语让位分段，避免中英标点混排",
                ui.contains("交给 Bilingual 的分段翻译"));

        System.out.println("=== 3. 44 条此前翻不出的抽样，真跑全给译文 ===");
        Translator.Ctx gh = new Translator.Ctx("github.com", "/", "GitHub");
        String[] more = {
            "Add file", "Create new file", "Go to file", "Copy permalink", "Download ZIP",
            "Clone with HTTPS", "Compare changes", "Create pull request", "Files changed",
            "Review changes", "Delete branch", "Protected branch", "Branch protection rule",
            "Workflow runs", "Draft release", "Latest release", "This branch is up to date",
            "Sync fork", "Resolve conflicts", "No commits yet", "Nothing to show",
            "Before you begin", "For more information", "See the documentation", "By default",
            "Unauthorized", "Forbidden", "Service unavailable", "Rate limit exceeded",
            "API rate limit exceeded", "We couldn't load this page", "Check your connection",
            "No items to display", "You're all caught up", "Commit changes", "Raw", "Permalink",
            "Sign in to GitHub to continue.",
            "You don't have permission to push to this repository.",
            "Create a new branch for this commit and start a pull request.",
            "Your session has expired. Please sign in again.",
            "All checks have passed on this pull request.",
            "This conversation has been locked and limited to collaborators.",
            "There is nothing to compare between these two branches."
        };
        int hit = 0;
        for (String s : more) {
            String r = Bilingual.translate(s, Bilingual.EN2ZH, gh, false);
            if (!r.equals(s) && TranslateQuality.hanRatio(r) > 0.3) hit++;
            else System.out.println("      ✗ " + s + " → " + r);
        }
        System.out.println("      命中 " + hit + "/" + more.length);
        ok("44 条全部给出中文译文", hit == more.length);

        System.out.println("=== 4. 分段：全段可信才拼回，半句不认识就整句保留 ===");
        String[][] segs = {
            {"Sign in, or create a free account.", "登录，或创建免费账户。"},
            {"Explore, Marketplace, Repositories.", "探索，应用市场，仓库。"},
            {"Verify, Re-send the authentication code, Return to sign in.", "验证，重新发送验证码，返回登录。"},
            {"About, Terms, Privacy, Docs.", "关于，条款，隐私，文档。"}
        };
        int sh = 0;
        for (String[] c : segs) {
            String r = Bilingual.translate(c[0], Bilingual.EN2ZH, gh, false);
            if (c[1].equals(r)) sh++;
            else System.out.println("      ✗ " + c[0] + " → " + r + "（期望 " + c[1] + "）");
        }
        ok("4 组分段逐字一致（中文标点、无空格）", sh == segs.length);
        ok("有一段不认识 → 整句保留原文，绝不半英半中",
                "Quantum flux capacitor, Sign in.".equals(
                    Bilingual.translate("Quantum flux capacitor, Sign in.", Bilingual.EN2ZH, gh, false)));
        ok("分段真 bug ① isProtected 对剥掉句点后的正文判",
                bi.contains("if (Translator.isProtected(core)) return null;")
             && !bi.contains("if (Translator.isProtected(seg)) return null;"));
        ok("分段真 bug ② 拼回不跑整句 isDictDump（中文逗号不误杀）",
                bi.contains("isDictDump 会把中文逗号")
             && bi.contains("TranslateQuality.hanRatio(out) < 0.5")
             && !bi.contains("if (!TranslateQuality.accept(text, out, EN2ZH)) return null;"));
        int s0 = bi.indexOf("private static String translateBySegments");
        int s1 = bi.indexOf("public static boolean hasTableHit", s0);
        String segBody = bi.substring(s0, s1 > s0 ? s1 : s0 + 2000);
        ok("分段只走只读查表，不调 Translator / 不联网",
                s0 > 0 && bi.indexOf("translateBySegments(text.trim()") > 0
             && bi.indexOf("translateBySegments(text.trim()")
                < bi.indexOf("String r = translateRaw")
             && !segBody.contains("Translator.translate(")
             && !segBody.contains("Net.")
             && segBody.contains("UiCoverage.lookup")
             && segBody.contains("DomainTerms.lookup"));

        System.out.println("=== 5. 「别翻得乱七八糟」一条没松 ===");
        Translator.Ctx iss = new Translator.Ctx("github.com", "/issues", "GitHub");
        Translator.Ctx gen = new Translator.Ctx("example.com", "/", "");
        ok("议题页 Open=待处理 / 通用页 Open=打开",
                "待处理".equals(Bilingual.translate("Open", Bilingual.EN2ZH, iss, false))
             && "打开".equals(Bilingual.translate("Open", Bilingual.EN2ZH, gen, false)));
        ok("词典 dump / 逐词拼接 / 半翻仍全拒",
                TranslateQuality.isDictDump("2(英国)足球协会\\n[医] 脂肪酸")
             && !TranslateQuality.accept("Verification code", "设备 Verification 代码", Bilingual.EN2ZH));
        ok("中文页英→中不翻、中→英照翻",
                "使用 TOTP 应用或通过短信配置双重身份验证（2FA）。".equals(
                    Bilingual.translate("使用 TOTP 应用或通过短信配置双重身份验证（2FA）。",
                        Bilingual.EN2ZH, gh, false))
             && "Sign in to GitHub".equals(Bilingual.translate("登录 GitHub", Bilingual.ZH2EN, gen, false)));
        ok("密码光词不翻、代码/名字/令牌不翻",
                "Password".equals(Bilingual.translate("Password", Bilingual.EN2ZH, gh, false))
             && Translator.isProtected("ghp_abcdefghijklmnop"));
        ok("fullReplace 一个实词不认识就整句保留",
                UiCoverage.fullReplace("Quantum flux capacitor", Bilingual.EN2ZH) == null);

        System.out.println("=== 6. 0.44 / 0.43 / 0.42 不回归 ===");
        ok("0.44 按站点规则（禁 APK / 禁弹窗）仍在",
                new File("app/java/com/wanweiju/browser/PerSiteRules.java").exists()
             && PerSiteRules.isApk("https://x.com/a.apk?x=1", null, null)
             && main.contains("当前网页规则（禁 APK 下载 / 禁弹跳转）"));
        ok("0.43 Windy 快车道 / 17 子域 / 800ms 预热",
                SiteProfile.isFastLane("https://www.windy.com/")
             && main.contains("if (fastLaneHost.length() > 0) { fastLaneSkipped++; return null; }")
             && WarmConnect.extraCount("github.com") >= 17 && Peak.slowMs() == 800);
        ok("0.42 全天加速 / 主文档绝不代发 / 撤手风琴 / 20 按钮",
                main.contains("if (!hotMainProxy) return null;")
             && !main.contains("forceProxyHosts.add(h);")
             && !main.contains("Accordion.wrap(this, box)")
             && DevMode.toolCount() >= 20 && Peak.alwaysFast());
        ok("引擎 / 词库 / 索引 / 无网页版 / 置顶作品仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && !new File("万维局浏览器.html").exists()
             && SiteGuard.opens("https://www.windy.com/"));

        System.out.println("=== 7. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.45 及之后全部版本", Changelog.size() >= 46
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String lt = Changelog.text();
        ok("0.45 条目写明日志去原文 / 520 条 / 分段 / 如实边界",
                lt.contains("更新日志去掉对话原文") && lt.contains("520")
             && lt.contains("任一段翻不出就整句保留原文")
             && lt.contains("不是神经机器翻译") && lt.contains("不是真机抓包"));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
