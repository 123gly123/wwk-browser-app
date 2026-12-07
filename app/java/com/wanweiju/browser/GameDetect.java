
package com.wanweiju.browser;

import java.io.File;
import java.io.FileInputStream;
import java.util.Locale;

/**
 * 0.132：canvas 全屏游戏 HTML 的识别与「三档如实口径」。
 * 纯 framework 无关，Test137 直接 JVM 真跑。
 *
 * 用户给的《万维战术》是单文件 2,173,563 B：CSS 约 0.3 MB、内嵌 JS 约 1.86 MB、
 * 5 个 <canvas>、requestAnimationFrame 驱动。它不是「一段能转成 C++ 的文本」，
 * 而是一个完整 JS 游戏：状态机 / 输入 / 渲染都在 JS 里。
 */
public final class GameDetect {
    private GameDetect() {}
    public static final String ASSET = "wanwei_tactical.html";
    public static final String TITLE = "万维战术 · Wanwei Tactical";

    private static String low(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US);
    }

    /** 只取文件头 64 KiB 判定：canvas + 触摸/动画/禁缩放 至少命中两项。 */
    public static boolean isCanvasGame(String head) {
        String h = low(head);
        if (h.length() == 0) return false;
        // 必须真是 HTML 文档：否则一段恰好提到 canvas / touch-action 的 .java 源码
        // 也会被当成游戏（0.132 Test137 抓到，收紧）。
        if (!h.contains("<html") && !h.contains("<!doctype")) return false;
        int n = 0;
        if (h.contains("<canvas")) n++;
        if (h.contains("requestanimationframe") || h.contains("<script")) n++;
        if (h.contains("user-scalable=no")) n++;
        if (h.contains("touch-action")) n++;
        if (h.contains("pointer-events")) n++;
        return n >= 2;
    }

    public static boolean isCanvasGameFile(File f) {
        if (f == null || !f.isFile()) return false;
        // 只对网页文件判定：图片 / 视频 / .java 源码里偶然出现这些词不算游戏。
        String nm = low(f.getName());
        if (!(nm.endsWith(".html") || nm.endsWith(".htm")
              || nm.endsWith(".xhtml") || nm.endsWith(".mhtml"))) return false;
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] b = new byte[65536];
            int n = in.read(b);
            if (n <= 0) return false;
            return isCanvasGame(new String(b, 0, n, "UTF-8"));
        } catch (Throwable e) { return false; }
        finally { Util.close(in); }
    }

    /** 0.132：本地 file:// 与 canvas 游戏页显式不注入网页翻译。
     *  旧版只靠 `url.startsWith("http")` 隐式挡，一旦以后放宽就翻坏 HUD 文案。 */
    public static boolean noTranslate(String url) {
        return url != null && low(url).startsWith("file://");
    }
    public static String translatePolicy() {
        return "0.132：file:// 本地 HTML 与 canvas 游戏页显式进 noInject 名单，"
             + "网页翻译 / 广告 / 懒加载一个脚本都不塞，HUD 中文不被翻坏；"
             + "游戏在独立 GameActivity 里跑，本来也不经过主浏览器的注入链路。";
    }

    /** 「移植到 C++」的如实三档，不夸大。 */
    public static String cppPortNote() {
        return "① 已交付：把整份 HTML 原样做成可独立安装的 APK（WebView 全屏容器，"
             + "游戏逻辑一行不改、零联网权限、V1+V2+V3 签名），装上去就能玩；"
             + "浏览器 0.132 也内置同款全屏入口。\n"
             + "② 移植起点：随源码包给出 JNI + native 游戏循环骨架（实体 / 射线命中 / "
             + "固定步长 / 触摸输入）、CMakeLists、Java 桥与缺 so 时回退 WebView 的兜底。"
             + "这套发版环境没有 NDK / clang，**没有编出 .so，也没有把 1.86 MB JS 逐行重写**，"
             + "不假装已经完成 C++ 移植。\n"
             + "③ 真要原生跑：用作者 NovaIDE 的云构建 / 本机 SDK，或 Android Studio + NDK "
             + "把骨架编成 libtactical.so 放进 jniLibs 再重签；签名链 V1/V2/V3（V4 伴随 .idsig "
             + "按 0.122 那套）都是现成的。";
    }

    public static String shellNote() {
        return "WebView 容器不是「把 HTML 转成 C++」，是让 JS 游戏原样跑在 Android 上；"
             + "C++ 移植是重写渲染 / 输入 / 游戏循环，两者不是格式转换关系。";
    }
}

