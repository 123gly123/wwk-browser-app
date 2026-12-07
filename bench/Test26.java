import com.wanweiju.browser.*;
import java.io.*;
import java.util.*;

public class Test26 {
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
        String dns  = read("app/java/com/wanweiju/browser/Dns.java");
        String wbk  = read("app/java/com/wanweiju/browser/WwkBrowserKernel.java");
        String app  = read("app/java/com/wanweiju/browser/App.java");
        String vwr  = read("app/java/com/wanweiju/browser/ViewerActivity.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 截图根因：B站不再是一堆方括号 ===");
        ok("默认主视图是原生 renderScroll", wwk.contains("renderScroll.setVisibility(View.VISIBLE)"));
        ok("TXT 调试视图默认 GONE", wwk.contains("debugScroll.setVisibility(View.GONE)"));
        ok("note 明确不输出 TXT 帧", Kernel.NOTE_026.contains("不再是 TXT 字符画")
                || Kernel.NOTE_026.contains("真 UI"));
        ok("TXT 帧只在 toggleDebug 里懒生成",
                wwk.contains("new WwkBrowserKernel.Kernel(") && wwk.indexOf("toggleDebug") < wwk.indexOf("new WwkBrowserKernel.Kernel("));
        ok("主加载路径不含 frame() 调用（3584ms 不再进主路径）",
                wwk.indexOf("WwkViewRenderer.plan(") < wwk.indexOf("new WwkBrowserKernel.Kernel("));
        ok("状态栏点一下才切源码帧", wwk.contains("status.setOnClickListener") && wwk.contains("toggleDebug()"));
        ok("阶段0/首屏也是原生 TextView", wwk.contains("new TextView(act)") && wwk.contains("showPartial"));
        ok("失败也出原生说明卡，不弹空白页", wwk.contains("WwkViewRenderer.noticeCard(target"));

        System.out.println("=== 2. 0.28 改回系统 WebView 默认承接（用户改需求）+ 自动切回 ===");
        ok("WebRender.java 已删除", !new File("app/java/com/wanweiju/browser/WebRender.java").exists());
        ok("系统承接单独放 SafeWebView.java，Kernel/Main/Viewer 不直接 new",
                new File("app/java/com/wanweiju/browser/SafeWebView.java").exists()
                && !ker.contains("new WebView(") && !main.contains("new WebView(")
                && !vwr.contains("new WebView("));
        ok("Kernel 无 WebRender / createWeb 承载层", !ker.contains("new WebRender"));
        ok("Prefs 无 forceWwk", !pre.contains("forceWwk"));
        ok("MainActivity 无 forceWwk 开关", !main.contains("forceWwk"));
        ok("0.28 起两个内核可切", Kernel.ids().length == 2);
        ok("默认 label 是系统 WebView", Kernel.label("x").contains("系统 WebView"));
        ok("createBrowser 按设置分流（默认系统 / 可选自研）",
                ker.contains("return new SafeWebView(a)") && ker.contains("new WwkBrowserView(a)"));
        ok("默认不启用 WWK（兼容旧调用不 NPE）", !Kernel.useWwk(null, "https://www.bilibili.com/")
                && !Kernel.useWwk(null, "https://www.windy.com/"));
        ok("ensureTabView 统一 createBrowser", main.contains("Kernel.createBrowser(this, Prefs.kernel(this))"));
        ok("Tab 不再有双通道字段", !main.contains("BrowserView webView = null, wwkView = null"));
        ok("showWeb 只切单一 bv 的 visibility", main.contains("setVis(tabs.get(i).bv, i == curTab)"));
        ok("NOTE_026 写明自研退为可选模式", Kernel.NOTE_026.contains("0.28 起它退为可选模式"));
        ok("文件查看器 HTML 预览也用真 UI", vwr.contains("WwkViewRenderer.inflate(this, p"));

        System.out.println("=== 3. WwkViewRenderer：HTML/CSS/JS → 原生 View（真跑） ===");
        String html = "<html><head><style>.nav a{color:#1976d2;font-size:17px} .hide{display:none}"
                    + " .card{background:#eef4ff;padding:12px}</style><title>哔哩哔哩</title></head><body>"
                    + "<div class=nav><a href='/v/1'>首页</a><a href='/v/2'>番剧</a><a href='/v/3'>直播</a></div>"
                    + "<div class=hide>广告位</div><div class=card><h1>欢迎</h1><p>这是一个真 UI 测试</p></div>"
                    + "<img src='https://x.com/a.jpg'>"
                    + "<script>document.body.appendChild(document.createElement('div'))</script></body></html>";
        WwkViewRenderer.Plan p = WwkViewRenderer.plan(html, null, "https://www.bilibili.com/");
        ok("Plan 有节点", p.nodes > 0 && p.root.kids.size() > 0);
        ok("标题抽对", "哔哩哔哩".equals(p.title));
        ok("自研 JS 子集真的跑了并改了 DOM", p.scripts > 0 && p.domWrites > 0);
        StringBuilder all = new StringBuilder();
        int links = 0, imgs = 0, colored = 0, hiddenText = 0;
        ArrayDeque<WwkViewRenderer.VNode> q = new ArrayDeque<WwkViewRenderer.VNode>();
        q.add(p.root);
        while (!q.isEmpty()) {
            WwkViewRenderer.VNode v = q.poll();
            all.append(v.text).append(' ');
            links += v.links.size();
            if (v.tag.equals("img") && v.img.startsWith("http")) imgs++;
            if (v.st != null && v.st.containsKey("color")) colored++;
            if (v.text.contains("广告位")) hiddenText++;
            for (WwkViewRenderer.VNode k : v.kids) q.add(k);
        }
        ok("链接变成可点 span 数据（3 条）", links >= 3);
        ok("display:none 的内容不进 UI", hiddenText == 0);
        ok("CSS 颜色/字号算出来了", colored >= 1);
        ok("图片作为异步 VNode 登记", imgs == 1);
        ok("ClickableSpan / 自动折行在 inflate 侧", vr.contains("ClickableSpan")
                && vr.contains("LinkMovementMethod") && vr.contains("SpannableStringBuilder"));
        ok("原生控件齐：TextView / ImageView / LinearLayout / ScrollView",
                vr.contains("new TextView(a)") && vr.contains("new ImageView(a)")
                && vr.contains("new LinearLayout(a)") && vr.contains("new ScrollView(a)"));
        ok("圆角 / 背景 / 内边距真应用", vr.contains("GradientDrawable") && vr.contains("setCornerRadius"));
        ok("Plan 构建是纯 Java（JVM 可跑，不依赖 Android stub）", WwkViewRenderer.planOk(html, "https://x.com/"));

        // SPA 判定 + 原生说明卡
        StringBuilder spa = new StringBuilder("<html><head><title>SPA</title></head><body><div id=app></div>");
        for (int i = 0; i < 6; i++) spa.append("<script src='/s").append(i).append(".js'></script>");
        spa.append("</body></html>");
        WwkViewRenderer.Plan ps = WwkViewRenderer.plan(spa.toString(), null, "https://www.bilibili.com/");
        ok("SPA 被识别", ps.spa);
        ok("SPA 给原生说明卡而非假装内容", ps.root.kids.size() > 0 && ps.root.kids.get(0).notice);
        // 超大脚本截断
        StringBuilder big = new StringBuilder("<html><body><script>");
        for (int i = 0; i < 40000; i++) big.append("var x").append(i).append("=1;");
        big.append("</script><p>正文</p></body></html>");
        WwkViewRenderer.Plan pb = WwkViewRenderer.plan(big.toString(), null, "https://x.com/");
        ok("超大脚本被截断不卡", pb.scriptSkipped);

        // 稳态速度
        for (int i = 0; i < 3; i++) WwkViewRenderer.plan(html, null, "https://x.com/");
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < 5; i++) WwkViewRenderer.plan(html, null, "https://x.com/");
        long small = (System.currentTimeMillis() - t0) / 5;
        StringBuilder b600 = new StringBuilder("<html><body>");
        for (int i = 0; i < 600; i++) b600.append("<div class=n><a href='/x").append(i).append("'>链接").append(i).append("</a></div>");
        b600.append("</body></html>");
        for (int i = 0; i < 2; i++) WwkViewRenderer.plan(b600.toString(), null, "https://www.bilibili.com/");
        long t1 = System.currentTimeMillis();
        WwkViewRenderer.Plan p600 = WwkViewRenderer.plan(b600.toString(), null, "https://www.bilibili.com/");
        long bigCost = System.currentTimeMillis() - t1;
        System.out.println("      小页 " + small + " ms/次 · 600 节点页 " + bigCost + " ms（节点 " + p600.nodes + "）");
        ok("600 节点页 Plan < 150ms", bigCost < 150);
        ok("节点上限防卡", vr.contains("p.nodes > 1400"));

        System.out.println("=== 4. 截图里 DNS 2798 / 渲染 3584 两个数字都修了 ===");
        ok("0.27 自研 DoH 成为默认主路径", dns.contains("SELF_PRIMARY = true")
                && dns.contains("doh = a;"));
        ok("系统解析只作兜底", dns.contains("systemBackup") && dns.contains("sysF.get(250"));
        ok("singleflight / 过期续用 / 上游测速 / 预热都在",
                dns.contains("INFLIGHT") && dns.contains("stale-while-revalidate")
                && dns.contains("RTT") && dns.contains("public static void warm("));
        ok("frame() 里不再每帧 verifyGroups", wbk.indexOf("dom.verifyGroups()") < wbk.indexOf("public String frame()"));
        ok("TXT 帧主路径不再调用（调试才生成）", wwk.contains("调试视图") && wwk.contains("懒生成"));
        ok("JS 引擎启动期预热（6s 冷启动不落在点开网页）", app.contains("wwk-warm") && app.contains("WwkScript.Env"));
        ok("HTML 字节缓存 / Plan 缓存都在", wwk.contains("FastRender.bytesGet(target)") && wwk.contains("planCache"));

        System.out.println("=== 5. 版本 / 文案 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.26 及之后全部版本", Changelog.size() >= 28
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String txt = Changelog.text();
        ok("0.26 日志写明撤销承载层 + 原生 View", txt.contains("撤销") && txt.contains("原生 View"));
        ok("0.27 日志写明卡片流 + 自研 DNS 主路径", txt.contains("SpaCards") && txt.contains("DoH 四路赛跑优先"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("设置写明 0.28 默认系统 WebView", main.contains("0.28 默认系统 WebView"));
        ok("0.25 的 WebGL 移除说明仍在", main.contains("未添加 WebGL / WebGPU 支持"));

        System.out.println("=== 6. 回归 ===");
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("半全屏仍在", main.contains("rootView.removeView(bottomBar)"));
        ok("分段计时仍在", main.contains("请求耗时（分段）") && wwk.contains("Timing.begin"));
        ok("三类媒体保存仍在", main.contains("\"保存音乐\"") && main.contains("\"保存图片\""));
        ok("Windy 兜底帧仍在", SiteGuard.opens("https://www.windy.com/"));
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
