import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** 0.59：开发者选项不再错弹 GitHub 教程 + 无障碍辅助点击，JVM 真跑。 */
public class Test67 {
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
        // 0.60 校准：版本逐版递增，改成动态一致性检查（0.59 仍作历史条目校验）
        java.util.regex.Matcher vm = java.util.regex.Pattern
                .compile("versionCode=\"(\\d+)\"").matcher(mf);
        String vc = vm.find() ? vm.group(1) : "";
        ok("Manifest 版本码与 CURRENT 对齐", !vc.isEmpty()
                && vc.equals(Changelog.CURRENT.substring(2)));
        ok("CURRENT 与 LOG 末条一致",
                Changelog.CURRENT.equals(Changelog.LOG[Changelog.LOG.length - 1][0]));
        ok("日志含 ㉙ 且不收录对话原文",
                Changelog.text().contains("v0.59") && Changelog.text().contains("㉙")
             && !Changelog.text().contains("实在不行的话")
             && !Changelog.text().contains("弹出来的竟然"));
        ok("日志版数 >= 59", Changelog.size() >= 59);

        System.out.println("\n=== 2. 菜单索引错位修复（真根因） ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        String menu = between(main, "private void menuDialog()",
                ".setNegativeButton(\"取消\", null).show();");
        ok("items 里三项相邻顺序是 外观 → GitHub 助手 → 开发者选项",
                menu.contains("\"外观（浅色 / 深色 / 跟随系统）\", \"GitHub 小白助手（一键建仓 / 加文件）\",\n"
                        + "                \"⚙ 开发者选项（调试 / 危险）\""));
        ok("case 37 → themeDialog（外观）", menu.contains("case 37: themeDialog();"));
        ok("case 38 → githubHubDialog（GitHub 助手）", menu.contains("case 38: githubHubDialog();"));
        String c39 = between(menu, "case 39:", "case 35:");
        ok("case 39 → 开发者面板（0.69 起未开启时整项隐藏）",
                c39.contains("devToolsDialog()")
             && !c39.contains("githubHubDialog()")
             && !c39.contains("themeDialog()")
             && menu.contains("i == 39 && !DevMode.enabled(MainActivity.this)) continue"));
        ok("开发者面板顶部写明不是 GitHub 助手",
                main.contains("这里是「开发者选项 · 调试工具」，不是 GitHub 小白助手"));
        ok("onVersionTap 仍直接进 devToolsDialog",
                between(main, "private void onVersionTap()", "private void devConfirm")
                    .contains("devToolsDialog()"));

        System.out.println("\n=== 3. AccClick 状态机（真跑） ===");
        ok("初始 IDLE（进程内静态状态）", AccClick.state(1000) == AccClick.IDLE);
        String[] commit = { "commit changes", "propose changes" };
        AccClick.arm(1000, commit);
        ok("arm 后 60 秒内 active", AccClick.active(1000)
                && AccClick.active(1000 + AccClick.WINDOW_MS));
        ok("过期自动落 EXPIRED 且不再 active",
                !AccClick.active(1000 + AccClick.WINDOW_MS + 1)
             && AccClick.state(1000 + AccClick.WINDOW_MS + 1) == AccClick.EXPIRED);
        ok("过期 status 不假装成功",
                AccClick.status(1000 + AccClick.WINDOW_MS + 1).contains("没有假装已经发布"));

        AccClick.arm(2000, commit);
        ok("命中 Commit / Propose changes（忽略大小写）",
                AccClick.accept("Commit changes") && AccClick.accept("PROPOSE CHANGES"));
        ok("不相关文案不点", !AccClick.accept("Open in desktop"));
        ok("危险词一律不点",
                !AccClick.accept("Cancel") && !AccClick.accept("Delete repository")
             && !AccClick.accept("Sign out") && !AccClick.accept("Discard changes"));
        AccClick.hit("Commit changes");
        ok("点中一次即 DONE、只记 1 次、窗口关闭",
                AccClick.state(2000) == AccClick.DONE
             && AccClick.hits() == 1 && !AccClick.active(2000)
             && AccClick.lastLabel().equals("Commit changes"));
        ok("DONE 后不会连点", !AccClick.active(2001));

        AccClick.arm(3000, new String[] { "save", "publish" });
        ok("ASCII 短词精确命中", AccClick.accept("Save") && AccClick.accept("Publish"));
        ok("ASCII 短词走词边界，不误伤 unsaved",
                !AccClick.accept("unsaved changes") && AccClick.accept("Save changes"));
        AccClick.arm(4000, new String[] { "保存", "发布" });
        ok("中文短词命中", AccClick.accept("保存") && AccClick.accept("发布更改"));
        ok("中文目标不接受无关长句", !AccClick.accept("打开文件"));
        AccClick.cancel();
        ok("取消 → CANCELLED", AccClick.state(4000) == AccClick.CANCELLED);
        ok("四组预置按钮词表，每组至少 3 项",
                AccClick.GROUPS.length == 4
             && AccClick.GROUPS[0].length >= 3 && AccClick.GROUPS[1].length >= 3
             && AccClick.GROUPS[2].length >= 3 && AccClick.GROUPS[3].length >= 3);
        ok("note 写明不读输入框 / 不常驻 / 不假装",
                AccClick.note().contains("不读输入框") && AccClick.note().contains("不常驻")
             && AccClick.note().contains("如实"));

        System.out.println("\n=== 4. 无障碍服务与资源结构 ===");
        String svc = read("app/java/com/wanweiju/browser/WwjAccService.java");
        ok("注册 service + BIND 权限 + 系统 action + meta-data",
                mf.contains("android:name=\".WwjAccService\"")
             && mf.contains("android.permission.BIND_ACCESSIBILITY_SERVICE")
             && mf.contains("android.accessibilityservice.AccessibilityService")
             && mf.contains("@xml/wwj_acc") && mf.contains("android:exported=\"false\""));
        ok("资源文件齐且配置正确",
                exists("app/res/xml/wwj_acc.xml") && exists("app/res/values/strings.xml")
             && read("app/res/xml/wwj_acc.xml").contains("canRetrieveWindowContent=\"true\"")
             && read("app/res/xml/wwj_acc.xml").contains("@string/acc_desc")
             && read("app/res/values/strings.xml").contains("acc_label")
             && read("app/res/values/strings.xml").contains("acc_desc"));
        ok("只在两类窗口事件 + AccClick.active 才取根节点",
                svc.contains("TYPE_WINDOW_STATE_CHANGED")
             && svc.contains("TYPE_WINDOW_CONTENT_CHANGED")
             && svc.contains("if (!AccClick.active(now)) { save(); return; }")
             && svc.indexOf("AccClick.active") < svc.indexOf("getRootInActiveWindow"));
        ok("按真实控件 ACTION_CLICK，点中即 hit 收工",
                svc.contains("AccessibilityNodeInfo.ACTION_CLICK")
             && svc.contains("AccClick.hit(label)") && svc.contains("return true;"));
        ok("节点不可点时向上最多两层", svc.contains("up > 2") && svc.contains("getParent()"));
        ok("onInterrupt 取消、onServiceConnected 不主动做事",
                svc.contains("onInterrupt()") && svc.contains("AccClick.cancel()")
             && svc.contains("public void onServiceConnected()"));
        ok("不含任何网络外传 / 后台常驻扫描",
                !svc.contains("HttpURLConnection") && !svc.contains("URL(")
             && !svc.contains("Log.") && !svc.contains("MutationObserver"));

        System.out.println("\n=== 5. 界面入口与如实边界 ===");
        ok("GitHub 助手面板加入口",
                between(main, "private void githubHubDialog()", "private View stepCard")
                    .contains("accClickDialog()"));
        String dev = between(main, "private void devToolsDialog()",
                "/* ==================== 0.48 外观");
        ok("开发者面板循环之后加无障碍按钮，工具数量不变",
                dev.contains("♿ 无障碍辅助点击 · 开启 / 状态（一键发布仓库兜底）")
             && dev.contains("accClickDialog()")
             && dev.indexOf("♿ 无障碍辅助点击 · 开启 / 状态")
                    > dev.indexOf("for (int i = 0; i < DevMode.toolCount(); i++)")
             && DevMode.toolCount() == 25);
        String accDlg = between(main, "private void accClickDialog()",
                "/** 开发者模式 / 菜单共用的 GitHub 助手入口 */");
        ok("先读系统开关，没开给手动入口、不代开",
                main.contains("ENABLED_ACCESSIBILITY_SERVICES")
             && accDlg.contains("if (!accEnabled())")
             && accDlg.contains("ACTION_ACCESSIBILITY_SETTINGS")
             && accDlg.contains("App 不能替你打开这个开关"));
        ok("已开启才 arm，且写明窗口秒数 / 只点一下 / 没找到如实报",
                accDlg.contains("AccClick.arm(System.currentTimeMillis(), words)")
             && accDlg.contains("AccClick.WINDOW_MS / 1000") && accDlg.contains("只点一下")
             && accDlg.contains("没找到会如实提示"));
        ok("原 JS 自动点通道保留",
                read("app/java/com/wanweiju/browser/GitHubHelper.java").contains("autoClickJs"));
        String devRun = between(main, "private void devRun(int which)", "\n    private ");
        ok("0.73 DevMode 25 项、devRun 顺移到 24（DNS / Cookie 两项只读）",
                DevMode.toolCount() == 25
             && devRun.contains("case 22: devInfo(\"DNS 查询记录")
             && devRun.contains("case 23: devCookieDialog()")
             && devRun.contains("case 24:"));

        System.out.println("\n=== 6. 既有功能不回归 ===");
        ok("0.57 更新日志展开修复仍在", main.contains("changelog_expanded"));
        ok("0.58 HTML 仓库 / 分片诊断 / 长域名修复仍在",
                HtmlRepo.empty() != null && HtmlRepo.builtinNames().length == 2
             && MediaDiag.siteNote("https://www.bilibili.com").contains("DASH")
             && "https://a.b.example.com:8443/x?q=1".equals(
                    Net.normalize("a.b.example.com:8443/x?q=1")));
        ok("0.56 音乐仓库仍在", MusicRepo.fresh().repos.size() == 4
                && PlayOrder.next(PlayOrder.LOOP_ONE, 3, 1, 0).restart);
        ok("翻译词条不少于 658 条（0.97 扩充后）", UiCoverage.size() >= 658);
        ok("百分之模式不回归", Percent.at("甲。乙。", 1).sChars == 2);
        ok("自研 DNS / 全天加速不回归", Dns.selfPrimary() && Peak.alwaysFast());

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
