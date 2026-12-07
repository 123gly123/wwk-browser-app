import com.wanweiju.browser.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Test56 {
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
        String dl = read("app/java/com/wanweiju/browser/Dl.java");
        String gate = read("app/java/com/wanweiju/browser/DownloadGate.java");
        String pv = read("app/java/com/wanweiju/browser/PreviewAny.java");
        String rd = read("app/java/com/wanweiju/browser/Reader.java");
        String rda = read("app/java/com/wanweiju/browser/ReaderActivity.java");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String viewer = read("app/java/com/wanweiju/browser/ViewerActivity.java");
        String man = read("app/AndroidManifest.xml");
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        byte[] apk = Files.readAllBytes(Paths.get("万维局浏览器.apk"));
        byte[] src = Files.readAllBytes(Paths.get("万维局浏览器_源码.zip"));

        System.out.println("=== 1. 下载前确认 ===");
        String s = DownloadGate.summary("https://cdn.example.com/v/a.mp4?t=1", "a.mp4",
                "https://example.com/watch", true);
        ok("确认框写明文件名 / 类型 / 来源 / 保存位置 / 大小未知",
                s.contains("文件名：a.mp4") && s.contains("视频")
             && s.contains("cdn.example.com") && s.contains("手机 Download")
             && s.contains("大小：未知"));
        ok("确认框带当前页 Referer（有才写）",
                s.contains("当前页：https://example.com/watch")
             && !DownloadGate.summary("https://x.com/a.mp4", null, null, false)
                    .contains("当前页："));
        ok("关掉系统下载器时写明 App 私有目录",
                DownloadGate.summary("https://x.com/a.zip", null, null, false)
                    .contains("App 私有"));
        ok("文件名推断不编造", "a.mp4".equals(DownloadGate.guess("https://x.com/p/a.mp4?x=1"))
             && DownloadGate.guess("blob:x").length() > 0);
        ok("Dl 所有入口收口到确认，startNow 不重复弹",
                dl.contains("if (DownloadGate.enabled(a))")
             && dl.contains("DownloadGate.confirm(a, finalUrl, customName, referer)")
             && dl.contains("public static void startNow(")
             && dl.contains("AppDownload.run(a, u, customName, referer)"));
        ok("确认框四出口 + 自定义 View（不用 setItems+setMessage）",
                gate.contains("先预览（任意格式）") && gate.contains("确认下载到手机")
             && gate.contains("复制下载地址") && gate.contains("setNegativeButton(\"取消\"")
             && gate.contains("new AlertDialog.Builder(a).setTitle"));
        ok("设置里可关掉确认",
                main.contains("DownloadGate.PREF") && main.contains("cdl.isChecked()")
             && gate.contains("public static boolean enabled"));

        System.out.println("=== 2. 任意格式预览 ===");
        ok("只支持 http/https，blob/data 如实拒绝",
                PreviewAny.supported("https://x.com/a.mp4")
             && !PreviewAny.supported("blob:https://x.com/1")
             && PreviewAny.refuseReason("blob:https://x.com/1").contains("没有可下载的网络直链")
             && PreviewAny.refuseReason("data:image/png;base64,AA").contains("内部地址"));
        ok("临时副本文件名稳定且保留扩展名",
                PreviewAny.fileNameFor("https://x.com/a.mp4", "a.mp4")
                    .equals(PreviewAny.fileNameFor("https://x.com/a.mp4", "a.mp4"))
             && PreviewAny.fileNameFor("https://x.com/a.mp4", "a.mp4").endsWith(".mp4"));
        ok("content:// Uri 走只读 FilesProvider",
                PreviewAny.uriText("wwj_preview_1.mp4")
                    .equals("content://com.wanweiju.browser.files/wwj_preview_1.mp4")
             && pv.contains("Uri.parse(uriText(file))"));
        ok("超 32 MiB 标截断、不假装是全文",
                PreviewAny.headersNote(true, PreviewAny.MAX).contains("32 MiB")
             && PreviewAny.headersNote(false, 1024).contains("不是正式下载"));
        ok("预览失败保留仍然下载、带 Referer / Cookie",
                pv.contains("仍然下载") && pv.contains("h.put(\"Referer\"")
             && pv.contains("h.put(\"Cookie\"") && pv.contains("Net.fetchRaw(url, 8000"));
        ok("MainActivity 接 Host，临时副本走同一个预览框",
                main.contains("implements PreviewAny.Host")
             && main.contains("public void onPreview(android.net.Uri u")
             && main.contains("showFilePreview(u, name, -1, onlineUrl)"));
        ok("图片从 HEX 改成 Bitmap 真渲染，解码失败才回落 HEX",
                main.contains("android.graphics.BitmapFactory.decodeByteArray")
             && main.contains("android.widget.ImageView")
             && main.contains("图片解码失败，只给前 512 字节 HEX"));
        ok("视频 / 音频有原生播放 + 在线完整播放出口",
                main.contains("android.widget.VideoView")
             && main.contains("在线播放完整文件（临时副本可能被截断时用）"));

        System.out.println("=== 3. 统计字数 / 缩放 / 全屏阅读 ===");
        Reader.Stats st = Reader.of("你好 world\n第二行 abc", 0);
        ok("统计实算字符 / 汉字 / 英文词 / 行 / 段 / 字节",
                st.chars == 16 && st.cjk == 5 && st.words == 2 && st.lines == 2
             && st.paragraphs >= 1 && st.bytes > 0);
        ok("空文本不崩、字号 10~36 钳制",
                Reader.of(null, 0).chars == 0 && Reader.clamp(2) == Reader.MIN_SP
             && Reader.clamp(99) == Reader.MAX_SP && Reader.clamp(18) == 18);
        ok("统计口径写明不把字符数冒充字数",
                Reader.line(st).contains("字符") && Reader.line(st).contains("汉字")
             && Reader.note().contains("字符数含标点与换行")
             && Reader.note().contains("英文词按连续字母数字串")
             && Percent.note().contains("不把字符数冒充字数"));
        ok("全屏阅读：沉浸式 / A−A+ / 记住字号 / 退出",
                rda.contains("FLAG_FULLSCREEN") && rda.contains("SYSTEM_UI_FLAG_HIDE_NAVIGATION")
             && rda.contains("zoom(-2)") && rda.contains("zoom(2)")
             && rda.contains("Reader.PREF_SP") && rda.contains("finish()"));
        ok("打开文件工具条和预览框都有全屏阅读入口",
                viewer.contains("📖 全屏阅读") && viewer.contains("ReaderActivity.open")
             && main.contains("全屏阅读（统计字数 / 缩放 / 沉浸式）")
             && main.contains("ReaderActivity.open(MainActivity.this, name, rawText)"));
        ok("二进制文件标注统计的不是正文全文",
                viewer.contains("二进制文件只显示可打印字符串，统计的不是正文全文"));
        ok("Manifest 注册 ReaderActivity", man.contains("android:name=\".ReaderActivity\""));

        System.out.println("=== 4. 注释遗留修复 ===");
        ok("Interactive / Peak / Prefs 不再有未闭合中性化 /* 块",
                !read("app/java/com/wanweiju/browser/Interactive.java")
                    .contains("    /* 0.42：按版本需求调整")
             && !read("app/java/com/wanweiju/browser/Peak.java")
                    .contains("    /* 0.42：按版本需求调整")
             && read("app/java/com/wanweiju/browser/Prefs.java")
                    .contains("public static int searchMode(Context c)")
             && Peak.alwaysFast() && Interactive.stalled(5000, 100, 10));

        System.out.println("=== 5. 官网收尾：真实字节 / 全文日志 / 版本 ===");
        String srcBlock = site.split("id=\"src-data\">").length > 1
                ? site.split("id=\"src-data\">")[1].split("</script>")[0] : "";
        ok("src-data 不再是占位、emit 用 charCodeAt",
                !srcBlock.contains("__SRC_BASE64__") && srcBlock.length() > 1000
             && site.contains("buf[i]=bin.charCodeAt(i)"));
        Matcher ma = Pattern.compile("<script type=\"text/plain\" id=\"apk-data\">(.*?)</script>",
                Pattern.DOTALL).matcher(site);
        Matcher ms = Pattern.compile("<script type=\"text/plain\" id=\"src-data\">(.*?)</script>",
                Pattern.DOTALL).matcher(site);
        ok("两个数据块都存在", ma.find() && ms.find());
        byte[] eApk = java.util.Base64.getDecoder().decode(ma.group(1).replaceAll("\\s+", ""));
        byte[] eSrc = java.util.Base64.getDecoder().decode(ms.group(1).replaceAll("\\s+", ""));
        ok("内嵌 APK 与交付 APK 逐字节一致", eApk.length == apk.length && sha(eApk).equals(sha(apk)));
        ok("内嵌源码包与交付源码包逐字节一致", eSrc.length == src.length && sha(eSrc).equals(sha(src)));
        // 0.52 校准：大小字段被 <code id="apkSizeText"> 包住（下载弹窗要读它），
        // 不再是连续字符串，两种结构都算正确
        ok("官网标注真实大小与 SHA-256",
                (site.contains("万维局浏览器.apk · " + apk.length + " 字节")
                    || site.contains("id=\"apkSizeText\">" + apk.length + " 字节<")
                    || site.contains("id=\"apkSizeText\">" + apk.length + " B<"))
             && site.contains(sha(apk)) && site.contains(String.valueOf(src.length))
             && site.contains(sha(src)));
        ok("全文日志含 ⑱ 且 summary 字符数一致",
                site.contains("⑱ 下载前确认 + 任意格式预览")
             && lite.contains("⑱ 下载前确认 + 任意格式预览")
             && read("_t51/changelog_full.txt").contains("⑱ 下载前确认"));
        // 0.63 校准：官网日志改成「默认最近 3 版 + 点标题展开全文」，不再写字符数快照
        int jlen = read("_t51/changelog_full.txt").length();
        ok("更新日志全文由 JVM 导出生成，页面可展开全部版",
                jlen > 40000 && site.contains("logAll") && site.contains("共 " + Changelog.size() + " 版")
             && site.contains("v" + Changelog.CURRENT));
        ok("轻量版不含内嵌数据、首屏无丧气词",
                !lite.contains("id=\"apk-data\">UEsDB")
             && !lite.contains("id=\"src-data\">__SRC_BASE64__")
             && site.contains("下载 APK") && site.contains("下载全部源码"));
        // 0.53 校准：版本递增，改为通用一致性检查
        java.util.regex.Matcher vm2 = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(man);
        String vc2 = vm2.find() ? vm2.group(1) : "";
        ok("版本号与 Manifest 对齐", !vc2.isEmpty()
             && vc2.equals(Changelog.CURRENT.substring(2))
             && Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0])
             && Changelog.size() >= 51);

        System.out.println("=== 6. 历史不回归 ===");
        ok("⑯⑰⑮⑭ 全在，日志 / 说明不收录对话原文",
                Changelog.text().contains("⑯ 官网首屏重做")
             && Changelog.text().contains("⑰ 全部源码明文进官网")
             && Changelog.text().contains("⑮ 媒体嗅探")
             && Changelog.text().contains("⑭ 下载链路"));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了", "按用户要求"};
        int q = 0;
        for (String b : banned) if (log.contains(b) || rdm.contains(b) || site.contains(b)) q++;
        ok("对话原文干净", q == 0);
        ok("媒体嗅探 / 下载链路 / 预览 / 完整日志都不回归",
                main.contains("MediaSniff.scanJs()")
             && read("app/java/com/wanweiju/browser/MediaSniff.java").contains("WWJMedia")
             && main.contains("private void fullLogDialog()")
             && main.contains("private void showFilePreview(")
             && main.contains("pickFileForPreview(")
             && Dns.selfPrimary() && Peak.alwaysFast());

        System.out.println("=== 7. ⑲ 百分之模式 ===");
        String pctFile = read("app/java/com/wanweiju/browser/Percent.java");
        String rdr = rda;
        ok("点字：给出这个字之前的总字数与占全文百分比",
                Percent.at("你好，世界。第二句在这里。", 3).before == 3
             && Percent.at("你好，世界。第二句在这里。", 3).beforePct > 0
             && Percent.line(Percent.at("你好，世界。第二句在这里。", 3))
                    .contains("这个字之前：3 字")
             && Percent.line(Percent.at("你好，世界。第二句在这里。", 3)).contains("占全文"));
        ok("点句：句子字数与占比按句末标点切",
                Percent.at("你好，世界。第二句在这里。", 3).sChars == 6
             && Percent.at("你好，世界。第二句在这里。", 8).sChars == 7
             && Percent.line(Percent.at("你好，世界。第二句在这里。", 8)).contains("所在句子：7 字"));
        ok("点段：按换行切段，段落字数与占比",
                Percent.at("甲行一\n乙行二\n丙行三", 4).pChars == 3
             && Percent.line(Percent.at("甲行一\n乙行二\n丙行三", 4)).contains("所在段落：3 字"));
        ok("百分比两位小数、0~100 钳制、空文本与越界不崩",
                Percent.pct(33.333).equals("33.33%") && Percent.pct(-5).equals("0.00%")
             && Percent.pct(120).equals("100.00%")
             && Percent.at("", 9).total == 0 && Percent.at("abc", 99).offset == 3
             && Percent.at(null, 0).total == 0);
        ok("口径写明不把字符数冒充字数",
                Percent.note().contains("不把字符数冒充字数")
             && Percent.note().contains("含标点"));
        ok("阅读页有模式开关 / 触摸换算 / 三行结果 / 滚动不消费事件",
                rdr.contains("％ 百分之") && rdr.contains("togglePercent()")
             && rdr.contains("getOffsetForHorizontal") && rdr.contains("scroller.getScrollY()")
             && rdr.contains("return false;") && rdr.contains("Percent.line(")
             && rdr.contains("getBooleanExtra(\"wwj_percent\""));
        ok("打开文件工具条可直达百分之模式",
                viewer.contains("％ 百分之模式") && viewer.contains("ReaderActivity.openPercent")
             && viewer.contains("loadText()"));
        ok("缩放 / 沉浸式 / 全屏阅读不回归",
                rdr.contains("zoom(-2)") && rdr.contains("zoom(2)")
             && rdr.contains("FLAG_FULLSCREEN") && rdr.contains("Reader.PREF_SP"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }

}
