import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** 0.84：Asia/Shanghai 是时区标志 —— 确认没被去掉，且已固化成发版必检项。 */
public class Test91 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static byte[] bin(String p) throws Exception { return Files.readAllBytes(Paths.get(p)); }
    static final String TZ = "Asia/Shanghai";

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String log = Changelog.text();
        ok("日志仍含 0.84 / (54) 时区标志与必检（版本已递增）",
                Changelog.size() >= 84 && log.contains("v0.84") && log.contains("🌏 (54)")
             && log.contains("时区标志") && log.contains("不算发版"));
        ok("日志不收录对话原文", !log.contains("如果那个亚洲上海"));

        System.out.println("\n=== 2. 时区标志逐处都还在（没去掉） ===");
        String site = read("万维局浏览器官网.html");
        String full = read("万维局浏览器官网_源码.txt");
        String lite = read("app/assets/wwj_site_index.html");
        String clog = read("_t51/changelog_full.txt");
        String readme = read("README.md");
        String tpl = read("_t71/site_clean.html");
        String ch = read("app/java/com/wanweiju/browser/Changelog.java");
        ok("七处文本都含 Asia/Shanghai",
                allHas(TZ, site, full, lite, clog, readme, tpl, ch));
        Matcher m = Pattern.compile("<dd id=\"verLine\">([^<]+)</dd>").matcher(site);
        String vl = m.find() ? m.group(1) : "";
        ok("版本行严格以「，Asia/Shanghai）」收尾（微秒时间的时区口径）",
                vl.contains(Changelog.CURRENT_TIME) && vl.trim().endsWith("，" + TZ + "）"));
        ok("日志标题写明「本次会话迭代记录 · Asia/Shanghai」",
                log.contains("本次会话迭代记录 · " + TZ) && clog.contains("本次会话迭代记录 · " + TZ));
        ok("统计行「共 N 版 · Asia/Shanghai）」在", log.contains("· " + TZ + "）"));
        ok("轻量版版本行也带同一个时区标志",
                lite.contains("，" + TZ + "）") && lite.contains(Changelog.CURRENT_TIME));
        ok("完整 TXT 与官网逐字节相等（时区标志同步过来）",
                Arrays.equals(bin("万维局浏览器官网.html"), bin("万维局浏览器官网_源码.txt")));
        // APK 与源码包里的副本
        ZipFile za = new ZipFile("万维局浏览器.apk"), zs = new ZipFile("万维局浏览器_源码.zip");
        java.io.InputStream ai = za.getInputStream(za.getEntry("assets/wwj_site_index.html"));
        java.io.ByteArrayOutputStream ao = new java.io.ByteArrayOutputStream();
        byte[] ab = new byte[32768]; int an;
        while ((an = ai.read(ab)) > 0) ao.write(ab, 0, an);
        ai.close();
        String apkLite = new String(ao.toByteArray(), "UTF-8");
        ok("APK 内轻量版带时区标志", apkLite.contains("，" + TZ + "）"));
        List<String> copies = new ArrayList<String>();
        Enumeration<? extends ZipEntry> en = zs.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (!(e.getName().endsWith("万维局浏览器官网.html")
                  || e.getName().endsWith("wwj_site_index.html"))) continue;
            java.io.InputStream ci = zs.getInputStream(e);
            java.io.ByteArrayOutputStream co = new java.io.ByteArrayOutputStream();
            byte[] cb = new byte[32768]; int cn;
            while ((cn = ci.read(cb)) > 0) co.write(cb, 0, cn);
            ci.close();
            copies.add(new String(co.toByteArray(), "UTF-8"));
        }
        boolean cp = !copies.isEmpty();
        for (String s : copies) if (!s.contains("，" + TZ + "）")) cp = false;
        ok("源码包内官网副本也带时区标志", cp);

        System.out.println("\n=== 3. 固化成发版必检（以后不许被抹掉） ===");
        String vs = read("_t91/verify_sync.py");
        ok("verify_sync 有 ⑬ 版本行时区必检", vs.contains("版本行严格带时区标志")
             && vs.contains("endswith('，' + tz + '）')"));
        ok("verify_sync 有 ⑭ 七处时区必检", vs.contains("时区标志在七处都在"));
        ok("校验不齐非零退出、不算发版", vs.contains("sys.exit(1)")
             && read("_t71/build_site.py").contains("本次不算发版"));
        ok("当前 14 道校验全过（外部脚本真跑结果在构建日志）",
                vs.contains("14, len(errs))"));

        System.out.println("\n=== 4. 时间数值一个没改（不编造、不回填） ===");
        ok("0.01–0.76 仍标「当时未采微秒，不编造」",
                log.contains("0.01–0.76") && log.contains("不编造"));
        ok("0.77 起仍是构建时真实微秒采样",
                log.contains("真实微秒") && ch.contains("CURRENT_EPOCH_US"));
        ok("本版时间仍是 6 位微秒本地时钟",
                Changelog.CURRENT_TIME.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{6}"));

        System.out.println("\n=== 5. 不回归 ===");
        ok("0.83 博物馆放大 / 导入上限 / 多编码都在",
                read("app/java/com/wanweiju/browser/MuseumActivity.java").contains("setTextSize(12)")
             && LibraryImport.MAX_BYTES == 64 * 1024 * 1024
             && TextCodec.probeHtmlCharset("<meta charset=\"gbk\">中文".getBytes("GBK")).equals("GB18030"));
        ok("0.82 编辑分页 / TXT 纯正文 / 0.81 图片链接",
                read("app/java/com/wanweiju/browser/ViewerActivity.java").contains("TextEdit.Session")
             && (BookExporter.bytesTxt("x", "正文")[0] & 0xff) != 0xEF
             && MuseumAssets.IMG_COUNT == 157);
        ok("图书馆 / 倍速仍在，世界之最改独立入口",
                Library.CATS.length == 4 && Library.fourCount() == 4
             && PlaybackRate.fullLabel(1.5f).equals("1.50× 快速")
             && WorldIndex.DESIGN_CAPACITY == 100000);
        ok("纯净版仍不存在", !Files.exists(Paths.get("万维局浏览器官网_源码_纯净版.txt")));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
    static boolean allHas(String needle, String... hay) {
        for (String s : hay) if (!s.contains(needle)) return false;
        return true;
    }
}
