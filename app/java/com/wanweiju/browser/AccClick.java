
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.60：无障碍辅助点击的状态机 + 跨进程/冷启动可恢复状态 + 诊断。
 * 0.67：修「点了第一下就不继续」——原来 hit() 一律 DONE，点中一次立刻收工。
 *
 * 现在支持两种模式：
 *  · 单步 arm(words)：命中一次即 DONE（旧行为完全保留，兼容 0.59/0.60）；
 *  · 链式 armFlow()：按步骤依次点，每步只点一次、点完等冷却与页面变化，
 *    再进下一步；首步「关掉挡路提示」为可选步，6 秒没看到就自动跳过，
 *    不会卡死在那里。最后走到「选文件」即 WAIT_PICK 停下 —— 选文件与提交
 *    必须由用户本人做，绝不自动提交（0.51 的空提交 bug 不重演）。
 *
 * 关于「点取消」：只点**挡路提示层的纯取消 / 关闭**（精确等于「取消」「Cancel」
 * 「Close」「Dismiss」「No thanks」「暂不」等）；表单里的 `Cancel changes` /
 * `Discard changes` / `Delete` / `Sign out` 一律不点，因为点了会丢掉已填内容。
 *
 * 边界不变：只在主动 arm 后的窗口内生效；不读输入框、不记页面文字、不上报；
 * 窗口外不常驻；找不到如实报，不假装已经发布。纯 Java，JVM 可逐条真跑。
 */
public final class AccClick {
    private AccClick() {}

    /** 0.60：60s → 180s；链式 4 步也用同一个窗口，够切回网页等页面加载 */
    public static final long WINDOW_MS = 180000L;
    /** 链式每步点中后等页面变化的冷却，期间不重复点同一个控件 */
    public static final long COOLDOWN_MS = 700L;
    /** 首步「关挡路提示」是可选步：6 秒没出现就自动进下一步，不卡住 */
    public static final long OPTIONAL_MS = 6000L;

    public static final int IDLE = 0, ARMED = 1, DONE = 2, EXPIRED = 3, CANCELLED = 4,
            WAIT_PICK = 5;

    public static final int FLOW_SINGLE = 0, FLOW_ADD_FILE = 1;

    /** 预置按钮组：{ 界面名, 说明, 词1, 词2, ... } —— 单步模式，0.59 起就没变 */
    public static final String[][] GROUPS = {
        { "提交文件（Commit changes）", "网页里改完文件后，帮作者点最后那一下提交",
          "commit changes", "propose changes", "commit新文件", "提交更改" },
        { "创建仓库（Create repository）", "填好仓库名后，帮作者点创建",
          "create repository", "create a new repository", "创建仓库" },
        { "添加文件（Add file / Upload files）", "进仓库后帮作者点开添加文件菜单",
          "add file", "upload files", "create new file", "添加文件" },
        { "发布 Pages（Save / Publish）", "Pages 设置页里帮作者点保存 / 发布",
          "save", "publish", "set up pages", "保存", "发布" }
    };

    /**
     * 0.67 链式流程：关掉挡路提示 → Add file → Upload files → 选文件。
     * 用户原话「不会点取消，然后自动继续添加到选文件那个地方，用户只需要选文件提交就行」。
     * 第 0 步可选；第 3 步命中后停，不代选、不代提交。
     */
    public static final String[][] FLOW_ADD_FILE_STEPS = {
        { "取消", "cancel", "关闭", "close", "dismiss", "no thanks", "not now",
          "skip", "got it", "知道了", "暂不", "以后再说", "跳过",
          "取消提示", "取消引导", "关闭提示", "关闭引导" },
        { "add file", "添加文件" },
        { "upload files", "create new file", "上传文件", "新建文件" },
        { "choose your files", "choose files", "choose your file", "select files",
          "browse files", "选择文件" }
    };

    public static String flowNote() {
        return "一键串起 4 步：① 关掉挡路提示（纯「取消 / 关闭 / Dismiss / No thanks」，"
             + "表单里的 Cancel changes / Discard / Delete / Sign out 一律不点）"
             + " → ② Add file → ③ Upload files / Create new file → ④ 选文件。\n"
             + "第 ① 步是可选的，6 秒没出现就自动跳过，不会卡住；每步只点一次，"
             + "点完等页面变化再进下一步。\n"
             + "**走到「选文件」就停**：选哪个文件、最后点 Commit changes 都由作者做，"
             + "App 不代选、不代提交，避免 0.51 那种文件还没选就空提交。\n"
             + "没找到按钮会写明卡在第几步，不会假装已经发布。";
    }

    /** 普通步骤里绝对不点的词（挡路提示步单独走精确白名单，不受此表限制） */
    private static final String[] DENY = {
        "cancel", "delete", "remove", "discard", "sign out", "log out",
        "close", "撤销", "取消", "删除", "退出登录"
    };

    private static volatile int state = IDLE;
    private static volatile long until = 0L;
    private static volatile String[] targets = new String[0];
    private static volatile String[][] steps = new String[0][];
    private static volatile int stepIndex = 0;
    private static volatile int flowKind = FLOW_SINGLE;
    private static volatile long cooldownUntil = 0L;
    private static volatile long optionalUntil = 0L;
    private static volatile String lastLabel = "";
    private static volatile int hits = 0;

    /* ---- 0.60 诊断字段 ---- */
    private static volatile boolean connected = false;
    private static volatile int scans = 0, maxNodes = 0, rootOk = 0;
    private static volatile String lastWindow = "", reason = "未开启 · 需要作者主动点一次才会工作";

    /* ------------------------------------------------------------ arm / 单步 */

    public static void arm(long now, String[] labels) {
        if (labels == null || labels.length == 0) return;
        targets = labels;
        steps = new String[][] { labels };
        stepIndex = 0; flowKind = FLOW_SINGLE;
        cooldownUntil = 0L; optionalUntil = 0L;
        armCommon(now, "已就绪，等待服务扫描（窗口 " + (WINDOW_MS / 1000) + " 秒）");
    }

    /** 0.67：串起「关提示 → Add file → Upload files → 选文件」，最后停在选文件 */
    public static void armFlow(long now) {
        String[][] copy = new String[FLOW_ADD_FILE_STEPS.length][];
        for (int i = 0; i < FLOW_ADD_FILE_STEPS.length; i++)
            copy[i] = FLOW_ADD_FILE_STEPS[i].clone();
        steps = copy;
        targets = copy[0];
        stepIndex = 0; flowKind = FLOW_ADD_FILE;
        cooldownUntil = 0L;
        optionalUntil = now + OPTIONAL_MS;   // 首步可选，6 秒没出现自动跳过
        armCommon(now, "已串起 4 步 · 第 1 步关掉挡路提示（6 秒没出现就自动跳过）");
    }

    private static void armCommon(long now, String r) {
        until = now + WINDOW_MS;
        state = ARMED;
        hits = 0; lastLabel = "";
        scans = 0; maxNodes = 0; rootOk = 0; lastWindow = "";
        reason = r;
    }

    public static boolean active(long now) {
        if (state != ARMED) return false;
        if (now > until) { state = EXPIRED; reason = "窗口已过，没点中任何按钮（没有假装已经发布）"; return false; }
        return true;
    }

    public static boolean inFlow() { return flowKind != FLOW_SINGLE && state == ARMED; }
    public static int stepIndex() { return stepIndex; }
    public static int stepCount() { return steps == null ? 0 : steps.length; }
    public static int flowKind() { return flowKind; }
    public static String currentStepName() {
        switch (stepIndex) {
            case 0: return flowKind == FLOW_ADD_FILE ? "关掉挡路提示（可选）" : "目标按钮";
            case 1: return "Add file";
            case 2: return "Upload files / Create new file";
            case 3: return "选文件（到这里就停）";
            default: return "第 " + (stepIndex + 1) + " 步";
        }
    }

    /* --------------------------------------------------------------- 匹配 */

    /** 单步 / 测试用：不看冷却 */
    public static boolean accept(String label) { return match(label); }

    /** 服务调用：冷却期内一律不点，避免一步连点两下 */
    public static boolean acceptAt(String label, long now) {
        if (state != ARMED || now > until || now < cooldownUntil) return false;
        return match(label);
    }

    private static boolean match(String label) {
        if (label == null) return false;
        String l = label.trim().toLowerCase(Locale.US);
        if (l.length() == 0 || l.length() > 80) return false;
        String[] ts = targets;
        if (ts == null || ts.length == 0) return false;

        // 链式首步：只认「挡路提示层」的纯取消 / 关闭，精确等于才算，
        // 绝不 contains —— 这样 "Cancel changes" / "Discard changes" 不会被误点。
        if (flowKind == FLOW_ADD_FILE && stepIndex == 0) {
            for (String t : ts) {
                if (t == null) continue;
                if (l.equals(t.trim().toLowerCase(Locale.US))) return true;
            }
            return false;
        }

        for (String d : DENY) if (l.contains(d)) return false;
        for (String t : ts) {
            if (t == null) continue;
            String q = t.trim().toLowerCase(Locale.US);
            if (q.length() < 2) continue;
            if (l.equals(q)) return true;
            boolean ascii = q.matches("[\\x20-\\x7e]+");
            if (ascii && q.length() <= 5) {
                if (l.startsWith(q + " ") || l.startsWith(q + ":") || l.startsWith(q + "：")
                        || l.endsWith(" " + q) || l.contains(" " + q + " ")) return true;
            } else if (l.contains(q)) return true;
        }
        return false;
    }

    /* ------------------------------------------------------------- 命中推进 */

    /** 单步模式：点中即收工（旧行为，0.59/0.60/0.66 的回归都依赖它） */
    public static void hit(String label) {
        state = DONE;
        lastLabel = label == null ? "" : label.trim();
        hits++;
        reason = "已点中「" + lastLabel + "」· 共 " + hits + " 次 · 窗口已关闭";
    }

    /** 链式模式：返回 true 表示还有下一步、窗口继续；false 表示收工 */
    public static boolean hitAt(String label, long now) {
        if (state != ARMED || now > until) return false;
        lastLabel = label == null ? "" : label.trim();
        hits++;
        if (flowKind == FLOW_SINGLE) { hit(label); return false; }

        cooldownUntil = now + COOLDOWN_MS;
        if (stepIndex + 1 < steps.length) {
            stepIndex++;
            targets = steps[stepIndex];
            reason = "已点中第 " + stepIndex + " 步「" + lastLabel + "」· 等页面变化后继续第 "
                   + (stepIndex + 1) + " 步「" + currentStepName() + "」";
            return true;
        }
        // 最后一步是「选文件」：停在这里，绝不自动提交
        state = WAIT_PICK;
        reason = "已串到「选择文件」界面 · 请作者自己选文件并点 Commit changes；"
               + "App 不代选、不代提交（避免空提交），没有假装已经发布";
        return false;
    }

    /** 首步可选：6 秒没看到挡路提示就自动进第 2 步；由服务每次扫描后调用 */
    public static void advanceOptional(long now) {
        if (state != ARMED || flowKind != FLOW_ADD_FILE || stepIndex != 0) return;
        if (now < optionalUntil || hits > 0) return;
        stepIndex = 1;
        targets = steps[1];
        cooldownUntil = 0L;
        reason = "第 1 步没看到挡路提示（6 秒），自动进第 2 步 Add file";
    }

    public static void cancel() {
        state = CANCELLED;
        reason = "已取消";
    }

    /* ---- 诊断更新（服务侧调用） ---- */
    public static void onConnected() { connected = true; }

    public static void onScan(String windowPkg, boolean root, int nodes) {
        scans++;
        if (root) rootOk++;
        if (nodes > maxNodes) maxNodes = nodes;
        if (windowPkg != null && windowPkg.length() > 0) lastWindow = windowPkg;
    }

    /** 0.67：服务每次扫完调它，顺带推进可选步；不覆盖链式命中写下的 reason */
    public static void onScanAt(String windowPkg, boolean root, int nodes, long now) {
        onScan(windowPkg, root, nodes);
        advanceOptional(now);
    }

    public static void setReason(String r) { if (r != null && r.length() > 0) reason = r; }

    public static int state(long now) {
        if (state == ARMED && now > until) {
            state = EXPIRED;
            reason = "窗口已过，没点中任何按钮（没有假装已经发布）";
        }
        return state;
    }
    public static int hits() { return hits; }
    public static String lastLabel() { return lastLabel; }
    public static long remaining(long now) { long r = until - now; return r < 0 ? 0 : r; }
    public static boolean connected() { return connected; }
    public static int scans() { return scans; }
    public static int rootOk() { return rootOk; }
    public static int maxNodes() { return maxNodes; }
    public static String lastWindow() { return lastWindow; }
    public static String reason() { return reason; }

    public static String status(long now) {
        int s = state(now);
        switch (s) {
            case ARMED:
                return flowKind == FLOW_SINGLE
                     ? "已就绪 · 还剩 " + (remaining(now) / 1000) + " 秒 · 只点一下就收工"
                     : "链式进行中 · 第 " + (stepIndex + 1) + "/" + stepCount() + " 步「"
                       + currentStepName() + "」· 还剩 " + (remaining(now) / 1000) + " 秒";
            case WAIT_PICK: return "已串到选择文件 · 请作者选文件并点提交（不假装已发布）";
            case DONE: return "已点中「" + lastLabel + "」· 共 " + hits + " 次 · 窗口已关闭";
            case EXPIRED: return "窗口已过，没点中任何按钮（没有假装已经发布）";
            case CANCELLED: return "已取消";
            default: return "未开启 · 需要作者主动点一次才会工作";
        }
    }

    /** 给界面「自检 / 诊断」用的一屏文字，如实写卡在哪一步 */
    public static String diagnose(long now) {
        StringBuilder b = new StringBuilder();
        b.append("当前状态：").append(status(now)).append('\n')
         .append("原因：").append(reason).append('\n')
         .append("流程：").append(flowKind == FLOW_SINGLE ? "单步" : "链式 4 步")
         .append(" · 当前第 ").append(stepIndex + 1).append(" 步「").append(currentStepName()).append("」\n")
         .append("服务已连上系统：").append(connected ? "是 ✓" : "否（没连上就绝不会点）").append('\n')
         .append("窗口内扫描次数：").append(scans).append('\n')
         .append("拿到根节点次数：").append(rootOk).append('\n')
         .append("单次最多节点数：").append(maxNodes).append('\n')
         .append("最后窗口：").append(lastWindow.length() == 0 ? "（还没扫到）" : lastWindow).append('\n')
         .append("已点中次数：").append(hits).append('\n');
        if (state == WAIT_PICK)
            b.append("\n→ 已经走到选择文件了。接下来选文件、点 Commit changes 都由作者做，"
                   + "App 不会替作者提交，也不会假装已经发布。\n");
        else if (!connected)
            b.append("\n→ 卡在第一步：系统没把这个服务连上。去系统设置确认开的是「万维局浏览器 · 辅助点击」，"
                   + "关掉再开一次，然后回来重选按钮组。\n");
        else if (scans == 0)
            b.append("\n→ 卡在第二步：服务连上了但一次都没扫。点一下网页让窗口变化，或重选按钮组触发一次立即扫描。\n");
        else if (rootOk == 0)
            b.append("\n→ 卡在第三步：扫了但拿不到根节点，多半是当前窗口不给无障碍节点（部分 ROM / WebView）。\n");
        else if (hits > 0 && state == ARMED)
            b.append("\n→ 已点中第 ").append(stepIndex).append(" 步，正在等「")
             .append(currentStepName()).append("」出现。若页面一直没变，"
             + "可能按钮文案改了，可手动点一下再回来看诊断。\n");
        else if (hits == 0)
            b.append("\n→ 卡在第四步：节点拿到了但没匹配到按钮文案。GitHub 改版或按钮是自定义组件时常见，"
                   + "请手动点网页里的按钮；本功能不假装已经发布。\n");
        return b.toString();
    }

    public static String note() {
        return "无障碍辅助点击只在作者主动点开后的 " + (WINDOW_MS / 1000) + " 秒内工作。"
             + "单步模式按按钮文案点一下真实控件；链式模式依次点「关提示 → Add file → "
             + "Upload files → 选文件」，每步只点一次，走到选文件就停，选文件与提交由作者做。"
             + "表单里的 Cancel / Delete / Sign out 一律不点（只点挡路提示层的纯取消 / 关闭）。"
             + "不读输入框、不记页面文字、不上传、窗口外不常驻；"
             + "按钮文案大改、需要登录或二次确认时仍可能找不到，会如实写明卡在第几步，不假装已经发布。";
    }

    /* ------------------------------ 跨进程持久化 ------------------------------ */
    /** 控制字符分隔：SEP 分顶层字段，SEP2 分步骤，SEP3 分步内词 */
    private static final char SEP = '\u0001', SEP2 = '\u0002', SEP3 = '\u0003';
    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")
                .replace(String.valueOf(SEP), "\\u0001")
                .replace(String.valueOf(SEP2), "\\u0002")
                .replace(String.valueOf(SEP3), "\\u0003");
    }
    private static String unesc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'n') b.append('\n');
                else if (n == 'r') b.append('\r');
                else if (n == 'u' && i + 4 < s.length()) {
                    String code = s.substring(i + 1, i + 5);
                    if (code.equals("0001")) b.append(SEP);
                    else if (code.equals("0002")) b.append(SEP2);
                    else if (code.equals("0003")) b.append(SEP3);
                    else b.append('u').append(code);
                    i += 4;
                } else b.append(n);
            } else b.append(c);
        }
        return b.toString();
    }

    private static String joinSteps(String[][] ss) {
        StringBuilder b = new StringBuilder();
        if (ss == null) return "";
        for (int i = 0; i < ss.length; i++) {
            if (i > 0) b.append(SEP2);
            if (ss[i] == null) continue;
            for (int j = 0; j < ss[i].length; j++) {
                if (j > 0) b.append(SEP3);
                b.append(esc(ss[i][j]));
            }
        }
        return b.toString();
    }
    private static String[][] splitSteps(String s) {
        if (s == null || s.length() == 0) return new String[0][];
        String[] stepArr = s.split(String.valueOf(SEP2), -1);
        String[][] out = new String[stepArr.length][];
        for (int i = 0; i < stepArr.length; i++) {
            String[] ws = stepArr[i].split(String.valueOf(SEP3), -1);
            out[i] = new String[ws.length];
            for (int j = 0; j < ws.length; j++) out[i][j] = unesc(ws[j]);
        }
        return out;
    }

    /**
     * 版本头仍为 WWJ_ACC_2：前 12 个字段与原版逐字一致，旧解析器读到的仍是
     * 「当前步词表」；后面追加 4 个字段给链式用，旧端忽略即可，不破坏兼容。
     */
    public static String serialize() {
        StringBuilder t = new StringBuilder();
        for (String w : targets) { if (t.length() > 0) t.append(SEP); t.append(esc(w)); }
        return "WWJ_ACC_2" + SEP + state + SEP + until + SEP + esc(lastLabel) + SEP
             + hits + SEP + (connected ? 1 : 0) + SEP + scans + SEP + rootOk + SEP
             + maxNodes + SEP + esc(lastWindow) + SEP + esc(reason) + SEP
             + esc(t.toString()) + SEP + esc(joinSteps(steps)) + SEP
             + stepIndex + SEP + cooldownUntil + SEP + optionalUntil + SEP + flowKind;
    }

    /** 服务每次事件/轮询先调它，从 App 写进 Prefs 的那一行恢复；坏数据一律不动当前状态 */
    public static void sync(String line) {
        if (line == null || !line.startsWith("WWJ_ACC_2" + SEP)) return;
        String[] f = line.split(String.valueOf(SEP), -1);
        if (f.length < 12) return;
        try {
            state = Integer.parseInt(f[1]);
            until = Long.parseLong(f[2]);
            lastLabel = unesc(f[3]);
            hits = Integer.parseInt(f[4]);
            connected = "1".equals(f[5]);
            scans = Integer.parseInt(f[6]);
            rootOk = Integer.parseInt(f[7]);
            maxNodes = Integer.parseInt(f[8]);
            lastWindow = unesc(f[9]);
            reason = unesc(f[10]);
            String joined = unesc(f[11]);
            targets = joined.length() == 0 ? new String[0] : joined.split(String.valueOf(SEP), -1);
            if (f.length >= 17) {
                steps = splitSteps(unesc(f[12]));
                stepIndex = Integer.parseInt(f[13]);
                cooldownUntil = Long.parseLong(f[14]);
                optionalUntil = Long.parseLong(f[15]);
                flowKind = Integer.parseInt(f[16]);
            } else {
                steps = new String[][] { targets };
                stepIndex = 0; cooldownUntil = 0L; optionalUntil = 0L;
                flowKind = FLOW_SINGLE;
            }
        } catch (Throwable ignore) { state = IDLE; }
    }
}

