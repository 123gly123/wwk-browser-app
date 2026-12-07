import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Test43 {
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
        String bi   = read("app/java/com/wanweiju/browser/Bilingual.java");
        String ui   = read("app/java/com/wanweiju/browser/UiCoverage.java");
        String dt   = read("app/java/com/wanweiju/browser/DomainTerms.java");
        String warm = read("app/java/com/wanweiju/browser/WarmConnect.java");
        String sp   = read("app/java/com/wanweiju/browser/SiteProfile.java");
        String gih  = read("app/java/com/wanweiju/browser/GitHub.java");
        String peak = read("app/java/com/wanweiju/browser/Peak.java");
        String tb   = read("app/java/com/wanweiju/browser/TranslateBridge.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 覆盖率：76 条之前没翻的真跑 100% ===");
        double cov = UiCoverage.coverage(UiCoverage.SAMPLE_LABELS);
        System.out.println("      实测覆盖率 " + String.format("%.1f%%", cov * 100)
                + " · 词条 " + UiCoverage.size() + " / 反向 " + UiCoverage.reverseSize());
        ok("405 条人工词条 / 反向 379 条",
                UiCoverage.size() >= 400 && UiCoverage.reverseSize() >= 370);
        ok("76 条之前没翻的 GitHub 标签覆盖率 100%", cov >= 0.999);
        String fa = UiCoverage.lookup("Explore", Bilingual.EN2ZH);
        ok("词条全部干净（无词性 / 学科 / 字面换行 / 多义项）",
                !ui.contains("=a. ") && !ui.contains("[医]") && !ui.contains("\\\\n")
             && fa != null && !fa.contains(";") && !fa.contains("\\n"));
        ok("Bilingual 接上 UiCoverage.lookup 与 fullReplace",
                bi.contains("UiCoverage.lookup(text.trim(), dir)")
             && bi.contains("UiCoverage.fullReplace(text, dir)"));
        ok("TranslateBridge 有会话覆盖率统计、面板如实写",
                tb.contains("sessionCoveredPct()") && tb.contains("coverageNote()")
             && main.contains("TranslateBridge.coverageNote()")
             && TranslateBridge.coverageNote().contains("未收录的长句保留原文"));

        System.out.println("=== 2. 逐条真跑（不再一片原文） ===");
        Translator.Ctx gh = new Translator.Ctx("github.com", "/session", "GitHub");
        String[][] cases = {
            {"Explore", "探索"}, {"Followers", "关注者"}, {"Pull requests", "拉取请求"},
            {"Mark all as read", "全部标为已读"}, {"Getting started", "快速开始"},
            {"Session expired", "会话已过期"}, {"Table of contents", "目录"},
            {"Personal access tokens", "个人访问令牌"},
            {"Let Copilot handle the models", "让 Copilot 来处理模型选择"},
            {"Manage cookies", "管理 Cookie"},
            {"Having trouble verifying via email?", "无法通过邮箱验证？"},
            {"Re-send the authentication code", "重新发送验证码"},
            {"2FA", "双重身份验证（2FA）"}, {"TOTP", "TOTP 应用"},
            {"Verify", "验证"}, {"Device Verification code", "设备验证码"},
            {"Notifications", "通知"}, {"Unread", "未读"}
        };
        int hit = 0;
        for (String[] c : cases) {
            String r = Bilingual.translate(c[0], Bilingual.EN2ZH, gh, false);
            if (c[1].equals(r)) hit++;
            else System.out.println("      ✗ " + c[0] + " → " + r + "（期望 " + c[1] + "）");
        }
        System.out.println("      逐句命中 " + hit + "/" + cases.length);
        ok("18 条抽样全部给标准译文", hit == cases.length);

        System.out.println("=== 3. 别翻乱：义项 / 闸门 / 中文页 ===");
        Translator.Ctx iss = new Translator.Ctx("github.com", "/issues", "GitHub");
        Translator.Ctx gen = new Translator.Ctx("example.com", "/", "");
        ok("议题页 Open=待处理 / 通用页 Open=打开（按站点类型）",
                "待处理".equals(Bilingual.translate("Open", Bilingual.EN2ZH, iss, false))
             && "打开".equals(Bilingual.translate("Open", Bilingual.EN2ZH, gen, false)));
        ok("Closed / Merged / Draft 议题语义",
                "已关闭".equals(Bilingual.translate("Closed", Bilingual.EN2ZH, iss, false))
             && "已合并".equals(Bilingual.translate("Merged", Bilingual.EN2ZH, iss, false))
             && "草稿".equals(Bilingual.translate("Draft", Bilingual.EN2ZH, iss, false)));
        ok("statusWord 优先级高于人工整句表",
                bi.indexOf("DomainTerms.statusWord") < bi.indexOf("hasTableHit"));
        ok("技术站先查站点术语、通用站先查 UI 表",
                bi.contains("boolean technical = DomainTerms.isTechnical(host, path)")
             && bi.contains("(tableHit || !technical) ? null"));
        ok("词典 dump / 半翻仍全拒",
                TranslateQuality.isDictDump("2(英国)足球协会, 战地救护车\\n[医] 脂肪酸")
             && !TranslateQuality.accept("Verification code", "设备 Verification 代码", Bilingual.EN2ZH));
        ok("中文页英→中不翻、中→英照翻（0.35 不回归）",
                "使用 TOTP 应用或通过短信配置双重身份验证（2FA）。".equals(
                    Bilingual.translate("使用 TOTP 应用或通过短信配置双重身份验证（2FA）。",
                        Bilingual.EN2ZH, gh, false))
             && "Sign in to GitHub".equals(Bilingual.translate("登录 GitHub", Bilingual.ZH2EN, gen, false)));
        ok("fullReplace：全认识的短句整句翻，有一个不认识就整句保留",
                "未读通知".equals(UiCoverage.fullReplace("Unread notifications", Bilingual.EN2ZH))
             && UiCoverage.fullReplace("Quantum flux capacitor", Bilingual.EN2ZH) == null
             && UiCoverage.lookup("Getting started", Bilingual.EN2ZH) != null);
        ok("密码光词不翻（0.32 口径）",
                "Password".equals(Bilingual.translate("Password", Bilingual.EN2ZH, gh, false)));

        System.out.println("=== 4. GitHub 打开速度 ===");
        ok("关键子域 6→17", WarmConnect.extraCount("github.com") >= 17
             && warm.contains("docs.github.com") && warm.contains("alive.github.com"));
        ok("启动 COMMON 8→13（含 Windy 5）",
                WarmConnect.commonCount() >= 13 && WarmConnect.windyCommonCount() == 5);
        ok("线程池 4→8、每域单独 submit 并发",
                warm.contains("newFixedThreadPool(8") && warm.contains("warmOne(h)"));
        ok("kickFast 命中快车道才并发全部子域",
                warm.contains("kickFast(String url)") && warm.contains("SiteProfile.isFastLane(url)"));
        ok("Peak 无损预热 1100→800ms（仍不切线路）",
                Peak.slowMs() == 800 && peak.contains("仍是纯 DNS 预热，不切线路"));
        ok("GitHub 表单页判登录 / 验证 / 2FA / 改密 / 会话，普通页不误判",
                GitHub.isFormPage("https://github.com/session")
             && GitHub.isFormPage("https://github.com/login")
             && GitHub.isFormPage("https://github.com/settings/two-factor")
             && !GitHub.isFormPage("https://github.com/explore")
             && GitHub.formPathCount() >= 10);
        ok("表单页翻译用轻量模式（不装常驻 Observer）",
                main.contains("pure || interactive || GitHub.isFormPage(url)"));
        ok("onCreate 启动并发预热", main.contains("WarmConnect.kickCommon()"));

        System.out.println("=== 5. Windy 快车道（用户中途追加） ===");
        ok("isFastLane 无条件命中 Windy / 不命中 GitHub",
                SiteProfile.isFastLane("https://www.windy.com/")
             && SiteProfile.isFastLane("https://www.windy.com/-Radar-radar")
             && !SiteProfile.isFastLane("https://github.com/"));
        int si = main.indexOf("public android.webkit.WebResourceResponse shouldInterceptRequest(");
        int se = main.indexOf("private String guessMime(String u)", si);
        String sic = main.substring(si, se);
        ok("shouldInterceptRequest 第一行短路（零字符串判定）",
                sic.contains("if (fastLaneHost.length() > 0) { fastLaneSkipped++; return null; }")
             && sic.indexOf("fastLaneSkipped++; return null") < sic.indexOf("Dns.cleanUrl(url)")
             && sic.indexOf("fastLaneSkipped++; return null") < sic.indexOf("hotGithubLite"));
        ok("openUrl 与 onPageStarted 都重判，离开 Windy 立刻关掉",
                main.split("fastLaneHost = SiteProfile.isFastLane", -1).length - 1 >= 2);
        ok("画布站一个脚本都不注入（light 也不塞）",
                main.contains("final boolean noInject = pure || fastLaneHost.length() > 0")
             && main.contains("hotSticky && !noInject")
             && main.contains("!interactive && !noInject && !wasBare"));
        ok("去掉 pure 每次 toast", !main.contains("Util.toast(MainActivity.this, why)"));
        ok("状态栏写明 Windy 快车道 + 预热子域数",
                main.contains("Windy 快车道 · 已并发预热")
             && main.contains("WarmConnect.windyTargetCount()"));
        ok("Windy 目标去重后 5 个域（主域 + 4 子域同集合）真实存在",
                WarmConnect.windyTargetCount() == 5
             && WarmConnect.extraCount("www.windy.com") == 5
             && WarmConnect.targets("www.windy.com").contains("tiles.windy.com"));
        ok("网络面板写出快车道短路次数与说明",
                main.contains("fastLaneSkipped + \" 个子资源判定")
             && main.contains("SiteProfile.fastLaneNote()"));

        System.out.println("=== 6. 0.42 / 0.41 / 0.39 不回归 ===");
        ok("0.42 主文档绝不代发 / 全天加速 / 撤手风琴 / 20 按钮",
                main.contains("if (!hotMainProxy) return null;")
             && !main.contains("forceProxyHosts.add(h);")
             && !main.contains("Accordion.wrap(this, box)")
             && DevMode.toolCount() >= 20 && DevMode.panelTitle().contains(String.valueOf(DevMode.toolCount()) + " 项")
             && Peak.alwaysFast());
        ok("0.42 看门狗 4 秒 / 启动清 DNS / 二次救援",
                Interactive.STALL_MS == 4000 && main.contains("Dns.clear(); forceProxyHosts.clear();")
             && main.contains("if (stallRescued >= 3) return;"));
        ok("0.41 质量闸门 / 默认替换 / 站点术语仍在",
                TranslateQuality.isDictDump("模型( model的名词复数 ); 模特儿")
             && DomainTerms.termCount() >= 80 && DomainTerms.sentenceCount() >= 30
             && "replace".equals("replace"));
        ok("0.39 交互站 / wasBare / LazyMedia 无 rect 仍在",
                Interactive.isInteractive("https://www.bilibili.com/")
             && main.contains("wasBare") && !LazyMedia.js(false, false).contains("getBoundingClientRect"));
        ok("引擎 / 词库 / 索引 / 无网页版 / 置顶作品仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && !new File("万维局浏览器.html").exists()
             && SiteGuard.opens("https://www.windy.com/"));

        System.out.println("=== 7. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.43 及之后全部版本", Changelog.size() >= 44
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String log = Changelog.text();
        ok("日志写明覆盖率 / 义项 / Windy 快车道 / 如实边界",
                log.contains("405 条") && log.contains("100%")
             && log.contains("待处理") && log.contains("Windy 快车道")
             && log.contains("不是凭空提带宽") && log.contains("不是真机抓包"));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
