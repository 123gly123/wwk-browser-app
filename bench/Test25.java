import com.wanweiju.browser.*;
import java.io.*;
import java.util.*;

public class Test25 {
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
        String med  = read("app/java/com/wanweiju/browser/Media.java");
        String wwk  = read("app/java/com/wanweiju/browser/WwkBrowserView.java");
        String fr   = read("app/java/com/wanweiju/browser/FastRender.java");
        String sg   = read("app/java/com/wanweiju/browser/SiteGuard.java");
        String ms   = read("app/java/com/wanweiju/browser/MediaSaver.java");
        String man  = read("app/AndroidManifest.xml");

        System.out.println("=== 1. 只留一个内核（不是三个槽位） ===");
        ok("0.28 起两个内核可切（系统默认 / 自研可选）", Kernel.ids().length == 2);
        ok("0.28 第一项是系统、第二项才是自研 WWK", Kernel.SYSTEM.equals(Kernel.ids()[0])
                && Kernel.CUSTOM.equals(Kernel.ids()[1]));
        ok("0.28 默认 label 是系统 WebView 承接", Kernel.label("whatever").contains("系统 WebView"));
        ok("NOTE_025 明写单内核", Kernel.NOTE_025.contains("只保留 WWK 一个内核"));
        ok("createBrowser 不再有 X5 分支", !ker.contains("if (X5.equals(id))"));
        ok("系统承接集中在 SafeWebView（Kernel 里不直接 new）",
                new File("app/java/com/wanweiju/browser/SafeWebView.java").exists()
                && !ker.contains("new SystemBrowserView") && !ker.contains("new WebView("));
        ok("设置里内核文案写明单内核", main.contains("唯一自研内核") || main.contains("只保留 WWK 一个内核"));
        ok("0.28 Prefs 默认系统 WebView", pre.contains("return Kernel.SYSTEM"));

        System.out.println("=== 2. 没添加 WebGL / WebGPU 支持（整段移除） ===");
        ok("Media 无 gpuBoostJs / gpuProbeJs", !med.contains("gpuBoostJs") && !med.contains("gpuProbeJs"));
        ok("Media 无 getContext / requestAdapter hook",
                !med.contains("HTMLCanvasElement.prototype") && !med.contains("navigator.gpu"));
        ok("MainActivity 不再注入 GPU 脚本", !main.contains("Media.gpuBoostJs()")
                && !main.contains("Media.gpuProbeJs()"));
        ok("MainActivity 无 GPU 开关 / 硬件层 / 离屏预栅格",
                !main.contains("优化 WebGL / WebGPU") && !main.contains("View.LAYER_TYPE_HARDWARE")
                && !main.contains("setOffscreenPreRaster"));
        ok("Prefs 无 gpuBoost / gpuProbe", !pre.contains("gpuBoost(") && !pre.contains("gpuProbe("));
        ok("dex 侧也不含 WebGPU 注入痕迹", !med.contains("powerPreference:'high-performance'"));
        ok("0.25 文案明确未添加", main.contains("未添加 WebGL / WebGPU 支持"));

        System.out.println("=== 3. WINDY 一定能打开（永不白屏 / 不卡退） ===");
        String fb = SiteGuard.fallback("https://www.windy.com/", "连接超时", 62);
        ok("取回失败也返回非空可读帧", fb.length() > 200 && fb.contains("页面已打开"));
        ok("写明真实原因、不编造天气", fb.contains("连接超时") && fb.contains("不编造天气数据"));
        ok("列出 Windy 官方入口", fb.contains("https://www.windy.com/") && fb.contains("windy.com/zh"));
        ok("给完整画面的外部浏览器出口", fb.contains("外部浏览器打开当前页"));
        ok("opens() 自检通过", SiteGuard.opens("https://www.windy.com/"));
        String okFrame = SiteGuard.frame("https://www.windy.com/",
                "<html><title>Windy</title><meta name=description content='Wind map'>"
              + "<h1>天气预报</h1><p>风速图层</p></html>", 62);
        ok("取回成功也保证可读帧 + 官方入口",
                okFrame.length() > 100 && okFrame.contains("文本模式") && okFrame.contains("windy.com"));
        ok("Ventusky 走自己入口", SiteGuard.fallback("https://www.ventusky.com/", "x", 62)
                .contains("ventusky.com"));
        ok("WwkBrowserView 失败走 SiteGuard.fallback 而不是空白错误页",
                wwk.contains("if (prof == SiteProfile.CANVAS)")
                && wwk.contains("SiteGuard.fallback(target, msg, width)"));
        ok("画布站用更短超时防卡", wwk.contains("prof == SiteProfile.CANVAS ? 8000 : 15000"));
        ok("0.28 占位只一行 + 最终帧 + 超时自动切回",
                wwk.contains("showPartial(\"正在打开…\")") && wwk.contains("inflatePlan(plan)")
                && wwk.contains("Fallback.now(act, target)"));
        ok("有「打开 Windy」菜单直达", main.contains("打开 Windy（保证出帧）")
                && main.contains("openUrl(\"https://www.windy.com/\")"));
        ok("诚实说明 TXT 内核不画像素", sg.contains("画不了 WebGL 像素") || sg.contains("不画像素"));

        System.out.println("=== 4. 保存音乐 / 视频 / 图片 ===");
        String html = "<video src='/v/a.mp4'></video>"
                    + "<audio src='https://x.com/song.mp3'></audio>"
                    + "<img src='/img/p.png' data-src='https://x.com/q.webp'>"
                    + "<img srcset='https://x.com/1.jpg 1x, https://x.com/2.jpg 2x'>"
                    + "<script>var file=\"https://y.com/c.mp4\";var audioUrl=\"https://y.com/d.flac\";</script>"
                    + "<img src='https://z.com/tracking.gif'>";
        List<MediaSaver.M> all = MediaSaver.extract(html, "https://site.com/p/1");
        int v = 0, au = 0, im = 0;
        for (MediaSaver.M m : all) {
            if (m.kind == MediaSaver.VIDEO) v++;
            else if (m.kind == MediaSaver.AUDIO) au++;
            else im++;
        }
        System.out.println("      抽出 视频 " + v + " / 音乐 " + au + " / 图片 " + im);
        ok("三类都抽到了", v >= 1 && au >= 1 && im >= 1);
        ok("相对地址绝对化", joined(all).contains("https://site.com/img/p.png"));
        ok("srcset 也抽到", joined(all).contains("https://x.com/1.jpg"));
        ok("音乐含 mp3 与 flac", joined(all).contains("song.mp3") && joined(all).contains("d.flac"));
        ok("图片含 webp", joined(all).contains("q.webp"));
        ok("排除追踪像素", !joined(all).contains("tracking.gif"));
        ok("data: 不假装有", !joined(all).contains("data:"));
        MediaSaver.put("https://site.com/p/1", html);
        ok("按页面登记，分类可取", MediaSaver.get("https://site.com/p/1", MediaSaver.AUDIO).size() >= 1
                && MediaSaver.get("https://site.com/p/1", MediaSaver.IMAGE).size() >= 1);
        MediaSaver.M am = MediaSaver.get("https://site.com/p/1", MediaSaver.AUDIO).get(0);
        ok("音乐默认后缀正确", MediaSaver.fileName(am).endsWith(".mp3") || MediaSaver.fileName(am).endsWith(".flac"));
        ok("m3u8 给 .mp4", MediaSaver.fileName(new MediaSaver.M("https://x.com/l.m3u8", MediaSaver.VIDEO)).endsWith(".mp4"));
        ok("菜单有保存视频 / 音乐 / 图片 / 全部", main.contains("\"保存视频\"")
                && main.contains("\"保存音乐\"") && main.contains("\"保存图片\"")
                && main.contains("\"保存媒体（全部）\""));
        ok("保存走 Dl 系统下载器", main.contains("Dl.start(MainActivity.this, m.url, MediaSaver.fileName(m))"));
        ok("没抓到时如实提示", main.contains("纯 JS 渲染页通常拿不到"));
        ok("WwkBrowserView 两类登记都做", wwk.contains("MediaSaver.put(target, html)")
                && wwk.contains("VideoSaver.put(target, html)"));

        System.out.println("=== 5. WWK 继续优化（真跑基准） ===");
        ok("网络 / 渲染线程分离", fr.contains("RENDER_POOL") && fr.contains("NET_POOL")
                && wwk.contains("FastRender.submit"));
        ok("HTML 字节缓存", fr.contains("bytesPut") && fr.contains("bytesGet") && wwk.contains("FastRender.bytesGet"));
        ok("首屏增量帧保留在 FastRender，但自研通道不再输出纯文本",
                fr.contains("firstPaint") && !wwk.contains("FastRender.firstPaint("));
        ok("分块拼帧", fr.contains("concatChunks"));
        FastRender.bytesPut("https://w.test/", "<html><title>x</title></html>".getBytes("UTF-8"));
        ok("字节缓存真能取回", FastRender.bytesGet("https://w.test/") != null);
        ok("firstPaint 极轻且非空",
                FastRender.firstPaint("<html><title>T</title><h1>H</h1><p>PP</p></html>", "https://x.com", 62).contains("首段：PP"));
        ok("concatChunks 拼接正确", "abc".equals(FastRender.concatChunks(Arrays.asList("a", "b", "c"))));
        for (int kb : new int[]{120, 200}) {
            String h = FastRender.heavySample(kb);
            for (int i = 0; i < 2; i++) { FastRender.benchOld(h,62); FastRender.bench25(h,62); }
            long o=0,n=0; int R=7;
            for (int r=0;r<R;r++){ o+=FastRender.benchOld(h,62); n+=FastRender.bench25(h,62); }
            double om=o/(double)R, nm=n/(double)R, sp=(1-nm/om)*100;
            System.out.println("      "+kb+"KB：旧 "+String.format("%.1f",om)+" ms → 首屏 "+String.format("%.1f",nm)
                    +" ms，提速 "+String.format("%.1f%%",sp));
            ok("首屏路径提速 ≥ 90%（"+kb+"KB）", sp >= 90.0);
        }

        System.out.println("=== 6. 版本 / 文案 ===");
        ok("Manifest 版本跟当前版一致", man.contains("versionName=\"" + Changelog.CURRENT + "\""));
        ok("Changelog 已含 0.25 及之后全部版本", Changelog.size() >= 28
                && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length-1][0]));
        String txt = Changelog.text();
        ok("0.25 日志覆盖本轮四项", txt.contains("移除 WebGL / WebGPU") && txt.contains("Windy 保证一定能打开")
                && txt.contains("保存音乐 / 视频 / 图片") && txt.contains("WWK 再优化"));
        ok("关于页显示当前版本且写明单内核", (main.contains("version " + Changelog.CURRENT) || main.contains("\"version \" + Changelog.CURRENT"))
                && main.contains("Kernel.NOTE_025"));

        System.out.println("=== 7. 回归 ===");
        ok("172 源仍在", WebSearch.allSources().length == 172);
        ok("科普综合仍排除音乐", !Digest.isScience(mv()) && Digest.isScience(sci()));
        ok("UrlFix 仍修 m.sogou.co", "https://m.sogou.com".equals(UrlFix.check("https://m.sogou.co").corrected));
        ok("半全屏仍在（底栏移出视图树）", main.contains("rootView.removeView(bottomBar)"));
        ok("分段计时仍在", main.contains("请求耗时（分段）") && wwk.contains("Timing.begin"));
        ok("置顶我的作品仍在", pre.contains("share.feijipan.com/s/XcyGO4fr"));
        ok("图标仍在", new File("app/res/mipmap-xxxhdpi/ic_launcher.png").exists());
        ok("网页版仍不存在", !new File("万维局浏览器.html").exists());
        ok("intent:// 仍能解", IntentUrl.resolve(
                "intent://x?url=https%3A%2F%2Fwww.myquark.cn%2Fs%2Fa").equals("https://www.myquark.cn/s/a"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
    static String joined(List<MediaSaver.M> v) {
        StringBuilder b = new StringBuilder();
        for (MediaSaver.M m : v) b.append(m.url).append('\n');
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
