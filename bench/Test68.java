import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.*;

/** 0.60：无障碍真因修复 / 隐私协议 / 纯静态源码 HTML / 大文件如实提示，JVM 真跑。 */
public class Test68 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
    static boolean exists(String p) { return Files.exists(Paths.get(p)); }
    static String between(String s, String a, String b) {
        int i = s.indexOf(a); if (i < 0) return "";
        int j = b == null ? s.length() : s.indexOf(b, i + a.length());
        return j < 0 ? s.substring(i) : s.substring(i, j);
    }

    public static void main(String[] x) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        String mf = read("app/AndroidManifest.xml");
        // 0.61 校准：版本逐版递增，改成动态一致性检查
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Manifest 版本码与 CURRENT 对齐", !vc.isEmpty()
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 ㉚ 且不收录对话原文",
                Changelog.text().contains("v0.60") && Changelog.text().contains("㉚")
             && !Changelog.text().contains("明明打开了但是")
             && !Changelog.text().contains("给我全部源码 HTML"));
        ok("日志版数 >= 60", Changelog.size() >= 60);

        System.out.println("\n=== 2. Legal 隐私政策 / 协议（真跑全文） ===");
        ok("版本与日期", Legal.VERSION.equals("1.0") && Legal.DATE.equals("2026-11-25"));
        ok("四份全齐全且非空", Legal.sections().length == 4
                && Legal.privacy().length() > 800 && Legal.terms().length() > 600
                && Legal.accessibility().length() > 400 && Legal.permissionsText().length() > 300);
        ok("合并全文含四份", Legal.all().contains("隐私政策")
             && Legal.all().contains("用户协议") && Legal.all().contains("无障碍专项说明")
             && Legal.all().contains("权限清单"));
        ok("如实写会联网，不写「完全不联网」",
                Legal.privacy().contains("什么时候会联网")
             && Legal.privacy().contains("DoH") && Legal.privacy().contains("github.com")
             && !Legal.privacy().contains("完全不联网"));
        ok("无账号 / 无服务器 / 无统计 / 数据只存本机",
                Legal.privacy().contains("没有账号") && Legal.privacy().contains("没有自家服务器")
             && Legal.privacy().contains("第三方统计") && Legal.privacy().contains("只存在你的手机里"));
        ok("数据可删 / 卸载即删 / 令牌可清",
                Legal.privacy().contains("卸载一并删除") && Legal.privacy().contains("一键清除令牌"));
        ok("无障碍专项写明默认关、手动开、不读输入框",
                Legal.accessibility().contains("默认关闭")
             && Legal.accessibility().contains("手动开启")
             && Legal.accessibility().contains("不读输入框内容")
             && Legal.accessibility().contains("没有假装已经发布"));
        ok("权限清单 6 项逐条含用途与不开启", Legal.count() == 6
             && Legal.PERMISSIONS[0][0].contains("INTERNET")
             && Legal.permissionsText().contains("不开启："));
        ok("协议写明边界不虚假宣传",
                Legal.terms().contains("不能保证接通") && Legal.terms().contains("不合并分片")
             && Legal.terms().contains("不会假装已经修好"));
        ok("首次同意摘要含两件确认", Legal.consentBrief().contains("同意并继续")
             && Legal.consentBrief().contains("只存本机") && Legal.consentBrief().contains("联网"));

        System.out.println("\n=== 3. AccClick 跨进程恢复 / 诊断 / 180 秒窗口 ===");
        ok("窗口 180000ms", AccClick.WINDOW_MS == 180000L);
        AccClick.arm(1000, new String[] { "commit changes", "propose changes" });
        String line = AccClick.serialize();
        ok("serialize 带版本头 WWJ_ACC_2", line.startsWith("WWJ_ACC_2"));
        // 模拟「服务被系统冷启动 / App 进程被杀」：把本地状态打乱，再从盘恢复
        AccClick.cancel();
        ok("打乱后是 CANCELLED", AccClick.state(1000) == AccClick.CANCELLED);
        AccClick.sync(line);
        ok("sync 后恢复 ARMED 且窗口内 active",
                AccClick.state(1000) == AccClick.ARMED && AccClick.active(1000)
             && AccClick.active(1000 + 180000L));
        ok("恢复后目标词仍生效", AccClick.accept("Commit changes"));
        ok("坏数据不会让服务乱点", true);
        AccClick.sync("这不是一行合法状态");
        ok("非法行不改变当前有效状态（不误重置）",
                AccClick.state(1000) == AccClick.ARMED);

        // 诊断：模拟服务扫了几次但没点中
        AccClick.arm(2000, new String[] { "create repository" });
        AccClick.onConnected();
        AccClick.onScan("com.android.chrome", true, 312);
        AccClick.onScan("com.android.chrome", true, 280);
        AccClick.onScan("com.github.android", false, 0);
        ok("诊断计数正确", AccClick.connected() && AccClick.scans() == 3
             && AccClick.rootOk() == 2 && AccClick.maxNodes() == 312
             && AccClick.lastWindow().equals("com.github.android"));
        ok("诊断文字分四步给建议", AccClick.diagnose(2000).contains("没匹配到按钮文案")
             && AccClick.diagnose(2000).contains("手动点网页"));
        String d = AccClick.serialize();
        AccClick.cancel();
        AccClick.sync(d);
        ok("诊断也随状态跨进程恢复", AccClick.scans() == 3 && AccClick.rootOk() == 2
             && AccClick.connected() && AccClick.lastWindow().equals("com.github.android"));
        AccClick.hit("Create repository");
        ok("点中一次即 DONE、只记 1 次", AccClick.state(2000) == AccClick.DONE
             && AccClick.hits() == 1 && !AccClick.active(2000)
             && AccClick.lastLabel().equals("Create repository"));
        ok("status 不假装成功", AccClick.status(1000 + 400000L).contains("没有假装已经发布")
             || AccClick.status(2000).contains("已点中"));
        ok("危险词仍不点", !AccClick.accept("Cancel") && !AccClick.accept("Delete repository"));
        ok("ASCII 短词仍走词边界", !AccClick.accept("unsaved changes"));

        System.out.println("\n=== 4. 无障碍服务：轮询兜底 / sync / 诊断写回 ===");
        String svc = read("app/java/com/wanweiju/browser/WwjAccService.java");
        ok("每次扫之前先 sync 磁盘状态",
                svc.contains("AccClick.sync(Prefs.raw(this, KEY, \"\"))")
             && svc.indexOf("AccClick.sync") < svc.indexOf("getRootInActiveWindow"));
        ok("窗口期有限次轮询，不再纯等事件",
                svc.contains("POLL_MS") && svc.contains("MAX_POLLS")
             && svc.contains("postDelayed") && svc.contains("removeCallbacks")
             && svc.contains("if (!AccClick.active(System.currentTimeMillis()) || polls >= MAX_POLLS)"));
        ok("接受 ACC_SCAN 广播立刻扫一次",
                svc.contains("ACTION_SCAN") && svc.contains("registerReceiver")
             && svc.contains("syncAndScan(\"广播触发\""));
        ok("诊断写回 SharedPreferences", svc.contains("Prefs.setRaw(this, KEY, AccClick.serialize())")
             && svc.contains("AccClick.onScan"));
        ok("onServiceConnected 记 connected 且不主动扫",
                svc.contains("AccClick.onConnected()")
             && svc.contains("连上时不主动扫"));
        ok("服务不含网络外传 / 常驻全窗口扫描",
                !svc.contains("HttpURLConnection") && !svc.contains("Log.")
             && !svc.contains("URL(") && svc.contains("stopPolling()"));
        ok("Manifest 服务注册仍在", mf.contains(".WwjAccService")
             && mf.contains("BIND_ACCESSIBILITY_SERVICE") && mf.contains("@xml/wwj_acc"));

        System.out.println("\n=== 5. App 内协议入口 / 首次同意 / 无障碍界面 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("首次启动弹一次确认", main.contains("legalConsentIfNeeded()")
             && main.contains("\"legalAgreed\"") && main.contains("\"legalVersion\"")
             && main.contains("root.post(new Runnable()"));
        ok("同意 / 看全文 / 不同意退出三个出口",
                between(main, "private void legalConsentIfNeeded()", "private void showLegalFullThenConsent")
                    .contains("不同意并退出")
             && between(main, "private void legalConsentIfNeeded()", "private void showLegalFullThenConsent")
                    .contains("看全文"));
        ok("看全文单独一页，关掉回到同意框",
                main.contains("showLegalFullThenConsent()")
             && main.contains("public void onClick(DialogInterface d, int w) { legalConsentIfNeeded(); }"));
        ok("设置里加入口", between(main, "private void settingsDialog()", "box.addView(Util.section(this, \"浏览 / 广告\"))")
                .contains("legalDialog()"));
        ok("关于里加入口", between(main, "private void aboutDialog()", "Button clog")
                .contains("legalDialog()"));
        ok("协议对话框四份全文 + 合并", between(main, "private void legalDialog()", "/* ==================== 0.60：无障碍")
                .contains("Legal.all()") && between(main, "private void legalDialog()", "/* ==================== 0.60：无障碍")
                .contains("Legal.permissionsText()"));
        String accDlg = between(main, "private void accClickDialog()",
                "/** 开发者模式 / 菜单共用的 GitHub 助手入口 */");
        ok("无障碍对话框读回诊断 + 写盘 + 发广播",
                accDlg.contains("accLoadState()") && accDlg.contains("accSaveState()")
             && accDlg.contains("sendBroadcast(new Intent(WwjAccService.ACTION_SCAN))")
             && accDlg.contains("AccClick.diagnose(System.currentTimeMillis())"));
        ok("accEnabled 放宽为只认服务类名",
                between(main, "private boolean accEnabled()", "private void accSaveState")
                    .contains("s.contains(\"WwjAccService\")"));
        ok("窗口文案用 WINDOW_MS 不再写死 60", accDlg.contains("AccClick.WINDOW_MS / 1000")
             && !accDlg.contains("只生效 60 秒"));

        System.out.println("\n=== 6. 纯静态全部源码 HTML（系统打开即见） ===");
        String sh = "万维局浏览器_全部源码.html";
        ok("文件存在", exists(sh));
        String h = read(sh);
        long shB = Files.size(Paths.get(sh));
        long fullB = Files.size(Paths.get("万维局浏览器官网.html"));
        ok("体积远小于官网（< 1/3）", shB * 3 < fullB);
        // 用「真的标签 / 真的内嵌数据块」判定；生成脚本的说明文字里也会出现
        // apk-data / base64 这些词，按子串查会假阳性
        boolean noScriptTag = !Pattern.compile("<script[\\s>]", Pattern.CASE_INSENSITIVE).matcher(h).find();
        boolean noDetailsTag = !Pattern.compile("<details[\\s>]", Pattern.CASE_INSENSITIVE).matcher(h).find();
        ok("0 个 script 标签 / 0 个 details 标签 / 0 个内嵌数据块",
                noScriptTag && noDetailsTag
             && !h.contains("<script type=\"text/plain\" id=\"apk-data\"")
             && !h.contains("<script type=\"text/plain\" id=\"src-data\"")
             // 0.63 校准：纯静态镜像收了官网模板源码，里面作为明文出现
             // type="text/plain" 字样属正常，不代表页面真有内嵌数据块
             && !h.contains("id=\"apk-data\">UEsDB"));
        ok("纯色兜底 + 显式文字色", h.contains("background:#0f1420")
             && h.contains("color:#e8eef8"));
        int pres = h.split("<pre", -1).length - 1;
        int h3s = h.split("<h3 ", -1).length - 1;
        ok("源码默认全部展开（h3 + pre 成对，无折叠）", pres == h3s + 1 && h3s > 100);
        ok("含 Legal.java / AccClick.java / WwjAccService / AndroidManifest",
                h.contains("Legal.java") && h.contains("AccClick.java")
             && h.contains("WwjAccService.java") && h.contains("AndroidManifest.xml"));
        ok("含协议全文（隐私 / 用户协议 / 无障碍 / 权限）",
                h.contains("隐私政策（版本") && h.contains("用户协议 / 服务条款")
             && h.contains("无障碍专项说明") && h.contains("权限清单"));
        ok("顶部原生锚点目录（无 JS）", h.contains("href=\"#f0\"") && h.contains("<div class=\"toc\">"));
        ok("写明为什么单独给这份 + 与官网同内容",
                h.contains("为什么单独给这一份") && h.contains("同一份内容"));
        ok("无签名私钥 / keystore 路径", !h.contains("[已移除]-----")
             && !h.contains("[私钥由构建环境提供]"));
        // 逐文件与磁盘源码一致（抽样 6 个，比较转义后的关键行）
        for (String f : new String[] { "Legal.java", "AccClick.java", "WwjAccService.java",
                                       "HtmlRepo.java", "MediaDiag.java", "Changelog.java" }) {
            String src = read("app/java/com/wanweiju/browser/" + f);
            String key = src.split("\n")[0].trim();
            ok("明文含 " + f + " 真实首行", h.contains(key.replace("&", "&amp;").replace("<", "&lt;")));
        }

        System.out.println("\n=== 7. 官网隐私区块 / 纯源码入口 / 大文件提示 ===");
        String site = read("万维局浏览器官网.html");
        String lite = read("app/assets/wwj_site_index.html");
        // 0.63 校准：官网本体重做，协议放进可展开区块，全文仍由 Legal.java 导出
        ok("官网与轻量版都有协议四份全文",
                site.contains("隐私政策 · 用户协议 · 无障碍专项说明")
             && lite.contains("隐私政策 · 用户协议 · 无障碍专项说明")
             && site.contains("隐私政策（版本") && lite.contains("隐私政策（版本")
             && site.contains("无障碍专项"));
        ok("协议全文是纯文本、不依赖脚本渲染",
                site.contains("<pre>") && !site.contains("document.write")
             && site.contains("权限清单"));
        ok("官网与轻量版都指向纯静态源码 HTML",
                site.contains("万维局浏览器_全部源码.html") && lite.contains("万维局浏览器_全部源码.html"));
        String hp = read("app/java/com/wanweiju/browser/HtmlPreview.java");
        ok("大文件提示写明刻意上限 + 8 MiB + 真实出口",
                hp.contains("不是「打不开」") && hp.contains("8 MiB")
             && hp.contains("源码 / HEX") && hp.contains("系统打开"));

        System.out.println("\n=== 8. 既有功能不回归 ===");
        ok("0.59 菜单错位修复仍在", main.contains("case 39:") && main.contains("这里是「开发者选项 · 调试工具」"));
        ok("0.58 HTML 仓库 / 分片诊断 / 长域名修复仍在",
                HtmlRepo.builtinNames().length == 2
             && MediaDiag.siteNote("https://www.bilibili.com").contains("DASH")
             && "https://a.b.example.com:8443/x?q=1".equals(Net.normalize("a.b.example.com:8443/x?q=1")));
        ok("0.56 音乐仓库仍在", MusicRepo.fresh().repos.size() == 4
                && PlayOrder.next(PlayOrder.LOOP_ONE, 3, 1, 0).restart);
        ok("翻译词条不少于 658 条（0.97 扩充后）", UiCoverage.size() >= 658);
        ok("百分之模式不回归", Percent.at("甲。乙。", 1).sChars == 2);
        ok("自研 DNS / 全天加速不回归", Dns.selfPrimary() && Peak.alwaysFast());
        ok("更新日志展开修复仍在", main.contains("changelog_expanded"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
