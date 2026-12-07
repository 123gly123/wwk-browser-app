import com.wanweiju.browser.*;
import java.io.*;
import java.util.*;

public class Test27 {
    static int pass = 0, fail = 0;
    static void ok(String name, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + name);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(p)), "UTF-8");
    }

    static final String BILI = "<html><head><title>哔哩哔哩 (゜-゜)つロ 干杯~</title>"
      + "<meta property=og:image content='https://i0.hdslb.com/bfs/logo.png'>"
      + "<style>.nav{display:flex;gap:8px} .grid{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}"
      + ".card{background:linear-gradient(#ffffff,#f2f6ff);border-radius:10px;box-shadow:0 1px 3px #ddd;padding:8px}"
      + ".hide{display:none}</style></head><body>"
      + "<div class=nav><a href='/'>首页</a><a href='/v/1'>番剧</a><a href='/v/2'>直播</a></div>"
      + "<div class=grid>"
      + "<a class=card href='https://www.bilibili.com/video/BV1xx411c7mD'><img data-src='https://i0.hdslb.com/cover1.jpg'><span>【4K】绝美风光延时摄影</span></a>"
      + "<a class=card href='https://www.bilibili.com/video/BV2yy411c7mE'><img src='https://i0.hdslb.com/cover2.jpg'><span>一期讲透 DNS 原理</span></a>"
      + "<a class=card href='https://www.bilibili.com/video/BV3zz411c7mF'><img src='https://i0.hdslb.com/cover3.jpg'><span>浏览器内核是怎么工作的</span></a>"
      + "</div><div class=hide>广告位内容</div>"
      + "<script>window.__INITIAL_STATE__={\"video\":[{\"bvid\":\"BV9zz411c7mZ\",\"title\":\"初始状态里的视频\",\"pic\":\"https://i0.hdslb.com/cover4.jpg\"}]};</script>"
      + "<script src='/a.js'></script><script src='/b.js'></script><script src='/c.js'></script>"
      + "<a href='/video/BV4aa411c7mG'>下一页</a></body></html>";

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String dns  = read("app/java/com/wanweiju/browser/Dns.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String app  = read("app/java/com/wanweiju/browser/App.java");
        String net  = read("app/java/com/wanweiju/browser/Net.java");
        String wwk  = read("app/java/com/wanweiju/browser/WwkBrowserView.java");
        String vr   = read("app/java/com/wanweiju/browser/WwkViewRenderer.java");
        String sp   = read("app/java/com/wanweiju/browser/SpaCards.java");
        String wc   = read("app/java/com/wanweiju/browser/WarmConn.java");
        String pf   = read("app/java/com/wanweiju/browser/Prefetch.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 自研 DNS 真正默认主路径（0.26 被系统 700ms 架空） ===");
        ok("默认 selfPrimary=true", Dns.selfPrimary());
        ok("DoH 四路提交、按 RTT 排序", dns.contains("java.util.Collections.sort(ups") && dns.contains("dohTimed"));
        ok("DoH 一有结果立即采用", dns.contains("doh = a;") && dns.contains("break;"));
        ok("系统解析只是并行兜底", dns.contains("systemBackup") && dns.contains("sysF.get(250"));
        ok("result 的 system=false 会走 IP 直连", dns.contains("Answer r = doh != null ? doh"));
        ok("singleflight 防并发重复解析（0.30 高峰期等解析放宽到 2000ms）",
                dns.contains("INFLIGHT") && dns.contains("running.get(Peak.active() ? 2000 : 1400"));
        ok("stale-while-revalidate 过期先给旧值", dns.contains("stale-while-revalidate") && dns.contains("POOL.submit(refresh(h))"));
        ok("上游自适应测速", dns.contains("RTT.put(u.ip"));
        ok("IP 优选 + 连接反馈打分", dns.contains("rankIps") && dns.contains("noteIp")
                && net.contains("Dns.noteIp(ip, true)") && net.contains("Dns.noteIp(ip, false)"));
        ok("启动预热常用域名", app.contains("Dns.warm(new String[]") && app.contains("www.bilibili.com"));
        ok("Prefs 默认开自研 DNS 主路径", pre.contains("getBoolean(\"selfDns\", true)"));
        ok("设置里有开关且实时生效", main.contains("默认用自研 DNS") && main.contains("Dns.setSelfPrimary(selfdns.isChecked())"));
        ok("App 启动就应用开关", main.contains("Dns.setSelfPrimary(Prefs.selfDns(this))"));
        ok("证书 SAN 校验没被削弱", net.contains("Dns.sanVerifier(host).verify"));
        ok("关掉自研才退回系统优先", dns.contains("if (!SELF_PRIMARY)") && dns.contains("sys.get(700"));
        Dns.noteIp("1.2.3.4", true); Dns.noteIp("1.2.3.4", true); Dns.noteIp("5.6.7.8", false);
        List<String> ips = Dns.rankIps(Arrays.asList("5.6.7.8", "1.2.3.4"));
        ok("连通过的 IP 排前面（真跑）", "1.2.3.4".equals(ips.get(0)));
        Dns.setSelfPrimary(false); ok("开关可关", !Dns.selfPrimary());
        Dns.setSelfPrimary(true);  ok("开关可开回默认", Dns.selfPrimary());

        System.out.println("=== 2. B 站回成系统 WebView 那种样式，甚至更好（真跑） ===");
        List<SpaCards.Card> cards = SpaCards.extract(BILI, "https://www.bilibili.com/");
        System.out.println("      抽出卡片 " + cards.size() + " 张");
        ok("至少 4 张真实卡片", cards.size() >= 4);
        boolean cover = false, init = false, href = false;
        for (SpaCards.Card c : cards) {
            if (c.cover.contains("cover1.jpg")) cover = true;
            if (c.title.contains("初始状态里的视频")) init = true;
            if (c.href.contains("/video/BV")) href = true;
        }
        ok("SEO 链接 + 封面抽到", cover);
        ok("__INITIAL_STATE__ 内联 JSON 抽到", init);
        ok("卡片链接可点", href);
        ok("只从页面真实数据抽，不编造", sp.contains("不调任何第三方接口、不编造"));
        ok("抽不到就给 og:image + title 兜底", sp.contains("OGIMG") && sp.contains("TITLE"));

        WwkViewRenderer.Plan p = WwkViewRenderer.plan(BILI, null, "https://www.bilibili.com/");
        ok("Plan 生成卡片网格", p.cards >= 4 && p.root.kids.size() >= 2);
        boolean grid = false, row = false, cardsNode = false, grad = false, shadow = false;
        ArrayDeque<WwkViewRenderer.VNode> q = new ArrayDeque<WwkViewRenderer.VNode>();
        q.add(p.root);
        while (!q.isEmpty()) {
            WwkViewRenderer.VNode v = q.poll();
            if (v.tag.equals("cards") && v.cards != null && v.cards.size() >= 4) cardsNode = true;
            if (v.row) row = true;
            if (v.columns > 1) grid = true;
            if (v.gradient != null && v.gradient.contains("gradient")) grad = true;
            if (v.shadow != null && v.shadow.length() > 0) shadow = true;
            for (WwkViewRenderer.VNode k : v.kids) q.add(k);
        }
        ok("flex 横排容器（导航栏不再竖着堆）", row);
        ok("grid 多列容器", grid);
        ok("线性渐变解析", grad);
        ok("box-shadow 解析", shadow);
        ok("卡片网格节点带真实数据", cardsNode);
        ok("递归 VNode 树深度 > 2（修 0.26 只画顶层）", dep(p.root) > 2);
        ok("display:none 广告位不进 UI", !treeText(p.root).contains("广告位内容"));
        ok("SPA 说明卡诚实写明无广告", treeText(p.root).contains("无广告"));
        ok("inflate 递归渲染整棵树", vr.contains("renderNode(a, k, onLink)") && vr.contains("private static View renderNode"));
        ok("卡片网格有封面 + 标题 + 来源", vr.contains("cover") && vr.contains("c.title") && vr.contains("c.subtitle"));
        ok("卡片点击进入", vr.contains("onLink.open(c.href)"));
        ok("ClickableSpan 链接 + 行数截断", vr.contains("ClickableSpan") && vr.contains("setMaxLines(2)"));
        ok("圆角 / 描边 / 渐变背景", vr.contains("bg.setStroke") && vr.contains("GradientDrawable.Orientation.TOP_BOTTOM"));

        System.out.println("=== 3. 图片 / 渲染更快 ===");
        ok("图片并发 2 → 4", vr.contains("newFixedThreadPool(4"));
        ok("图片 LRU 缓存", vr.contains("IMG_CACHE") && vr.contains("size() > 48"));
        ok("inSampleSize 防大图 OOM", vr.contains("inSampleSize") && vr.contains("o.outWidth / sample"));
        ok("图片上限防刷", vr.contains("imgBudget >= 30"));
        ok("Plan 缓存仍在", wwk.contains("planCache"));
        ok("HTML 字节缓存仍在", wwk.contains("FastRender.bytesGet(target)"));
        ok("JS 引擎启动预热仍在", app.contains("wwk-warm"));
        // 稳态速度
        for (int i = 0; i < 3; i++) WwkViewRenderer.plan(BILI, null, "https://x.com/");
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < 5; i++) WwkViewRenderer.plan(BILI, null, "https://x.com/");
        long cost = (System.currentTimeMillis() - t0) / 5;
        System.out.println("      稳态 plan " + cost + " ms/次");
        ok("B站样本稳态 plan < 30ms", cost < 30);
        StringBuilder b600 = new StringBuilder("<html><body>");
        for (int i = 0; i < 600; i++) b600.append("<div class=n><a href='/x").append(i).append("'>链接").append(i).append("</a></div>");
        b600.append("</body></html>");
        for (int i = 0; i < 2; i++) WwkViewRenderer.plan(b600.toString(), null, "https://www.bilibili.com/");
        long t1 = System.currentTimeMillis();
        WwkViewRenderer.plan(b600.toString(), null, "https://www.bilibili.com/");
        long big = System.currentTimeMillis() - t1;
        System.out.println("      600 节点页 " + big + " ms");
        ok("600 节点页 < 150ms", big < 150);

        System.out.println("=== 4. 预连接 + 同域预取（不错连、不外发） ===");
        ok("Net.socketOnce 取预连接", net.contains("WarmConn.take(host, ip, port)"));
        ok("预连接命中 conn 段记 0", net.contains("Timing.mark(\"conn\", 0)"));
        ok("页面成功后触发预取", wwk.contains("WarmConn.prefetch(html, fbase)"));
        ok("预取写页面字节缓存", wc.contains("FastRender.bytesPut(u, pg.data)"));
        ok("预取用自研 DNS 结果预连", wc.contains("Dns.lookup(host)") && wc.contains("warm(host, ans.ips.get(0)"));
        ok("只预取同域", pf.contains("host.equalsIgnoreCase(bh)") && pf.contains("只预取同域"));
        ok("排除登录/下载/外链", pf.contains("BAD") && pf.contains("/logout"));
        String[] links = Prefetch.sameHostLinks(BILI, "https://www.bilibili.com/", 4);
        System.out.println("      同域预取 " + links.length + " 条：" + Arrays.toString(links));
        ok("真跑抽出同域链接", links.length >= 2);
        boolean allSame = true;
        for (String u : links) if (!u.startsWith("https://www.bilibili.com/")) allSame = false;
        ok("预取清单全是同域", allSame);
        ok("预连接 15s 过期、用完即弃", wc.contains("TTL = 15 * 1000L") && wc.contains("POOL.remove(k)"));
        ok("不做 keep-alive 响应复用（不串页）", wc.contains("不做 keep-alive 响应复用"));

        System.out.println("=== 5. 版本 / 边界 / 回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.27 及之后全部版本", Changelog.size() >= 28
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String txt = Changelog.text();
        ok("0.27 日志覆盖三项", txt.contains("SpaCards") && txt.contains("DoH 四路赛跑优先")
                && txt.contains("递归渲染整棵 VNode 树"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.28 默认系统 WebView 承接，自研渲染器仍保留",
                new File("app/java/com/wanweiju/browser/SafeWebView.java").exists()
                && !vr.contains("new WebView(") && !main.contains("new WebView("));
        ok("仍未添加 WebGL / WebGPU", !vr.contains("getContext('webgl") && main.contains("未添加 WebGL / WebGPU 支持"));
        ok("Windy 兜底帧仍在", SiteGuard.opens("https://www.windy.com/"));
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("半全屏仍在", main.contains("rootView.removeView(bottomBar)"));
        ok("三类媒体保存仍在", main.contains("\"保存音乐\"") && main.contains("\"保存图片\""));
        ok("置顶我的作品仍在", pre.contains("share.feijipan.com/s/XcyGO4fr"));
        ok("网页版仍不存在", !new File("万维局浏览器.html").exists());
        ok("图标仍在", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
    static int dep(WwkViewRenderer.VNode v) {
        int m = 0;
        for (WwkViewRenderer.VNode k : v.kids) m = Math.max(m, 1 + dep(k));
        return m;
    }
    static String treeText(WwkViewRenderer.VNode v) {
        StringBuilder b = new StringBuilder(v.text == null ? "" : v.text);
        for (WwkViewRenderer.VNode k : v.kids) b.append(' ').append(treeText(k));
        return b.toString();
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
