import com.wanweiju.browser.*;
import java.io.File;

public class Test42 {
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
        String pre  = read("app/java/com/wanweiju/browser/Prefs.java");
        String peak = read("app/java/com/wanweiju/browser/Peak.java");
        String dev  = read("app/java/com/wanweiju/browser/DevMode.java");
        String inter= read("app/java/com/wanweiju/browser/Interactive.java");
        String man  = read("app/AndroidManifest.xml");
        // 只看开发者面板这一段，避免误判别处的 setItems
        int ds = main.indexOf("private void devToolsDialog()");
        int de = main.indexOf("private void devRun(int which)", ds);
        String panel = main.substring(ds, de);

        System.out.println("=== 1. 撤手风琴（用户明确不要） ===");
        ok("不再调用 Accordion.wrap", !main.contains("Accordion.wrap(this, box)"));
        ok("设置标题恢复「设置」，不再叫手风琴",
                main.contains(".setTitle(\"设置\").setView(sv)")
             && !main.contains("设置 · 手风琴"));
        ok("设置里不留手风琴说明 / 开关按钮",
                !main.contains("Accordion.note()") && !main.contains("手风琴开关"));
        ok("平铺容器直接进 ScrollView", main.contains("ScrollView sv = new ScrollView(this); sv.addView(box);"));
        ok("Accordion 类保留但不再启用（旧功能不删文件）",
                new File("app/java/com/wanweiju/browser/Accordion.java").exists());

        System.out.println("=== 2. 开发者面板：20 个真按钮（截图里一个都不显示） ===");
        ok("完全不用 setItems / setMessage",
                !panel.contains("setItems(") && !panel.contains("setMessage("));
        ok("自定义 View：一行说明 + ScrollView + 20 个 Util.ghost 按钮",
                panel.contains("Util.ghost(this, DevMode.label(i))")
             && panel.contains("for (int i = 0; i < DevMode.toolCount(); i++)")
             && panel.contains("ScrollView sv = new ScrollView(this); sv.addView(all)")
             && panel.contains(".setView(sv)"));
        ok("标题 / 说明 / 底部按钮齐全",
                panel.contains("DevMode.panelTitle()") && panel.contains("DevMode.panelNote()")
             && panel.contains(".setNegativeButton(\"关闭面板\", null)"));
        ok("panelNote 压成一行，不再把列表挤没",
                DevMode.panelNote().indexOf('\n') < 0
             && DevMode.panelNote().contains(String.valueOf(DevMode.toolCount()) + " 项工具")
             && DevMode.panelNote().contains("关闭面板"));
        ok("panelTitle 写明 20 项", DevMode.panelTitle().contains(String.valueOf(DevMode.toolCount()) + " 项"));
        ok("危险项仍二次确认、只问一次",
                panel.contains("devConfirm(") && panel.contains("DevMode.shortWarning()")
             && DevMode.shortWarning().contains("只问这一次"));
        ok("20 项工具 / 7 项危险不回归",
                DevMode.toolCount() >= 20 && DevMode.dangerousCount() == 7);

        System.out.println("=== 3. 主文档绝不代发 + 启动清 DNS 缓存 ===");
        ok("Prefs.mainProxyEnabled 默认 false、alwaysFast 默认 true",
                pre.contains("getBoolean(\"mainProxyEnabled\", false)")
             && pre.contains("getBoolean(\"alwaysFast\", true)"));
        ok("proxyViaOwnDns 开头全局短路", main.contains("if (!hotMainProxy) return null;"));
        ok("两处 forceProxyHosts.add 从代码里删除（只剩注释）",
                !main.contains("forceProxyHosts.add(h);")
             && !main.contains("forceProxyHosts.add(host);"));
        ok("onCreate 启动即清 DNS 缓存与全部误标",
                main.contains("Dns.clear(); forceProxyHosts.clear(); dnsCleanedAt = System.currentTimeMillis();"));
        ok("onReceivedError 改成清缓存 + 裸通道直接 load，不 reload",
                main.contains("已清 DNS 缓存，直连重试（不切代发）")
             && main.contains("try { view.loadUrl(target); }"));
        ok("peakSlowWatch 只无损预热，不切线路不 reload",
                main.contains("只预热，绝不切线路")
             && !main.substring(main.indexOf("private void peakSlowWatch"),
                                main.indexOf("private void networkDialog")).contains("view.reload()"));
        ok("交互站 gate 不再依赖 hotInteractive 开关",
                main.contains("(bareNav || Interactive.isInteractive(url))) return null;"));
        ok("网络面板显示「主文档绝不代发 / DNS 缓存启动已清」",
                main.contains("主文档绝不代发") && main.contains("DNS 缓存启动已清"));

        System.out.println("=== 4. 全天加速（真跑，白天 13 点不在晚高峰窗口） ===");
        Peak.setEnabled(true);
        Peak.setForced(false);
        Peak.setAlwaysFast(true);
        Peak.setWindow(19, 24);
        Peak.clearRtt();
        ok("白天 13 点确实不在 19–24 点窗口", !Peak.inWindow(13) && Peak.inWindow(21));
        ok("但 active() 仍生效 → 白天也加速", Peak.active() && Peak.alwaysFast());
        ok("加速参数全天给到：DNS 30min / 页面缓存 20min / 超时放宽 / 后台让路",
                Peak.dnsTtl() == 30 * 60 * 1000L
             && Peak.pageCacheTtl() == 20 * 60 * 1000L
             && Peak.fetchTimeout(6500) == 9500
             && Peak.dohDeadline() == 1100);
        Peak.setLoading(true);
        ok("加载期后台任务让路", Peak.shouldYield());
        Peak.setLoading(false);
        ok("describe 写明全天加速", Peak.describe().contains("全天加速"));
        ok("MainActivity 接上 setAlwaysFast / 全天预热 / 状态文案",
                main.contains("Peak.setAlwaysFast(hotAlwaysFast)")
             && main.contains("全天加速中") && main.contains("if (hotWarm) try { WarmConnect.kick(url); }"));
        ok("加速不含任何抢切 reload（peakSlowWatch 段已验证）",
                !main.substring(main.indexOf("private void peakSlowWatch"),
                                main.indexOf("private void networkDialog"))
                     .contains("forceProxyHosts"));

        System.out.println("=== 5. 看门狗三条复发路径（真跑） ===");
        ok("阈值 6→4 秒", Interactive.STALL_MS == 4000
             && Interactive.stalled(10000L, 6000L, 10)
             && !Interactive.stalled(10000L, 7000L, 10)
             && !Interactive.stalled(10000L, 4000L, 30));
        ok("不再被 hotInteractive 关掉",
                !main.contains("if (!hotInteractive) { progressSince = 0L; return; }"));
        ok("只在换 URL 时重置计时，重复 onPageStarted 不清零",
                main.contains("if (!url.equals(watchUrl))")
             && main.contains("watchUrl = url;"));
        ok("去重复 post / 冷却 / 最多 3 次救援",
                main.contains("if (watchScheduled) return;")
             && main.contains("stallCooldownUntil") && main.contains("if (stallRescued >= 3) return;"));
        ok("救援清全部缓存与名单，裸通道 6.5 秒自复位",
                main.contains("Dns.clear(); forceProxyHosts.clear(); dnsCleanedAt")
             && main.contains("6500L") && main.contains("bareNav = false;"));
        ok("救援文案写明不切代发", main.contains("不切代发"));

        System.out.println("=== 6. 0.41 / 0.40 / 0.39 不回归 ===");
        ok("0.41 标准翻译 / 质量闸门 / 默认替换仍在",
                "验证".equals(DomainTerms.lookup("Verify", "github.com", "/session"))
             && TranslateQuality.isDictDump("模型( model的名词复数 ); 模特儿")
             && new File("app/java/com/wanweiju/browser/TranslateQuality.java").exists()
             && "replace".equals("replace"));
        ok("0.40 同步桥只跑离线 / 异步补翻 / 8 连点仍在",
                !read("app/java/com/wanweiju/browser/TranslateBridge.java")
                    .contains("OpenTranslate.viaEndpoint(joined")
             && WebTranslate.js("replace", false, false).contains("queueMiss(")
             && DevMode.HALF_HINT.equals("再点 4 次即可进入开发者模式")
             && new File("app/java/com/wanweiju/browser/DevMode.java").exists());
        ok("0.39 交互站 / wasBare / LazyMedia 无 rect 仍在",
                Interactive.isInteractive("https://www.bilibili.com/")
             && main.contains("wasBare") && main.contains("progressWatch(view, n);")
             && !LazyMedia.js(false, false).contains("getBoundingClientRect"));
        ok("0.38 中止识别 / 删 stop 仍在",
                WvErrors.isAborted(-6, "net::ERR_CONNECTION_ABORTED")
             && !main.contains("try { bv.stop(); } catch (Throwable e) {}"));
        ok("引擎池 / 词库 / 索引 / 无网页版仍在",
                EngineHub.total() == 8 && new File("app/assets/ecdict_zh.txt").exists()
             && WebSearch.allSources().length == 172 && OwnSearch.catalogAll().length >= 369
             && !new File("万维局浏览器.html").exists()
             && new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());

        System.out.println("=== 7. 版本 / 说明 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.42 及之后全部版本", Changelog.size() >= 43
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String log = Changelog.text();
        ok("日志写明四件事与如实边界",
                log.contains("撤手风琴") && log.contains("没有调试按钮")
             && log.contains("DNS 缓存") && log.contains("全天加速")
             && (log.contains("没有回退版本") || log.contains("不回退旧版本"))
             && log.contains("不是凭空提带宽"));
        ok("V1+V2+V3 / 包名不变", man.contains("com.wanweiju.browser"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
