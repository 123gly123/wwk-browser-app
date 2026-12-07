
package com.wanweiju.browser;

/**
 * 0.127：把「禁止第三方修改文件」的作用域拨正。
 *
 * 用户原话：「设置里不是有一个禁止第三方下载的，作者把它开启了原本想保护，
 * 没想到作者要把作者更改的那个 ZIP 保存，直接给作者拦了，作者还是在浏览器本体里改的下载。」
 *
 * 真因：设置项 `Prefs.protectFiles`（文案「禁止第三方修改文件」，默认开）
 * 本意是挡**第三方 App 通过 content:// 改写本 App 私有文件** —— 这件事
 * `FilesProvider` 已经硬性保证（openFile 遇 w/a/+ 抛 SecurityException，
 * insert / update / delete 一律拒绝）。但 `Store.exportPublic()` 旧版开头
 * 一刀切 `if (Prefs.protectFiles(c)) throw ...`，把**本 App 自己**把已下载 /
 * 已改名的文件「存到公共下载」也当成第三方拦了：用户在「下载文件」页里
 * 改名 / 改后缀，再点「存到公共下载」保存 ZIP，就吃这句话。
 *
 * 更矛盾的是：`Store.writeBytes / writeHead / replaceWith / rename` 对
 * 「App 自己编辑」都是临时放开只读、写完设回；唯独导出直接拒绝。
 *
 * 现在把判定收成一层纯逻辑：按「谁发起」分，不按「保护开没开」一刀切。
 *   · 本 App 自己发起（下载文件页 / 查看器 / HTML 仓库 Blob 导出）→ 放行，
 *     写的是公共下载目录的**副本**，私有原件不动、仍保持只读保护；
 *   · 非本 App 发起且保护开着 → 拦下，如实写明原因。
 *
 * 纯 Java，不依赖 Android，JVM 与 ART 都能真跑。
 */
public final class ExportGuard {
    private ExportGuard() {}

    public static final class Decision {
        public final boolean allowed;
        public final String reason;
        public Decision(boolean allowed, String reason) {
            this.allowed = allowed; this.reason = reason;
        }
        public String text() {
            return (allowed ? "✔ 允许另存：" : "✗ 拦下：") + reason;
        }
    }

    /**
     * @param protectFiles 设置「禁止第三方修改文件」是否开启
     * @param appInitiated 这次另存是否由本 App 自己发起（所有内部调用点都是 true）
     */
    public static Decision decide(boolean protectFiles, boolean appInitiated) {
        if (!protectFiles)
            return new Decision(true, "保护未开启，正常写出公共下载目录的副本。");
        if (appInitiated)
            return new Decision(true,
                    "这是本 App 自己发起的另存，不是第三方改写 —— 写的是公共下载目录的副本，"
                  + "私有原件不动、仍保持只读；第三方 App 通过 content:// 改写私有文件的路"
                  + "仍由 FilesProvider 只读拦截，本次导出不会把它放开。");
        return new Decision(false,
                "「禁止第三方修改文件」已开启，且这次不是本 App 自己发起的导出 —— "
              + "按设置拦下。若是作者在本 App 里点的「存到公共下载」，请确认调用走的是 appInitiated=true。");
    }

    /** 设置页与成功提示共用的边界说明，避免用户再以为「开了保护就不能自己保存」。 */
    public static String boundary() {
        return "保护只挡第三方 App 通过 content:// 改写本 App 私有文件；"
             + "不影响本 App 自己改名 / 编辑 / 另存到公共下载。"
             + "如实：另存到公共目录的是副本，位于系统「下载」目录，不再受本 App 的只读保护；"
             + "私有原件仍受保护。若连副本都不想出去，就别点「存到公共下载」。";
    }

    public static String note() {
        return "0.127：把「禁止第三方修改文件」拨回它本来的作用域 —— "
             + "FilesProvider 负责挡第三方写，本 App 自己另存副本一律放行；"
             + "修掉「在下载文件页改了 ZIP 想保存却被拦」的误伤。";
    }
}

