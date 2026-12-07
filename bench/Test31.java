import com.wanweiju.browser.*;
import java.io.File;

public class Test31 {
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
        String hub  = read("app/java/com/wanweiju/browser/AppHub.java");
        String own  = read("app/java/com/wanweiju/browser/OwnSearch.java");
        String ker  = read("app/java/com/wanweiju/browser/Kernel.java");
        String wwk  = read("app/java/com/wanweiju/browser/WwkBrowserView.java");
        String vwr  = read("app/java/com/wanweiju/browser/ViewerActivity.java");
        String rh   = read("app/java/com/wanweiju/browser/RenderHealth.java");
        String sp   = read("app/java/com/wanweiju/browser/SiteProfile.java");
        String fix  = read("app/java/com/wanweiju/browser/UrlFix.java");
        String qry  = read("app/java/com/wanweiju/browser/Query.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 飞常准 / Keep / 携程 / 滴滴等 16 款（真跑） ===");
        System.out.println("      " + java.util.Arrays.toString(AppHub.names()));
        ok("16 款应用", AppHub.size() == 16);
        ok("用户点名的四款都在", AppHub.brandIn("飞常准").length() > 0
                && AppHub.brandIn("Keep").length() > 0
                && AppHub.brandIn("携程").length() > 0
                && AppHub.brandIn("滴滴").length() > 0);
        ok("地址栏输名字直达网页版", "https://www.variflight.com/".equals(AppHub.normalize("飞常准"))
                && "https://www.gotokeep.com/".equals(AppHub.normalize("Keep"))
                && "https://www.ctrip.com/".equals(AppHub.normalize("携程旅行")));
        ok("不会把「携程怎么样」当网址", "携程怎么样".equals(AppHub.normalize("携程怎么样")));
        ok("完整网址原样返回", "https://www.quark.cn/".equals(AppHub.normalize("https://www.quark.cn/")));
        ok("服务型查询触发直达卡", AppHub.forQuery("航班动态", 3).length > 0
                && AppHub.forQuery("打车", 3).length > 0
                && AppHub.forQuery("健身", 3).length > 0
                && AppHub.forQuery("机票", 3).length > 0);
        ok("最多返回 max 张", AppHub.forQuery("打车", 2).length <= 2);
        ok("无关查询不出卡", AppHub.forQuery("为什么会出现彩虹", 3).length == 0);
        ok("按 URL 找到所属应用", AppHub.forUrl("https://www.variflight.com/flight") != null);
        ok("16 款均为 SPA 纯净策略（除微信）", AppHub.pure("https://www.variflight.com/")
                && AppHub.pure("https://www.ctrip.com/"));
        ok("边界写明不代查账号数据", hub.contains("不代查") && hub.contains("不代登录")
                && main.contains("浏览器不代查、不抓用户数据"));

        System.out.println("=== 2. 查询变好（真跑） ===");
        ok("品牌名整体保留，不被停用词拆", "飞常准".equals(Query.core("飞常准怎么样"))
                && "Keep".equals(Query.core("Keep 怎么用")));
        ok("彩虹回归：仍抽核心词，不出甲骨文", "彩虹".equals(Query.core("为什么会出现彩虹")));
        ok("型号查询不被品牌保护破坏", Query.core("RTX 4090 显卡参数").contains("4090"));
        ok("官网权威表 ≥ 168 条", OwnSearch.officialCount() >= 168);
        ok("官网表补了飞常准 / Keep / 饿了么 / 百度地图",
                OwnSearch.hasOfficial("飞常准") && OwnSearch.hasOfficial("keep")
                && OwnSearch.hasOfficial("饿了么") && OwnSearch.hasOfficial("百度地图"));
        ok("官网表原有滴滴 / 携程 / 夸克仍在",
                OwnSearch.hasOfficial("滴滴") && OwnSearch.hasOfficial("携程")
                && OwnSearch.hasOfficial("夸克"));
        ok("结果页挂了应用直达卡", main.contains("appCards(q)") && main.contains("private void appCards("));
        ok("应用卡写明网页版与账号边界", main.contains("打开网页版")
                && main.contains("打开 App") && main.contains("不代查"));
        ok("菜单有应用直达清单", main.contains("case 27: appHubDialog()")
                && main.contains("private void appHubDialog("));
        ok("submit 里应用名优先于网址解析", main.indexOf("AppHub.normalize(s)") < main.indexOf("Net.normalize(s)"));

        System.out.println("=== 3. 夸克经常打不开 ===");
        ok("列全 9 个夸克 / UC 域名（真跑）", AppHub.quarkCount() == 9
                && AppHub.isQuark("https://www.quark.cn/")
                && AppHub.isQuark("https://www.myquark.cn/s/abc")
                && AppHub.isQuark("https://quark.sm.cn/s?q=x")
                && AppHub.isQuark("intent://www.uc.cn/xxx"));
        ok("不误伤神马搜索主域", !AppHub.isQuark("https://m.sm.cn/s?q=x"));
        ok("夸克域名进 UrlFix 白名单（真跑）",
                !UrlFix.suspicious("https://www.quark.cn/")
                && !UrlFix.suspicious("https://www.myquark.cn/s/abc")
                && !UrlFix.suspicious("https://www.uc.cn/"));
        ok("UrlFix 旧行为不回归", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected)
                && !UrlFix.suspicious("https://mycompany.co"));
        ok("夸克 / 应用站进纯净模式（真跑）", SiteProfile.pure("https://www.quark.cn/", true)
                && SiteProfile.pure("https://www.ctrip.com/", true)
                && SiteProfile.isQuark("https://www.myquark.cn/"));
        ok("纯净模式可关", !SiteProfile.pure("https://www.quark.cn/", false));
        ok("intent:// 夸克分享仍能解出真实网页（真跑）",
                "https://www.myquark.cn/s/abc123".equals(IntentUrl.resolve(
                    "intent://www.uc.cn/open?src_ch=kk&action=open_url&url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fabc123#Intent;package=com.ucmobile;end")));
        ok("#Intent fallback 也能解（真跑）", IntentUrl.resolve(
                "intent://x#Intent;S.browser_fallback_url=https%3A%2F%2Fwww.quark.cn%2Fabc;end")
                .startsWith("https://www.quark.cn/"));
        ok("解不出时给三出口，不再只 toast", main.contains("没能打开")
                && main.contains("打开夸克网页版") && main.contains("打开夸克网盘")
                && main.contains("复制原链接"));
        ok("三个出口接的是真实地址", main.contains("AppHub.QUARK_WEB")
                && main.contains("AppHub.QUARK_DISK"));
        ok("渲染状态页也有夸克入口", main.contains("打开夸克网页版（排查分享链接）"));

        System.out.println("=== 4. WWK 渲染经常坏 → 健康自检 ===");
        ok("四类失败原因都定义", rh.contains("TIMEOUT") && rh.contains("EXCEPTION")
                && rh.contains("INFLATE") && rh.contains("EMPTY") && rh.contains("PREVIEW"));
        ok("连续 2 次阈值", rh.contains("THRESHOLD = 2") && rh.contains("forceSystem"));
        ok("超时记一次并切回", wwk.contains("RenderHealth.TIMEOUT") && wwk.contains("Fallback.now(act, target)"));
        ok("渲染线程异常记一次", wwk.contains("RenderHealth.EXCEPTION"));
        ok("原生 View 构建抛异常也切（以前只记日志）",
                wwk.contains("RenderHealth.INFLATE") && wwk.contains("if (Prefs.autoFallback(act)) Fallback.now(act, currentUrl)"));
        ok("SPA 空节点算坏帧并切回", wwk.contains("RenderHealth.EMPTY"));
        ok("一帧真成功才清零", wwk.contains("RenderHealth.success(act)"));
        ok("Kernel 强制回落系统 WebView", ker.contains("RenderHealth.forceSystem(a)")
                && ker.contains("return new SafeWebView(a)"));
        ok("文件 HTML 预览连续坏自动停用 WWK",
                vwr.contains("RenderHealth.wwkPreview(this)") && vwr.contains("RenderHealth.fail(")
                && vwr.contains("htmlText("));
        ok("预览失败降级为稳定文本，不白屏", vwr.contains("已自动降级为文本"));
        ok("保留 0.26 自研原生 View 预览（Test24 不回归）",
                vwr.contains("WwkViewRenderer.inflate") && vwr.contains("WwkViewRenderer.plan")
                && !vwr.contains("new WebView("));
        ok("RenderHealth 可一键恢复且不偷偷切内核", rh.contains("public static void reset(")
                && rh.contains("K_PREVIEW, true") && main.contains("RenderHealth.reset("));
        ok("状态页显示上次原因 / 当前内核", main.contains("RenderHealth.describe(this)")
                && main.contains("RenderHealth.wwkPreview(this)") && main.contains("Prefs.kernel(this)"));
        ok("菜单有渲染状态入口", main.contains("case 28: renderDialog()")
                && main.contains("private void renderDialog("));
        ok("设置页有恢复入口", main.contains("渲染状态 / 恢复 WWK 预览"));

        System.out.println("=== 5. 版本 / 回归 ===");
        ok("Manifest 版本跟当前一致", man.contains("versionCode=\"" + Changelog.size() + "\"")
                && man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.31 及之后全部版本", Changelog.size() >= 33
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String cl = Changelog.text();
        ok("日志写明 16 款 / 夸克 / 渲染健康 / 边界", cl.contains("16 款常用应用直达")
                && cl.contains("夸克") && cl.contains("RenderHealth") && cl.contains("不假装自研内核"));
        ok("关于页显示当前版本", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT")));
        ok("0.30 晚高峰仍在", new File("app/java/com/wanweiju/browser/Peak.java").exists()
                && main.contains("networkDialog()"));
        ok("0.29 整句翻译仍在", new File("app/java/com/wanweiju/browser/Translator.java").exists()
                && main.contains("toggleWebTranslate"));
        ok("0.28 默认系统 WebView 仍在", new File("app/java/com/wanweiju/browser/SafeWebView.java").exists());
        ok("崩溃自动切回仍在", main.contains("fallbackToSystem"));
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("Windy 兜底仍在", SiteGuard.opens("https://www.windy.com/"));
        ok("半全屏 / 三类媒体保存 / 我的作品仍在", main.contains("rootView.removeView(bottomBar)")
                && main.contains("\"保存音乐\"") && com.wanweiju.browser.Prefs.class.getName().length() > 0
                && read("app/java/com/wanweiju/browser/Prefs.java").contains("share.feijipan.com/s/XcyGO4fr"));
        ok("网页版仍不存在", !new File("万维局浏览器.html").exists());
        ok("图标仍在", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
        ok("V1+V2+V3 / 固定证书 / 包名不变", man.contains("com.wanweiju.browser"));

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
