import com.wanweiju.browser.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** 0.55：HTML 预览卡死防护。真跑大 HTML + 源码结构断言。 */
public class Test63 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    /** 造一个官网内嵌版形态的大 HTML：大段 base64 + script + 可见文本 */
    static String bigHtml() {
        StringBuilder b = new StringBuilder();
        b.append("<!doctype html><html><head><title>内嵌版官网</title>");
        b.append("<style>body{color:#fff}.x{background:#000}</style></head><body>");
        b.append("<h1>来电之前，先替你看一眼</h1><p>这是可见正文，必须保留下来。</p>");
        b.append("<script id=\"apk-data\" type=\"text/plain\">");
        for (int i = 0; i < 2600; i++) b.append("UEsDBBQACAgIAAAAAAQAAAAAAAAAAAAAAAAAAA");
        b.append("</script>");
        b.append("<canvas id=\"c\"><script>var q=1;</script></canvas>");
        b.append("<!-- 这是一段注释，不该进文本 -->");
        b.append("<svg><path d=\"M0 0\"/></svg>");
        b.append("<div>页面底部还有一行说明 &amp; 实体 &lt;测试&gt;。</div></body></html>");
        return b.toString();
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        // 0.56 校准：版本逐版递增，改成动态一致性检查（0.55 仍作历史条目校验）
        String mf = read("app/AndroidManifest.xml");
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Manifest 版本码与 CURRENT 对齐", !vc.isEmpty()
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("Changelog.CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 0.55 的 ㉕ 条目", Changelog.text().contains("㉕")
                && Changelog.text().contains("v0.55"));
        ok("日志版数 >= 55", Changelog.size() >= 55);
        ok("日志不收录对话原文", !Changelog.text().contains("会有卡死的时候"));

        System.out.println("\n=== 2. 分级与硬上限 ===");
        ok("小文件 → MODE_WWK", HtmlPreview.decide(4096, 4096) == HtmlPreview.MODE_WWK);
        ok("文件 >512KB → MODE_TEXT", HtmlPreview.decide(600000, 4096) == HtmlPreview.MODE_TEXT);
        ok("内容 >120000 → MODE_TEXT", HtmlPreview.decide(4096, 200000) == HtmlPreview.MODE_TEXT);
        ok("truncated 判定", HtmlPreview.truncated(1000000, 160000)
                && !HtmlPreview.truncated(4096, 4096));
        ok("常量：读 160000 / 内核 120000 / 文本 30000",
                HtmlPreview.READ_LIMIT == 160000 && HtmlPreview.WWK_LIMIT == 120000
             && HtmlPreview.TEXT_LIMIT == 30000);

        System.out.println("\n=== 3. 线性减负 ===");
        String big = bigHtml();
        String stripped = HtmlPreview.preStrip(big);
        ok("preStrip 有硬上限（<=120001）", stripped.length() <= HtmlPreview.WWK_LIMIT + 1);
        ok("去掉 script 里的 base64", !stripped.contains("UEsDBBQACAgIAAAAAAQ"));
        ok("去掉 canvas / svg / 注释",
                !stripped.contains("<canvas") && !stripped.contains("<svg")
             && !stripped.contains("这是一段注释"));
        ok("保留 style 与可见文本",
                stripped.contains("<style>") && stripped.contains("来电之前，先替你看一眼")
             && stripped.contains("页面底部还有一行说明"));

        long t0 = System.currentTimeMillis();
        String light = HtmlPreview.lightText(big, HtmlPreview.TEXT_LIMIT);
        long t1 = System.currentTimeMillis();
        ok("lightText 有限长（<=30000+标注）", light.length() <= HtmlPreview.TEXT_LIMIT + 200);
        ok("lightText 保留可见正文", light.contains("来电之前，先替你看一眼")
                && light.contains("页面底部还有一行说明"));
        ok("lightText 不含 base64 / script 内容", !light.contains("UEsDBBQACAgIAAAAAAQ")
                && !light.contains("var q=1"));
        ok("lightText 解码实体", light.contains("& 实体 <测试>"));
        ok("lightText 对 100KB+ 合成页 < 2000ms（实测 " + (t1 - t0) + "ms）", t1 - t0 < 2000);
        ok("cap 短串不变、长串带截断标注", HtmlPreview.cap("abc", 10).equals("abc")
                && HtmlPreview.cap(big, 100).contains("内容已截断"));

        System.out.println("\n=== 4. 真官网 HTML 对照（10 MB 单文件） ===");
        File site = new File("万维局浏览器官网.html");
        ok("官网文件存在", site.exists());
        if (site.exists()) {
            byte[] all = Files.readAllBytes(site.toPath());
            int n = Math.min(400000, all.length);
            String raw = new String(all, 0, n, "UTF-8");
            long p0 = System.currentTimeMillis();
            String oldText = FastRender.unent(FastRender.stripHeavy(raw).replaceAll("(?s)<[^>]+>", " "));
            long p1 = System.currentTimeMillis();
            long q0 = System.currentTimeMillis();
            String newText = HtmlPreview.lightText(raw, HtmlPreview.TEXT_LIMIT);
            long q1 = System.currentTimeMillis();
            String safe = HtmlPreview.preStrip(raw);
            long r0 = System.currentTimeMillis();
            WwkViewRenderer.Plan pp = WwkViewRenderer.plan(safe, null, "file:///x/");
            long r1 = System.currentTimeMillis();
            System.out.println("    实测：旧文本 " + (p1 - p0) + "ms/" + oldText.length() + " 字符 · "
                    + "新文本 " + (q1 - q0) + "ms/" + newText.length() + " 字符 · "
                    + "减负后 plan " + (r1 - r0) + "ms/nodes=" + pp.nodes);
            ok("旧兜底输出远超新路径", oldText.length() > newText.length() * 3);
            ok("新文本输出受限", newText.length() <= HtmlPreview.TEXT_LIMIT + 200);
            ok("减负后内核输入受限", safe.length() <= HtmlPreview.WWK_LIMIT + 1);
            ok("减负后 plan 仍出节点且不超时", pp.nodes > 0 && r1 - r0 < 3000);
            ok("10MB 文件默认走文本", HtmlPreview.decide(all.length, raw.length()) == HtmlPreview.MODE_TEXT);
        }

        System.out.println("\n=== 5. ViewerActivity 源码结构 ===");
        String va = read("app/java/com/wanweiju/browser/ViewerActivity.java");
        String hp = read("app/java/com/wanweiju/browser/HtmlPreview.java");
        ok("HtmlPreview 类存在", hp.contains("public final class HtmlPreview")
                && hp.contains("public static int decide(long fileSize, int rawLen)"));
        ok("有渲染代次", va.contains("private volatile int renderGen = 0;")
                && va.contains("renderGen++"));
        ok("有后台提交与代次贴回", va.contains("FastRender.submit(new Runnable()")
                && va.contains("private void postUi(final int gen, final Runnable r)")
                && va.contains("gen != renderGen || isFinishing()"));
        ok("有立即占位", va.contains("private void showBusy(final int gen, String msg)")
                && va.contains("正在读取并解析文件"));
        ok("UI 线程不再读 400000 字节", !va.contains("Util.all(f, 400000)")
                && va.contains("Util.all(f, HtmlPreview.READ_LIMIT)"));
        ok("旧的同步 web()/htmlText() 已移除",
                !va.contains("private void web(String html, String base)")
             && !va.contains("private String htmlText(String html, String head)")
             && !va.contains("FastRender.stripHeavy(html)"));
        ok("WWK plan 在后台且先 preStrip", va.contains("HtmlPreview.preStrip(html)")
                && va.contains("WwkViewRenderer.plan(safe, null, base)"));
        ok("主线程只 inflate", va.contains("WwkViewRenderer.inflate(ViewerActivity.this, p,"));
        ok("text() 过硬上限", va.contains("HtmlPreview.cap(s, HtmlPreview.TEXT_LIMIT)"));
        ok("大文件默认文本 + 仍要试真 UI 出口",
                va.contains("HtmlPreview.MODE_TEXT && !forceWwk")
             && va.contains("仍要试真 UI"));
        ok("失败仍降级文本且不假装成功", va.contains("textFallback(gen, html, base, fileSize")
                && va.contains("RenderHealth.fail("));
        ok("翻译框只读 16KB", va.contains("Util.all(f, 16000)"));
        ok("0.82：取消 200KB 拒绝，改 TextEdit 分页 + 整份写回",
                !va.contains("f.length() > 200000")
             && va.contains("TextEdit.Session") && va.contains("s.saveBytes()")
             && va.contains("Store.replaceWith"));
        ok("生命周期丢弃迟到结果", va.contains("protected void onStop()")
                && va.contains("renderGen++;   // 0.55"));

        System.out.println("\n=== 6. 既有功能不回归 ===");
        ok("0.54 音频独立播放器仍在", va.contains("private void showAudio()")
                && va.contains("new MediaPlayer()"));
        ok("0.54 全屏看图入口仍在", va.contains("ImageFullActivity.open(ViewerActivity.this, f)"));
        ok("翻译词条不少于 658 条（0.97 扩充后）", UiCoverage.size() >= 658);
        ok("百分之模式不回归", Percent.at("甲。乙。", 1).sChars == 2);
        ok("自研 DNS / 全天加速不回归", Dns.selfPrimary() && Peak.alwaysFast());

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
