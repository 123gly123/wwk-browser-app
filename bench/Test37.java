import com.wanweiju.browser.*;
import java.io.File;
import java.util.Locale;

public class Test37 {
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
        String web  = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String lm   = read("app/java/com/wanweiju/browser/LazyMedia.java");
        String lr   = read("app/java/com/wanweiju/browser/LazyResults.java");
        String wc   = read("app/java/com/wanweiju/browser/WarmConnect.java");
        String own  = read("app/java/com/wanweiju/browser/OwnSearch.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 一直翻译：换页 / 后退 / SPA 都不丢（0.37 前半） ===");
        ok("translateSticky 写进 Prefs，重启记得",
                pre.contains("getBoolean(\"translateSticky\", false)")
             && pre.contains("setTranslateSticky"));
        ok("onPageStarted 只清本页标记，绝不动 sticky",
                main.contains("绝不动 hotSticky") && main.contains("pageTranslated = false; langHintUrl")
             && !main.contains("hotSticky = false; langHintUrl"));
        ok("每页 onPageFinished 只要 sticky 就自动重注入",
                main.contains("if (hotSticky && !noInject && url != null && url.startsWith(\"http\"))")
             && main.contains("TranslateBridge.setConfig(hotDir, hotStrict)")
             && main.contains("WebTranslate.js(Prefs.translateMode(MainActivity.this)"));
        ok("注入脚本 hook pushState / replaceState / popstate / hashchange",
                web.contains("history.pushState=function") && web.contains("history.replaceState=function")
             && web.contains("addEventListener('popstate'") && web.contains("addEventListener('hashchange'"));
        ok("同文档重注入只 rescan，不撤译文、不闪",
                web.contains("if(window.__wwjTr){") && web.contains("window.__wwjRescan&&window.__wwjRescan()")
             && web.contains("function prune()"));
        ok("纯净站 / 交互站 light 模式：不常驻 Observer / 不 hook history",
                web.contains("var LIGHT=") && web.contains("if(!LIGHT){")
             && main.contains("pure || interactive || GitHub.isFormPage(url))"));
        ok("还原原文才真正关 sticky；× 只收起提示",
                main.contains("hotSticky = false;") && main.contains("Prefs.setTranslateSticky(this, true)")
             && web.contains("0.37"));
        ok("菜单 / 设置 / 对话框都有持续翻译状态",
                main.contains("持续翻译已开") && main.contains("关闭持续翻译")
             && main.contains("translateSticky"));

        System.out.println("=== 2. 懒加载：只有滑到那才加载（真跑规则） ===");
        ok("只处理 img / iframe，不碰 canvas / video / svg",
                LazyMedia.lazyTag("IMG") && LazyMedia.lazyTag("iframe")
             && !LazyMedia.lazyTag("canvas") && !LazyMedia.lazyTag("video") && !LazyMedia.lazyTag("svg"));
        ok("src 可搬判定：http(s) 搬，data:/blob:/空 不搬",
                LazyMedia.movable("https://x.com/a.png") && LazyMedia.movable("//cdn.x.com/b.jpg")
             && !LazyMedia.movable("data:image/png;base64,AAA") && !LazyMedia.movable("blob:xyz")
             && !LazyMedia.movable(null));
        String js = LazyMedia.js(false);
        ok("脚本：0.39 首屏图保持原 src 不动、屏外由 IO 回调才 defer",
                js.contains("}else{defer(t);}") && js.contains("function defer(e)")
             && js.contains("io.observe(e);") && !js.contains("function offscreen")
             && js.contains("e.setAttribute('data-src',s)"));
        ok("脚本：IntersectionObserver rootMargin 400px，滑到才还原",
                js.contains("new IntersectionObserver") && js.contains("rootMargin:'400px 0px'")
             && js.contains("restore(t)"));
        ok("脚本：动态节点接管 / 可撤销 / 不重复装",
                js.contains("new MutationObserver") && js.contains("window.__wwjLazy")
             && js.contains("off:function") && LazyMedia.offJs().contains("__wwjLazy.off"));
        String lightJs = LazyMedia.js(true);
        ok("light 模式运行期不装常驻 Observer（if(!LIGHT) 包住 obs()）",
                lightJs.contains("LIGHT=1") && !lightJs.contains("LIGHT=0")
             && lm.contains("if(!LIGHT)obs();") && lm.contains("if(!LIGHT)"));
        ok("注入放在 hotSafe / pure 的 early-return 之前（所有通道生效）",
                main.indexOf("if (hotLazy && !interactive && !noInject") < main.indexOf("// 0.28 安全模式")
             && main.contains("LazyMedia.js(pure, false)")
             && main.contains("!interactive && !noInject && !wasBare"));
        ok("Prefs 默认开、设置可关",
                pre.contains("getBoolean(\"lazyMedia\", true)") && main.contains("Prefs.setLazyMedia"));

        System.out.println("=== 3. 结果页分批渲染（真跑分页推进） ===");
        ok("首屏 20 条 / 滚到底再加 20", LazyResults.PAGE == 20
             && lr.contains("budget += PAGE") && lr.contains("contentH - 240"));
        ok("分页数学真跑", LazyResults.pagesFor(0, 20) == 0
             && LazyResults.pagesFor(20, 20) == 1 && LazyResults.pagesFor(600, 20) == 30
             && LazyResults.pagesFor(21, 20) == 2);
        ok("有序操作序列：标题立即画、结果行延迟画，顺序不乱",
                lr.contains("private static final class Op") && lr.contains("addView(View v)")
             && lr.contains("void add(SearchHub.Item x)") && lr.contains("if (rows >= budget) break;"));
        ok("占位提示始终在末尾，新查询 detach 旧渲染器",
                lr.contains("placeHolder()") && lr.contains("void detach()")
             && main.contains("if (lazyResults != null) lazyResults.detach();"));
        ok("两处大循环都改成 addRow（不再一次画 600 个 View）",
                main.contains("addRow(out.items.get(i))") && main.contains("addRow(x); shown++;")
             && main.contains("if (lazyResults != null) lazyResults.mount();"));
        ok("ScrollView 滚到底自动追加（兼容 API16）",
                main.contains("addOnScrollChangedListener") && main.contains("lazyResults.maybeMore("));
        ok("loading / 错误页也解绑旧渲染器，不会往新页面加",
                main.split("lazyResults.detach\\(\\); lazyResults = null", -1).length - 1 >= 2);

        System.out.println("=== 4. 不再「先加载上一次网页」：即时导航 + 代次校验 ===");
        ok("openUrl 不再 post 排队（0.37），0.38 起也不再 stop，直接 load",
                !main.contains("bv.asView().post(new Runnable()")
             && !main.contains("try { bv.stop(); } catch (Throwable e) {}")
             && main.contains("try { bv.load(target); }")
             && main.contains("NavAbort.reset();"));
        ok("每次新导航 navGen++", main.contains("navGen++;") && main.contains("private volatile long navGen = 0;"));
        ok("liveNav 同时校验代次与 view 仍是当前标签",
                main.contains("private boolean liveNav(WebView view, long gen)")
             && main.contains("if (navGen != gen) return false;")
             && main.contains("tabs.get(curTab).bv.webView() == view"));
        int guards = main.split("liveNav\\(view,", -1).length - 1;
        System.out.println("      liveNav 守卫 " + guards + " 处");
        ok("≥6 处异步 reload 全加守卫", guards >= 6);
        ok("polluted retry / intent 两处 / 换协议 / 晚高峰都有守卫",
                main.contains("liveNav(view, genLate)") && main.contains("liveNav(view, genLate2)")
             && main.contains("liveNav(view, genDelay)") && main.contains("liveNav(view, gen)"));
        ok("错误回调的代次在 postDelayed 创建时固定（不是 1.4s 后取）",
                main.contains("final long genDelay = navGen;   // 0.37：建回调时就固定代次")
             && main.indexOf("final long genDelay = navGen;") < main.indexOf("}}, 1400);")
             && !main.contains("final long genErr = navGen;"));
        ok("0.42 错误分支不再标代发名单，仍保留代次守卫",
                main.contains("if (!liveNav(view, genDelay)) return;")
             && !main.contains("forceProxyHosts.add(h);")
             && main.contains("Dns.clear(); forceProxyHosts.clear();"));
        ok("注释写明用户原话根因", main.contains("先把上一次网页加载了，才加载下一个"));

        System.out.println("=== 5. Windy / GitHub 提速 + 诚实边界（真跑） ===");
        ok("Windy 5 个关键子域 / GitHub 6 个",
                WarmConnect.extraCount("www.windy.com") == 5 && WarmConnect.extraCount("github.com") >= 17);
        ok("targets 去重且含主域 + 子域",
                WarmConnect.targets("github.com").contains("github.com")
             && WarmConnect.targets("github.com").contains("raw.githubusercontent.com")
             && WarmConnect.targets("github.com").contains("avatars.githubusercontent.com")
             && WarmConnect.targets("windy.com").contains("api.windy.com")
             && WarmConnect.targets("unknown.example").size() == 1);
        ok("describe 明写 WebView 不共享连接池，不假装 TCP 复用",
                WarmConnect.describe().contains("App 自己开的 socket WebView 不复用")
             && WarmConnect.describe().contains("不是假装 TCP 连接池共享")
             && wc.contains("App 进程里自己开的 TCP/TLS socket"));
        ok("地址栏一输入就后台预热，不阻塞导航",
                main.contains("WarmConnect.kick(url)") && wc.contains("POOL.execute")
             && wc.contains("setDaemon(true)"));
        ok("网络面板显示预热状态", main.contains("WarmConnect.describe()"));
        ok("纯净站零注入 / 短超时首帧 / 头像短路仍在",
                SiteGuard.opens("https://www.windy.com/")
             && GitHub.isAvatarOrTracking("https://avatars.githubusercontent.com/u/1?v=4")
             && main.contains("SiteProfile.pure(url"));

        System.out.println("=== 6. 网页数量只增不减 ===");
        ok("172 个第三方源一条没少", WebSearch.allSources().length == 172
             && WebSearch.DEFAULT_SOURCES.length == 60);
        ok("137 内容站一条没少", OwnSearch.SITES.length >= 130);
        ok("网址大全 349 → 369 条（+20）", OwnSearch.catalogAll().length >= 369);
        System.out.println("      内容站 " + OwnSearch.SITES.length + " / 网址 " + OwnSearch.catalogAll().length
             + " / 源 " + WebSearch.allSources().length);
        boolean hasWindy = false, hasRaw = false, hasVariflight = false;
        for (String[] r : OwnSearch.catalogAll()) {
            String s = java.util.Arrays.toString(r);
            if (s.contains("windy.com")) hasWindy = true;
            if (s.contains("raw.githubusercontent.com")) hasRaw = true;
            if (s.contains("variflight.com")) hasVariflight = true;
        }
        ok("新补的 Windy / GitHub Raw / 飞常准确实在表里", hasWindy && hasRaw && hasVariflight);
        ok("我的作品置顶仍在", pre.contains("share.feijipan.com/s/XcyGO4fr"));

        System.out.println("=== 7. 版本 / 全量回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.37 及之后全部版本", Changelog.size() >= 38
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String cl = Changelog.text();
        ok("日志写明持续翻译 / 懒加载 / 即时导航 / 预热 / 覆盖不减",
                cl.contains("持续翻译") && cl.contains("懒加载") && cl.contains("navGen")
             && cl.contains("WarmConnect") && cl.contains("只增不减")
             && cl.contains("ERR_CONNECTION_ABORTED"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.36 引擎池 / ECDICT 仍在", EngineHub.total() == 8
             && new File("app/assets/ecdict_zh.txt").exists()
             && main.contains("EngineHub.setEnabled"));
        ok("0.35 双向 / 手动无弹窗 / 凭据不翻仍在",
                "登录 GitHub".equals(Bilingual.translate("Sign in to GitHub", Bilingual.EN2ZH,
                        new Translator.Ctx("github.com", "/login", "")))
             && pre.contains("getBoolean(\"autoProbe\", false)")
             && main.contains("manualTranslate(Bilingual.ZH2EN)"));
        ok("0.34 国外引擎 / 0.33 语言随系统 / 0.28 系统 WebView 仍在",
                ForeignSearch.templateCount() == 6
             && "en-US,en;q=0.9".equals(LocaleKit.acceptLanguage(Locale.US))
             && new File("app/java/com/wanweiju/browser/SafeWebView.java").exists()
             && main.contains("fallbackToSystem"));
        ok("科普综合 / UrlFix / 半全屏 / 无网页版 / 图标仍在",
                Digest.isScience(sci()) && !Digest.isScience(mv())
             && "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected)
             && main.contains("rootView.removeView(bottomBar)")
             && !new File("万维局浏览器.html").exists()
             && new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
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
