import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** 0.58：分片站诊断 / HTML 仓库 / 长域名 URL 修复 / 隔离边界，JVM 真跑。 */
public class Test66 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static boolean exists(String p) { return Files.exists(Paths.get(p)); }
    /** 剥掉 // 与 /* *\/ 注释，避免「文档里写了类名」被当成代码引用（假阳性） */
    static String stripComments(String s) {
        StringBuilder b = new StringBuilder();
        boolean block = false, line = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i), n = i + 1 < s.length() ? s.charAt(i + 1) : '\0';
            if (line) { if (c == '\n') { line = false; b.append(c); } continue; }
            if (block) { if (c == '*' && n == '/') { block = false; i++; } continue; }
            if (c == '/' && n == '/') { line = true; i++; continue; }
            if (c == '/' && n == '*') { block = true; i++; continue; }
            b.append(c);
        }
        return b.toString();
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        String mf = read("app/AndroidManifest.xml");
        // 0.59 校准：版本逐版递增，改成动态一致性检查（0.58 仍作历史条目校验）
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Manifest 版本码与 CURRENT 对齐", !vc.isEmpty()
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("注册 HtmlRepoActivity / HtmlViewActivity",
                mf.contains(".HtmlRepoActivity") && mf.contains(".HtmlViewActivity"));
        ok("CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 ㉘ 且不收录对话原文",
                Changelog.text().contains("v0.58") && Changelog.text().contains("㉘")
             && !Changelog.text().contains("为什么某些嗅探不了")
             && !Changelog.text().contains("一定要优化到最好"));
        ok("日志版数 >= 58", Changelog.size() >= 58);

        System.out.println("\n=== 2. 长域名 URL 不再误判成搜索词 ===");
        ok("普通裸域名", "https://github.com".equals(Net.normalize("github.com")));
        String longHost = "https://very.long.sub.domain.example.co.uk";
        ok("多段长域名", longHost.equals(Net.normalize("very.long.sub.domain.example.co.uk")));
        String longQuery = "https://a.b.example.com:8443/path/to/x?p=1&q=2&token=abcdefghijklmnopqrstuvwxyz0123456789&r=%E4%B8%AD%E6%96%87#sec";
        ok("长域名 + 端口 + 长查询 + 锚", longQuery.equals(Net.normalize(
                "a.b.example.com:8443/path/to/x?p=1&q=2&token=abcdefghijklmnopqrstuvwxyz0123456789&r=%E4%B8%AD%E6%96%87#sec")));
        ok("裸域名直接带查询（旧正则必挂）",
                "https://example.com?a=1&b=2".equals(Net.normalize("example.com?a=1&b=2")));
        ok("裸域名直接带锚",
                "https://example.com#top".equals(Net.normalize("example.com#top")));
        ok("IPv4 + 端口", "https://192.168.1.10:8080/a".equals(Net.normalize("192.168.1.10:8080/a")));
        ok("localhost + 端口", "https://localhost:3000".equals(Net.normalize("localhost:3000")));
        ok("中文 IDN", "https://中文.中国".equals(Net.normalize("中文.中国")));
        ok("协议相对 URL", "https://cdn.example.com/a.js".equals(Net.normalize("//cdn.example.com/a.js")));
        ok("已有 scheme 原样", "http://x.com/a".equals(Net.normalize("http://x.com/a")));
        ok("含空格仍是搜索词（返回 null）", Net.normalize("how to cook rice") == null);
        ok("单英文词不在这儿猜（交给 wordToUrl）", Net.normalize("github") == null);
        ok("非法端口拒绝", Net.normalize("x.com:abc/path") == null);
        ok("空段拒绝", Net.normalize("a..com") == null);
        ok("超长 URL 拒绝", Net.normalize("a.com/" + repeat("x", 9000)) == null);
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("safeUrl 上限放宽到 8192", main.contains("u.length() > 8192"));

        System.out.println("\n=== 3. HTML 仓库数据模型 ===");
        HtmlRepo d = HtmlRepo.empty();
        ok("默认内置两份示例元数据", HtmlRepo.builtinNames().length == 2
                && HtmlRepo.builtinAssets().length == 2
                && HtmlRepo.builtinFiles().length == 2
                && HtmlRepo.builtinNames()[0].equals("APEX RACER 极限竞速")
                && HtmlRepo.builtinNames()[1].equals("云办公 · 网页版 Office 套件"));
        long r1 = d.add("内置游戏", "/files/htmlrepo/apex_racer.html", HtmlRepo.BUILTIN);
        long r2 = d.add("导入的页面", "/files/htmlrepo/my.htm", HtmlRepo.IMPORTED);
        ok("可建任意仓库", r1 > 0 && r2 > 0 && d.count() == 2);
        ok("同文件不重复登记", d.add("换个名", "/files/htmlrepo/apex_racer.html", HtmlRepo.BUILTIN) == r1
                && d.count() == 2);
        ok("默认允许下载、其余规则全关",
                d.flags(r1) == HtmlRepo.ALLOW_DOWNLOAD
             && !d.has(r1, HtmlRepo.BLOCK_APK) && !d.has(r1, HtmlRepo.OFFLINE));
        ok("改名 / 空名拒绝", d.rename(r2, "雅思听力") && !d.rename(r2, "  ")
                && d.byId(r2).name.equals("雅思听力"));
        ok("规则独立到每个仓库", d.setFlag(r1, HtmlRepo.BLOCK_APK, true)
                && d.has(r1, HtmlRepo.BLOCK_APK) && !d.has(r2, HtmlRepo.BLOCK_APK));
        ok("五个独立 WebView 设置默认开", d.byId(r1).js && d.byId(r1).domStorage
                && d.byId(r1).fileAccess && d.byId(r1).zoom && d.byId(r1).mixedContent);
        d.byId(r1).js = false; d.byId(r1).zoom = false;
        d.setFlag(r1, HtmlRepo.OFFLINE, true);
        String ser = d.serialize();
        HtmlRepo back = HtmlRepo.parse(ser);
        ok("序列化 roundtrip 不丢", back.count() == 2
                && back.byId(r1).name.equals("内置游戏")
                && back.byId(r2).name.equals("雅思听力")
                && back.flags(r1) == d.flags(r1)
                && !back.byId(r1).js && !back.byId(r1).zoom
                && back.byId(r1).domStorage && back.byId(r1).mixedContent);
        ok("特殊字符不丢", d.rename(r1, "带\t制表符\n和换行")
                && HtmlRepo.parse(d.serialize()).byId(r1).name.equals("带\t制表符\n和换行"));
        ok("坏行不让整份库打不开",
                HtmlRepo.parse(ser + "\nI\tbad\n这不是一行").count() == 2);
        ok("删除仓库", d.remove(r2) && d.count() == 1 && d.byId(r2) == null);
        ok("隔离说明写清主网页设置不生效",
                HtmlRepo.isolationNote().contains("主网页") && HtmlRepo.isolationNote().contains("一律不影响"));

        System.out.println("\n=== 4. HTML 仓库独立规则判定 ===");
        String from = "file:///files/htmlrepo/my.htm";
        ok("APK 判定：后缀 / 查询串 / MIME / disposition",
                HtmlRepo.isApk("https://x/a.apk?t=1", "", "")
             && HtmlRepo.isApk("https://x/download?id=3", "application/vnd.android.package-archive", "")
             && HtmlRepo.isApk("https://x/f", "", "attachment; filename=\"a.apk\"")
             && !HtmlRepo.isApk("https://x/a.html", "text/html", ""));
        ok("外部网站判定", HtmlRepo.isExternal(from, "https://other.com/x")
                && !HtmlRepo.isExternal(from, "file:///files/htmlrepo/other.html")
                && !HtmlRepo.isExternal(from, "data:text/plain,hi")
                && !HtmlRepo.isExternal(from, "blob:https://x/abc"));
        ok("host 规范化去 www / 端口",
                HtmlRepo.host("https://WWW.Example.com:8443/a").equals("example.com"));
        ok("内部地址判定", HtmlRepo.isInternal("blob:https://x/1")
                && HtmlRepo.isInternal("data:text/plain,x")
                && !HtmlRepo.isInternal("https://x/a.mp3"));
        ok("规则标签齐全", HtmlRepo.flagLabel(HtmlRepo.BLOCK_APK).contains("APK")
                && HtmlRepo.flagLabel(HtmlRepo.OFFLINE).contains("联网")
                && HtmlRepo.allFlags().length == 5);

        System.out.println("\n=== 5. 分片站嗅探诊断 ===");
        ok("blob 归为内存地址", MediaDiag.kind("blob:https://www.bilibili.com/abc") == MediaDiag.BLOB);
        ok("m3u8 / mpd 归为清单",
                MediaDiag.kind("https://x/a.m3u8") == MediaDiag.HLS
             && MediaDiag.kind("https://x/a.mpd") == MediaDiag.DASH_LIST);
        ok("m4s 分片归为 SEGMENT",
                MediaDiag.kind("https://upos-sz-mirrorali.bilivideo.cn/upgcxcode/xx/xxx-1-30080.m4s?e=xxx")
                    == MediaDiag.SEGMENT);
        ok("普通 mp4 归为可直下", MediaDiag.kind("https://x/a.mp4") == MediaDiag.DIRECT);
        ok("时效签名识别", MediaDiag.signed("https://x/a.m4s?deadline=123&gen=abc&oi=1&trid=2")
                && !MediaDiag.signed("https://x/a.mp4"));
        ok("分片解释明确说不是完整文件",
                MediaDiag.explain("https://x/a.m4s").contains("不是完整视频")
             && MediaDiag.explain("blob:https://x/1").contains("内存"));
        ok("B 站机制说明含 DASH / MSE / 分离轨道",
                MediaDiag.siteNote("https://www.bilibili.com/video/BV1xx")
                    .contains("DASH") && MediaDiag.siteNote("https://www.bilibili.com/video/BV1xx")
                    .contains("分离") && MediaDiag.siteNote("https://www.bilibili.com/video/BV1xx")
                    .contains("MediaSource"));
        ok("空列表解释列四条原因", MediaDiag.whyEmpty("https://www.bilibili.com").contains("分片")
                && MediaDiag.whyEmpty("https://www.bilibili.com").contains("播放"));
        ok("如实边界不假装能合并", MediaDiag.honestNote().contains("不合并"));
        ok("MediaSniff 认 m4s 且标不可下",
                MediaSniff.kindOf("https://x/a.m4s", "") == MediaSniff.SEGMENT
             && MediaSniff.label(MediaSniff.SEGMENT).contains("分片")
             && MediaSniff.reasonFor(MediaSniff.SEGMENT, "https://x/a.m4s").length() > 0);
        ok("普通 mp4 仍可下", MediaSniff.reasonFor(MediaSniff.VIDEO, "https://x/a.mp4").length() == 0);

        System.out.println("\n=== 6. 下载桥 / 文件选择桥脚本 ===");
        String js = HtmlRepoJs.bridgeJs();
        ok("hook createObjectURL 存 Blob", js.contains("URL.createObjectURL=function")
                && js.contains("B[u]=o"));
        ok("接住合成 a.click 的 a[download]",
                js.contains("HTMLAnchorElement.prototype.click=function")
             && js.contains("a[download]"));
        ok("blob / data / http 三路都交给 native",
                js.contains("WWJHtml.save(") && js.contains("WWJHtml.downloadUrl(")
             && js.contains("indexOf('data:')===0"));
        ok("文件选择回灌用 DataTransfer 构造真 File + change",
                js.contains("window.__wwjFill=function")
             && js.contains("new DataTransfer()") && js.contains("i.files=dt.files")
             && js.contains("new Event('change'"));
        ok("无常驻 Observer / 不改 history",
                !js.contains("MutationObserver") && !js.contains("pushState"));
        ok("弹窗兜底真人点击 900ms 放行",
                HtmlRepoJs.popupJs().contains("Date.now()-_t<900")
             && HtmlRepoJs.popupJs().contains("e.isTrusted"));

        System.out.println("\n=== 7. 隔离边界（结构断言） ===");
        String hv = read("app/java/com/wanweiju/browser/HtmlViewActivity.java");
        String ha = read("app/java/com/wanweiju/browser/HtmlRepoActivity.java");
        String hf = read("app/java/com/wanweiju/browser/HtmlRepoFiles.java");
        String repo = read("app/java/com/wanweiju/browser/HtmlRepo.java");
        String hvCode = stripComments(hv), repoCode = stripComments(repo);
        ok("运行页不读主网页规则 / 设置 / 下载 / 网络层",
                !hvCode.contains("PerSiteRules") && !hvCode.contains("Prefs.")
             && !hvCode.contains("DownloadGate") && !hvCode.contains("dm.enqueue")
             && !hvCode.contains("Net.fetchRaw") && !hvCode.contains("configureWeb"));
        ok("运行页不注入主网页脚本",
                !hv.contains("WebTranslate") && !hv.contains("Guard.")
             && !hv.contains("LazyMedia") && !hv.contains("MediaSniff")
             && !hv.contains("ClickSafe"));
        ok("运行页用独立 WebView + 独立客户端",
                hv.contains("new WebView(this)") && hv.contains("new WebViewClient()")
             && hv.contains("new WebChromeClient()") && hv.contains("setDownloadListener"));
        ok("规则只在 native 按本仓库 flags 判定",
                hv.contains("item.flags & HtmlRepo.BLOCK_APK")
             && hv.contains("item.flags & HtmlRepo.BLOCK_EXTERNAL")
             && hv.contains("item.flags & HtmlRepo.OFFLINE")
             && hv.contains("item.flags & HtmlRepo.ALLOW_DOWNLOAD"));
        ok("OFFLINE 在导航层 + 资源层双拦",
                hv.contains("shouldOverrideUrlLoading") && hv.contains("shouldInterceptRequest")
             && hv.contains("blockOffline(url)"));
        // 0.96：HTML 仓库下载不再 enqueue 给系统 DownloadManager，
        // 统一走 App 自研引擎；Referer / Cookie 由 AppDownload.headers 统一带。
        String ad96 = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("app/java/com/wanweiju/browser/AppDownload.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        ok("下载不交系统下载器，统一走 App 自研引擎（Referer / Cookie 由引擎带）",
                !hv.contains("dm.enqueue") && !hv.contains("DownloadManager.Request")
             && hv.contains("Dl.start(HtmlViewActivity.this")
             && ad96.contains("CookieManager.getInstance().getCookie")
             && ad96.contains("h.put(\"Referer\", referer)"));
        ok("全屏 / 返回 / 生命周期销毁",
                hv.contains("onShowCustomView") && hv.contains("onBackPressed")
             && hv.contains("wv.destroy()"));
        ok("列表页导入 / 改名 / 删除 / 规则都在",
                ha.contains("ACTION_GET_CONTENT") && ha.contains("private void rulesDialog")
             && ha.contains("private void renameDialog") && ha.contains("private void deleteDialog")
             && ha.contains("HtmlRepo.isolationNote()"));
        ok("存储独立目录与独立索引文件",
                hf.contains("\"htmlrepo\"") && hf.contains("\"html_repo.txt\"")
             && hf.contains("getAssets().open") && hf.contains("HtmlRepo.BUILTIN"));
        ok("首次启动才内置，删了不自动恢复",
                hf.contains("if (!f.exists()) return firstRun(c)"));
        ok("内置资源真实存在",
                exists("app/assets/htmlrepo/apex_racer.html")
             && exists("app/assets/htmlrepo/cloud_office.html")
             && Files.size(Paths.get("app/assets/htmlrepo/apex_racer.html")) > 500000
             && Files.size(Paths.get("app/assets/htmlrepo/cloud_office.html")) > 1500000);
        ok("Manifest 菜单 / 关于入口",
                main.contains("📦 HTML 仓库（导入 HTML 即可运行")
             && main.contains("case 42:") && main.contains("HtmlRepoActivity.class")
             && main.contains("📦 HTML 仓库（导入 HTML 即可运行，默认内置 2 个）"));
        ok("数据模型不含主网页规则类引用", !repoCode.contains("PerSiteRules"));

        System.out.println("\n=== 8. 既有功能不回归 ===");
        ok("0.57 更新日志展开修复仍在", main.contains("changelog_expanded"));
        ok("0.56 音乐仓库仍在", MusicRepo.fresh().repos.size() == 4
                && PlayOrder.next(PlayOrder.LOOP_ONE, 3, 1, 0).restart);
        ok("0.55 HTML 预览后台化仍在",
                read("app/java/com/wanweiju/browser/ViewerActivity.java").contains("HtmlPreview.READ_LIMIT"));
        ok("翻译词条不少于 658 条（0.97 扩充后）", UiCoverage.size() >= 658);
        ok("百分之模式不回归", Percent.at("甲。乙。", 1).sChars == 2);
        ok("自研 DNS / 全天加速不回归", Dns.selfPrimary() && Peak.alwaysFast());

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }

    static String repeat(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }
}
