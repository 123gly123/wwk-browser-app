
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.File;

/**
 * 0.132：canvas 全屏游戏专用真内核页。
 * 和 HtmlRuntimeActivity 的区别：整屏给游戏、不吃系统字体缩放、不塞任何工具条，
 * 不注入翻译 / 广告 / 懒加载脚本（游戏 HUD 是 DOM 文本，翻坏就成乱码）。
 *
 * 针对这份 HTML 注释里写过的两个真机坑：
 *  · 原生 confirm() 在全屏 / 指针锁定下会被拦截 → WebChromeClient 用 AlertDialog 兜底；
 *  · 2.17 MB 单文件、上千栋楼生成要一两秒 → 保持常亮 + 失败给可读原因，不假装卡死。
 */
public class GameActivity extends Activity {
    public static final String EXTRA_HTML = "htmlPath";
    private WebView wv;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(this);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().requestFeature(Window.FEATURE_NO_TITLE);
        hideSystemUi();
        wv = new WebView(this);
        wv.setBackgroundColor(Color.BLACK);
        wv.setHorizontalScrollBarEnabled(false);
        wv.setVerticalScrollBarEnabled(false);
        wv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        setContentView(wv);
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(true);
        ws.setAllowFileAccessFromFileURLs(true);
        ws.setAllowUniversalAccessFromFileURLs(true);
        callBool(ws, "setMediaPlaybackRequiresUserGesture", false);   // API17+ 反射，老 jar 无此方法
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(false);
        wv.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsConfirm(WebView v, String url, String msg, final JsResult r) {
                new AlertDialog.Builder(GameActivity.this).setMessage(msg)
                        .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { r.confirm(); }})
                        .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { r.cancel(); }})
                        .setOnCancelListener(new DialogInterface.OnCancelListener() {
                            public void onCancel(DialogInterface d) { r.cancel(); }})
                        .show();
                return true;
            }
            @Override public boolean onJsAlert(WebView v, String url, String msg, JsResult r) {
                Toast.makeText(GameActivity.this, msg, Toast.LENGTH_SHORT).show();
                r.confirm(); return true;
            }
            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                OpLog.add("游戏 console: " + m.message() + " @" + m.lineNumber());
                return true;
            }
        });
        wv.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                    catch (Throwable ignore) {}
                    return true;
                }
                return false;
            }
            @Override public void onReceivedError(WebView v, int code, String desc, String url) {
                Toast.makeText(GameActivity.this, "页面加载出错 " + code + "：" + desc,
                        Toast.LENGTH_LONG).show();
            }
        });
        String path = getIntent().getStringExtra(EXTRA_HTML);
        if (path != null && new File(path).exists()) wv.loadUrl("file://" + path);
        else wv.loadUrl("file:///android_asset/" + GameDetect.ASSET);
        OpLog.add("打开全屏游戏 " + (path == null ? GameDetect.ASSET : path));
        Toast.makeText(this, "全屏运行中 · 按返回键退出", Toast.LENGTH_SHORT).show();
    }

    private static final int F_IMMERSIVE_STICKY = 0x1000;   // API19+，编译期 jar 无符号
    private static final int F_LAYOUT_STABLE = 0x100;
    private static final int F_LAYOUT_FULLSCREEN = 0x400;
    private static final int F_LAYOUT_HIDE_NAV = 0x200;
    private static void callBool(Object target, String name, boolean v) {
        try { target.getClass().getMethod(name, boolean.class).invoke(target, v); }
        catch (Throwable ignore) {}
    }
    private void hideSystemUi() {
        int f = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
              | F_IMMERSIVE_STICKY | F_LAYOUT_STABLE | F_LAYOUT_FULLSCREEN | F_LAYOUT_HIDE_NAV;
        getWindow().getDecorView().setSystemUiVisibility(f);
    }
    @Override public void onWindowFocusChanged(boolean has) { super.onWindowFocusChanged(has); if (has) hideSystemUi(); }
    @Override public void onBackPressed() { if (wv != null && wv.canGoBack()) wv.goBack(); else finish(); }
    @Override protected void onPause() { super.onPause(); if (wv != null) wv.onPause(); }
    @Override protected void onResume() { super.onResume(); if (wv != null) wv.onResume(); }
    @Override protected void onDestroy() { if (wv != null) wv.destroy(); super.onDestroy(); }
}

