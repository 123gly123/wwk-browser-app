
package com.wanweiju.browser;

import android.webkit.JavascriptInterface;

/**
 * 0.48：网页 <input type=file> 的 App 原生接管桥。
 *
 * 当前编译目标（minSdk 16 / targetSdk 27 的 android.jar）没有
 * WebChromeClient.onShowFileChooser 与 FileChooserParams，所以网页自带的
 * 「choose your files」按钮点了不会弹系统选择器 —— 这也是上一版
 * 「点击某些按钮没反应」剩下的一类。
 *
 * 改法不碰 WebChromeClient：注入脚本监听真人点击 input[type=file]，
 * 调 pick()；App 用 ACTION_GET_CONTENT 选文件，把字节 Base64 回灌，
 * JS 用 DataTransfer 构造真正的 File 塞回 input.files 并派发 change。
 * 只在用户主动开启 GitHub 助手时注入，平时零开销。
 */
public final class FileBridge {
    public interface OnPick { void pick(); }
    private final OnPick cb;
    public FileBridge(OnPick cb) { this.cb = cb; }

    @JavascriptInterface
    public void pick() {
        try { if (cb != null) cb.pick(); } catch (Throwable ignore) {}
    }

    public static String note() {
        return "文件选择桥：App 原生 ACTION_GET_CONTENT → Base64 回灌 → "
             + "DataTransfer 构造 File → input.files + change 事件；不常驻、不拦其它点击。";
    }
}

