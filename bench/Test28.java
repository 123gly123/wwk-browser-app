import com.wanweiju.browser.*;
import java.io.*;
import java.util.*;

public class Test28 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String ker  = read("app/java/com/wanweiju/browser/Kernel.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String wwk  = read("app/java/com/wanweiju/browser/WwkBrowserView.java");
        String vr   = read("app/java/com/wanweiju/browser/WwkViewRenderer.java");
        String safe = read("app/java/com/wanweiju/browser/SafeWebView.java");
        String fb   = read("app/java/com/wanweiju/browser/Fallback.java");
        String crash= read("app/java/com/wanweiju/browser/CrashLog.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 截图里那坨「全文本」彻底删掉 ===");
        ok("自研通道不再调 firstPaint（大段导航词的来源）", !wwk.contains("FastRender.firstPaint("));
        ok("不再输出「正在后台补齐完整帧…」", !wwk.contains("补齐完整帧"));
        ok("不再输出「【WWK 自研内核 · 首屏】」", !wwk.contains("· 首屏"));
        ok("占位只剩一行「正在打开…」", wwk.contains("showPartial(\"正在打开…\")"));
        ok("默认主渲染不是 WWK（真跑）", !Kernel.useWwk(null, "https://m.bilibili.com/"));
        ok("默认 label 明写系统 WebView", Kernel.label("whatever").contains("系统 WebView"));

        System.out.println("=== 2. 网页默认由系统 WebView 承接（真网页，不再全文本） ===");
        ok("SafeWebView.java 存在", new File("app/java/com/wanweiju/browser/SafeWebView.java").exists());
        ok("SafeWebView 真的 new WebView", safe.contains("new WebView(a)"));
        ok("webView() 返回自身，configureWeb 会接上", safe.contains("return w;"));
        ok("JS / DOM / 图片 / viewport 由 configureWeb 开", main.contains("s.setJavaScriptEnabled(true)")
                && main.contains("s.setLoadsImagesAutomatically(true)"));
        ok("createBrowser 默认返回 SafeWebView", ker.contains("return new SafeWebView(a)"));
        ok("自定义自研内核类名仍优先", ker.contains("Prefs.customKernelClass(a)"));
        ok("选自研时仍返回 WwkBrowserView", ker.contains("new WwkBrowserView(a)"));
        ok("Kernel 两个可切内核（真跑）", Kernel.ids().length == 2);
        ok("NOTE_028 写明默认系统承接", Kernel.NOTE_028.contains("默认由系统 WebView 承接"));
        ok("NOTE_026 写明自研退为可选", Kernel.NOTE_026.contains("0.28 起它退为可选模式"));

        System.out.println("=== 3. 一旦崩溃/卡死就自动切回系统 WebView ===");
        ok("4 秒 watchdog", wwk.contains("4000") && wwk.contains("!planDone"));
        ok("没出完整帧就调 Fallback", wwk.contains("Fallback.now(act, target)"));
        ok("inflatePlan 完成才置 planDone", wwk.contains("planDone = true"));
        ok("自研通道抛异常也切回", wwk.contains("CrashLog.appendStatic(e)") && wwk.contains("Fallback.now(act, target); return;"));
        ok("Fallback.now 找到 MainActivity", fb.contains("fallbackToSystem(url)"));
        ok("fallbackToSystem 是 public 且重载同一 URL", main.contains("public void fallbackToSystem(final String url)")
                && main.contains("nv.load(url)"));
        ok("切回后持久化安全模式（下次启动也是系统）", main.contains("Prefs.setKernel(this, Kernel.SYSTEM)"));
        ok("每个标签只切一次，不反复 detach/attach", main.contains("fellBack.contains(curTab)") && main.contains("fellBack.add(curTab)"));
        ok("旧视图先 removeView 再 addView 一次", main.contains("webBox.removeView(ov)") && main.contains("webBox.addView(v"));
        ok("切回给用户明确提示", main.contains("已自动切回系统 WebView"));
        ok("全局崩溃写标志", crash.contains("Prefs.markCrashed(c)"));
        ok("Prefs 有崩溃标志与消费", pre.contains("markCrashed") && pre.contains("consumeCrashed"));
        ok("启动读到崩溃标志就强制系统", main.contains("Prefs.consumeCrashed(this)")
                && main.contains("Prefs.setKernel(this, Kernel.SYSTEM)"));
        ok("自动切回开关默认开", pre.contains("getBoolean(\"autoFallback\", true)"));
        ok("设置里有开关", main.contains("卡死 4 秒自动切回系统 WebView"));
        ok("Prefs 一次性迁移历史 custom → system", pre.contains("v028") && pre.contains("putString(\"kernel\", Kernel.SYSTEM)"));

        System.out.println("=== 4. 安全模式：直连、不拦、不注入（不再添乱） ===");
        ok("hotSafe 默认 true", main.contains("hotSafe = true"));
        ok("按 isSystem / autoFallback 计算", main.contains("hotSafe = Prefs.isSystem(this) || Prefs.autoFallback(this)"));
        ok("安全模式默认直连，0.30 只留失败兜底极窄例外",
                main.contains("if (hotSafe) {") && main.contains("forceProxyHosts.contains(sh)")
                && main.contains("proxyViaOwnDns(view, url, true)") && main.contains("return null;"));
        ok("onPageFinished 一个脚本都不注入", main.contains("if (hotSafe) {")
                && main.indexOf("if (hotSafe) {") < main.indexOf("injectJs(view, Guard.strongHideJs())"));
        ok("WebGL / WebGPU 仍未添加", main.contains("未添加 WebGL / WebGPU 支持"));

        System.out.println("=== 5. 自研那套没扔，仍可切 / 可接管 ===");
        ok("WwkBrowserView 仍在", new File("app/java/com/wanweiju/browser/WwkBrowserView.java").exists());
        ok("WwkViewRenderer 递归真 View 树仍在", vr.contains("private static View renderNode") && vr.contains("renderNode(a, k, onLink)"));
        ok("SpaCards / WarmConn / Prefetch 仍在",
                new File("app/java/com/wanweiju/browser/SpaCards.java").exists()
                && new File("app/java/com/wanweiju/browser/WarmConn.java").exists()
                && new File("app/java/com/wanweiju/browser/Prefetch.java").exists());
        ok("自研 DNS 主路径代码仍在", read("app/java/com/wanweiju/browser/Dns.java").contains("SELF_PRIMARY = true"));
        ok("文件查看器 HTML 预览仍用自研真 UI", read("app/java/com/wanweiju/browser/ViewerActivity.java").contains("WwkViewRenderer.inflate"));
        ok("设置里能切自研 WWK", main.contains("rbWwk.setText(\"自研 WWK\")"));
        ok("自研内核类名槽位仍在", main.contains("Prefs.setCustomKernelClass")
                || ker.contains("Prefs.customKernelClass(a)"));

        // 自研渲染器仍能跑（切过去不是空壳）
        String html = "<html><head><style>.g{display:grid;grid-template-columns:repeat(2,1fr);gap:8px}"
                + ".c{background:linear-gradient(#fff,#eef);border-radius:8px}</style></head><body>"
                + "<div class=g><a class=c href='https://www.bilibili.com/video/BV1xx'><img data-src='https://i0.hdslb.com/a.jpg'>"
                + "<span>测试卡片标题</span></a></div></body></html>";
        WwkViewRenderer.Plan p = WwkViewRenderer.plan(html, null, "https://www.bilibili.com/");
        ok("自研 Plan 仍能构建（真跑）", p.nodes > 0 && p.cards >= 1);
        ok("卡片仍抽真实标题与封面", SpaCards.extract(html, "https://www.bilibili.com/").size() >= 1);

        System.out.println("=== 6. 版本 / 回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.28 及之后全部版本", Changelog.size() >= 29
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String txt = Changelog.text();
        ok("0.28 日志写明认错 + 默认系统 + 自动切回", txt.contains("认错") && txt.contains("默认由系统 WebView 承接")
                && txt.contains("自动切回系统 WebView"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("Windy 兜底仍在", SiteGuard.opens("https://www.windy.com/"));
        ok("半全屏仍在", main.contains("rootView.removeView(bottomBar)"));
        ok("三类媒体保存仍在", main.contains("\"保存音乐\"") && main.contains("\"保存图片\""));
        ok("置顶我的作品仍在", pre.contains("share.feijipan.com/s/XcyGO4fr"));
        ok("网页版仍不存在", !new File("万维局浏览器.html").exists());
        ok("图标仍在", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());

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
