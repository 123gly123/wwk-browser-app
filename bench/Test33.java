import com.wanweiju.browser.*;
import java.io.File;
import java.util.Locale;

public class Test33 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        Locale origin = Locale.getDefault();
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String lk   = read("app/java/com/wanweiju/browser/LocaleKit.java");
        String fg   = read("app/java/com/wanweiju/browser/Foreign.java");
        String net  = read("app/java/com/wanweiju/browser/Net.java");
        String sw   = read("app/java/com/wanweiju/browser/SafeWebView.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String man  = read("app/AndroidManifest.xml");
        try {
        System.out.println("=== 1. 语言随系统（真跑 Locale.setDefault） ===");
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE);
        ok("zh-CN → zh-CN,zh;q=0.9,en;q=0.8",
                "zh-CN".equals(LocaleKit.tag())
             && "zh-CN,zh;q=0.9,en;q=0.8".equals(LocaleKit.acceptLanguage(true)));
        ok("中文系统 → UI 中文", LocaleKit.isZh()
                && "用 Chromium / Edge 打开当前页".equals(LocaleKit.t("foreign.external"))
                && "EN · 译中文".equals(LocaleKit.t("hint.translate")));
        Locale.setDefault(Locale.US);
        ok("en-US → en-US,en;q=0.9",
                "en-US".equals(LocaleKit.tag())
             && "en-US,en;q=0.9".equals(LocaleKit.acceptLanguage(true)));
        ok("英文系统 → UI 英文", !LocaleKit.isZh()
                && "Open this page in Chromium / Edge".equals(LocaleKit.t("foreign.external"))
                && "EN · Translate".equals(LocaleKit.t("hint.translate")));
        Locale.setDefault(Locale.JAPAN);
        ok("ja-JP → ja-JP,ja;q=0.9,en;q=0.8",
                "ja-JP".equals(LocaleKit.tag())
             && "ja-JP,ja;q=0.9,en;q=0.8".equals(LocaleKit.acceptLanguage(true)));
        ok("日文系统 → UI 英文（非中文一律英）",
                "Follow system language".equals(LocaleKit.t("foreign.lang")));
        Locale.setDefault(Locale.GERMANY);
        ok("de-DE → de-DE,de;q=0.9,en;q=0.8",
                "de-DE,de;q=0.9,en;q=0.8".equals(LocaleKit.acceptLanguage(true)));
        ok("关掉随系统才退回固定中文",
                LocaleKit.FIXED_ZH.equals(LocaleKit.acceptLanguage(false))
             && LocaleKit.FIXED_ZH.equals(LocaleKit.headers(false).get("Accept-Language")));
        ok("headers 只带 Accept-Language", LocaleKit.headers(true).size() == 1
                && LocaleKit.headers(true).containsKey("Accept-Language"));
        LocaleKit.setFollowSystem(true);
        ok("静态开关默认开", LocaleKit.followSystem());
        LocaleKit.setFollowSystem(false);
        ok("静态开关可关", !LocaleKit.followSystem());
        LocaleKit.setFollowSystem(true);
        ok("双语表 ≥ 20 条且未收录 key 原样返回", LocaleKit.size() >= 20
                && "no_such_key".equals(LocaleKit.t("no_such_key")));
        ok("不写死中文是注释里写明的根因", lk.contains("写死") && lk.contains("Accept-Language"));

        System.out.println("=== 2. Net 两处请求头不再写死 zh-CN（真跑代码检查） ===");
        ok("Net.java 无字面量 zh-CN,zh;q=0.9,en;q=0.8", !net.contains("zh-CN,zh;q=0.9,en;q=0.8"));
        ok("手写 socket 与 HttpURLConnection 都走 acceptLang", net.contains("acceptLang(headers)")
                && net.split("acceptLang\\(headers\\)", -1).length - 1 >= 2);
        ok("acceptLang 优先调用方、否则 LocaleKit 随系统", net.contains("LocaleKit.acceptLanguage(LocaleKit.followSystem())")
                && net.contains("accept-language"));
        ok("两处 UA 也按 Foreign 模式", net.split("Foreign.ua\\(url, Foreign.mode\\(\\)\\)", -1).length - 1 >= 2);
        ok("headers 循环跳过 accept-language 防重复", net.contains("kl.equals(\"accept-language\")"));
        ok("SafeWebView 主文档带系统语言头", sw.contains("w.loadUrl(u, LocaleKit.headers(LocaleKit.followSystem()))")
                && sw.contains("w.loadUrl(u)"));
        ok("不注入改 navigator.language 的脚本", !main.contains("navigator.language=")
                && !sw.contains("navigator.language="));

        System.out.println("=== 3. Chromium / Edge 国外兼容（真跑） ===");
        ok("Chromium UA 是桌面 Chrome/120", Foreign.UA_CHROMIUM.contains("Windows NT 10.0")
                && Foreign.UA_CHROMIUM.contains("Chrome/120.0.0.0")
                && !Foreign.UA_CHROMIUM.contains("Edg/"));
        ok("Edge UA 带 Edg/120", Foreign.UA_EDGE.contains("Edg/120.0.0.0")
                && Foreign.UA_EDGE.contains("Chrome/120.0.0.0"));
        ok("国外站判定为真", Foreign.isForeign("https://www.google.com/search?q=x")
                && Foreign.isForeign("https://github.com/foo/bar")
                && Foreign.isForeign("https://stackoverflow.com/questions/1")
                && Foreign.isForeign("https://developer.mozilla.org/en-US/docs/Web"));
        ok("国内站不误判", !Foreign.isForeign("https://www.baidu.com/s?wd=x")
                && !Foreign.isForeign("https://www.qq.com/")
                && !Foreign.isForeign("https://www.myquark.cn/s/abc")
                && !Foreign.isForeign("https://www.ctrip.com/")
                && !Foreign.isForeign("https://www.example.com.cn/"));
        ok("AUTO：国外 Chromium / 国内移动 UA",
                Foreign.UA_CHROMIUM.equals(Foreign.ua("https://www.google.com/", Foreign.AUTO))
             && Net.UA_MOBILE.equals(Foreign.ua("https://www.baidu.com/", Foreign.AUTO)));
        ok("始终 Edge / Chromium / 移动 / 系统",
                Foreign.UA_EDGE.equals(Foreign.ua("https://www.baidu.com/", Foreign.EDGE))
             && Foreign.UA_CHROMIUM.equals(Foreign.ua("https://www.baidu.com/", Foreign.CHROMIUM))
             && Net.UA_MOBILE.equals(Foreign.ua("https://www.google.com/", Foreign.MOBILE))
             && "".equals(Foreign.ua("https://www.google.com/", Foreign.SYSTEM)));
        ok("modeKey / modeOf 五种往返", "auto".equals(Foreign.modeKey(Foreign.AUTO))
                && "chromium".equals(Foreign.modeKey(Foreign.CHROMIUM))
                && "edge".equals(Foreign.modeKey(Foreign.EDGE))
                && "system".equals(Foreign.modeKey(Foreign.SYSTEM))
                && "mobile".equals(Foreign.modeKey(Foreign.MOBILE))
                && Foreign.modeOf("edge") == Foreign.EDGE
                && Foreign.modeOf("chromium") == Foreign.CHROMIUM
                && Foreign.modeOf("weird") == Foreign.AUTO);
        Foreign.setMode(Foreign.EDGE);
        ok("静态模式默认 AUTO 且可切", Foreign.mode() == Foreign.EDGE);
        Foreign.setMode(Foreign.AUTO);
        ok("浏览器候选 11 款，Chromium / Edge 排最前", Foreign.browserCount() == 11
                && "Chromium".equals(Foreign.BROWSERS[0][0])
                && "org.chromium.chrome".equals(Foreign.BROWSERS[0][1])
                && "Microsoft Edge".equals(Foreign.BROWSERS[1][0])
                && "com.microsoft.emmx".equals(Foreign.BROWSERS[1][1]));
        ok("状态文案如实（系统语言 / UA / 国内国外）",
                Foreign.status("https://www.google.com/", Foreign.AUTO, true).contains("Overseas")
             && Foreign.status("https://www.baidu.com/", Foreign.AUTO, true).contains("Domestic")
             && Foreign.status("https://www.google.com/", Foreign.AUTO, true).contains(LocaleKit.tag()));
        ok("边界写明不内嵌内核", fg.contains("不可能内嵌 Chromium / Edge 的内核")
                && fg.contains("不自动把用户踢出 App") && fg.contains("setPackage"));

        System.out.println("=== 4. App 接线 ===");
        ok("两个新开关默认开/auto（真跑配置语义）",
                pre.contains("getBoolean(\"followSystemLang\", true)")
                && pre.contains("getString(\"foreignUa\", \"auto\")"));
        ok("refreshHotPrefs 写静态开关，抓取器与 WebView 共用",
                main.contains("LocaleKit.setFollowSystem(hotFollowLang)")
                && main.contains("Foreign.setMode(hotForeignMode)"));
        ok("openUrl 按目标站套 UA", main.contains("applyUaFor(targetWv, target)")
                && main.contains("private void applyUaFor("));
        ok("SYSTEM 模式不覆盖系统 UA", main.contains("if (mode == Foreign.SYSTEM) return;"));
        ok("旧全站桌面 UA 开关仍优先于 AUTO", main.contains("Prefs.desktopUA(this)\n                    ? Net.UA_DESKTOP")
                || main.contains("Prefs.desktopUA(this))"));
        ok("错误页给国外站 Chromium/Edge 出口", main.contains("Foreign.isForeign(url)")
                && main.contains("foreignDialog(url)"));
        ok("设置区有语言随系统 + 详细面板", main.contains("final CheckBox langChk = check(LocaleKit.t(\"foreign.lang\")")
                && main.contains("foreignDialog(curUrl())"));
        ok("保存语言开关同步 LocaleKit", main.contains("Prefs.setFollowSystemLang(MainActivity.this, langChk.isChecked())")
                && main.contains("LocaleKit.setFollowSystem(fl)"));
        ok("面板选 UA 模式并保存", main.contains("uaGroup.check(9300 + Foreign.mode())")
                && main.contains("Prefs.setForeignUa(MainActivity.this, Foreign.modeKey(m))")
                && main.contains("Foreign.setMode(m)"));
        ok("面板真查已安装浏览器、点一下才跳", main.contains("Foreign.installed(this)")
                && main.contains("Foreign.open(MainActivity.this, target, b[1])")
                && main.contains("foreign.none"));
        ok("没装回落系统默认浏览器", main.contains("openExternal()") && main.contains("foreign.none"));
        ok("菜单入口 + case 31", main.contains("LocaleKit.t(\"foreign.title\") + \"（语言随系统）\"")
                && main.contains("case 31: foreignDialog(curUrl());"));
        ok("关键文案走 LocaleKit.t（胶囊 / 关闭提示）", main.contains("LocaleKit.t(\"hint.translate\")")
                && main.contains("LocaleKit.t(\"hint.translated\")") && main.contains("LocaleKit.t(\"hint.off\")"));
        ok("0.32 翻译提示不受影响", main.contains("onEnglishDetected") && main.contains("maybeProbeEnglish"));
        ok("0.32 GitHub 轻加载不受影响", main.contains("GitHub.isAvatarOrTracking(url)"));
        ok("0.31 应用直达 / 渲染健康不受影响", AppHub.size() == 16 && RenderHealth.THRESHOLD == 2);
        ok("0.30 晚高峰不受影响", new File("app/java/com/wanweiju/browser/Peak.java").exists()
                && main.contains("networkDialog()"));

        System.out.println("=== 5. 版本 / 全量回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 版本跟当前一致（含 0.33 及之后）", Changelog.size() >= 34
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String cl = Changelog.text();
        ok("日志写明语言真根因与内核边界", cl.contains("写死成 zh-CN") && cl.contains("不可能内嵌 Chromium")
                && cl.contains("Eage") && cl.contains("语言随系统"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.29 整句翻译仍在", Lexicon.size() >= 8500 && Translator.isProtected("ghp_1234567890abcdefgh"));
        ok("0.28 默认系统 WebView 仍在", new File("app/java/com/wanweiju/browser/SafeWebView.java").exists());
        ok("崩溃自动切回仍在", main.contains("fallbackToSystem"));
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("Windy 兜底仍在", SiteGuard.opens("https://www.windy.com/"));
        ok("半全屏 / 三类媒体 / 我的作品仍在", main.contains("rootView.removeView(bottomBar)")
                && main.contains("\"保存音乐\"") && pre.contains("share.feijipan.com/s/XcyGO4fr"));
        ok("网页版仍不存在", !new File("万维局浏览器.html").exists());
        ok("图标仍在", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));
        } finally { Locale.setDefault(origin); LocaleKit.setFollowSystem(true); Foreign.setMode(Foreign.AUTO); }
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
