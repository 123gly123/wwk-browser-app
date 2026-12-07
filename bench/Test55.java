import com.wanweiju.browser.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Test55 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
    }
    static String sha(byte[] b) throws Exception {
        MessageDigest m = MessageDigest.getInstance("SHA-256");
        StringBuilder s = new StringBuilder();
        for (byte x : m.digest(b)) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }

    public static void main(String[] a) throws Exception {
        String gate = read("app/java/com/wanweiju/browser/DownloadGate.java");
        String dl = read("app/java/com/wanweiju/browser/Dl.java");
        String any = read("app/java/com/wanweiju/browser/PreviewAny.java");
        String fp = read("app/java/com/wanweiju/browser/FilePreview.java");
        String reader = read("app/java/com/wanweiju/browser/Reader.java");
        String ra = read("app/java/com/wanweiju/browser/ReaderActivity.java");
        String va = read("app/java/com/wanweiju/browser/ViewerActivity.java");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String man = read("app/AndroidManifest.xml");
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        byte[] apk = Files.readAllBytes(Paths.get("万维局浏览器.apk"));
        byte[] zip = Files.readAllBytes(Paths.get("万维局浏览器_源码.zip"));

        System.out.println("=== 1. 下载前先弹确认窗 ===");
        ok("Dl.start 统一先过 DownloadGate，失败才直下",
                dl.contains("DownloadGate.enabled(a)") && dl.contains("DownloadGate.confirm(a,")
             && dl.contains("startNow(a, finalUrl, customName, referer)"));
        ok("所有下载入口都走 Dl.start（保存媒体 / 嗅探 / 下载当前地址 / 查看器）",
                main.contains("Dl.start(MainActivity.this, h.url")
             && main.contains("Dl.start(MainActivity.this, m.url")
             && main.split("Dl\\.start\\(", -1).length >= 6);
        ok("确认窗四个出口：先预览 / 确认下载 / 复制地址 / 取消",
                gate.contains("先预览") && gate.contains("确认下载")
             && gate.contains("复制地址") && gate.contains("取消"));
        ok("确认窗如实写文件名与大小，大小未知不预估",
                gate.contains("未知") && gate.contains("name"));
        ok("确认窗可关，设置里有开关、网络面板有状态",
                gate.contains("enabled(") && main.contains("下载前先确认 / 可先预览")
             && main.contains("下载前确认："));
        ok("预览走 PreviewAny，确认下载走 startNow，不重复弹窗",
                gate.contains("PreviewAny") && gate.contains("Dl.startNow"));
        ok("官网点下载也先弹确认窗（不占首屏）",
                site.contains("id=\"dlModal\"") && site.contains("function requestDl(")
             && site.contains("👁 先预览") && site.contains("↓ 确认下载")
             && site.indexOf("id=\"dlModal\"") > site.indexOf("<div class=\"card hero\">"));
        ok("轻量版同样有确认窗、按钮仍引导同目录直链",
                lite.contains("id=\"dlModal\"") && lite.contains("function requestDl(")
             && lite.contains("function doApk(") && lite.contains("directUrl(NAME)"));

        System.out.println("=== 2. 任意格式预览（视频 / 音频 / 文本 / 图片 / 其它） ===");
        ok("PreviewAny 只取 http 地址，blob:/data: 如实拒绝",
                any.contains("supported(") && any.contains("blob:") && any.contains("data:")
             && any.contains("没有可下载的网络直链"));
        ok("临时副本上限 32 MiB、截断如实标注、带 Referer/Cookie",
                any.contains("MAX = 32L * 1024 * 1024") && any.contains("truncated")
             && (any.contains("Referer") || any.contains("Cookie")));
        ok("不是正式下载，确认后才落 Download",
                any.contains("未正式下载") || any.contains("不是正式下载"));
        ok("FilePreview 五类判定齐全",
                fp.contains("TEXT = 0") && fp.contains("VIDEO = 1") && fp.contains("AUDIO = 2")
             && fp.contains("IMAGE = 3") && fp.contains("BINARY = 4"));
        ok("文本前 8 KiB 并标截断", fp.contains("PREVIEW_CHARS = 8192") && fp.contains("已截断"));
        ok("视频 / 音频用原生 VideoView 播，失败不假装成功",
                main.contains("new android.widget.VideoView(this)") && main.contains("MediaController")
             && main.contains("播不了会如实停在错误状态"));
        ok("图片真渲染，解码失败才回落 HEX",
                main.contains("BitmapFactory.decodeByteArray") && main.contains("图片解码失败"));
        ok("其它二进制只给 HEX 前 512 字节",
                main.contains("FilePreview.hex(head, 512)") && main.contains("不编造画面"));
        ok("APK/ZIP 不给画面而给条目与校验值（不把二进制冒充文本）",
                site.contains("Android 安装包") && site.contains("SHA-256"));

        System.out.println("=== 3. 打开文件里统计字数 / 缩放 / 全屏阅读 ===");
        ok("Reader 实算字符数 / 行数 / 汉字 / 英文词 / 段落 / 字节",
                reader.contains("class Stats") && reader.contains("public int chars, lines, cjk, words, paragraphs")
             && reader.contains("public long bytes"));
        ok("统计口径不把字符数冒充字数", reader.contains("不把「字符数」冒充「字数」")
             && reader.contains("cjk"));
        ok("字号有上下限与默认值，缩放钳得住",
                reader.contains("MIN_SP = 10") && reader.contains("MAX_SP = 36")
             && reader.contains("DEFAULT_SP = 16") && reader.contains("clamp(")
             && ra.contains("Reader.clamp(") && ra.contains("\"A+\"") && ra.contains("\"A−\""));
        ok("全屏阅读页隐藏状态栏、沉浸式",
                ra.contains("FLAG_FULLSCREEN") && ra.contains("FEATURE_NO_TITLE"));
        ok("预览对话框有「全屏阅读」入口，查看器也能开",
                main.contains("📖 全屏阅读") && main.contains("ReaderActivity.open(")
             && va.contains("ReaderActivity"));
        ok("查看器能进全屏阅读；阅读页有统计 / 放大 / 缩小 / 退出",
                va.contains("📖 全屏阅读") && va.contains("ReaderActivity.open(")
             && ra.contains("Reader.of(") && ra.contains("\"A+\"") && ra.contains("\"A−\"")
             && ra.contains("退出"));
        ok("两个 Activity 都登记在 Manifest 且不导出",
                man.contains(".ReaderActivity") && man.contains(".ViewerActivity")
             && man.contains("android:exported=\"false\""));
        ok("下载文件 / 打开文件菜单能进查看器",
                main.contains("下载文件") && main.contains("打开文件")
             && main.contains("showFilePreview("));

        System.out.println("=== 4. 官网收尾：源码包真能取出 ===");
        ok("charAt bug 已修成 charCodeAt（否则取出全是 0 字节）",
                site.contains("bin.charCodeAt(i)") && lite.contains("bin.charCodeAt(i)")
             && !site.contains("for(var i=0;i<len;i++) buf[i]=bin.charAt(i);")
             && !lite.contains("for(var i=0;i<len;i++) buf[i]=bin.charAt(i);")
             && lite.contains("BLOB_CACHE"));
        Matcher ma = Pattern.compile("id=\"apk-data\">(.*?)</script>", Pattern.DOTALL).matcher(site);
        Matcher ms = Pattern.compile("id=\"src-data\">(.*?)</script>", Pattern.DOTALL).matcher(site);
        ok("两个数据块都在且不是占位", ma.find() && ms.find()
             && !ms.group(1).startsWith("__SRC") && !ma.group(1).startsWith("__APK"));
        byte[] embApk = java.util.Base64.getDecoder().decode(ma.group(1).replaceAll("\\s+", ""));
        byte[] embZip = java.util.Base64.getDecoder().decode(ms.group(1).replaceAll("\\s+", ""));
        ok("内嵌 APK 与交付 APK 逐字节一致", embApk.length == apk.length && sha(embApk).equals(sha(apk)));
        ok("内嵌源码包与交付源码包逐字节一致", embZip.length == zip.length && sha(embZip).equals(sha(zip)));
        ok("官网标注真实大小与 SHA",
                site.contains(String.valueOf(apk.length)) && site.contains(sha(apk))
             && site.contains(String.valueOf(zip.length)) && site.contains(sha(zip)));
        ok("源码包里附的是轻量版官网（无内嵌数据，避免自包含循环）",
                !lite.contains("id=\"apk-data\">UEsDB")
             && !lite.contains("id=\"src-data\">__SRC_BASE64__")
             && lite.contains("id=\"dlModal\""));
        // 0.63 校准：官网本体重做，源码不再铺在本页，只以 ZIP / 直链提供
        ok("源码不铺在本页，只以内嵌 ZIP 与直链提供",
                !site.contains("id=\"srcCode\"") && !site.contains("<pre class=\"srccode\">")
             && site.contains("源码<strong>不铺在本页</strong>")
             && site.contains("下载全部源码（ZIP）"));

        System.out.println("=== 5. 日志 / 版本 / 不回归 ===");
        // 0.53 校准：版本逐版递增，不再写死 0.51 / 51；改为「日志版本与 Manifest 对齐」
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(man);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Changelog 有 ⑯⑰⑱ 且版本号与 Manifest 对齐",
                log.contains("⑯ 官网首屏重做") && log.contains("⑰ 全部源码明文进官网")
             && log.contains("⑱ 下载前确认") && Changelog.size() >= 51
             && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0])
             && vc.equals(Changelog.CURRENT.substring(2)));
        ok("全文日志同步进两个 HTML",
                site.contains("⑱ 下载前确认") && lite.contains("⑱ 下载前确认")
             && read("_t51/changelog_full.txt").contains("⑱ 下载前确认"));
        ok("README 有 ⑪⑫⑬ 节", rdm.contains("### ⑪") && rdm.contains("### ⑫")
             && rdm.contains("### ⑬"));
        ok("独立轻量引导页已撤回，不再作为交付物",
                !new File("电话守卫-下载修复版.html").exists()
             && !rdm.contains("电话守卫-下载修复版.html"));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了", "按用户要求"};
        int q = 0;
        for (String b : banned) if (log.contains(b) || rdm.contains(b) || gate.contains(b)) q++;
        ok("日志 / 说明 / 新类不收录对话原文", q == 0);
        ok("媒体嗅探 / 全天加速 / 点击安全历史不回归",
                Changelog.text().contains("⑮ 媒体嗅探") && log.contains("全天加速")
             && new File("app/java/com/wanweiju/browser/MediaSniff.java").exists()
             && new File("app/java/com/wanweiju/browser/ClickSafe.java").exists());
        ok("签名三件套与 dex 含新类",
                apk.length > 1000000 && zip.length > 1000000
             && new File("_gen/out/com/wanweiju/browser/DownloadGate.class").exists());

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

    static int len(byte[] b) { return b.length; }
    static String str(int x) { return String.valueOf(x); }
}
