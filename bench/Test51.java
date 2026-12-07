import com.wanweiju.browser.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Test51 {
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
        byte[] d = m.digest(b);
        StringBuilder s = new StringBuilder();
        for (byte x : d) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }

    public static void main(String[] a) throws Exception {
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String helper = read("app/java/com/wanweiju/browser/GitHubHelper.java");
        String fp = read("app/java/com/wanweiju/browser/FilePreview.java");
        String lc = read("app/java/com/wanweiju/browser/LogCenter.java");
        String ol = read("app/java/com/wanweiju/browser/OpLog.java");
        String wv = read("app/java/com/wanweiju/browser/WvErrors.java");
        String gg = read("app/java/com/wanweiju/browser/GithubGuard.java");
        String bot = read("app/java/com/wanweiju/browser/BotGuide.java");
        String log = read("app/java/com/wanweiju/browser/Changelog.java");
        String rdm = read("README.md");
        String man = read("app/AndroidManifest.xml");
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        byte[] apk = Files.readAllBytes(Paths.get("万维局浏览器.apk"));

        System.out.println("=== 1. 文件预览：先看一下再传 ===");
        ok("文本 / 视频 / 图片 / 二进制四类判定",
                FilePreview.kindOf("a.md", "hi".getBytes("UTF-8")) == FilePreview.TEXT
             && FilePreview.kindOf("a.mp4", new byte[0]) == FilePreview.VIDEO
             && FilePreview.kindOf("a.png", new byte[0]) == FilePreview.IMAGE
             && FilePreview.kindOf("a.bin", new byte[]{0,1,2,3}) == FilePreview.BINARY);
        ok("mp4 魔数 ftyp 也能认出视频",
                FilePreview.kindOf("noext", new byte[]{0,0,0,0x18,'f','t','y','p','i','s','o','m'}) == FilePreview.VIDEO);
        ok("MIME 与大小文案",
                "video/webm".equals(FilePreview.mimeOf("a.webm", FilePreview.VIDEO))
             && "text/plain".equals(FilePreview.mimeOf("a.txt", FilePreview.TEXT))
             && FilePreview.sizeText(2048).contains("KiB"));
        String longText = "行1\n行2\n" + new String(new char[9000]).replace('\0', 'x');
        ok("文本预览标截断、不假装全文",
                FilePreview.textSummary(longText, 100).contains("已截断")
             && FilePreview.textSummary("a\nb", 8192).contains("共 2 行"));
        ok("二进制只给 HEX 前 512 字节",
                FilePreview.hex(new byte[700], 512).contains("只显示前 512 字节"));
        ok("头信息写明 2 MiB 上限",
                FilePreview.headLine("a.mp4", FilePreview.VIDEO, 3L * 1024 * 1024, false)
                    .contains("只能预览")
             && FilePreview.note().contains("不假装成功"));
        ok("MainActivity 接线：预览 / VideoView / 三出口 / deliverPicked 复用",
                main.contains("REQ_FILE_PREVIEW = 7733")
             && main.contains("private void showFilePreview(")
             && main.contains("android.widget.VideoView")
             && main.contains("android.widget.MediaController")
             && main.contains("setVideoURI(u)")
             && main.contains("看过了，继续提交到仓库")
             && main.contains("先不传")
             && main.contains("用系统播放器 / 应用打开")
             && main.contains("private void deliverPicked(int target")
             && main.contains("deliverPicked(req == REQ_GH_FILE ? 1 : 0"));
        ok("四个入口都能进预览（助手 / 添加文件 / 令牌 / 关于 / 客服）",
                main.contains("pickFileForPreview(0)")
             && main.contains("pickFileForPreview(upload.isChecked() ? 0 : 1)")
             && main.contains("pickFileForPreview(2)")
             && main.contains("pickFileForPreview(-1)")
             && main.contains("else if (\"preview\".equals(id))"));

        System.out.println("=== 2. 完整日志：一处看全 ===");
        OpLog.clear();
        ok("OpLog 初始为空、记录后可读、不记敏感词",
                OpLog.text().contains("还没有记录")
             && OpLog.size() == 0);
        OpLog.add("预览文件 a.mp4");
        String ops = OpLog.text();
        ok("OpLog 含时间与动作，且 note 写明不记正文 / 令牌 / 原话",
                ops.contains("预览文件") && ops.matches("(?s).*\\[\\d\\d:\\d\\d:\\d\\d\\].*")
             && OpLog.note().contains("不记网页正文")
             && OpLog.note().contains("令牌")
             && OpLog.note().contains("对话原文"));
        for (int i = 0; i < 250; i++) OpLog.add("op" + i);
        ok("OpLog 环形上限 200 条", OpLog.size() == 200);
        String full = LogCenter.full("java.lang.RuntimeException: test\n  at X.y(Z.java:1)");
        ok("完整日志只含运行五段，不再塞更新日志全文（0.51 ⑳）",
                full.contains("【1】本次会话操作记录（由新到旧）")
             && full.contains("【2】网络 / 导航 / 超时")
             && full.contains("【3】翻译 / 词库")
             && full.contains("【4】崩溃日志") && full.contains("【5】如实说明")
             && !full.contains("【1】完整更新日志") && !full.contains("v0.12")
             && !full.contains("v0.01") && full.length() < 12000
             && full.contains("java.lang.RuntimeException: test")
             && full.contains(Changelog.CURRENT));
        ok("完整日志含超时计数 / 导航 / DNS / 词条数",
                full.contains("连接超时") && full.contains("DNS 池")
             && full.contains("离线词条 " + UiCoverage.size()));
        ok("LogCenter 标题 / 如实说明 / Context 包装",
                LogCenter.title().contains("完整日志")
             && LogCenter.note().contains("不联网、不上报")
             && lc.contains("public static String full(android.content.Context c)"));
        ok("MainActivity：完整日志面板可复制 / 分享 / 清空崩溃日志",
                main.contains("private void fullLogDialog()")
             && main.contains("ClipboardManager")
             && main.contains("Intent.ACTION_SEND")
             && main.contains("CrashLog.clear(MainActivity.this)")
             && main.contains("setTextIsSelectable(true)"));
        ok("五个入口都能打开完整日志",
                main.contains("public void onClick(DialogInterface d, int w) { fullLogDialog(); }")
             && main.contains("public void onClick(View x) { fullLogDialog(); }")
             && main.contains("else if (\"fulllog\".equals(id))")
             && bot.contains("完整日志"));

        System.out.println("=== 3. 连接超时：如实、不再干等 ===");
        ok("超时专项判定（不止看 -8）",
                WvErrors.isTimeout(-8, "net::ERR_CONNECTION_TIMED_OUT")
             && WvErrors.isTimeout(-6, "net::ERR_CONNECTION_TIMED_OUT")
             && !WvErrors.isTimeout(-2, "net::ERR_NAME_NOT_RESOLVED"));
        ok("超时人话：不是 DNS、TCP 已发起、换 DNS 救不了",
                WvErrors.reason(-8, "net::ERR_CONNECTION_TIMED_OUT").contains("不是 DNS 解析失败")
             && WvErrors.reason(-8, "net::ERR_CONNECTION_TIMED_OUT").contains("TCP")
             && WvErrors.timeoutHonestNote().contains("不能保证打开"));
        TimeoutWatch.reset(); TimeoutWatch.note();
        ok("GithubGuard 超时建议五出口 + 只记数不重试",
                GithubGuard.isTimeout(-8, "net::ERR_CONNECTION_TIMED_OUT")
             && GithubGuard.timeoutAdvice().contains("稍后再试")
             && GithubGuard.timeoutAdvice().contains("系统浏览器")
             && GithubGuard.timeoutAdvice().contains("改试 www")
             && TimeoutWatch.noteText().contains("没有自动代发")
             && read("app/java/com/wanweiju/browser/TimeoutWatch.java").contains("不触发任何自动 reload"));
        int n0 = TimeoutWatch.count(); TimeoutWatch.note();
        ok("TimeoutWatch 记数可真跑", TimeoutWatch.count() == n0 + 1);
        ok("三处自动重试都跳过超时，直接落诊断卡",
                main.contains("if (!WvErrors.isTimeout(code, desc)\n                                        && NavAbort.shouldDnsRetry")
             && main.contains("if (!WvErrors.isTimeout(code, desc)\n                                        && Prefs.autoRetry")
             && main.contains("if (!WvErrors.isTimeout(code, desc)\n                                        && GithubGuard.isGithub(target)")
             && main.contains("final boolean tmo = GithubGuard.isTimeout(code, desc)"));
        ok("超时卡：稍后再试 3 秒单次、阶段说明、如实警告",
                main.contains("\"GitHub 连接超时（不是 DNS，页面没被遮住）\"")
             && main.contains("webBox.postDelayed")
             && main.contains("3000L")
             && main.contains("GithubGuard.timeoutAdvice()")
             && main.contains("WvErrors.timeoutHonestNote()")
             && main.contains("TimeoutWatch.noteText()"));

        System.out.println("=== 4. GitHub 只填一次用户名 ===");
        ok("按官方规则确定性推导仓库名与站点地址",
                "u.github.io".equals(GitHubHelper.siteRepoFor("u"))
             && "https://u.github.io/".equals(GitHubHelper.siteUrlFor("u"))
             && "".equals(GitHubHelper.siteRepoFor(""))
             && GitHubHelper.oneUserNote().contains("不是从仓库列表猜"));
        ok("助手主页可保存一次用户名，其它面板自动带出",
                main.contains("private void saveOneUser(String u)")
             && main.contains("private String ghRepoAuto()")
             && main.contains("private String ghRepoFor(String u, String r)")
             && main.contains("GitHubHelper.siteRepoFor")
             && main.contains("保存用户名（只存本机）"));
        ok("仓库名留空自动补，地址仍明文、不是密码",
                main.contains("if (rr.length() == 0) rr = GitHubHelper.siteRepoFor(u);")
             && main.contains("Util.addressCard(this,")
             && !main.contains("Util.tokenEdit(this, \"GitHub 用户名"));
        ok("官方依据写进说明", GitHubHelper.oneUserNote().contains("pages.github.com")
             && GitHubHelper.oneUserNote().contains("用户名.github.io"));

        System.out.println("=== 5. 官网：如实 + 预览说明 + 完整日志 + APK 逐字节一致 ===");
        ok("官网不夸大，明写不承诺打开 GitHub、不假装下载成功",
                site.contains("App 不承诺能把 GitHub 打开")
             && site.contains("不是 DNS 解析失败")
             && site.contains("不显示假的「下载成功」")
             && site.contains("不是网页版浏览器"));
        ok("官网新增「上传前先预览」段（三态 + 边界）",
                site.contains("上传前先预览（文本 / 视频）")
             && site.contains("已截断，不是全文")
             && site.contains("VideoView")
             && site.contains("HEX 前 512 字节"));
        ok("官网新增「完整更新日志」可展开全文，且全文不删减",
                site.contains("完整更新日志（全部")
             && site.contains("<details>")
             && site.contains("v0.51")
             && site.contains("⑪ 文件预览")
             && site.contains("⑫ 完整日志")
             && site.contains("不手写、不删减"));
        ok("内置轻量版同文案、不含内嵌 APK 数据",
                lite.contains("上传前先预览（文本 / 视频）")
             && lite.contains("完整更新日志")
             && !lite.contains("id=\"apk-data\">UEsDB")
             && lite.contains("不是网页版浏览器"));
        // 交付版内嵌 APK 与磁盘上的 APK 逐字节一致
        Matcher m = Pattern.compile("<script type=\"text/plain\" id=\"apk-data\">(.*?)</script>",
                Pattern.DOTALL).matcher(site);
        ok("官网有内嵌 APK 数据块", m.find());
        byte[] embedded = java.util.Base64.getDecoder().decode(m.group(1).replaceAll("\\s+", ""));
        ok("内嵌 APK 与交付 APK 逐字节一致（长度 + SHA-256）",
                embedded.length == apk.length && sha(embedded).equals(sha(apk)));
        String shaS = sha(apk);
        ok("官网标注的大小 / SHA-256 就是真实值，不手写",
                site.contains("<dt>安装包</dt><dd>万维局浏览器.apk · " + apk.length + " 字节</dd>")
             && site.contains("<code id=\"shaText\">" + shaS + "</code>"));
        ok("完整日志全文与 Changelog.text() 导出一致（关键串逐条在）",
                read("_t51/changelog_full.txt").contains("v0.51")
             && read("_t51/changelog_full.txt").contains("⑪ 文件预览")
             && read("_t51/changelog_full.txt").contains("⑫ 完整日志"));

        System.out.println("=== 6. 版本 / 日志 / 历史不回归 ===");
        ok("Manifest 0.51 / 51", man.contains("versionCode=\"51\"") && man.contains("versionName=\"0.51\""));
        ok("Changelog 51 版、当前 0.51、0.51 条目不重复",
                Changelog.size() == 51 && "0.51".equals(Changelog.CURRENT)
             && log.split("⑦ GitHub 只填一次用户名", -1).length == 2);
        String lt = Changelog.text();
        ok("0.51 条目写明预览 / 完整日志 / 超时 / 一次用户名 / 如实边界",
                lt.contains("⑪ 文件预览") && lt.contains("⑫ 完整日志")
             && lt.contains("ERR_CONNECTION_TIMED_OUT") && lt.contains("只填一次用户名")
             && lt.contains("不是真机 WebView 抓包") && lt.contains("不收录对话原文"));
        ok("README 有 0.51 头与 ⑤-⑧ 节", rdm.contains("## 0.51：")
             && rdm.contains("### ⑦ 上传前先预览") && rdm.contains("### ⑧ 完整日志"));
        String[] banned = {"用户原话", "用户三句", "用户四句", "叽里咕噜", "做得跟屎一样",
                           "狂点八次", "口风琴", "千万不要返回之前的", "怎么不动了", "按用户要求"};
        int q = 0;
        for (String b : banned) if (log.contains(b) || rdm.contains(b) || site.contains(b)) q++;
        ok("日志 / 说明 / 官网仍不收录对话原文", q == 0);
        ok("0.50 自动点击 / API / 明文 / Pages 全在",
                main.contains("GitHubHelper.autoClickJs(ghAssistMode,")
             && main.contains("GitHubHelper.autoCreateRepoJs(ghWebAutoCreate)")
             && main.contains("private void apiUpload(")
             && main.contains("Util.plainEdit(this, \"GitHub 用户名 *（例如 123gly123）\"")
             && GitHubApi.pagesBody("main", "/").contains("\"path\":\"/\"")
             && GitHub.mustTranslate("https://pages.github.com"));
        ok("0.49 404 保护 / 机器客服 / 0.42 主文档不代发仍在",
                main.contains("GitHubHelper.notFoundJs(ghAssistOwner, ghAssistRepo)")
             && main.contains("answer.setText(BotGuide.answer())")
             && main.contains("BotGuide.SHORTCUTS")
             && BotGuide.SHORTCUTS.length == 10
             && !main.contains("forceProxyHosts.add(h);")
             && Dns.selfPrimary() && Peak.alwaysFast());
        ok("无网页版浏览器、旧网页版文件仍不存在",
                !new File("万维局浏览器.html").exists()
             && site.contains("不是网页版浏览器"));

        System.out.println("\n结果: " + pass + " 通过 / " + fail + " 失败 → " + (fail == 0 ? "PASS" : "FAIL"));
        if (fail > 0) System.exit(1);
    }
}
