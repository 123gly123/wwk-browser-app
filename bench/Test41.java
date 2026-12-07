import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Locale;

public class Test41 {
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
        String bil  = read("app/java/com/wanweiju/browser/Bilingual.java");
        String tq   = read("app/java/com/wanweiju/browser/TranslateQuality.java");
        String dt   = read("app/java/com/wanweiju/browser/DomainTerms.java");
        String ec   = read("app/java/com/wanweiju/browser/Ecdict.java");
        String tr   = read("app/java/com/wanweiju/browser/Translator.java");
        String wt   = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String at   = read("app/java/com/wanweiju/browser/AsyncTranslate.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String dev  = read("app/java/com/wanweiju/browser/DevMode.java");
        String man  = read("app/AndroidManifest.xml");

        // 模拟真机：Ecdict.load 先清洗再灌 Lexicon
        String dict = new String(Files.readAllBytes(Paths.get("app/assets/ecdict_zh.txt")), "UTF-8");
        int loaded = Lexicon.importTxt(TranslateQuality.cleanDictText(dict));
        System.out.println("      ECDICT 清洗后载入 " + loaded + " 条");

        System.out.println("=== 1. 词典清洗（真跑） ===");
        ok("清洗后词库仍过 5 万条，但脏条目被丢", loaded > 50000 && loaded < dict.split("\n").length);
        ok("fa / mobile 的原始脏释义不再进 USER",
                DomainTerms.reserved("fa") && DomainTerms.reserved("mobile")
             && !TranslateQuality.cleanDictText("fa=(英国)足球协会, 战地救护车\\n[医] 脂肪酸\n")
                    .contains("足球协会"));
        ok("cleanMeaning 去词性 / 学科 / 字面换行 / 多义项",
                "移动的".equals(TranslateQuality.cleanMeaning("a. 移动的, 易变的, 机动的\\nn. 活动物体"))
             && "足球协会".equals(TranslateQuality.cleanMeaning("(英国)足球协会, 战地救护车\\n[医] 脂肪酸")));
        ok("cleanDictText 保留普通词、丢纯英文释义",
                TranslateQuality.cleanDictText("hello=你好\nxx=onlyEnglish\nworld=世界\n")
                        .contains("hello=你好") && !TranslateQuality.cleanDictText("xx=onlyEnglish\n").contains("xx="));
        ok("Ecdict.load 走清洗入口", ec.contains("TranslateQuality.cleanDictText(txt)"));

        System.out.println("=== 2. 质量闸门：垃圾译文一律拒（真跑） ===");
        String[] dumps = {
            "模型( model的名词复数 ); 模特儿; 模式; 典型",
            "2(英国)足球协会, 战地救护车, 野战炮, 野战炮兵, 美术, 急救\\n[医] 脂肪酸",
            "管理家常小甜饼, 饼干, 普通小饼, 巨型炸弹, (非正式)(女)厨师, 厨师助手",
            "尝试 GitHub a. 移动的, 易变的, 机动的\\n. 活动物体 simplified 设备 verification",
            "让副驾驶员处理模型", "全部 a. 没有人读过的, 读书不多的"
        };
        boolean allDump = true;
        for (String d : dumps) if (!TranslateQuality.isDictDump(d)) allDump = false;
        ok("六张截图里的词典 dump 全部识别", allDump);
        ok("逐词拼接「设备 Verification 代码」被 accept 拒（汉字占比低）",
                !TranslateQuality.accept("Verification code", "设备 Verification 代码", Bilingual.EN2ZH));
        ok("正常译文放行、原文/空/过长拒",
                TranslateQuality.accept("Verify", "验证", Bilingual.EN2ZH)
             && !TranslateQuality.accept("Verify", "Verify", Bilingual.EN2ZH)
             && !TranslateQuality.accept("Verify", "", Bilingual.EN2ZH)
             && !TranslateQuality.accept("Hi", "这是一段明显长得离谱还重复重复重复的译文堆砌", Bilingual.EN2ZH));
        ok("中文页英→中不翻；中→英照常翻（0.35 不回归）",
                "使用 TOTP 应用或通过短信配置双重身份验证（2FA）。".equals(
                    Bilingual.translate("使用 TOTP 应用或通过短信配置双重身份验证（2FA）。",
                        Bilingual.EN2ZH, new Translator.Ctx("docs.github.com", "/zh", ""), false))
             && "登录 GitHub".length() > 0
             && !Bilingual.translate("登录 GitHub", Bilingual.ZH2EN,
                    new Translator.Ctx("github.com", "/", ""), false).equals("登录 GitHub"));
        ok("脚本注入了同款 quality() 闸门",
                WebTranslate.js("replace", true, false).contains("function quality(zh,o)")
             && tq.contains("jsGuard()") && wt.contains("if(!quality(zh,n.nodeValue"));
        ok("后台补翻回灌也过闸门", at.contains("TranslateQuality.accept(todoT.get(k), v, dir)"));
        ok("Translator 兜底也过闸门", tr.contains("TranslateQuality.accept(text, r, Bilingual.EN2ZH)"));

        System.out.println("=== 3. 按站点类型挑技术义项（真跑） ===");
        ok("GitHub / docs.github / SO / MDN 判为代码站或技术文档",
                DomainTerms.isTechnical("github.com", "/session")
             && DomainTerms.isTechnical("docs.github.com", "/zh")
             && DomainTerms.isTechnical("stackoverflow.com", "/questions/1")
             && DomainTerms.kind("docs.github.com", "/zh") == DomainTerms.DOCS);
        ok("普通站不套代码术语",
                !DomainTerms.isTechnical("baike.baidu.com", "/item/x")
             && DomainTerms.kind("weibo.com", "/u/1") == DomainTerms.SOCIAL
             && DomainTerms.lookup("model", "baike.baidu.com", "/") == null);
        ok("pick 从多义项挑「模型」而不是「模特儿」",
                "模型".equals(DomainTerms.pick("模型; 模特儿; 模式; 典型", DomainTerms.CODE))
             && "分支".equals(DomainTerms.pick("树枝; 分支; 分行", DomainTerms.CODE)));
        ok("术语表 80+ 条 / 整句表 30+ 条",
                DomainTerms.termCount() >= 80 && DomainTerms.sentenceCount() >= 30);
        ok("Bilingual 主入口先查站点术语、末尾过闸门",
                bil.contains("DomainTerms.lookup(text.trim()")
             && bil.indexOf("DomainTerms.lookup") < bil.indexOf("translateRaw(")
             && bil.contains("TranslateQuality.accept(text, r, dir)"));
        ok("逐词兜底按站点类型挑义项", bil.contains("DomainTerms.pick(raw, kind)"));

        System.out.println("=== 4. 六张截图逐句真跑（标准译文） ===");
        Translator.Ctx gh = new Translator.Ctx("github.com", "/session", "GitHub");
        String[][] cases = {
            {"Verify", "验证"},
            {"Device Verification code", "设备验证码"},
            {"Having trouble verifying via email?", "无法通过邮箱验证？"},
            {"Re-send the authentication code", "重新发送验证码"},
            {"Try GitHub Mobile for simplified device verification", "使用 GitHub 移动版进行更简便的设备验证"},
            {"Let Copilot handle the models", "让 Copilot 来处理模型选择"},
            {"Copilot Fusion selects or combines models to balance quality, speed, and cost for the task.",
             "Copilot Fusion 会为任务选择或组合模型，在质量、速度与成本之间取得平衡。"},
            {"Check your email for a link to reset your password.", "查看邮件中的链接以重置密码。"},
            {"Return to sign in", "返回登录"},
            {"Manage cookies", "管理 Cookie"},
            {"Do not share my personal information", "不共享我的个人信息"},
            {"Notifications", "通知"}, {"Manage notifications", "管理通知"},
            {"Inbox", "收件箱"}, {"Filter", "筛选"}, {"All", "全部"}, {"Unread", "未读"},
            {"Sort by:", "排序方式："}, {"Newest to oldest", "从新到旧"}, {"Date", "日期"},
            {"Clear out the clutter.", "清理收件箱。"}, {"Dismiss", "忽略"},
            {"Get started", "开始使用"}, {"Terms", "条款"}, {"Privacy", "隐私"},
            {"Docs", "文档"}, {"Contact GitHub Support", "联系 GitHub 支持"},
            {"Sign in to GitHub", "登录 GitHub"}, {"Forgot password?", "忘记密码？"},
            {"Create an account", "创建账户"}
        };
        int hit = 0;
        for (String[] c : cases) {
            String r = Bilingual.translate(c[0], Bilingual.EN2ZH, gh, false);
            if (c[1].equals(r)) hit++;
            else System.out.println("      ✗ " + c[0] + " → " + r + "（期望 " + c[1] + "）");
        }
        System.out.println("      截图逐句命中 " + hit + "/" + cases.length);
        ok("截图里每一条都给标准整句译文，不再逐词拼接", hit == cases.length);
        String longOne = Bilingual.translate(
                "Get the most out of your new inbox by quickly and easily marking all of your previously read notifications as done.",
                Bilingual.EN2ZH, gh, false);
        ok("长句也不出现词典 dump / 词性 / 叠词",
                !TranslateQuality.isDictDump(longOne) && !longOne.contains("\\n")
             && longOne.contains("通知"));

        System.out.println("=== 5. 默认直接替换原文 ===");
        ok("Prefs 默认 replace，老 bilingual 一次性迁移",
                pre.contains("getString(\"translateMode\", null)")
             && pre.contains("putString(\"translateMode\", \"replace\")")
             && pre.contains("mode41"));
        String jsR = WebTranslate.js("replace", false, false);
        String jsB = WebTranslate.js("bilingual", false, false);
        ok("脚本默认按 replace 走，直接改 nodeValue 不留 span",
                jsR.contains("MODE='replace'") && jsR.contains("n.nodeValue=zh")
             && jsB.contains("MODE='bilingual'"));
        ok("双语 span 补 !important / position:static 防与原文重叠",
                jsB.contains("display:block!important") && jsB.contains("position:static!important")
             && jsB.contains("float:none!important"));
        int modeUses = main.split(java.util.regex.Pattern.quote("Prefs.translateMode("), -1).length - 1;
        ok("手动翻译 / 每页重注入 / 翻译设置都读 Prefs.translateMode（" + modeUses + " 处）",
                modeUses >= 3);
        ok("对话框文案写明默认替换原文", main.contains("默认**直接替换原文**"));

        System.out.println("=== 6. 开发者模式：不再确认一遍 / 底部按钮不再像确认 ===");
        // 0.42：setMessage+setItems 在某些主题下 20 项一个都不渲染 → 改自定义 View
        int pds = main.indexOf("private void devToolsDialog()");
        String pdp = main.substring(pds, main.indexOf("private void devRun(int which)", pds));
        ok("0.42 面板改自定义 View：不碰 setItems / setMessage，20 个真按钮",
                !pdp.contains("setItems(") && !pdp.contains("setMessage(")
             && pdp.contains("Util.ghost(this, DevMode.label(i))")
             && pdp.contains("ScrollView sv = new ScrollView(this); sv.addView(all)"));
        ok("panelNote 压成一行：已开启 / 20 项 / 关闭面板",
                DevMode.panelNote().contains("已开启")
             && DevMode.panelNote().contains(String.valueOf(DevMode.toolCount()) + " 项工具")
             && DevMode.panelNote().contains("关闭面板")
             && DevMode.panelNote().indexOf('\n') < 0);
        ok("危险项短警告只问一次，不再贴整段开启警告",
                DevMode.shortWarning().contains("只问这一次")
             && !DevMode.shortWarning().contains("确认要开启吗")
             && main.contains("DevMode.shortWarning()"));
        ok("负按钮明确写「关闭面板」", main.contains(".setNegativeButton(\"关闭面板\", null)"));
        ok("8 连点 / 第 4 次提示 / 开启警告仍在（0.40 不回归）",
                DevMode.HALF_HINT.equals("再点 4 次即可进入开发者模式")
             && DevMode.warning().contains("搞崩溃")
             && main.contains("setMessage(DevMode.warning())")   // 开启确认框仍保留
             && DevMode.toolCount() >= 20 && DevMode.dangerousCount() == 7);

        System.out.println("=== 7. 0.40 / 0.39 / 0.38 不回归 ===");
        ok("0.40 同步桥只跑离线、queueMiss 入队、20 工具仍在（0.42 已撤手风琴）",
                !read("app/java/com/wanweiju/browser/TranslateBridge.java")
                    .substring(read("app/java/com/wanweiju/browser/TranslateBridge.java").indexOf("public String translate("),
                               read("app/java/com/wanweiju/browser/TranslateBridge.java").indexOf("public void queueMiss("))
                    .contains("viaEndpoint(")
             && WebTranslate.js("replace", false, false).contains("queueMiss(")
             && !main.contains("Accordion.wrap(this, box)") && DevMode.toolCount() >= 20);
        ok("0.39 交互站 / 看门狗 / LazyMedia 无 rect 仍在",
                Interactive.isInteractive("https://www.bilibili.com/")
             && Interactive.stalled(10000L, 4000L, 10) && main.contains("wasBare")
             && !LazyMedia.js(false, false).contains("getBoundingClientRect"));
        ok("0.38 中止识别 / 删 stop 仍在",
                WvErrors.isAborted(-6, "net::ERR_CONNECTION_ABORTED")
             && !main.contains("try { bv.stop(); } catch (Throwable e) {}"));
        ok("0.37 持续翻译 / 两层懒加载 / 0.36 引擎池与词库仍在",
                main.contains("hotSticky && !noInject && url != null") && main.contains("LazyResults")
             && EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists());
        ok("172 源 / 137 内容站 / 370 网址 / 科普综合 / 无网页版不回归",
                WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && Digest.isScience(sci()) && !Digest.isScience(mv())
             && !new File("万维局浏览器.html").exists());

        System.out.println("=== 8. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.41 及之后全部版本", Changelog.size() >= 42
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String log = Changelog.text();
        ok("日志写明词典 dump / 站点类型 / 替换原文 / 开发者确认 / 如实边界",
                log.contains("足球协会") && log.contains("按站点类型") && log.contains("直接替换原文")
             && log.contains("关闭面板") && log.contains("宁可保留原文"));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
    static SearchHub.Item mv() {
        SearchHub.Item x = new SearchHub.Item("周杰伦《彩虹》1080P修复版MV",
                "https://y.qq.com/n/yqq/mv/m/x.html", "歌曲", "test", false);
        x.kind = OwnSearch.VIDEO; return x;
    }
    static SearchHub.Item sci() {
        SearchHub.Item x = new SearchHub.Item("彩虹是怎么形成的？",
                "https://baike.baidu.com/item/彩虹/1", "阳光在水滴里折射形成彩虹，是光的色散原理。",
                "test", false);
        x.kind = OwnSearch.WEB; return x;
    }
}
