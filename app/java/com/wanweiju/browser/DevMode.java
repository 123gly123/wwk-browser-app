
package com.wanweiju.browser;

import android.content.Context;

/**
 * 0.40：开发者模式 —— 像 Android 一样在「关于」里狂点版本号 8 次开启。
 *
 * 按版本需求调整（注释已中性化，不收录对话原文）
 *
 * 计数窗口 8 秒：中间停顿太久就从头算，避免误触。
 * 第 4 次回 HALF_HINT（底部 Toast），第 8 次不直接开，先弹 WARNING
 * 让用户确认 —— 「开了有可能会把浏览器搞崩溃」必须写在脸上。
 *
 * 本类只管：计数、阈值、文案、Prefs 开关、工具清单（含危险等级）。
 * 真正的动作在 MainActivity.devToolsDialog() 里，方便单测纯逻辑。
 */
public final class DevMode {
    private DevMode() {}

    public static final int TOTAL = 8;
    public static final int HALF = 4;
    public static final long WINDOW_MS = 8000L;

    public static final String HALF_HINT = "再点 4 次即可进入开发者模式";

    private static int taps = 0;
    private static long lastAt = 0L;

    /** 点一次，返回当前窗口内的连续次数（达到 TOTAL 后由调用方 reset） */
    public static int tap(long nowMs) {
        if (lastAt == 0L || nowMs - lastAt > WINDOW_MS) taps = 0;
        lastAt = nowMs;
        taps++;
        return taps;
    }
    public static void reset() { taps = 0; lastAt = 0L; }
    public static int taps() { return taps; }
    public static boolean isHalf(int n) { return n == HALF; }
    public static boolean reached(int n) { return n >= TOTAL; }
    public static int remaining(int n) { return Math.max(0, TOTAL - n); }

    public static boolean enabled(Context c) { return Prefs.devMode(c); }
    public static void setEnabled(Context c, boolean v) { Prefs.setDevMode(c, v); }

    public static String warning() {
        return "⚠ 开发者模式\n\n"
             + "这里面是一堆调试 / 实验开关，开启后：\n"
             + "· 可以强制崩溃、主线程阻塞、清空全部设置、向当前页注入任意 JS\n"
             + "· 可以强制切内核、关掉所有保护、绕过翻译与网络兜底\n"
             + "· **有可能把浏览器搞崩溃、卡死、白屏，甚至丢掉作者的设置**\n\n"
             + "这不是普通功能，仅用于排查问题。建议先记下当前设置，"
             + "出问题就清 App 数据或覆盖安装。随时可以再进来关掉。\n\n"
             + "确认要开启吗？";
    }

    /** 0.41：面板里不再重复弹整段警告 —— 开启时已确认过一次 */
    public static String panelNote() {
        return "已开启 · " + TOOLS.length + " 项工具，点任一按钮直接执行；"
             + "〔危险〕项只确认一次。底部「关闭面板」仅收起面板。";
    }
    /** 0.42：面板改用自定义 View + 一排按钮；不再 setMessage+setItems 互相挤 */
    public static String panelTitle() { return "⚙ 开发者选项 · " + TOOLS.length + " 项"; }
    /** 0.41：危险项二次确认用短句，不再把整段开启警告贴一遍 */
    public static String shortWarning() {
        return "⚠ 此操作可能让浏览器崩溃 / 卡死 / 白屏 / 丢失设置，且不可撤销。\n"
             + "确认只问这一次，之后立即执行。";
    }

    public static String toastOn() { return "开发者模式已开启 · 菜单最底部出现「开发者选项」；未开启时整项隐藏"; }
    public static String toastOff() { return "开发者模式已关闭"; }

    /** 工具清单：{ 名称, 说明, 危险等级 }；危险等级 = 危险 / 一般 / 只读 */
    public static final String[][] TOOLS = {
        { "运行时状态总览", "内存 / 线程 / DNS 缓存 / 引擎池 / 翻译补翻 / 看门狗计数", "只读" },
        { "查看上次崩溃日志", "读 App 内崩溃栈，可长按复制", "只读" },
        { "查看全部版本记录", "每版改了什么 + 时间", "只读" },
        { "请求耗时（分段）", "DNS / 连接 / TLS / 首字节 / 下载 / 解析 / 渲染", "只读" },
        { "翻译桥状态", "离线译文条数 / 未覆盖 / 后台补翻批次与回灌数", "只读" },
        { "网络 / 晚高峰状态", "RTT 采样、缓存 TTL、后台让路、救援次数", "只读" },
        { "清搜索缓存", "强制下一轮真搜一次，不动设置", "一般" },
        { "清 DNS / 代理名单误标", "清 forceProxyHosts 与 DoH 缓存", "一般" },
        { "清翻译补翻缓存", "清异步补翻 LRU，离线词库不动", "一般" },
        { "强制重载当前页（裸通道）", "短路一切代发与注入，直接 load 一次", "一般" },
        { "立即 GC", "请求虚拟机回收，观察内存回落", "一般" },
        { "强制晚高峰优化", "调试 19–24 点策略，再点可关", "一般" },
        { "强制切自研 WWK 内核", "可能全文本 / 白屏，出问题在设置里切回", "危险" },
        { "强制切系统 WebView", "绕过崩溃自动回落记录", "危险" },
        { "向当前页注入任意 JS", "直接 evaluateJavascript，写错会让页面脚本报错", "危险" },
        { "开启 WebView 远程调试", "setWebContentsDebuggingEnabled(true)，有安全风险", "危险" },
        { "主线程阻塞 8 秒（ANR 演练）", "必然触发系统 ANR 弹窗，别在重要页面点", "危险" },
        { "强制崩溃（测崩溃日志）", "抛 RuntimeException 杀进程，用来验证日志是否写得下", "危险" },
        { "清空全部设置（恢复出厂）", "所有开关 / 词库 / 自定义源 / 历史全没", "危险" },
        { "一键打开最新仓库 → 添加文件", "自动进最新仓库的新建文件页；选本机文件可自动填内容", "一般" },
        { "一键创建 GitHub 仓库", "资料自己填；官方参数预填表单，最后一步自己点创建", "一般" },
        { "浅色 / 深色 快速切换", "在跟随系统 / 浅色 / 深色间轮换并重建界面", "一般" },
        { "DNS 查询记录", "每次解析的域名 / 上游 / 结果 IP / 耗时微秒（本次会话）", "只读" },
        { "Cookie 列表", "当前页可见的 Cookie，HttpOnly 由系统管理，不导出不上传", "只读" },
        { "关闭开发者模式", "收起入口，已改动的其他开关保持原样", "一般" }
    };

    public static int toolCount() { return TOOLS.length; }
    public static int dangerousCount() {
        int n = 0;
        for (String[] t : TOOLS) if ("危险".equals(t[2])) n++;
        return n;
    }
    public static String label(int i) {
        String[] t = TOOLS[i];
        return (t[2].equals("危险") ? "⚠ " : t[2].equals("只读") ? "· " : "  ")
             + t[0] + "  〔" + t[2] + "〕";
    }
    public static String describe() {
        return "开发者模式工具 " + TOOLS.length + " 项（其中危险 " + dangerousCount() + " 项）\n"
             + "开启方式：关于 → 连点版本号 8 次；第 4 次底部提示「" + HALF_HINT + "」。\n"
             + "危险项会二次确认，仍可能崩溃；这不是普通功能。";
    }
}

