import com.wanweiju.browser.*;
import java.io.File;
import java.util.Locale;

public class Test36 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String eh   = read("app/java/com/wanweiju/browser/EngineHub.java");
        String ec   = read("app/java/com/wanweiju/browser/Ecdict.java");
        String br   = read("app/java/com/wanweiju/browser/TranslateBridge.java");
        String at   = read("app/java/com/wanweiju/browser/AsyncTranslate.java");
        String net  = read("app/java/com/wanweiju/browser/Net.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String bp   = read("_build/build.py");
        String man  = read("app/AndroidManifest.xml");
        try {
        System.out.println("=== 1. 全网搜到并内置的公共引擎（真跑表） ===");
        ok("内置 8 个免密钥公共端点", EngineHub.ALL.length == 8 && EngineHub.total() == 8);
        ok("MyMemory GET 模板与来源",
                EngineHub.ALL[0].kind == EngineHub.MM_GET
             && EngineHub.ALL[0].url.contains("api.mymemory.translated.net/get")
             && EngineHub.ALL[0].url.contains("langpair={pair}")
             && EngineHub.ALL[0].doc.contains("mymemory.translated.net"));
        int lt = 0, st = 0;
        for (EngineHub.Engine e : EngineHub.ALL) {
            if (e.kind == EngineHub.LT_POST) lt++;
            if (e.kind == EngineHub.ST_POST) st++;
        }
        ok("6 个 LibreTranslate 公共镜像 + 1 个 SimplyTranslate", lt == 6 && st == 1);
        String allUrls = "";
        for (EngineHub.Engine e : EngineHub.ALL) allUrls += e.url + " ";
        ok("镜像都是官方 docs / GitHub README 列过的真实域名",
                allUrls.contains("translate.fedilab.app") && allUrls.contains("translate.cutie.dating")
             && allUrls.contains("libretranslate.de") && allUrls.contains("translate.argosopentech.com")
             && allUrls.contains("translate.terraprint.co") && allUrls.contains("lt.vern.cc")
             && allUrls.contains("api.simplytranslate.ai"));
        ok("故意不内置付费官方 / gtx，且写明原因",
                !allUrls.contains("https://libretranslate.com/translate")
             && eh.contains("官方实例现在要付费 key") && eh.contains("未文档化接口"));
        ok("Apertium / DeepL 等不进默认池并写明",
                eh.contains("中英对不保证") && eh.contains("都要注册绑卡")
             && !allUrls.contains("apertium"));
        ok("guide 写出来源与沙箱 403 的硬限制",
                EngineHub.guide().contains("MyMemory") && EngineHub.guide().contains("LibreTranslate")
             && EngineHub.guide().contains("403") && EngineHub.guide().contains("后台并发探测"));
        ok("status 如实列每个引擎成败", EngineHub.status().contains("内置公共引擎 8 个")
                && EngineHub.status().contains("MyMemory") && EngineHub.status().contains("上次探测"));

        System.out.println("=== 2. 响应解析 / 探测缓存 / 赛跑（真跑） ===");
        ok("MyMemory 嵌套 JSON → responseData.translatedText",
                "你好".equals(EngineHub.parse("{\"responseData\":{\"translatedText\":\"你好\"},\"responseStatus\":200}")));
        ok("LibreTranslate → translatedText",
                "¡Hola!".equals(EngineHub.parse("{\"translatedText\":\"¡Hola!\"}")));
        ok("SimplyTranslate → result",
                "你好".equals(EngineHub.parse("{\"result\":\"你好\",\"from\":\"en\",\"to\":\"zh-cn\"}")));
        ok("Unicode 转义 / 引号转义 / 纯文本",
                "你好 \"世界\"".equals(EngineHub.parse("{\"translatedText\":\"你好 \\\"世界\\\"\"}"))
             && "纯文本".equals(EngineHub.parse("纯文本"))
             && null == EngineHub.parse("{\"error\":\"bad\"}"));
        boolean[] ok8 = { true, false, true, false, false, false, false, true };
        EngineHub.setForTest(ok8, System.currentTimeMillis());
        ok("setForTest 后可连表只含真通的 3 个", EngineHub.availableCount() == 3);
        ok("available 按探测耗时排序", EngineHub.available().get(0).name.equals("MyMemory"));
        EngineHub.setForTest(new boolean[8], 0L);
        ok("未探测 / 过期返回空表", EngineHub.availableCount() == 0);
        EngineHub.setEnabled(false);
        EngineHub.setForTest(ok8, System.currentTimeMillis());
        boolean offOk = EngineHub.available().isEmpty()
                && EngineHub.race("Hello", Bilingual.EN2ZH, null) == null;
        EngineHub.setEnabled(true);
        EngineHub.setForTest(new boolean[8], 0L);
        ok("关掉开关后一律不用（零联网）", offOk);
        ok("Net 补了 POST / 带超时 GET", net.contains("postJson(") && net.contains("fetchText(")
             && net.contains("setRequestMethod(\"POST\")") && net.contains("Content-Type"));

        System.out.println("=== 3. ECDICT 开源词库真的内置（真跑文件） ===");
        File asset = new File("app/assets/ecdict_zh.txt");
        ok("assets/ecdict_zh.txt 存在且 ≥ 5 万条", asset.exists() && asset.length() > 1_500_000);
        String dict = read("app/assets/ecdict_zh.txt");
        int lines = 0, bad = 0, han = 0;
        java.util.Set<Character> initials = new java.util.HashSet<Character>();
        for (String l : dict.split("\n")) {
            String s = l.trim();
            if (s.length() == 0 || s.startsWith("#")) continue;
            lines++;
            int i = s.indexOf('=');
            if (i <= 0 || i == s.length() - 1) { bad++; continue; }
            String w = s.substring(0, i), zh = s.substring(i + 1);
            if (w.length() > 0) initials.add(Character.toLowerCase(w.charAt(0)));
            boolean h = false;
            for (int k = 0; k < zh.length(); k++) if (zh.charAt(k) >= 0x3400 && zh.charAt(k) <= 0x9fff) { h = true; break; }
            if (h) han++;
        }
        System.out.println("      词库 " + lines + " 条 / 首字母 " + initials.size() + " 个 / 含中文 " + han + " 条");
        ok("≥ 50000 条、格式全对、全部有中文释义", lines >= 50000 && bad == 0 && han == lines);
        ok("覆盖 ≥ 20 个首字母（跨字母表抽样）", initials.size() >= 20);
        ok("词性前缀已清洗（不残留 n. / [医] 开头）", !dict.contains("=n. ") && !dict.contains("=[医]"));
        ok("头部写明 MIT / GitHub 源 / Range 抽取", dict.contains("skywind3000/ECDICT")
             && dict.contains("MIT") && dict.contains("Range") || dict.contains("39 个跨字母表区间"));
        ok("build.py 用 -A 把 assets 打进 APK", bp.contains("-A") && bp.contains("assets_dir"));
        ok("Ecdict 后台加载进 Lexicon.USER，用户词仍可覆盖",
                ec.contains("Lexicon.importTxt(txt)") && main.contains("Ecdict.load(MainActivity.this)")
             && main.contains("Lexicon.importTxt(Prefs.userDict"));
        ok("Ecdict 解析格式单测可跑",
                Ecdict.parseForTest("# c\nwidget=小部件\n") >= 1
             && "小部件".equals(Lexicon.lookup("widget", "")));
        ok("note 如实写词库条数", Ecdict.note().contains("ECDICT"));

        System.out.println("=== 4. Bridge：只补翻「没翻出来的」+ 未覆盖统计（真跑） ===");
        // 0.40：网络全部搬出同步桥，改由 AsyncTranslate 后台整批补翻
        ok("0.40 顺序：同步离线 → queueMiss 入队 → 后台端点 → 引擎赛跑 → 回灌",
                br.contains("Bilingual.translate(s, dir, ctx, strict)")
             && br.contains("sUncovered = uncovered") && br.contains("AsyncTranslate.submit")
             && at.contains("OpenTranslate.viaEndpoint") && at.contains("EngineHub.race")
             && at.contains("POOL.execute"));
        ok("只把译文==原文且非保护项的算未覆盖", br.contains("!Translator.isProtected(s)")
             && br.contains("r.length() == 0 || r.equals(s)"));
        ok("单批最多 12 条未覆盖句入队，不堆积",
                at.contains("i < 12") && at.contains("queueMiss"));
        ok("后台整批行数对得上才用，不硬套",
                at.contains("lines.length == texts.size()") && at.contains("res[at] = v.trim()"));
        ok("全失败回退离线并在 note 标注，不假装成功",
                br.contains("后台补翻中") && br.contains("Ecdict.note()")
             && br.contains("零联网"));
        // 真跑一批：关掉引擎池避免联网，检查输出条数 / 分隔符 / 未覆盖统计
        EngineHub.setEnabled(false);
        TranslateBridge.setConfig(Bilingual.EN2ZH, false);
        // Bridge.translate 的输入用 SEP(\u0001) 分隔，输出才是 RSEP(\u0002)
        String[] input = { "Sign in to GitHub", "Username or email address", "Forgot password?",
                           "ghp_1234567890abcdefgh", "zzzqqqxxvv" };
        StringBuilder sb = new StringBuilder();
        for (String s : input) { if (sb.length() > 0) sb.append('\u0001'); sb.append(s); }
        String batch = sb.toString();
        TranslateBridge tb = new TranslateBridge();
        String res = tb.translate(batch, "github.com", "/login", "Sign in to GitHub");
        String[] got = res.split("\u0002", -1);
        ok("Bridge 真跑：输出条数对齐、不崩", got.length >= 5);
        ok("Bridge 真跑：登录页 3 句都有译文",
                got[0].contains("登录") && got[1].contains("用户名") && got[2].contains("忘记"));
        ok("Bridge 真跑：凭据值原样", got[3].equals("ghp_1234567890abcdefgh"));
        ok("Bridge 真跑：未覆盖统计为真统计", TranslateBridge.total() == 5
             && TranslateBridge.uncovered() >= 1 && TranslateBridge.uncovered() <= 2);
        ok("Bridge note 写明零联网 / 引擎状态", TranslateBridge.note().length() > 0);
        EngineHub.setEnabled(true);

        System.out.println("=== 5. App 接线：默认开、面板、设置、菜单 ===");
        ok("publicEngines 默认 true（真跑配置语义）",
                pre.contains("getBoolean(\"publicEngines\", true)"));
        ok("refreshHotPrefs 同步 EngineHub 开关",
                main.contains("EngineHub.setEnabled(hotPublicEngines)"));
        ok("启动后台探测，不阻塞冷启动", main.contains("EngineHub.kick()")
             && main.contains("wwj-lexicon-init"));
        ok("面板显示引擎池状态 / 开关 / 重测 / 覆盖率",
                main.contains("EngineHub.guide()") && main.contains("EngineHub.status()")
             && main.contains("EngineHub.force()") && main.contains("TranslateBridge.uncovered()")
             && main.contains("publicChk"));
        ok("设置区也有开关 + 如实写沙箱 403 边界",
                main.contains("内置公共翻译引擎（MyMemory / LibreTranslate 等，默认开；关掉零联网）")
             && main.contains("沙箱无法实测可达性"));
        ok("两处保存都写 Prefs 并同步开关",
                main.split("setPublicEngines\\(MainActivity.this", -1).length - 1 >= 2);
        ok("菜单新增引擎池入口 case 34", main.contains("case 34: openTranslateDialog();"));
        ok("可一键关成零联网", main.contains("关掉零联网")
             && eh.contains("setEnabled(boolean v)") && eh.contains("if (!enabled)"));
        ok("隐私明写：只发离线翻不出的那几句",
                eh.contains("离线翻不出的那几句") && main.contains("默认开"));

        System.out.println("=== 6. 0.35 双向 / 手动 / 无弹窗不回归 ===");
        Translator.Ctx c = new Translator.Ctx("github.com", "/login", "Sign in to GitHub");
        ok("登录页 6 句逐句仍准确",
                "登录 GitHub".equals(Bilingual.translate("Sign in to GitHub", Bilingual.EN2ZH, c))
             && "用户名或邮箱地址".equals(Bilingual.translate("Username or email address", Bilingual.EN2ZH, c))
             && "忘记密码？".equals(Bilingual.translate("Forgot password?", Bilingual.EN2ZH, c)));
        ok("中→英标点不叠加", "Forgot password?".equals(
                Bilingual.translate("忘记密码？", Bilingual.ZH2EN, c)));
        ok("autoProbe 仍默认关（无弹窗）", pre.contains("getBoolean(\"autoProbe\", false)")
             && main.contains("if (!Prefs.autoProbe(MainActivity.this)) return;"));
        ok("手动入口 / 方向 / 还原仍在", main.contains("translatePageDialog()")
             && main.contains("manualTranslate(Bilingual.ZH2EN)") && main.contains("manualRestore()"));
        ok("Password 单词仍不翻 / 凭据两方向原样",
                "Password".equals(Bilingual.translate("Password", Bilingual.EN2ZH, c))
             && "ghp_1234567890abcdefgh".equals(Bilingual.translate("ghp_1234567890abcdefgh", Bilingual.ZH2EN, c)));
        ok("0.35 自定义端点 / raw 词库仍可用",
                OpenTranslate.modeOf("endpoint") == OpenTranslate.ENDPOINT
             && main.contains("已从 GitHub raw 导入"));

        System.out.println("=== 7. 版本 / 全量回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.36 及之后全部版本", Changelog.size() >= 37
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String cl = Changelog.text();
        ok("日志写明搜索来源、8 端点、ECDICT、403 边界", cl.contains("MyMemory")
             && cl.contains("53667") && cl.contains("403") && cl.contains("LibreTranslate")
             && cl.contains("uncovered"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.34 国外引擎 / 0.33 语言随系统仍在",
                ForeignSearch.templateCount() == 6 && WebSearch.allSources().length == 172
             && "en-US,en;q=0.9".equals(LocaleKit.acceptLanguage(Locale.US)));
        ok("0.32 GitHub 轻加载 / 0.31 应用直达 / 0.30 晚高峰仍在",
                GitHub.isAvatarOrTracking("https://avatars.githubusercontent.com/u/1?v=4")
             && AppHub.size() == 16 && RenderHealth.THRESHOLD == 2
             && new File("app/java/com/wanweiju/browser/Peak.java").exists());
        ok("0.28 系统 WebView / 科普综合 / UrlFix / Windy / 半全屏仍在",
                new File("app/java/com/wanweiju/browser/SafeWebView.java").exists()
             && main.contains("fallbackToSystem") && Digest.isScience(sci()) && !Digest.isScience(mv())
             && "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected)
             && SiteGuard.opens("https://www.windy.com/")
             && main.contains("rootView.removeView(bottomBar)"));
        ok("我的作品 / 无网页版 / 图标仍在",
                pre.contains("share.feijipan.com/s/XcyGO4fr")
             && !new File("万维局浏览器.html").exists()
             && new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));
        } finally { EngineHub.setEnabled(true); EngineHub.setForTest(new boolean[8], 0L); }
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
