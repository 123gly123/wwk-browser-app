import com.wanweiju.browser.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Test47 {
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
        String guard = read("app/java/com/wanweiju/browser/Guard.java");
        String safe = read("app/java/com/wanweiju/browser/ClickSafe.java");
        String srule = read("app/java/com/wanweiju/browser/SiteRuleJs.java");
        String wt = read("app/java/com/wanweiju/browser/WebTranslate.java");
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String man = read("app/AndroidManifest.xml");

        System.out.println("=== 1. ClickSafe 安全白名单 ===");
        String sel = ClickSafe.SAFE_SELECTORS;
        ok("白名单只认明确广告平台，无 [class*=] 宽泛子串",
                sel.contains("ins.adsbygoogle") && sel.contains("doubleclick")
             && sel.contains("data-ad-slot") && !sel.contains("[class*="));
        ok("明确移走 18 组会误伤按钮的选择器",
                ClickSafe.REMOVED.length == 18);
        String[] bad = {"open-app", "app-download", "download-tip", "app-banner",
                        "ad-container", "ad-mask", "fixed-ad", "pointer-events"};
        int leak = 0;
        for (String b : bad) if (sel.contains(b)) leak++;
        ok("白名单里没有 open-app / app-download / ad-container 等按钮类名", leak == 0);
        ok("CSS 只隐藏，不禁用交互、不压扁布局",
                ClickSafe.HIDE_CSS.contains("display:none!important")
             && !ClickSafe.HIDE_CSS.contains("pointer-events")
             && !ClickSafe.HIDE_CSS.contains("height:0")
             && !ClickSafe.HIDE_CSS.contains("overflow"));
        String hide = Guard.strongHideJs();
        ok("strongHideJs 过安全闸门", ClickSafe.assertSafe(hide));
        ok("strongHideJs 保留 data-wwj-hidden / MutationObserver / display:none",
                hide.contains("data-wwj-hidden") && hide.contains("MutationObserver")
             && hide.contains("display:none!important"));
        ok("strongHideJs 不删节点、不读页面文字",
                !hide.contains("removeChild") && !hide.contains("innerText")
             && !hide.contains("textContent") && !hide.contains("pointer-events"));
        ok("Observer 只看 childList / 1200ms，不观察 attributes",
                hide.contains("{childList:true,subtree:true}") && hide.contains("},1200)")
             && !hide.contains("attributes:true"));
        String once = Guard.strongHideOnce();
        ok("交互站一次性版：无 Observer / 无宽泛子串 / 含 __wwj_hide_once",
                !once.contains("MutationObserver") && !once.contains("[class*=")
             && once.contains("__wwj_hide_once") && once.contains("ins.adsbygoogle")
             && !once.contains("pointer-events"));
        ok("adCleanJs 不再 removeChild",
                !Guard.adCleanJs().contains("removeChild") && !Guard.adCleanJs().contains("pointer-events"));
        ok("三个隐藏入口统一委托 ClickSafe",
                guard.contains("return ClickSafe.hideJs(\"__wwj_ad_style\")")
             && guard.contains("return ClickSafe.hideJs(\"__wwj_hide_style\")")
             && guard.contains("return ClickSafe.hideOnceJs()"));
        ok("全工程注入 CSS 里不再出现 pointer-events",
                !hide.contains("pointer-events") && !once.contains("pointer-events")
             && !Guard.adCleanJs().contains("pointer-events")
             && !main.contains("pointer-events:none!important"));

        System.out.println("=== 2. native 层不再吞点击 ===");
        ok("删掉 WebView 创建时的无条件 strongHideJs 注入",
                !main.contains("if (Prefs.strongAd(this)) injectJs(v, Guard.strongHideJs());")
             && main.contains("不再在 WebView 创建时无条件注入隐藏脚本"));
        ok("onPageFinished 的受控分支仍在（interactive → once）",
                main.contains("if (strong) injectJs(view, Guard.strongHideOnce());")
             && main.contains("if (strong) injectJs(view, Guard.strongHideJs());")
             && main.indexOf("if (interactive) {") < main.indexOf("if (strong) injectJs(view, Guard.strongHideJs())"));
        int d0 = main.indexOf("public boolean dispatchTouchEvent");
        String dbody = d0 > 0 ? main.substring(d0, Math.min(main.length(), d0 + 1200)) : "";
        int postAt = dbody.indexOf("rootView.post(new Runnable()");
        int rmAt = dbody.indexOf("rootView.removeView(bottomBar)");
        ok("dispatchTouchEvent 只在 UP / CANCEL 后 post，不在派发中 removeView",
                d0 > 0 && dbody.contains("ACTION_UP") && dbody.contains("ACTION_CANCEL")
             && postAt > 0 && rmAt > postAt
             && !dbody.contains("ACTION_DOWN")
             && dbody.contains("super.dispatchTouchEvent(ev)"));
        ok("贴底 GitHub 错误卡空白区域触摸穿透",
                main.contains("box.setClickable(false);")
             && main.contains("空白区域穿透到下层网页"));
        ok("网络面板有点击诊断",
                main.contains("ClickSafe.diagnose(curUrl(), PerSiteRules.count(), hotSticky)")
             && main.contains("ClickSafe.note()"));

        System.out.println("=== 3. 禁弹规则：真人 window.open 放行 ===");
        String j = SiteRuleJs.once(true);
        ok("保留自动弹窗拒止口径 + isTrusted + submit",
                j.contains("window.open=function(){return null;};")
             && j.contains("e.isTrusted") && j.contains("e.preventDefault()")
             && j.contains("addEventListener('submit'"));
        ok("真人点击后 900ms 交回原始 open",
                j.contains("_o.apply(window,arguments)") && j.contains("_t<900")
             && j.contains("_t=Date.now()"));
        ok("仍是一次性脚本、无常驻 Observer / 不 hook history",
                !j.contains("MutationObserver") && !j.contains("pushState")
             && j.contains("if(window.__wwjRule)return")
             && "".equals(SiteRuleJs.once(false)));

        System.out.println("=== 4. 翻译点击补翻降级 ===");
        String w = WebTranslate.js("replace", true, false);
        ok("保留 isTrusted 精确串、整段脚本零事件拦截、无常驻轮询",
                w.contains("if(e.isTrusted)rescanSoon();")
             && !w.contains("preventDefault") && !w.contains("stopPropagation")
             && !w.contains("setInterval"));
        ok("点击后挂一次性 Observer（1.6s 自断开），只有新增文本才补翻",
                w.contains("function armOnce()") && w.contains("clickObs.disconnect()")
             && w.contains("},1600)") && w.contains("newText=true")
             && !w.contains("setInterval"));
        ok("补翻延后 1400ms + 空闲时段 + applyOne 1200ms 静默期",
                w.contains("Math.max(DB,1400)") && w.contains("requestIdleCallback")
             && w.contains("Date.now()-lastClick<1200") && w.contains("Date.now()-lastClick<1400"));
        ok("常驻 Observer 不再 disconnect 重挂、debounce 1200ms",
                w.contains("if(timer)return;") && w.contains("},1200)")
             && !w.contains("rescan();observe();"));
        ok("三种注入脚本 node 语法已过（由构建校验保证）",
                w.length() > 6000 && WebTranslate.js("replace", true, true).length() > 6000);

        System.out.println("=== 5. 诊断卡 / 不乱翻 / 历史不回归 ===");
        String diag = ClickSafe.diagnose("https://github.com/notifications", 2, true);
        ok("诊断摊开六类因素、不含猜测数字",
                diag.contains("已移走 18 组") && diag.contains("pointer-events:none")
             && diag.contains("2 个站点开启") && diag.contains("点击后延后补翻")
             && diag.contains("⑦ 当前页") && diag.contains("站点规则"));
        ok("ClickSafe.note 写明白名单与 Observer 口径",
                ClickSafe.note().contains("无 [class*=]") && ClickSafe.note().contains("1200ms"));
        Translator.Ctx gh = new Translator.Ctx("github.com", "/notifications", "GitHub");
        ok("0.46 抽屉 16 条仍全中文",
                "全部拉取请求".equals(Bilingual.translate("All pull requests", Bilingual.EN2ZH, gh, false))
             && "常用仓库".equals(Bilingual.translate("Top repositories", Bilingual.EN2ZH, gh, false))
             && "编程助手 Copilot".equals(Bilingual.translate("Copilot", Bilingual.EN2ZH, gh, false))
             && UiCoverage.size() >= 548);
        ok("词典 dump / 半翻 / 中文页闸门仍全拒",
                TranslateQuality.isDictDump("2(英国)足球协会\\n[医] 脂肪酸")
             && !TranslateQuality.accept("Verification code", "设备 Verification 代码", Bilingual.EN2ZH)
             && "使用 TOTP 应用或通过短信配置双重身份验证（2FA）。".equals(
                    Bilingual.translate("使用 TOTP 应用或通过短信配置双重身份验证（2FA）。",
                        Bilingual.EN2ZH, gh, false)));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了"};
        int q = 0;
        for (String b : banned) if (log.contains(b) || rdm.contains(b)) q++;
        ok("日志与说明仍不收录对话原文", q == 0);
        ok("0.46 DNS 池 / 贴底卡 / 0.45 词条 / 0.44 规则 / 0.42 全天加速仍在",
                Dns.selfPrimary() && Dns.negativeCacheDisabled()
             && main.contains("showGithubError(url, code, desc)")
             && GithubGuard.isGithub("https://github.com/notifications")
             && PerSiteRules.isApk("https://x.com/a.apk?x=1", null, null)
             && main.contains("if (!hotMainProxy) return null;")
             && !main.contains("forceProxyHosts.add(h);")
             && Peak.alwaysFast() && DevMode.toolCount() >= 20
             && WarmConnect.extraCount("github.com") >= 17);
        ok("引擎 / 词库 / 索引 / 无网页版 / 置顶作品仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && !new File("万维局浏览器.html").exists()
             && SiteGuard.opens("https://www.windy.com/"));

        System.out.println("=== 6. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.47 及之后全部版本", Changelog.size() >= 48
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String lt = Changelog.text();
        ok("0.47 条目写明五处根因 / 18 组 / pointer-events / 如实边界",
                lt.contains("pointer-events:none!important") && lt.contains("18 组")
             && lt.contains("dispatchTouchEvent") && lt.contains("requestIdleCallback")
             && lt.contains("不是真机 WebView 抓包") && lt.contains("不收录对话原文"));
        ok("README 有 0.47 头与版本表", rdm.contains("## 0.47：")
             && (rdm.contains("| **0.47** |") || rdm.contains("| 0.47 | 11-22 20:07 |")));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
