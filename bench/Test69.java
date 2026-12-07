import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.*;

/** 0.61：官网 HTML 本体系统打开就能看到源码，不是另给一份。JVM 真跑。 */
public class Test69 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] x) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        String mf = read("app/AndroidManifest.xml");
        // 0.62 校准：版本逐版递增，改成动态一致性检查
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Manifest 版本码与 CURRENT 对齐", !vc.isEmpty()
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 ㉛ 且不收录对话原文",
                Changelog.text().contains("v0.61") && Changelog.text().contains("㉛")
             && !Changelog.text().contains("不是这个源码")
             && !Changelog.text().contains("是那个 HTML"));
        ok("日志版数 >= 61", Changelog.size() >= 61);

        System.out.println("\n=== 2. 官网本体（0.63 重做：不铺源码） ===");
        // 0.63 校准：官网彻底重做成单文件内嵌版，旧的「源码平铺区 / 过滤 / 复制单文件」
        // 结构快照整体退役，由 Test71 覆盖新结构；这里改验官网作为下载页的不变量。
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        ok("官网不再铺源码明文",
                site.split("<div class=\"srcfile\"", -1).length - 1 == 0
             && !site.contains("id=\"srcCode\"") && !site.contains("<pre class=\"srccode\">"));
        ok("轻量版也不铺源码",
                lite.split("<div class=\"srcfile\"", -1).length - 1 == 0
             && !lite.contains("id=\"srcCode\""));
        ok("首屏 / 下载 / 功能 / 做不到 / 联网 / 隐私 / 日志 / FAQ / 部署齐全",
                site.contains("↓ 立即下载") && site.contains("下载信息")
             && site.contains("它能做什么") && site.contains("做不到什么（不虚假宣传）")
             && site.contains("联网行为（逐项列明）") && site.contains("隐私与协议")
             && site.contains("常见问题") && site.contains("部署提示"));
        ok("主 JS 在全部可见内容之后、内嵌 base64 之前",
                site.indexOf("<!-- WWJ_MAINJS_START -->") > 0
             && site.indexOf("<!-- WWJ_MAINJS_START -->") > site.indexOf("</footer>")
             && site.indexOf("<!-- WWJ_MAINJS_START -->") < site.indexOf("id=\"apk-data\""));
        ok("轻量版无内嵌数据、版本对齐",
                !lite.contains("UEsDB") && lite.contains("__LITE__")
             && lite.contains("id=\"verLine\""));

        System.out.println("\n=== 3. 页面功能不回归 ===");
        ok("事件委托 + 有限等待 + 弹窗按钮也走委托",
                site.contains("document.addEventListener('click'")
             && site.contains("function waitEl(") && site.contains("tries++>160")
             && site.contains("case 'dlGo':"));
        ok("下载按钮修复仍在（charCodeAt）", site.contains("buf[i]=bin.charCodeAt(i)"));
        ok("隐私四份全文在官网与轻量版",
                site.contains("隐私政策（版本") && lite.contains("隐私政策（版本")
             && site.contains("用户协议"));
        ok("更新日志全部版全文仍在",
                site.contains("v0.60") && site.contains("v" + Changelog.CURRENT)
             && site.contains("共 " + Changelog.size() + " 版"));
        ok("纯静态源码镜像仍保留，但不再是官网本体",
                Files.exists(Paths.get("万维局浏览器_全部源码.html"))
             && read("万维局浏览器_全部源码.html").contains("public final class Legal"));

        System.out.println("\n=== 4. 既有功能不回归 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("0.60 无障碍跨进程恢复 / 诊断仍在",
                read("app/java/com/wanweiju/browser/AccClick.java").contains("serialize()")
             && main.contains("AccClick.diagnose(System.currentTimeMillis())"));
        ok("0.59 菜单错位修复仍在", main.contains("case 39:")
             && main.contains("这里是「开发者选项 · 调试工具」"));
        ok("0.58 HTML 仓库 / 分片诊断 / 长域名修复仍在",
                HtmlRepo.builtinNames().length == 2
             && MediaDiag.siteNote("https://www.bilibili.com").contains("DASH")
             && "https://a.b.example.com:8443/x?q=1".equals(Net.normalize("a.b.example.com:8443/x?q=1")));
        ok("0.56 音乐仓库仍在", MusicRepo.fresh().repos.size() == 4
                && PlayOrder.next(PlayOrder.LOOP_ONE, 3, 1, 0).restart);
        ok("翻译词条不少于 658 条（0.97 扩充后）", UiCoverage.size() >= 658);
        ok("百分之模式不回归", Percent.at("甲。乙。", 1).sChars == 2);
        ok("自研 DNS / 全天加速不回归", Dns.selfPrimary() && Peak.alwaysFast());
        ok("Legal 四份全文不回归", Legal.sections().length == 4
             && Legal.privacy().contains("什么时候会联网"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
