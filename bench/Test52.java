import com.wanweiju.browser.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Test52 {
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
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        // 0.51 ⑰：独立轻量引导页已按交付范围要求撤回，不再作为交付物
        String fixed = "";
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String man = read("app/AndroidManifest.xml");
        byte[] apk = Files.readAllBytes(Paths.get("万维局浏览器.apk"));

        System.out.println("=== 1. 真因写对：平台拦截，不是链接错 ===");
        ok("官网写明 App 内置 WebView 没有网页下载能力",
                site.contains("没有实现网页下载能力")
             && site.contains("a.download") && site.contains("Blob URL")
             && site.contains("data:") && site.contains("iframe"));
        ok("官网写明主因不是链接错 / 不是文件坏",
                site.contains("这不是链接写错，也不是安装包坏了"));
        ok("官网写明十几 MB 单页会白屏 / 吃内存",
                site.contains("容易白屏") && site.contains("解码吃内存"));
        ok("官网写明真实直链要直接返回 APK 字节与 MIME",
                site.contains("application/vnd.android.package-archive")
             && site.contains("直接返回文件字节"));

        System.out.println("=== 2. 环境识别与引导 ===");
        ok("官网有受限 UA 检测与引导卡",
                site.contains("var RESTRICTED=") && site.contains("micromessenger")
             && site.contains("yuanbao") && site.contains("ucbrowser")
             && site.contains("id=\"envGate\"") && site.contains("envGateMsg"));
        ok("受限时主按钮改复制直链、不白等必失败请求",
                site.contains("id=\"envGate\"") && site.contains("复制直链")
             && site.contains("在浏览器中打开"));
        ok("三个复制 / 直链出口齐全",
                site.contains("id=\"btnCopyPage\"") && site.contains("id=\"btnCopyDirect\"")
             && site.contains("id=\"btnCopyDirect2\"") && site.contains("id=\"btnCopyPage2\"")
             && site.contains("id=\"btnDirect\""));
        ok("受限环境下自定义地址只复制不跳转",
                site.contains("当前环境会拦掉直链跳转") && site.contains("copy2(url,' 直链')"));
        ok("引导卡给出三步（系统浏览器 / 复制直链 / 附件卡片）",
                site.contains("在浏览器中打开") && site.contains("附件卡片"));

        System.out.println("=== 3. 内嵌降级、不假装成功 ===");
        ok("首屏不再铺丧气话：警告 / 做不到 / 排查都在默认折叠区",
                site.contains("<div class=\"card hero\">")
             && site.indexOf("<div class=\"card hero\">") < site.indexOf("<h2 id=\"srcCode\">")
             && !site.substring(site.indexOf("<div class=\"card hero\">"),
                    site.indexOf("<h2 id=\"srcCode\">")).contains("为什么下载不了")
             && !site.substring(site.indexOf("<div class=\"card hero\">"),
                    site.indexOf("<h2 id=\"srcCode\">")).contains("下载不了")
             && site.indexOf("<details class=\"more\"") < site.indexOf("为什么有些环境里网页下载会被拦"));
        ok("状态只写「已发起」，明写无法确认是否真的保存",
                site.contains("页面无法确认浏览器是否真的保存了文件")
             && site.contains("已向浏览器发起下载请求")
             && site.contains("不显示假的「下载成功」"));
        ok("做不到双栏仍在折叠区、首屏只放纯亮点卡片",
                site.contains("能力与边界（如实列出）")
             && site.contains("不是神经机器翻译、不是大模型")
             && site.indexOf("能力与边界（如实列出）") > site.indexOf("<details class=\"more\""));
        ok("排查顺序改成按环境选通道，附件卡片最可靠",
                site.contains("若顶部出现一行环境提示") && site.contains("这条最轻最可靠"));

        System.out.println("=== 4. 内置轻量版同步、不含内嵌数据 ===");
        ok("轻量版同样有环境识别 / 真实直链 / 不假装成功",
                lite.contains("var RESTRICTED=") && lite.contains("id=\"btnDirect\"")
             && lite.contains("仅系统浏览器可用") && lite.contains("不显示假的「下载成功」"));
        ok("轻量版不含内嵌 APK 字节、仍含完整日志",
                !lite.contains("id=\"apk-data\">UEsDB") && lite.contains("完整更新日志")
             && lite.contains("⑭ 下载链路"));

        System.out.println("=== 5. 独立轻量引导页已撤回（不再作为交付物） ===");
        ok("修复版 HTML 确实不存在",
                !new File("电话守卫-下载修复版.html").exists());
        ok("官网 / 轻量版 / 说明都不再把该页当成交付物",
                !rdm.contains("电话守卫-下载修复版.html")
             && !log.contains("电话守卫-下载修复版.html")
             && !site.split("<details class=\"srcfile\"")[0].contains("电话守卫-下载修复版.html"));
        ok("更新日志改为记录撤回，不再写「另交付一份轻量下载修复版页面」",
                !log.contains("另交付一份轻量下载修复版页面")
             && log.contains("不再作为交付物"));
        ok("平台拦截与真实直链的如实说明仍保留在折叠区",
                site.contains("没有实现网页下载能力")
             && site.contains("同目录直链下载 APK")
             && site.contains("id=\"moreBox\""));

        System.out.println("=== 6. 交付一致性与版本 ===");
        Matcher m = Pattern.compile("<script type=\"text/plain\" id=\"apk-data\">(.*?)</script>",
                Pattern.DOTALL).matcher(site);
        ok("官网仍有内嵌数据块", m.find());
        byte[] embedded = java.util.Base64.getDecoder().decode(m.group(1).replaceAll("\\s+", ""));
        ok("内嵌 APK 与交付 APK 逐字节一致",
                embedded.length == apk.length && sha(embedded).equals(sha(apk)));
        ok("官网大小 / SHA-256 是真实值",
                site.contains("<dt>安装包</dt><dd>万维局浏览器.apk · " + apk.length + " 字节</dd>")
             && site.contains("<code id=\"shaText\">" + sha(apk) + "</code>"));
        ok("全文日志与 ⑭ 同步进两个 HTML",
                site.contains("⑭ 下载链路按平台拦截如实重做")
             && lite.contains("⑭ 下载链路按平台拦截如实重做")
             && read("_t51/changelog_full.txt").contains("⑭ 下载链路"));
        ok("Changelog / README 写明本轮修复，版本仍是 0.51",
                log.contains("⑭ 下载链路") && rdm.contains("### ⑨ 下载链路")
             && Changelog.size() == 51 && "0.51".equals(Changelog.CURRENT)
             && man.contains("versionCode=\"51\""));

        System.out.println("=== 7. 历史不回归 ===");
        ok("0.51 预览 / 完整日志 / 超时 / 一次用户名全在",
                Changelog.text().contains("⑪ 文件预览") && Changelog.text().contains("⑫ 完整日志")
             && Changelog.text().contains("ERR_CONNECTION_TIMED_OUT")
             && Changelog.text().contains("只填一次用户名"));
        ok("官网仍不夸大、仍写明不承诺打开 GitHub",
                site.contains("App 不承诺能把 GitHub 打开")
             && site.contains("不显示假的「下载成功」")
             && site.contains("不是网页版浏览器"));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了", "按用户要求"};
        int q = 0;
        for (String b : banned) if (log.contains(b) || rdm.contains(b) || site.contains(b)) q++;
        ok("日志 / 说明 / 两个官网仍不收录对话原文", q == 0);
        ok("无网页版浏览器文件", !new File("万维局浏览器.html").exists());

        System.out.println("=== 8. 媒体嗅探：网页里的 MP4 能嗅到再下载 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String sniff = read("app/java/com/wanweiju/browser/MediaSniff.java");
        String dl = read("app/java/com/wanweiju/browser/Dl.java");
        String saver = read("app/java/com/wanweiju/browser/MediaSaver.java");
        String video = read("app/java/com/wanweiju/browser/VideoSaver.java");
        ok("根因写对：老抽取器写好了但 put 没接线",
                sniff.contains("put(pageUrl, html) 从来没有被调用过")
             && saver.contains("public static void put(String pageUrl, String html)")
             && video.contains("public static void put(String pageUrl, String html)"));
        String page = "https://x.com/watch";
        MediaSniff.clear(page);
        ok("URL / MIME 双判定真伪",
                MediaSniff.isMedia("https://x.com/a.mp4?x=1", "")
             && MediaSniff.isMedia("https://x.com/stream", "video/mp4")
             && !MediaSniff.isMedia("https://x.com/main.css", "text/css"));
        ok("分类：mp4 视频 / m3u8 播放列表 / mp3 音频",
                MediaSniff.kindOf("https://x.com/a.mp4", "") == MediaSniff.VIDEO
             && MediaSniff.kindOf("https://x.com/l.m3u8", "") == MediaSniff.HLS
             && MediaSniff.kindOf("https://x.com/a.mp3", "") == MediaSniff.AUDIO);
        ok("blob: / m3u8 如实标不能直下，不假装能下",
                MediaSniff.reasonFor(MediaSniff.VIDEO, "blob:https://x.com/1").contains("没有可下载的直链")
             && MediaSniff.reasonFor(MediaSniff.HLS, "https://x.com/l.m3u8").contains("不是完整 MP4")
             && MediaSniff.reasonFor(MediaSniff.VIDEO, "https://x.com/a.mp4").length() == 0);
        MediaSniff.seen(page, "https://x.com/v.mp4", "");
        MediaSniff.seen(page, "https://x.com/v.mp4", "");   // 重复
        MediaSniff.mergeFound(page, "[{\"u\":\"https://x.com/v.mp4\",\"s\":\"DOM\"},"
             + "{\"u\":\"https://x.com/b.mp3\",\"s\":\"请求\"}]");
        ok("请求 + JS 回传合并去重，来源可追",
                MediaSniff.count(page) == 2
             && MediaSniff.describe(page).contains("可直下 2"));
        MediaSniff.mergeHtml(page, "<html><video src=\"/c.mp4\"></video>"
             + "<script>var playUrl=\"https://x.com/d.mp4\"</script></html>");
        ok("outerHTML 真正喂给老抽取器（断掉的接线补上）",
                MediaSniff.count(page) >= 3
             && main.contains("MediaSniff.mergeHtml(sniffPage, html)"));
        ok("三路都在 MainActivity 接好，且只记录不拦截",
                main.contains("MediaSniff.seen(sniffPage, url, \"\")")
             && main.contains("}, \"WWJMedia\")")
             && main.contains("injectJs(view, MediaSniff.scanJs())")
             && main.contains("private List<MediaSaver.M> allMediaOf(String u, int kind)")
             && main.contains("case 40: mediaSniffDialog(); break;")
             && main.contains("MediaSniff.describe(curUrl())")
             && !main.contains("forceProxyHosts.add(h);"));
        ok("扫描脚本：DOM + performance + 一次性，无常驻 Observer",
                MediaSniff.scanJs().contains("performance.getEntriesByType('resource')")
             && MediaSniff.scanJs().contains("currentSrc")
             && MediaSniff.scanJs().contains("WWJMedia.onFound")
             && MediaSniff.scanJs().contains("WWJMedia.onHtml")
             && !MediaSniff.scanJs().contains("MutationObserver"));
        ok("嗅探边界写进 note，不自动下载 / 不绕鉴权 / 主文档直连",
                MediaSniff.note().contains("不自动下载")
             && MediaSniff.note().contains("不绕鉴权")
             && MediaSniff.note().contains("主文档仍 WebView 直连"));
        ok("Dl 带 Referer + Cookie 重载，回退路径如实不带",
                dl.contains("final String referer")
             && dl.contains("addRequestHeader(\"Referer\", referer)")
             && dl.contains("CookieManager.getInstance().getCookie(url)")
             && dl.contains("ownDownload(a, finalUrl, customName)"));
        ok("官网与轻量版都加媒体嗅探卡片与如实边界",
                site.contains("🎬 媒体嗅探") && lite.contains("🎬 媒体嗅探")
             && site.contains("网页里的视频，可以嗅到再下载")
             && lite.contains("网页里的视频，可以嗅到再下载")
             && site.contains("App 不合并也不假装能下"));
        ok("Changelog ⑮ / README ⑩ 写明本轮",
                Changelog.text().contains("⑮ 媒体嗅探真正接线")
             && rdm.contains("### ⑩ 媒体嗅探"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
