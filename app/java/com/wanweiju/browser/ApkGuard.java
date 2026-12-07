
package com.wanweiju.browser;

import java.util.Locale;

/**
 * 0.129：APK 查看边界 —— 「看二进制」不等于「反编译 / 反汇编」，但也别顺手把 dex 字节摊开。
 *
 * 用户原话：「怎么 APK 还能打开看二进制？不反编译吗？别人直接把这个二进制复制到
 * 别的地方，然后让别人给算出来，这反汇编」。
 *
 * 先把概念拨正（view 层只做三件事，一行指令都没还原）：
 *   · 列 ZIP 中央目录 → 条目名 + 大小；
 *   · 读原始字节 → 偏移 + 十六进制 + ASCII；
 *   · 对纯文本条目 → 按字符集 decode 出正文。
 * 反编译是 dex → Java / Kotlin / smali（jadx、apktool、dex2jar）；
 * 反汇编是 dex / .so → 指令（IDA、objdump、baksmali）。
 * 这两件 App **都不做**；0.103 还把「把二进制 AndroidManifest.xml 硬解成满屏怪字」
 * 那条撤了，那条看着最像反编译，其实一行代码都没还原。
 *
 * 但用户的担心有一半是对的：旧版工具行里「HEX」能吐前 64 KiB，
 * 「容器条目」能输入 classes.dex 按名抽取、把 dex 前 4096 字节转成 HEX 显示，
 * 而且那段 TextView 是 setTextIsSelectable 的 —— 等于**帮人把字节码复制走**。
 * 这版把这条链收紧：默认不进 HEX、不给按名抽取；调试开关打开后，
 * 受保护条目仍只给长度、不吐任何字节。
 *
 * 如实边界（写进 boundary()，不假装能防逆向）：
 *   APK 本身就是公开分发的 ZIP，文件落在手机里、能导出、能被文件管理器 / adb /
 *   分享拿走；拿到整包的人用外部工具就能逆向，跟本 App 显不显示 HEX 无关。
 *   而且按 0.122 的要求，官网与源码包里本来就内嵌了完整源码，别人根本不用反汇编。
 *   所以这里只管「本 App 不主动把字节码摊到屏幕上让人复制」，不管「别人拿到文件后做什么」。
 *
 * 纯 Java，不依赖 Android，JVM 可直接真跑。
 */
public final class ApkGuard {
    private ApkGuard() {}

    /** 调试开关：默认关。开了也只对非受保护条目给字节。 */
    public static final boolean DEFAULT_HEX_DEBUG = false;

    public static final int TEXT = 0;       // 纯文本条目：可 decode 出正文
    public static final int SIZE_ONLY = 1;  // 受保护二进制：只给长度，不吐字节
    public static final int DENY = 2;       // 连按名抽取都不给（默认档）
    public static final int HEX_OK = 3;     // 调试开 + 普通二进制条目：可给前 4 KiB HEX

    public static boolean isApkSub(String sub) {
        return sub != null && sub.startsWith("APK");
    }

    /** 受保护条目：dex / native 库 / 资源表 / 二进制 AXML / 签名块。 */
    public static boolean isProtected(String name) {
        if (name == null) return true;
        String n = name.toLowerCase(Locale.US);
        if (n.endsWith("/")) return false;
        if (n.startsWith("classes") && n.endsWith(".dex")) return true;
        if (n.endsWith(".dex")) return true;
        if (n.endsWith(".so")) return true;
        if (n.equals("resources.arsc")) return true;
        if (n.equals("androidmanifest.xml")) return true;
        if (n.endsWith(".rsa") || n.endsWith(".dsa") || n.endsWith(".ec")) return true;
        if (n.endsWith(".apk") || n.endsWith(".idsig")) return true;
        return false;
    }

    /** 明确是纯文本、可以显示正文的条目（不是靠后缀猜二进制）。 */
    public static boolean isPlainText(String name) {
        if (name == null || isProtected(name)) return false;
        String n = name.toLowerCase(Locale.US);
        return n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".json")
            || n.endsWith(".properties") || n.endsWith(".sf") || n.endsWith(".mf")
            || n.endsWith(".xml") || n.endsWith(".html") || n.endsWith(".htm")
            || n.endsWith(".css") || n.endsWith(".js") || n.endsWith(".csv")
            || n.endsWith(".log") || n.endsWith(".proto") || n.endsWith(".cfg")
            || n.endsWith(".ini") || n.endsWith(".yml") || n.endsWith(".yaml");
    }

    /**
     * 按名抽取的判定。
     * @param hexDebug 设置里「APK 允许以 HEX 查看原始字节」是否开启
     */
    public static int verdict(String name, boolean hexDebug) {
        if (name == null || name.trim().length() == 0) return DENY;
        if (!hexDebug) return isPlainText(name) ? TEXT : DENY;  // 默认只让纯文本条目看正文
        if (isProtected(name)) return SIZE_ONLY;   // 开不开调试都只给长度
        if (isPlainText(name)) return TEXT;
        return HEX_OK;                              // 普通二进制（图片 / 字体等）才给 HEX
    }

    /** 是否允许整屏 HEX。默认关；开了也只在「安装包信息」页给一段，不按条目吐 dex。 */
    public static boolean allowHexDump(boolean hexDebug) { return hexDebug; }

    /** 按名抽取时，受保护条目给用户的可读说明（不含任何字节）。 */
    public static String sizeOnlyNote(String name, long len) {
        return "「" + name + "」是编译后的二进制条目，共 " + len + " 字节。\n\n"
             + "本 App 不展示它的字节：不反编译、不反汇编、不把 dex / .so / resources.arsc "
             + "转成十六进制给作者复制。要看指令请用外部工具打开整个 APK 文件本身。";
    }

    /** 默认拒绝 HEX 时给的原因。 */
    public static String hexDenied() {
        return "APK 的原始字节默认不摊开。\n\n"
             + "这里没有反编译、也没有反汇编 —— 旧版只是把文件前 64 KiB 转成"
             + "「偏移 + 十六进制 + ASCII」，一行指令都没还原；但那段能选中复制，"
             + "确实方便把 classes.dex 的字节带走，所以默认收起来了。\n\n"
             + "需要调试可在「设置 → 🔧 APK 允许以 HEX 查看原始字节」打开；"
             + "打开后对 dex / .so / resources.arsc / AndroidManifest.xml 仍只给长度、不吐字节。";
    }

    /** 安装包信息页正文：只统计中央目录，不解析 AXML、不解 dex。 */
    public static String info(long size, int entries, int dexCount, int soCount,
                              boolean certPresent, boolean hexDebug) {
        StringBuilder b = new StringBuilder();
        b.append("【APK 安装包 · 只列结构，不还原代码】\n\n");
        b.append("文件大小：").append(size).append(" 字节\n");
        b.append("ZIP 条目：").append(entries).append(" 个\n");
        b.append("classes*.dex：").append(dexCount).append(" 个 · native .so：")
         .append(soCount).append(" 个\n");
        b.append("签名块：").append(certPresent ? "有 META-INF 证书文件" : "未见 META-INF 证书文件")
         .append("（只认条目名，不验签、不解析证书内容）\n\n");
        b.append("这里做的：读 ZIP 中央目录，列条目名与大小；不解析二进制 "
              + "AndroidManifest.xml，不还原 Java / Kotlin / smali，不把 dex 转成指令。\n");
        b.append("「反编译」是 dex → 源码，「反汇编」是 dex / .so → 指令，"
              + "两件都是外部工具做的事，本 App 一行都没做。\n\n");
        b.append(boundary()).append('\n');
        b.append("调试开关：").append(hexDebug ? "已开（仍不吐 dex / .so 字节）" : "关（默认）");
        b.append("\n\n").append(scopeNote());
        return b.toString();
    }

    /** 必须让用户看见的边界，不假装能防住外部逆向。 */
    public static String boundary() {
        return "如实边界：APK 本身就是公开分发的 ZIP，文件落在手机里、能导出、"
             + "能被文件管理器 / adb / 分享拿走；拿到整包的人用 jadx / apktool / IDA "
             + "就能逆向，跟本 App 显不显示 HEX 无关。而且按 0.122 的要求，官网与源码包里"
             + "本来就内嵌了完整源码（nova_full.txt / 无目录 nova_src.zip / 全部源码.html），"
             + "别人根本不用反汇编。本 App 只管「不主动把字节码摊到屏幕上让人复制」，"
             + "不拦「存到公共下载 / 系统打开」——那导出的是安装包本身，不是反编译结果。";
    }

    /** 0.130：非 APK 应有的工具行规格。TXT / 图片 / 视频 / 普通 ZIP / HTML 一律照旧，
     *  一个都不因 0.129 的收敛而少。JVM 真跑，Test135 拿它逐项核 ViewerActivity 的 else 段。 */
    public static String[] nonApkTools() {
        return new String[] {
            "文章内容", "🔍 贴代码搜 + 查语法", "📖 全屏阅读", "％ 百分之模式",
            "预览", "源码", "HEX", "容器条目", "编辑 / 保存", "翻译", "词典",
            "改名/改后缀", "系统打开", "存到公共下载", "下载此文件"
        };
    }

    /** APK 档工具行：默认 4 条；调试开再多 2 条。永远不含上面那些摊字节的按钮。 */
    public static String[] apkTools(boolean hexDebug) {
        if (!hexDebug) return new String[] {
            "📦 安装包信息", "📋 条目清单（只名字与大小）", "⬇ 安装 / 系统打开",
            "💾 存到公共下载（导出安装包本身）" };
        return new String[] {
            "📦 安装包信息", "📋 条目清单（只名字与大小）", "⬇ 安装 / 系统打开",
            "💾 存到公共下载（导出安装包本身）",
            "🔧 HEX（调试 · 不吐 dex）", "🔧 按名抽取（调试）" };
    }

    /** 一句能直接贴给用户的话：收敛只对 APK 生效。 */
    public static String scopeNote() {
        return "仅 APK 收敛工具行：TXT / 图片 / 视频 / 音频 / 普通 ZIP / RAR / HTML "
             + "的「文章内容 / 源码 / HEX / 容器条目 / 编辑 / 翻译 / 词典 / 存到公共下载」"
             + "一个都没少；0.129 那句「不再挂…」少了「仅 APK」三个字，0.130 补正，"
             + "代码行为从 0.129 起就一直只对 APK 生效。";
    }

    public static String note() {
        return "0.129：APK 默认收成「安装包信息」页，不给 HEX、不给按名抽取 dex；"
             + "调试开关默认关，开了对 classes*.dex / *.so / resources.arsc / "
             + "AndroidManifest.xml 仍只给长度不吐字节。看二进制 ≠ 反编译 / 反汇编，"
             + "但也不再帮人把字节码复制走。\n"
             + "0.130 补正：收敛只对 APK 生效，非 APK 工具行一个没少（见 scopeNote / nonApkTools）。";
    }
}

