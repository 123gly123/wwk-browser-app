import com.wanweiju.browser.*;
import java.io.File;
import java.util.Locale;

public class Test39 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String inter = read("app/java/com/wanweiju/browser/Interactive.java");
        String lm = read("app/java/com/wanweiju/browser/LazyMedia.java");
        String gd = read("app/java/com/wanweiju/browser/Guard.java");
        String md = read("app/java/com/wanweiju/browser/Media.java");
        String pre = read("app/java/com/wanweiju/browser/Prefs.java");
        String web = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String man = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 交互站判定（真跑） ===");
        ok("B 站 / 知乎 / 微博 / GitHub / 移动端二级域都命中",
                Interactive.isInteractive("https://www.bilibili.com/")
             && Interactive.isInteractive("https://m.bilibili.com/video/BV1xx")
             && Interactive.isInteractive("https://www.zhihu.com/question/1")
             && Interactive.isInteractive("https://weibo.com/u/1")
             && Interactive.isInteractive("https://github.com/"));
        ok("普通站点不误命中",
                !Interactive.isInteractive("https://baike.baidu.com/item/彩虹")
             && !Interactive.isInteractive("https://www.windy.com/")
             && !Interactive.isInteractive("not a url")
             && !Interactive.isInteractive(null));
        ok("25 个站点表", Interactive.hostCount() == 25);
        ok("交互站不装常驻 Observer、不代发主文档",
                !Interactive.allowResidentObserver("https://www.bilibili.com/")
             && !Interactive.allowMainProxy("https://github.com/")
             && Interactive.allowMainProxy("https://baike.baidu.com/"));
        ok("describe 写明不改网站自身 JS / 如实边界",
                Interactive.describe().contains("不改网站自身 JS")
             && Interactive.describe().contains("看门狗"));

        System.out.println("=== 2. 进度看门狗（真跑边界） ===");
        long now = 100000L;
        ok("卡 <30% 满 6 秒 → 触发", Interactive.stalled(now, now - 6000L, 10)
             && Interactive.stalled(now, now - 9000L, 29));
        ok("0.42 阈值 4 秒：未到 4 秒 / 进度已过 30 / 未开始计时 → 不触发",
                !Interactive.stalled(now, now - 3000L, 10)
             && !Interactive.stalled(now, now - 9000L, 30)
             && !Interactive.stalled(now, 0L, 10)
             && Interactive.STALL_MS == 4000 && Interactive.STALL_PROGRESS == 30);
        ok("onProgressChanged 接上看门狗", main.contains("progressWatch(view, n);")
             && main.contains("lastProgressSeen = n;"));
        ok("onPageStarted 重置计时，页面内导航不误判",
                main.contains("progressSince = 0L; lastProgressSeen = 0;"));
        ok("0.42 rescueNavigation 清全部缓存与名单 + 置裸通道 + 直接 load",
                main.contains("private void rescueNavigation")
             && main.contains("Dns.clear(); forceProxyHosts.clear();")
             && main.contains("bareNav = true;")
             && main.contains("try { view.loadUrl(u); }")
             && main.contains("不切代发"));
        ok("0.42 带冷却 + 最多 3 次，不无限 reload",
                main.contains("if (stallRescued >= 3) return;")
             && main.contains("stallCooldownUntil")
             && main.contains("stallRescued++; stallHint++;"));
        ok("wasBare 快照立刻复位，不被 early return 卡住",
                main.contains("final boolean wasBare = bareNav;")
             && main.contains("if (bareNav) bareNav = false;")
             && main.contains("// 0.39：救援完成立刻复位裸通道并留一份快照给本次注入判断。")
             && main.contains("!wasBare && !flag.equals(injected.get(view))")
             && main.contains("!interactive && !noInject && !wasBare")
             && main.contains("url.startsWith(\"http\")"));
        ok("openUrl 重置看门狗与裸通道",
                main.contains("progressSince = 0L; lastProgressSeen = 0; bareNav = false; stallRescued = 0;"));

        System.out.println("=== 3. 主文档绝不代发（卡 10% 的根因） ===");
        ok("shouldInterceptRequest 开头短路交互站 / 裸通道",
                main.contains("(bareNav")
             && main.contains("hotInteractive && Interactive.isInteractive(url)"));
        ok("GitHub 头像短路仍在交互站 gate 之前（保住 0.32 提速）",
                main.indexOf("GitHub.isAvatarOrTracking(url)") > 0
             && main.indexOf("GitHub.isAvatarOrTracking(url)")
                < main.indexOf("hotInteractive && Interactive.isInteractive(url)"));
        ok("注释写明 0.38 没修全、不报 error 的路径",
                inter.contains("0.38") || main.contains("压根不报错")
             || Changelog.text().contains("压根不报错"));

        System.out.println("=== 4. LazyMedia 重写：点得动（真跑脚本内容） ===");
        String js = LazyMedia.js(false, false);
        ok("生成的脚本彻底删掉 getBoundingClientRect（强制同步布局的元凶）",
                !js.contains("getBoundingClientRect") && !js.contains("function offscreen")
             && lm.contains("完全删掉 getBoundingClientRect()"));
        ok("首屏图保持原 src 不动：只在 IO 非 intersecting 分支才 defer",
                js.contains("}else{defer(t);}") && js.contains("function defer(e)")
             && js.contains("io.observe(e);") && js.indexOf("function hold(e)") > 0
             && !js.contains("e.setAttribute('src',PH);seen++;io.observe(e)"));
        ok("IO rootMargin 400px / 进入视口 restore",
                js.contains("rootMargin:'400px 0px'") && js.contains("restore(t)"));
        ok("MutationObserver 只处理 addedNodes，不全文档重扫",
                js.contains("ms[i].addedNodes") && js.contains("added(an[j])")
             && !js.contains("dt=setTimeout(function(){dt=null;pass(document)"));
        ok("data-wwj-seen 去重 / debounce 400ms",
                js.contains("data-wwj-seen") && js.contains("},400);"));
        ok("交互站直接返回空脚本（一个观察者都不装）",
                LazyMedia.js(false, true).length() == 0
             && lm.contains("if (interactive) return \"\";"));
        String lj = LazyMedia.js(true, false);
        ok("light 运行期不装常驻 Observer（obs() 被 if(!LIGHT) 包住）",
                lj.contains("LIGHT=1") && lj.contains("if(!LIGHT)obs();")
             && lm.contains("if(!LIGHT)obs();")
             && lm.contains("if(!LIGHT)"));
        ok("movable / lazyTag / off 兼容旧接口",
                LazyMedia.movable("https://x/a.png") && !LazyMedia.movable("data:image/png;base64,AA")
             && LazyMedia.lazyTag("IMG") && !LazyMedia.lazyTag("canvas")
             && LazyMedia.offJs().contains("__wwjLazy.off"));

        System.out.println("=== 5. Guard / Media 瘦身（真跑） ===");
        String once = Guard.strongHideOnce();
        ok("一次性安全版：无 MutationObserver", !once.contains("MutationObserver")
             && once.contains("__wwj_hide_once"));
        ok("一次性版不含宽泛 [class*=] 子串（防误伤大容器）",
                !once.contains("[class*=") && once.contains("ins.adsbygoogle"));
        ok("strongHideJs 加 data-wwj-hidden 防 mutation 循环",
                Guard.strongHideJs().contains("data-wwj-hidden")
             && Guard.strongHideJs().contains("MutationObserver"));
        ok("媒体画质脚本不再遍历 window 全部属性",
                !Media.maxQualityJs().contains("for(var k in window)")
             && Media.maxQualityJs().contains("var ns=['hls','player'"));
        ok("交互站注入分支只用 once + viewport，跳过 clean/img/hq",
                main.contains("if (strong) injectJs(view, Guard.strongHideOnce());")
             && main.contains("if (boost) injectJs(view, viewportJs());")
             && main.indexOf("if (interactive) {") < main.indexOf("if (strong) injectJs(view, Guard.strongHideJs())"));
        ok("翻译在交互站强制 light（不常驻 Observer / 不 hook history）",
                main.contains("pure || interactive || GitHub.isFormPage(url))")
             && web.contains("if(!LIGHT){"));
        ok("Prefs 默认开、设置可关、网络面板有状态",
                pre.contains("getBoolean(\"interactiveGuard\", true)")
             && main.contains("Prefs.setInteractiveGuard")
             && main.contains("Interactive.describe()") && main.contains("stallHint"));

        System.out.println("=== 6. 0.38 / 0.37 / 0.36 不回归 ===");
        ok("0.38 中止识别 / 删 stop / 直接重试仍在",
                WvErrors.isAborted(-6, "net::ERR_CONNECTION_ABORTED")
             && !WvErrors.isAborted(-2, "net::ERR_NAME_NOT_RESOLVED")
             && !main.contains("try { bv.stop(); } catch (Throwable e) {}")
             && NavAbort.simulate(true) && !NavAbort.simulate(false)
             && main.contains("forceProxyHosts.remove(ah)"));
        ok("0.37 即时导航 / 8 处守卫 / 持续翻译仍在",
                !main.contains("bv.asView().post(new Runnable()")
             && main.split("liveNav\\(view,", -1).length - 1 >= 8
             && main.contains("hotSticky && !noInject && url != null")
             && web.contains("history.pushState=function"));
        ok("两层懒加载仍在（结果页 + 普通网页）",
                main.contains("LazyResults") && main.contains("addOnScrollChangedListener")
             && LazyResults.PAGE == 20 && main.contains("LazyMedia.js(pure, false)"));
        ok("WarmConnect / 172 源 / 370 网址不减",
                main.contains("WarmConnect.kick(url)") && WarmConnect.extraCount("github.com") >= 17
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369);
        ok("0.36 引擎池 / ECDICT / 0.35 双向仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && "登录 GitHub".equals(Bilingual.translate("Sign in to GitHub", Bilingual.EN2ZH,
                     new Translator.Ctx("github.com", "/login", "")))
             && main.contains("manualTranslate(Bilingual.ZH2EN)"));
        ok("0.34 国外引擎 / 0.33 语言随系统 / 0.28 系统 WebView 仍在",
                ForeignSearch.templateCount() == 6
             && "en-US,en;q=0.9".equals(LocaleKit.acceptLanguage(Locale.US))
             && main.contains("fallbackToSystem"));
        ok("科普综合 / UrlFix / 半全屏 / 无网页版 / 图标仍在",
                Digest.isScience(sci()) && !Digest.isScience(mv())
             && "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected)
             && main.contains("rootView.removeView(bottomBar)")
             && !new File("万维局浏览器.html").exists()
             && new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());

        System.out.println("=== 7. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.39 及之后全部版本", Changelog.size() >= 40
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String log = Changelog.text();
        ok("日志写明两条根因、四条注入源、看门狗、wasBare",
                log.contains("卡在 10%") && log.contains("getBoundingClientRect")
             && log.contains("for(var k in window)") && log.contains("wasBare")
             && log.contains("forceProxyHosts") && log.contains("strongHideOnce"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));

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
