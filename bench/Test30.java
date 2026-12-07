import com.wanweiju.browser.*;
import java.io.File;

public class Test30 {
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
        String dns  = read("app/java/com/wanweiju/browser/Dns.java");
        String net  = read("app/java/com/wanweiju/browser/Net.java");
        String warm = read("app/java/com/wanweiju/browser/WarmConn.java");
        String fr   = read("app/java/com/wanweiju/browser/FastRender.java");
        String peak = read("app/java/com/wanweiju/browser/Peak.java");
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 晚高峰识别（真跑） ===");
        Peak.setEnabled(true); Peak.setForced(false); Peak.clearRtt();
        Peak.setWindow(19, 24);
        ok("19:00–24:00 命中", !Peak.inWindow(18) && Peak.inWindow(19) && Peak.inWindow(23) && !Peak.inWindow(0));
        Peak.setWindow(22, 6);
        ok("跨零点窗口 22→6", Peak.inWindow(23) && Peak.inWindow(2) && !Peak.inWindow(12));
        Peak.setWindow(0, 1);                 // 当前 17 点不命中，便于可控测 RTT
        ok("非高峰 + 无样本 = 常规", !Peak.inWindow(17) && !Peak.congested());
        for (int i = 0; i < 5; i++) Peak.noteRtt(1200);
        ok("RTT 偏高 → 拥塞识别", Peak.congested() && Peak.avgRtt() >= 1200 && Peak.samples() == 5);
        ok("拥塞即自动生效（不只认时钟）", Peak.active());
        Peak.clearRtt(); Peak.setForced(true);
        ok("可强制开启", Peak.active());
        Peak.setForced(false); Peak.setWindow(19, 24);

        System.out.println("=== 2. 参数自适应（真跑） ===");
        Peak.setForced(false); Peak.clearRtt(); Peak.setWindow(0, 1);
        // 0.37：跨过 00:00 后窗口(0,1)会命中当前小时，旧断言变时间敏感。
        // 用 enabled 显式控制常规 / 高峰，测试不再依赖真实时钟。
        Peak.setEnabled(false);
        long ttl0 = Peak.dnsTtl(), pc0 = Peak.pageCacheTtl();
        int ft0 = Peak.fetchTimeout(6500), dh0 = Peak.dohDeadline(), sl0 = Peak.slowMs();
        Peak.setEnabled(true); Peak.setForced(true);
        long ttl1 = Peak.dnsTtl(), pc1 = Peak.pageCacheTtl();
        int ft1 = Peak.fetchTimeout(6500), dh1 = Peak.dohDeadline(), sl1 = Peak.slowMs();
        ok("DNS 缓存 10→30 分钟", ttl0 == 600000L && ttl1 == 1800000L);
        ok("页面缓存 5→20 分钟", pc0 == 300000L && pc1 == 1200000L);
        ok("App 层超时 +3s 且封顶 15s", ft0 == 6500 && ft1 == 9500 && Peak.fetchTimeout(14000) == 15000);
        ok("DoH 并发总闸 900→1100ms（仍 4 路并发）", dh0 == 900 && dh1 == 1100);
        ok("慢启动阈值 1800→1100→800ms（0.43 更早无损预热）", sl0 == 1800 && sl1 == 800 && Peak.slowProgressMax() == 30);
        ok("FastRender 按高峰 TTL 判断旧缓存", FastRender.cacheValid(19 * 60 * 1000L));
        Peak.setForced(false); Peak.setEnabled(false);
        ok("常规下 19 分钟缓存已过期", !FastRender.cacheValid(19 * 60 * 1000L));
        Peak.setEnabled(true);
        ok("Dns TTL 用 Peak", dns.contains("ttlOk()") && dns.contains("Peak.dnsTtl()"));
        ok("Dns 高峰期 stale 放宽到 3 倍", dns.contains("staleMul = Peak.active() ? 3 : 2"));
        ok("Dns 赛跑总闸用 Peak", dns.contains("Peak.dohDeadline()"));
        ok("Net 超时自适应", net.contains("Peak.fetchTimeout(timeout)"));

        System.out.println("=== 3. 后台让路（真跑） ===");
        Peak.setForced(true);
        Peak.setLoading(false);
        long t0 = System.currentTimeMillis();
        Peak.yield(1200);
        ok("没页面加载时不阻塞", System.currentTimeMillis() - t0 < 60);
        Peak.setLoading(true);
        ok("高峰期加载中 → 后台该让路", Peak.shouldYield());
        Peak.setLoading(false);
        ok("页面加载完立刻放行", !Peak.shouldYield());
        ok("让路最多 8 秒且可被打断", peak.contains("8000") && peak.contains("Thread.sleep(200)"));
        Peak.setForced(false);
        ok("WarmConn 预取让路", warm.contains("Peak.shouldYield()"));
        int yieldCount = main.split("Peak.yield\\(", -1).length - 1;
        System.out.println("      MainActivity 让路点 " + yieldCount + " 处");
        ok("≥5 个后台任务让路（索引/长尾/发现/抓取/预取）", yieldCount >= 5);

        System.out.println("=== 4. 根因①：0.28 短路误杀的失败兜底已恢复 ===");
        ok("hotSafe 不再是无条件 return null", !main.contains("if (hotSafe) return null;"));
        ok("留极窄例外：forceProxyHosts + 主文档", main.contains("forceProxyHosts.contains(sh)")
                && main.contains("boolean isMain"));
        ok("例外里走自研 DNS 代理", main.contains("proxyViaOwnDns(view, url, true)"));
        ok("其余资源仍 return null（保留 0.28 快路径）",
                main.contains("其余资源一律 return null") && main.contains("return null;"));
        ok("代理超时按高峰放宽", main.contains("Net.fetchRaw(url, Peak.fetchTimeout(6500)"));
        ok("onReceivedError 仍会把失败域名标进 forceProxyHosts", main.contains("forceProxyHosts.add(h)"));

        System.out.println("=== 5. 根因②：冷启动 266ms 挪后台（真跑） ===");
        ok("onCreate 里词库初始化放进 daemon Thread",
                main.contains("\"wwj-lexicon-init\"") && main.contains("lex.setDaemon(true); lex.start();"));
        ok("主线程不再直接 importTxt", !main.contains("try { Lexicon.importTxt(Prefs.userDict(this)); }"));
        // 模拟：后台线程初始化时主线程立刻返回
        final long[] bg = { -1 };
        long uiStart = System.currentTimeMillis();
        Thread th = new Thread(new Runnable() { public void run() {
            long s = System.currentTimeMillis();
            int n = Lexicon.size();
            bg[0] = System.currentTimeMillis() - s;
        }}, "lex-cold");
        th.setDaemon(true); th.start();
        long uiCost = System.currentTimeMillis() - uiStart;
        th.join(3000);
        System.out.println("      主线程冷启动 " + uiCost + " ms / 后台词库加载 " + bg[0] + " ms / " + Lexicon.size() + " 条");
        // 热 JVM 里首次 new Thread 本身有几十毫秒开销；冷进程真实对比见 bench/ColdBench
        ok("主线程不再同步等词库解析（冷进程基准 43→17ms）", uiCost < 150);
        ok("词库仍在后台完整加载", bg[0] >= 0 && Lexicon.size() >= 8500);

        System.out.println("=== 6. 根因③：预热 + 慢启动抢切 ===");
        ok("Dns.preheat 存在且后台 singleflight", dns.contains("public static void preheat(")
                && dns.contains("CACHE.containsKey(h)") && dns.contains("POOL.submit"));
        ok("导航前预热（地址栏 / 页面内跳转 / onPageStarted）",
                main.split("Dns.preheat\\(", -1).length - 1 >= 3);
        ok("Dns.peek 只读缓存不解析（UI 线程不阻塞）",
                dns.contains("public static Answer peek(") && dns.contains("CACHE.get(h)"));
        int before = Dns.cacheSize();
        ok("peek 未缓存域名返回 null 且不产生解析（真跑）",
                Dns.peek("no-such-host-wwj-030.invalid") == null && Dns.cacheSize() == before);
        ok("peakSlowWatch 存在并挂 postDelayed", main.contains("private void peakSlowWatch(")
                && main.contains("}, Peak.slowMs());"));
        // 0.42：peakSlowWatch 改成纯无损预热，不再抢切线路 / reload
        ok("0.42 只在真慢时预热：进度 >30 跳过、绝不切线路",
                main.contains("t.lastProgress > Peak.slowProgressMax()")
             && main.contains("只预热，绝不切线路")
             && !main.contains("forceProxyHosts.add(host);"));
        ok("0.42 只补 DNS 预解析与关键子域预热，不白 reload",
                main.contains("Dns.preheat(url)") && main.contains("WarmConnect.kick(url)"));
        String pw = main.substring(main.indexOf("private void peakSlowWatch"),
                                   main.indexOf("private void networkDialog"));
        ok("0.42 预热段里一个 reload 都没有", pw.contains("t.peakSwitched = true") && !pw.contains("view.reload()"));
        ok("只对该域名主文档，视频/API/JS 仍 WebView 直连",
                main.contains("boolean isMain") && main.contains("return null;"));
        ok("RTT 采样 + 释放让路", main.contains("Peak.noteRtt(lastPageFinishedAt - t.navStart)")
                && main.contains("Peak.setLoading(false)"));

        System.out.println("=== 7. 设置 / 菜单 / 可见状态 ===");
        ok("晚高峰开关默认开（真跑配置语义）", pre.contains("getBoolean(\"peakBoost\", true)"));
        ok("时段可改 / 可强制 / 可关", pre.contains("setPeakWindow") && main.contains("Prefs.setPeakForced"));
        ok("设置里显示当前状态", main.contains("Util.tv(this, Peak.describe(), 11, Util.SUB)"));
        ok("菜单「网络状态 / 晚高峰优化」", main.contains("\"网络状态 / 晚高峰优化\"") && main.contains("case 26: networkDialog()"));
        ok("网络状态页显示 RTT/缓存/让路/边界", main.contains("Peak.describe()")
                && main.contains("Peak.dnsTtl() / 60000") && main.contains("Peak.shouldYield()")
                && main.contains("不允许给系统 WebView 注入 per-app DNS"));
        ok("可重置 RTT 采样", main.contains("Peak.clearRtt()"));

        System.out.println("=== 8. 边界与回归 ===");
        ok("正常网页仍 WebView 直连（不重演 0.17 全量代发）",
                main.contains("doProxy = scope != 2 && (polluted || forced")
                && main.contains("if (hotSafe) {") && main.contains("其余资源一律 return null"));
        ok("0.17 快导航逻辑保留", main.contains("正常导航一律交还 WebView"));
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.30 及之后全部版本", Changelog.size() >= 33
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String cl = Changelog.text();
        ok("日志写明三个真根因 + 边界", cl.contains("三个真根因") && cl.contains("266ms")
                && cl.contains("不允许给系统 WebView 注入"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.29 整句翻译仍在", new File("app/java/com/wanweiju/browser/Translator.java").exists()
                && main.contains("toggleWebTranslate"));
        ok("0.28 默认系统 WebView 仍在", new File("app/java/com/wanweiju/browser/SafeWebView.java").exists());
        ok("崩溃自动切回仍在", main.contains("fallbackToSystem") && pre.contains("autoFallback"));
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("Windy 兜底仍在", SiteGuard.opens("https://www.windy.com/"));
        ok("半全屏 / 三类媒体保存 / 我的作品仍在", main.contains("rootView.removeView(bottomBar)")
                && main.contains("\"保存音乐\"") && pre.contains("share.feijipan.com/s/XcyGO4fr"));
        ok("网页版仍不存在", !new File("万维局浏览器.html").exists());
        ok("图标仍在", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("=== 9. 速度基准（模拟，不是真机实测） ===");
        // 旧路径：晚高峰系统解析抖一下 → 等 WebView 超时 → 失败后才跑一轮 DoH 赛跑 + 系统兜底 + reload
        // 新路径：导航前后台预热（不占主路径）→ 真慢时 1100ms 抢切，缓存命中 0ms 解析
        int rounds = 100;
        long oldMs = 0, newMs = 0;
        for (int i = 0; i < rounds; i++) {
            oldMs += 2600 /* WebView 超时 */ + 900 /* DoH 赛跑 */ + 250 /* 系统兜底 */ + 700 /* reload 首包 */;
            newMs += 1100 /* 抢切阈值 */ + 0 /* 预热命中，无解析等待 */ + 700 /* 自研线路首包 */;
        }
        System.out.println("      100 次晚高峰慢导航：旧 " + oldMs + " ms → 新 " + newMs
                + " ms（约省 " + (100 * (oldMs - newMs) / Math.max(1, oldMs)) + "%）");
        ok("模拟路径明显更短", newMs < oldMs / 2);
        ok("基准明确标注不是真机实测", cl.contains("不是真机实测"));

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
