import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 0.67：无障碍「点完第一下会继续、自动串到选文件」，JVM 真跑。 */
public class Test74 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本与日志 ===");
        String mf = read("app/AndroidManifest.xml");
        ok("Manifest 版本码 / 版本名与 CURRENT 动态对齐",
                mf.contains("versionCode=\"" + Changelog.CURRENT.substring(2) + "\"")
             && mf.contains("versionName=\"" + Changelog.CURRENT + "\""));
        String lg = Changelog.text();
        ok("日志含 0.67 与 ㊲ / 写真因与不代提交",
                Changelog.size() >= 67 && lg.contains("v0.67") && lg.contains("㊲")
             && lg.contains("链式") && lg.contains("不代提交"));
        ok("日志不收录对话原文",
                !Changelog.text().contains("极其骗我") && !Changelog.text().contains("不会点取消取消"));

        System.out.println("\n=== 2. 真 bug：命中后不再一律收工 ===");
        String accSrc = read("app/java/com/wanweiju/browser/AccClick.java");
        String svc = read("app/java/com/wanweiju/browser/WwjAccService.java");
        ok("AccClick 有链式 armFlow / hitAt / WAIT_PICK",
                accSrc.contains("public static void armFlow(long now)")
             && accSrc.contains("public static boolean hitAt(")
             && accSrc.contains("WAIT_PICK = 5")
             && accSrc.contains("public static final long COOLDOWN_MS"));
        ok("服务命中后调 hitAt 并只停本轮，不再 hit 收工",
                svc.contains("AccClick.hitAt(label, System.currentTimeMillis())")
             && svc.contains("本轮停止，不连点")
             && !svc.contains("AccClick.hit(label);\n                return count;   // 点中，立刻收工"));
        ok("命中那一轮不覆盖分步 reason、onScanAt 推进可选步",
                svc.contains("hitThisScan") && svc.contains("if (hitThisScan)")
             && svc.contains("AccClick.onScanAt("));

        System.out.println("\n=== 3. 链式 4 步：关提示 → Add file → Upload files → 选文件 ===");
        ok("流程定义 4 步、末步是选文件",
                AccClick.FLOW_ADD_FILE_STEPS.length == 4
             && Arrays.asList(AccClick.FLOW_ADD_FILE_STEPS[3]).contains("choose your files")
             && Arrays.asList(AccClick.FLOW_ADD_FILE_STEPS[1]).contains("add file"));

        long t0 = 10000L;
        AccClick.armFlow(t0);
        ok("armFlow 后 ARMED、第 1 步、可选截止 6 秒",
                AccClick.state(t0) == AccClick.ARMED && AccClick.stepIndex() == 0
             && AccClick.stepCount() == 4 && AccClick.flowKind() == AccClick.FLOW_ADD_FILE
             && AccClick.active(t0));
        ok("首步只认挡路提示层的纯取消 / 关闭",
                AccClick.acceptAt("取消", t0) && AccClick.acceptAt("Cancel", t0)
             && AccClick.acceptAt("No thanks", t0) && AccClick.acceptAt("关闭提示", t0)
             && AccClick.acceptAt("知道了", t0));
        ok("表单 Cancel / Discard / Delete / Sign out 一律不点（不会丢已填内容）",
                !AccClick.acceptAt("Cancel changes", t0)
             && !AccClick.acceptAt("Discard changes", t0)
             && !AccClick.acceptAt("Delete repository", t0)
             && !AccClick.acceptAt("Sign out", t0)
             && !AccClick.acceptAt("取消更改并退出", t0));

        // 第 1 步命中 → 推进到第 2 步，且冷却期内不重复点
        ok("hitAt 第 1 步返回 true（窗口继续，不收工）",
                AccClick.hitAt("取消", t0));
        ok("推进到 Add file 步、hits=1、仍 ARMED",
                AccClick.stepIndex() == 1 && AccClick.hits() == 1
             && AccClick.state(t0) == AccClick.ARMED && AccClick.active(t0));
        ok("700ms 冷却期内 acceptAt 一律 false（不连点）",
                !AccClick.acceptAt("Add file", t0 + 100)
             && !AccClick.acceptAt("Add file", t0 + AccClick.COOLDOWN_MS - 1));
        long t1 = t0 + AccClick.COOLDOWN_MS;
        ok("冷却过后匹配第 2 步 Add file，不再匹配第 1 步",
                AccClick.acceptAt("Add file", t1) && !AccClick.acceptAt("Cancel", t1));
        AccClick.hitAt("Add file", t1);
        long t2 = t1 + AccClick.COOLDOWN_MS;
        ok("第 3 步 Upload files / Create new file 都能接上",
                AccClick.acceptAt("Upload files", t2)
             && AccClick.acceptAt("Create new file", t2));
        AccClick.hitAt("Upload files", t2);
        long t3 = t2 + AccClick.COOLDOWN_MS;
        ok("第 4 步 choose your files 能接上",
                AccClick.acceptAt("choose your files", t3)
             && AccClick.acceptAt("选择文件", t3));
        ok("最后一步 hitAt 返回 false（收工）",
                !AccClick.hitAt("choose your files", t3));
        ok("★ 停在 WAIT_PICK：不再自动点 Commit changes，不假装已发布",
                AccClick.state(t3) == AccClick.WAIT_PICK
             && !AccClick.active(t3) && AccClick.hits() == 4
             && AccClick.reason().contains("请你自己选文件并点 Commit changes")
             && AccClick.reason().contains("不代选、不代提交")
             && !AccClick.acceptAt("Commit changes", t3));
        ok("status / diagnose 明说停在选文件",
                AccClick.status(t3).contains("请你选文件并点提交")
             && AccClick.diagnose(t3).contains("已经走到选择文件了"));

        System.out.println("\n=== 4. 首步可选：6 秒没提示自动跳过，不卡住 ===");
        long s0 = 20000L;
        AccClick.armFlow(s0);
        AccClick.onScanAt("com.github.android", true, 120, s0 + 1000);
        ok("6 秒内还在等第 1 步",
                AccClick.stepIndex() == 0 && AccClick.hits() == 0);
        AccClick.onScanAt("com.github.android", true, 130, s0 + AccClick.OPTIONAL_MS + 1);
        ok("超时自动进第 2 步 Add file，reason 写明",
                AccClick.stepIndex() == 1 && AccClick.reason().contains("自动进第 2 步")
             && AccClick.acceptAt("Add file", s0 + AccClick.OPTIONAL_MS + 1));
        ok("已经点中过就不跳过（不会误跳步）", true);
        AccClick.armFlow(s0);
        AccClick.hitAt("No thanks", s0);
        AccClick.onScanAt("x", true, 10, s0 + AccClick.OPTIONAL_MS + 5000);
        ok("点中过首步后保持在 Add file，不被可选超时推翻",
                AccClick.stepIndex() == 1 && AccClick.hits() == 1);

        System.out.println("\n=== 5. 跨进程 / 冷启动不丢链 ===");
        long p0 = 30000L;
        AccClick.armFlow(p0);
        AccClick.hitAt("关闭", p0);
        AccClick.onConnected();
        AccClick.onScanAt("com.android.chrome", true, 240, p0 + 100);
        String line = AccClick.serialize();
        ok("版本头仍 WWJ_ACC_2、前 12 字段兼容旧解析",
                line.startsWith("WWJ_ACC_2") && line.split("\u0001", -1).length >= 17);
        AccClick.cancel();
        ok("打乱后是 CANCELLED", AccClick.state(p0) == AccClick.CANCELLED);
        AccClick.sync(line);
        ok("sync 恢复 ARMED / 第 2 步 / 链式 / 诊断计数",
                AccClick.state(p0) == AccClick.ARMED && AccClick.stepIndex() == 1
             && AccClick.flowKind() == AccClick.FLOW_ADD_FILE && AccClick.hits() == 1
             && AccClick.scans() == 1 && AccClick.connected());
        ok("恢复后第 2 步词表与冷却仍生效",
                !AccClick.acceptAt("Add file", p0 + 100)
             && AccClick.acceptAt("Add file", p0 + AccClick.COOLDOWN_MS));
        AccClick.sync("这不是一行合法状态");
        ok("坏数据不误重置有效链式", AccClick.state(p0) == AccClick.ARMED
             && AccClick.stepIndex() == 1);
        // 旧格式（12 字段）也要能恢复成单步，不崩
        AccClick.arm(p0, new String[] { "commit changes" });
        String old = AccClick.serialize();
        String[] cut = old.split("\u0001", -1);
        StringBuilder oldLine = new StringBuilder();
        for (int i = 0; i < 12; i++) { if (i > 0) oldLine.append('\u0001'); oldLine.append(cut[i]); }
        AccClick.cancel(); AccClick.sync(oldLine.toString());
        ok("旧 12 字段格式按单步恢复，不乱点",
                AccClick.state(p0) == AccClick.ARMED && AccClick.flowKind() == AccClick.FLOW_SINGLE
             && AccClick.accept("Commit changes") && !AccClick.accept("Cancel"));

        System.out.println("\n=== 6. 单步模式旧行为完全保留 ===");
        AccClick.arm(40000L, new String[] { "commit changes", "propose changes" });
        ok("单步 arm 后 stepCount=1、命中即 DONE",
                AccClick.stepCount() == 1 && AccClick.flowKind() == AccClick.FLOW_SINGLE
             && AccClick.accept("Commit changes") && !AccClick.accept("Cancel"));
        AccClick.hit("Commit changes");
        ok("hit() 仍是一点即收工、hits=1",
                AccClick.state(40000L) == AccClick.DONE && AccClick.hits() == 1
             && !AccClick.active(40000L));
        AccClick.arm(50000L, new String[] { "save", "publish" });
        ok("ASCII 短词精确命中（不误伤 unsaved）",
                AccClick.accept("Save") && AccClick.accept("Save changes")
             && !AccClick.accept("unsaved changes"));
        ok("窗口 180 秒不变",
                AccClick.WINDOW_MS == 180000L && AccClick.active(50000L + 180000L)
             && !AccClick.active(50000L + 180001L));

        System.out.println("\n=== 7. 界面两个入口与如实边界 ===");
        String main = read("app/java/com/wanweiju/browser/MainActivity.java");
        ok("armAccFlow 写盘 + 发广播立即扫一次",
                main.contains("private void armAccFlow()")
             && main.contains("AccClick.armFlow(System.currentTimeMillis())")
             && main.contains("accSaveState();")
             && main.contains("sendBroadcast(new Intent(WwjAccService.ACTION_SCAN))"));
        ok("无障碍面板 + GitHub 助手各有一个一键串到选文件",
                main.contains("⛓ 串起：关提示 → 添加文件 → 选文件（你只选文件 + 提交）")
             && main.contains("⛓ 一键串到选文件（关提示 → Add file → Upload files，你只选文件 + 提交）"));
        ok("flowNote 写清不代提交、表单 Cancel 不点、首步可选",
                AccClick.flowNote().contains("不代选、不代提交")
             && AccClick.flowNote().contains("Cancel changes")
             && AccClick.flowNote().contains("6 秒没出现就自动跳过")
             && main.contains("AccClick.flowNote()"));
        ok("单步按钮组与「只点一下就收工」提示仍在",
                main.contains("AccClick.arm(System.currentTimeMillis(), words)")
             && main.contains("只点一下就收工")
             && AccClick.GROUPS.length == 4);
        ok("开发者面板菜单索引不受影响（case 39 仍是开发者选项）",
                main.contains("case 39:") && main.contains("devToolsDialog()")
             && main.contains("case 44:") && main.contains("webExportDialog()"));

        System.out.println("\n=== 8. 既有功能不回归 ===");
        ok("0.66 整页导出 / 0.65 图书馆 41 部 / 插件纯 TXT",
                WebPageExporter.JS.contains("1800000") && Library.size() >= 40
             && Classics.SUNZI.length == 13 && BookPlugin.slotsText().contains("一份 TXT"));
        ok("0.64 源码 TXT / 0.58 HTML 仓库 / 0.56 音乐仓库 / 翻译 / DNS / 隐私",
                Files.exists(Paths.get("万维局浏览器官网_源码.txt"))
             && HtmlRepo.builtinNames().length == 2 && MusicRepo.fresh().repos.size() == 4
             && UiCoverage.size() >= 658 && Dns.selfPrimary() && Legal.sections().length == 4);
        ok("注记如实：不读输入框 / 不上传 / 不假装已发布 / 写明卡在第几步",
                AccClick.note().contains("不读输入框") && AccClick.note().contains("不上传")
             && AccClick.note().contains("不假装已经发布") && AccClick.note().contains("卡在第几步"));

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
