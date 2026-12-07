import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** 0.53：版本号与更新日志对齐 + 实际网页英文覆盖扩充。真跑。 */
public class Test61 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static final Translator.Ctx GH = new Translator.Ctx("github.com", "/", "GitHub");
    static final Translator.Ctx GEN = new Translator.Ctx("example.com", "/", "Example");

    /** 译出来了：与原文不同 + 含汉字 */
    static boolean zh(String src, Translator.Ctx ctx) {
        String r = Bilingual.translate(src, Bilingual.EN2ZH, ctx);
        if (r == null || r.equals(src)) return false;
        return r.codePoints().anyMatch(c -> c >= 0x4E00 && c <= 0x9FFF);
    }
    static boolean same(String src, Translator.Ctx ctx) {
        String r = Bilingual.translate(src, Bilingual.EN2ZH, ctx);
        return r == null || r.equals(src);
    }

    /** 用户这次贴的实际网页里的英文（GitHub 首页 / 仓库卡片 / 通用站点） */
    static final String[] WEB = {
        "Change is constant. GitHub keeps you ahead.",
        "Repository hosting, code review, and collaboration",
        "AI coding agent for tasks, projects, and automated work",
        "CI/CD and automation",
        "Quality analysis, fixes, and enforcement",
        "Vulnerability detection and response",
        "Secret scanning and leak prevention",
        "Cloud development environments",
        "public and open source repositories",
        "800M public and open source repositories",
        "90% of the Fortune 100 uses GitHub",
        "175 new stars this week",
        "1795 new stars this week",
        "A library for efficient similarity search and clustering of dense vectors.",
        "web development for the rest of us",
        "Robust Speech Recognition via Large-Scale Weak Supervision",
        "The AI Compute Platform for frontier teams.",
        "GitHub's official command line tool",
        "A curated list of Rust code and resources.",
        "Define and run multi-container applications with Docker",
        "The most popular, free and open-source Tailwind CSS component library",
        "Every project adds something new to the community.",
        "Every project adds something new to the community. Explore what developers are building across GitHub, then create an account and contribute your own.",
        "View on GitHub", "Star on GitHub", "Fork on GitHub",
        "All rights reserved", "Privacy policy", "Terms of service",
        "Report issue", "Edit this page", "Was this helpful?",
        "Search documentation", "Select language", "Try again",
        "Already have an account?", "Forgot your password?",
        "Please enable JavaScript to continue.",
        "We're sorry but disk-vue doesn't work properly without JavaScript enabled. Please enable it to continue."
    };

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本号与更新日志对齐 ===");
        // 0.54 校准：版本逐版递增，改成通用一致性检查（不再写死 0.53 / 53）
        String mf = read("app/AndroidManifest.xml");
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        java.util.regex.Matcher vm2 = java.util.regex.Pattern
                .compile("versionName=\"([\\d.]+)\"").matcher(mf);
        String vn = vm2.find() ? vm2.group(1) : "";
        ok("Manifest 版本码与名称一致", !vc.isEmpty() && vn.contains(".")
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("Changelog.CURRENT 与 LOG 最后一条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("recent(1) 显示最新版本", Changelog.recent(1).contains("v" + Changelog.CURRENT));
        ok("更新日志全文含 0.53 历史条目", Changelog.text().contains("v0.53"));
        ok("更新日志不收录对话原文", !Changelog.text().contains("怎么没有")
                && !Changelog.text().contains("翻译怎么那么少"));
        ok("日志版数 >= 53", Changelog.size() >= 53);

        System.out.println("\n=== 2. 词条规模 ===");
        ok("UI 词条扩充后不少于 658 条", UiCoverage.size() >= 658);
        ok("反向词条 >=620", UiCoverage.reverseSize() >= 620);
        ok("note 写明模板", UiCoverage.note().contains("动态数字模板 4 组"));
        ok("既有 SAMPLE_LABELS 仍 100%", UiCoverage.coverage(UiCoverage.SAMPLE_LABELS) == 1.0);

        System.out.println("\n=== 3. 实际网页英文逐句真跑 ===");
        int hit = 0;
        for (String s : WEB) {
            boolean v = zh(s, GH) || zh(s, GEN);
            if (v) hit++;
            else System.out.println("    （未命中）" + s);
        }
        ok("实际网页样本 " + WEB.length + " 句全部译出（命中 " + hit + "）", hit == WEB.length);
        ok("覆盖率 = 100%", hit == WEB.length);

        System.out.println("\n=== 4. 动态数字模板 ===");
        ok("175 new stars this week", Bilingual.translate("175 new stars this week", Bilingual.EN2ZH, GH).contains("175"));
        ok("1795 new stars this week", Bilingual.translate("1795 new stars this week", Bilingual.EN2ZH, GH).contains("1795"));
        ok("37 new stars last week", Bilingual.translate("37 new stars last week", Bilingual.EN2ZH, GH).contains("上周"));
        ok("249 stars → N 个星标", Bilingual.translate("249 stars", Bilingual.EN2ZH, GH).contains("249"));
        ok("90% of the Fortune 100 uses GitHub", Bilingual.translate("90% of the Fortune 100 uses GitHub", Bilingual.EN2ZH, GH).contains("90%"));
        ok("800M public and open source repositories", Bilingual.translate("800M public and open source repositories", Bilingual.EN2ZH, GH).contains("8 亿"));
        ok("patternLookup 直接可测", UiCoverage.patternLookup("102 new stars this week", Bilingual.EN2ZH).contains("102"));
        ok("模板不误伤普通句子", UiCoverage.patternLookup("Hello world", Bilingual.EN2ZH) == null);

        System.out.println("\n=== 5. 不乱翻底线（一条没松）===");
        ok("中文页英→中保留原文", same("GitHub Pages 将任何 GitHub 仓库转换为实时网站，无需单独托管。", GEN));
        ok("中→英仍照常翻", Bilingual.translate("创建仓库", Bilingual.ZH2EN, GEN).toLowerCase().contains("create"));
        // 0.107 有意变更：人工校对表里的**界面标签** Password=密码 照翻；
        // 真正要挡的是用户输入的凭据值 / 随机密钥串（下一行仍不翻）。
        ok("界面标签 Password 翻成密码（0.107）",
           "密码".equals(Bilingual.translate("Password", Bilingual.EN2ZH, GH).trim()));
        ok("裸凭据词 token 仍不翻", same("token", GH));
        ok("令牌不翻", same("ghp_AbCdEf1234567890xyz", GH));
        ok("仓库名保留原文", same("facebookresearch / faiss", GH));
        ok("未收录长句不硬翻", same("Quantum flux capacitor, Sign in.", GEN));
        ok("词典 dump 不进译文", !Bilingual.translate("Model", Bilingual.EN2ZH, GH).contains("模特"));
        ok("半翻被拒", same("设备 Verification 代码", GEN));
        ok("议题页 Open 仍是待处理",
                Bilingual.translate("Open", Bilingual.EN2ZH,
                        new Translator.Ctx("github.com", "/owner/repo/issues", "Issues")).contains("待处理"));

        System.out.println("\n=== 6. 源码结构 ===");
        String ui = read("app/java/com/wanweiju/browser/UiCoverage.java");
        String bi = read("app/java/com/wanweiju/browser/Bilingual.java");
        String cl = read("app/java/com/wanweiju/browser/Changelog.java");
        ok("UiCoverage 有 patternLookup", ui.contains("public static String patternLookup(String text, int dir)"));
        ok("Bilingual 接入模板", bi.contains("UiCoverage.patternLookup(text.trim(), dir)"));
        ok("模板只在精确表未命中时跑", bi.indexOf("if (ui == null) ui = UiCoverage.patternLookup") > bi.indexOf("String ui = UiCoverage.lookup"));
        ok("0.53 日志条目是中性技术记录", cl.contains("㉓ 版本号与更新日志对齐") && !cl.contains("怎么没有"));
        ok("未放宽全词命中上限", ui.contains("words > 12") && ui.contains("content > 8"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
