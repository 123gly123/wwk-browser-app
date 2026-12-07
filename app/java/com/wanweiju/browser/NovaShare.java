
package com.wanweiju.browser;

import java.util.Locale;
import java.util.Set;

/**
 * 0.131：NovaIDE 完整安装包「直接安装 / 取出」的纯逻辑，JVM 可真跑。
 *
 * 用户截图报错：/data/user/0/com.wanweiju.browser/files/shared/NovaIDE-release.apk:
 * open failed: EACCES (Permission denied)。
 * 真因不是下载、也不是反编译：0.127 的 Prefs.makeFilesReadOnly() 会把
 * files/shared 下所有文件 setReadOnly()；首次安装写入的那份 APK 被设成只读后，
 * 第二次点「直接安装」用 new FileOutputStream(f) 覆盖写，系统直接 EACCES。
 * 「取出到下载目录」也裸写公共 Download，Android 10+ 分区存储同样 EACCES。
 */
public final class NovaShare {
    private NovaShare() {}

    public static final String APK = "NovaIDE-release.apk";
    public static final String IDSIG = "NovaIDE-release.apk.idsig";

    /** 这两份是要交给系统安装器读的共享副本，不该被「禁止第三方修改文件」设成只读。 */
    public static boolean keepWritable(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.US);
        return n.equals(APK.toLowerCase(Locale.US))
            || n.equals(IDSIG.toLowerCase(Locale.US))
            || n.endsWith(".tmp");
    }

    /** 重名不覆盖：底下的不再被上一次的盖掉。同名存在就 -2 / -3 … */
    public static String uniqueName(String base, Set<String> existing) {
        if (base == null || base.length() == 0) return "NovaIDE-release-2.apk";
        if (existing == null || !existing.contains(base)) return base;
        int dot = base.lastIndexOf('.');
        String stem = dot > 0 ? base.substring(0, dot) : base;
        String ext  = dot > 0 ? base.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            String c = stem + "-" + i + ext;
            if (!existing.contains(c)) return c;
        }
        return stem + "-" + System.currentTimeMillis() + ext;
    }

    public static String eaccesCause() {
        return "上次开启「禁止第三方修改文件」用 setReadOnly() 把 files/shared 里那份 APK 设成了只读，"
             + "这次覆盖写被系统拒（EACCES）；「取出」裸写公共 Download 在 Android 10+ "
             + "分区存储下也会 EACCES。两处都不是网络下载失败。";
    }

    /** 三档「能不能出包」的如实口径，直接贴给用户，不夸大。 */
    public static String buildVerdict() {
        return "① 浏览器页底部「导入 ZIP / TXT 源码」「内置 ZIP / TXT 源码包」："
             + "能导出平铺正文 TXT 与无目录 ZIP 源码包，不是编译产物。\n"
             + "② NovaIDE「✍ APP 内手写打包」：能出可安装的 APK（v1+v2+v3 全签名），"
             + "但源码只写进 assets/user/，不在 App 内编译，装起来是 WebView 容器壳。\n"
             + "③ NovaIDE「☁ 云构建」：默认端点是占位，没配 nova.cloudEndpoint 只会报"
             + "「云构建端点不可达」，出不了真正编译的包；要真编译得自建服务"
             + "（POST {files,entry,name} → {downloadUrl}）或本机备好 JDK / SDK。";
    }

    public static String overlapCause() {
        return "页面底部文字重叠：本页根布局是 LinearLayout 直接 setContentView，"
             + "TextView 用 setTextSize(sp)，系统「超大字体」一放大就整列膨胀、"
             + "底部被裁并与上一屏残留视觉叠在一起；NovaIDE 那边则是打包面板与 "
             + "ZIP 工作台两层没互斥。0.131 给本页包 ScrollView + 固定 px 字号，"
             + "导出改成重名不覆盖，底下的不再被上一次盖掉。";
    }
}

