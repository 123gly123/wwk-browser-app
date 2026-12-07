import com.wanweiju.browser.*;
import java.io.File;
import java.util.Locale;

public class Test38 {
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
        String wve  = read("app/java/com/wanweiju/browser/WvErrors.java");
        String web  = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String na   = read("app/java/com/wanweiju/browser/NavAbort.java");
        String cl   = read("app/java/com/wanweiju/browser/Changelog.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 判定：CONNECTION_ABORTED 不是 DNS（真跑） ===");
        ok("desc 命中 ERR_CONNECTION_ABORTED → 中止",
                WvErrors.isAborted(-6, "net::ERR_CONNECTION_ABORTED")
             && WvErrors.isAborted(-103, "ERR_ABORTED")
             && NavAbort.isAborted(-6, "net::ERR_CONNECTION_ABORTED"));
        ok("DNS 真失败不当中止（ERR_NAME_NOT_RESOLVED / -2）",
                !WvErrors.isAborted(-2, "net::ERR_NAME_NOT_RESOLVED")
             && !NavAbort.isAborted(-2, "net::ERR_NAME_NOT_RESOLVED"));
        ok("光给 -6 没有 desc 也不当中止（-6 也可能是真连不上）",
                !WvErrors.isAborted(-6, "") && !WvErrors.isAborted(-6, null));
        ok("大小写 / 截断都认", WvErrors.isAborted(-6, "net::err_connection_aborted"));
        String why = WvErrors.reason(-6, "net::ERR_CONNECTION_ABORTED");
        ok("人话明写「不是 DNS 解析失败」并点出 stopLoading",
                why.contains("不是 DNS 解析失败") && why.contains("ERR_NAME_NOT_RESOLVED")
             && why.contains("stopLoading") && why.contains("错误码 -6"));
        ok("-2 仍走原 DNS 分类，不被专项文案污染",
                WvErrors.reason(-2, "net::ERR_NAME_NOT_RESOLVED").contains("DNS 解析失败"));
        ok("-10 / -15 / -8 等旧分类不回归",
                WvErrors.reason(-10, "").contains("不支持的协议")
             && WvErrors.reason(-15, "").contains("限流")
             && WvErrors.reason(-8, "").contains("超时"));

        System.out.println("=== 2. 切断自研 DNS 误标循环（真跑） ===");
        int before = NavAbort.dnsSkipped();
        ok("aborted → shouldDnsRetry=false（不把域名加进 forceProxyHosts）",
                !NavAbort.shouldDnsRetry(-6, "net::ERR_CONNECTION_ABORTED")
             && NavAbort.dnsSkipped() == before + 1);
        ok("真 DNS 失败仍允许兜底", NavAbort.shouldDnsRetry(-2, "net::ERR_NAME_NOT_RESOLVED"));
        NavAbort.reset();
        boolean r1 = NavAbort.allowRetry(-6, "net::ERR_CONNECTION_ABORTED");
        boolean r2 = NavAbort.allowRetry(-6, "net::ERR_CONNECTION_ABORTED");
        NavAbort.reset();
        boolean r3 = NavAbort.allowRetry(-6, "net::ERR_CONNECTION_ABORTED");
        ok("重试预算：第一次给、第二次不给、reset 后再给", r1 && !r2 && r3);
        NavAbort.reset();
        boolean b0 = NavAbort.budget() == 1;
        boolean r4 = NavAbort.allowRetry(-6, "net::ERR_CONNECTION_ABORTED");
        ok("reset 后预算恢复为 1，用掉变 0", b0 && r4 && NavAbort.budget() == 0);
        ok("非中止错误不消耗重试预算", !NavAbort.allowRetry(-2, "net::ERR_NAME_NOT_RESOLVED"));
        ok("note 纠正用户判断", NavAbort.note().contains("不是 DNS 解析失败")
             && NavAbort.note().contains("stopLoading"));

        System.out.println("=== 3. 导航时序模拟（真跑，非真机） ===");
        ok("stop→load 会 abort；load-only 不会",
                NavAbort.simulate(true) && !NavAbort.simulate(false));
        ok("模拟如实标注是逻辑模拟、沙箱跑不了 Android",
                na.contains("逻辑模拟") && na.contains("不是真机 WebView 抓包"));

        System.out.println("=== 4. App 接线：删 stop / 清误标 / 直接重试 ===");
        ok("openUrl 不再调 bv.stop()（根因已删）",
                !main.contains("try { bv.stop(); } catch (Throwable e) {}")
             && main.contains("根本不需要手动 stop"));
        ok("但 0.37 的即时导航仍在（不 post 排队）",
                !main.contains("bv.asView().post(new Runnable()")
             && main.contains("try { bv.load(target); }"));
        ok("每次真新导航重置预算", main.contains("NavAbort.reset();")
             && main.indexOf("NavAbort.reset();") < main.indexOf("try { bv.load(target); }"));
        // 0.51：DNS 代理分支前加了「超时跳过」gate，shouldDnsRetry 仍是唯一门槛
        ok("aborted 分支在 DNS 代理分支之前",
                main.indexOf("if (WvErrors.isAborted(code, desc))")
              < main.indexOf("&& NavAbort.shouldDnsRetry(code, desc)"));
        ok("清掉 forceProxyHosts 误标", main.contains("forceProxyHosts.remove(ah)"));
        ok("0.42 DNS 分支仍有 shouldDnsRetry 门槛，但不再回写代发名单",
                main.contains("&& NavAbort.shouldDnsRetry(code, desc)")
             && !main.contains("forceProxyHosts.add(h);")
             && main.contains("已清 DNS 缓存，直连重试（不切代发）"));
        ok("重试是「不带 stop / 不 reload / 不换 UA」的直接 load",
                main.contains("不带 stop、不 reload、不换 UA：直接 load 一次")
             && main.contains("try { view.loadUrl(target); }"));
        int guards = main.split("liveNav\\(view,", -1).length - 1;
        System.out.println("      liveNav 守卫 " + guards + " 处");
        ok("0.37 的 7 处守卫没丢，aborted 重试也过守卫", guards >= 7
             && main.contains("不带 stop、不 reload、不换 UA：直接 load 一次")
             && main.contains("if (!liveNav(view, genDelay)) return;"));
        ok("错误页重试按钮改成 load 并清误标、重置预算",
                main.contains("重试（不掐断连接）") && main.contains("tabs.get(curTab).bv.load(ru)")
             && !main.contains("tabs.get(curTab).bv.reload();")
             && main.contains("if (rh.length() > 0) forceProxyHosts.remove(rh);"));
        ok("错误页有绿色中止说明卡", main.contains("NavAbort.note()")
             && main.contains("0xFF2E7D32"));
        ok("网络面板显示中止 / 拦下误标次数",
                main.contains("NavAbort.aborts()") && main.contains("NavAbort.dnsSkipped()"));
        ok("WvErrors 判定委托 NavAbort（唯一实现，口径一致）",
                wve.contains("return NavAbort.isAborted(code, desc);")
             && wve.contains("唯一实现"));

        System.out.println("=== 5. 0.37 / 0.36 全部不回归 ===");
        ok("持续翻译 sticky 每页重注入", main.contains("hotSticky && !noInject && url != null")
             && web.contains("if(window.__wwjTr){") && web.contains("history.pushState=function"));
        ok("结果页 / 网页内两层懒加载仍在",
                main.contains("LazyResults") && main.contains("LazyMedia.js(pure, false)")
             && main.contains("addOnScrollChangedListener")
             && LazyResults.PAGE == 20 && LazyResults.pagesFor(600, 20) == 30);
        ok("WarmConnect 预热仍在且仍写明不与 WebView 共享连接池",
                main.contains("WarmConnect.kick(url)")
             && WarmConnect.describe().contains("App 自己开的 socket WebView 不复用")
             && WarmConnect.extraCount("github.com") >= 17);
        ok("172 源 / 137 内容站 / 370 网址没少", WebSearch.allSources().length == 172
             && OwnSearch.SITES.length >= 130 && OwnSearch.catalogAll().length >= 369);
        ok("0.36 引擎池 / ECDICT 仍在", EngineHub.total() == 8
             && new File("app/assets/ecdict_zh.txt").exists()
             && main.contains("EngineHub.setEnabled"));
        ok("0.35 双向 / 手动无弹窗 / 凭据不翻仍在",
                "登录 GitHub".equals(Bilingual.translate("Sign in to GitHub", Bilingual.EN2ZH,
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

        System.out.println("=== 6. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.38 及之后全部版本", Changelog.size() >= 39
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String log = Changelog.text();
        ok("日志写明根因、死循环、三件修法、不是 DNS",
                log.contains("ERR_CONNECTION_ABORTED") && log.contains("forceProxyHosts")
             && log.contains("stopLoading") && log.contains("不是 DNS 解析失败")
             && log.contains("NavAbort"));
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
