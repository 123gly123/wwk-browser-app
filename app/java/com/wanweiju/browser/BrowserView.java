
package com.wanweiju.browser;

import android.view.View;
import android.webkit.WebView;

/**
 * 可插拔浏览器内核的统一契约。
 *
 * 作者的自研内核接进来有两种方式，任选其一，都不用改 MainActivity：
 *  A) 实现本接口（推荐）：提供一个 public 构造方法 BrowserImpl(Activity a)，
 *     在设置里填完整类名即可，Kernel 会反射实例化。
 *  B) 只写一个 View 子类：带 public 构造(View 的 Activity 构造) 和
 *     loadUrl(String) / stopLoading() / reload() / goBack() / canGoBack() / getUrl()
 *     这几个方法，Kernel 会用反射适配器自动包起来。
 *
 * 上层 UI 只依赖这里的 9 个方法，永远不直接持有 WebView。
 */
public interface BrowserView {
    /** 挂到容器里的 Android View，生命周期内只 addView 一次 */
    View asView();
    /** 系统 WebView 实现返回自身；自研内核返回 null（上层会跳过 WebView 专属配置） */
    WebView webView();
    void load(String url);
    void stop();
    void reload();
    boolean canGoBack();
    void goBack();
    String url();
    void destroy();
    /** 内核标识，用于界面提示 */
    String id();
    /** 当前实际生效的说明（例如自研内核回落到系统 WebView 时要讲清楚） */
    String note();
}

