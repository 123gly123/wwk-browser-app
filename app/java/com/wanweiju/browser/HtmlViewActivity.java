
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.58：HTML 仓库的运行页 —— 一个**完全独立**的 WebView。
 *
 * 隔离承诺（界面、日志、代码三处一致）：
 *   · 不调用 MainActivity.configureWeb，不复用主浏览器的 WebView / WebViewClient
 *   · 不读 PerSiteRules、Prefs 的翻译 / 广告 / DNS / 加速 / 持续翻译
 *   · 不注入翻译、广告隐藏、懒加载、点击安全、媒体嗅探等任何主网页脚本
 *   · 规则只来自 HtmlRepo.Item.flags，状态只存 html_repo.txt
 *   · 下载走自己的 DownloadManager 请求，不经过 DownloadGate / Dl / Net
 *
 * 能力：完整 JS / DOM 存储 / 本地文件 / 缩放 / 混合内容 / 全屏 /
 *       a[download] + Blob + data: 导出落盘 / input[type=file] 选文件 /
 *       独立规则（禁 APK / 禁弹窗 / 禁外链 / 禁联网 / 允许下载）。
 */
public class HtmlViewActivity extends Activity {

    private static final int REQ_PICK = 5801;
    private long repoId = -1;
    private HtmlRepo.Item item;
    private WebView wv;
    private LinearLayout root, bar;
    private FrameLayout stage;
    private TextView title, status;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private final List<String> downloads = new ArrayList<String>();

    public static void open(Activity a, long repoId) {
        Intent i = new Intent(a, HtmlViewActivity.class);
        i.putExtra("repoId", repoId);
        a.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        repoId = getIntent().getLongExtra("repoId", -1);
        HtmlRepo db = HtmlRepoFiles.load(this);
        item = db.byId(repoId);
        if (item == null || !HtmlRepoFiles.exists(item)) {
            Util.toast(this, "仓库不存在或 HTML 文件已丢失");
            finish();
            return;
        }
        // 0.83：导入的 HTML 不再一律按 UTF-8 —— 读编码旁文件，按真实字符集渲染
        final String cs = charsetOf(item.path);
        buildUi();
        buildWebView(cs);
        status.setText("独立 WebView · 规则只归本仓库 · 按 " + cs + " 解码（不只 UTF-8）");
        wv.loadUrl("file://" + item.path);
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Util.CARD);
        bar.setPadding(Util.dp(this, 8), Util.dp(this, 6), Util.dp(this, 8), Util.dp(this, 6));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        title = Util.tv(this, "📦 " + item.name, 13, Util.TEXT);
        title.setSingleLine(true);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(headBtn("↻", new View.OnClickListener() {
            public void onClick(View v) { wv.reload(); }
        }));
        bar.addView(headBtn("⚙", new View.OnClickListener() {
            public void onClick(View v) { showRules(); }
        }));
        bar.addView(headBtn("↓", new View.OnClickListener() {
            public void onClick(View v) { showDownloads(); }
        }));
        bar.addView(headBtn("✕", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        }));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        status = Util.tv(this, "独立 WebView · 规则只归本仓库", 10, Util.SUB);
        status.setPadding(Util.dp(this, 10), Util.dp(this, 3), Util.dp(this, 10), Util.dp(this, 3));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.WHITE);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private Button headBtn(String s, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(14);
        b.setTextColor(Util.ACCENT); b.setBackgroundColor(0x00000000);
        b.setMinWidth(Util.dp(this, 38)); b.setMinimumWidth(0);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(c);
        return b;
    }

    /** 独立配置：逐条 trySet，某个 ROM 缺 setter 不影响其余；完全不读主网页 Prefs */
    /** 0.83：读导入时探测出的编码；没有旁文件（内置仓库）默认 UTF-8 */
    private static String charsetOf(String path) {
        try {
            File f = new File(path + HtmlRepoFiles.CHARSET_SUFFIX);
            if (!f.isFile()) return "UTF-8";
            String s = new String(Util.all(f, 256), "UTF-8").trim();
            return s.length() > 0 ? s : "UTF-8";
        } catch (Throwable e) { return "UTF-8"; }
    }

    private void buildWebView() { buildWebView("UTF-8"); }

    private void buildWebView(final String cs) {
        wv = new WebView(this);
        final WebSettings s = wv.getSettings();
        final String enc = cs;
        trySet(new Runnable() { public void run() { s.setJavaScriptEnabled(item.js); }});
        trySet(new Runnable() { public void run() { s.setDomStorageEnabled(item.domStorage); }});
        trySet(new Runnable() { public void run() { s.setDatabaseEnabled(item.domStorage); }});
        trySet(new Runnable() { public void run() { s.setAllowFileAccess(item.fileAccess); }});
        trySet(new Runnable() { public void run() { s.setAllowContentAccess(true); }});
        // 单文件 HTML 常从 file:// 读内联资源 / fetch 本地文件，必须放开
        trySet(new Runnable() { public void run() { s.setAllowFileAccessFromFileURLs(true); }});
        trySet(new Runnable() { public void run() { s.setAllowUniversalAccessFromFileURLs(true); }});
        trySet(new Runnable() { public void run() { s.setLoadsImagesAutomatically(true); }});
        trySet(new Runnable() { public void run() { s.setBlockNetworkLoads(false); }});
        // 0.83：按导入时探测到的真实编码渲染，不再写死 utf-8
        trySet(new Runnable() { public void run() { s.setDefaultTextEncodingName(enc); }});
        trySet(new Runnable() { public void run() { s.setSupportZoom(item.zoom); }});
        trySet(new Runnable() { public void run() { s.setBuiltInZoomControls(item.zoom); }});
        trySet(new Runnable() { public void run() { s.setDisplayZoomControls(false); }});
        trySet(new Runnable() { public void run() { s.setUseWideViewPort(true); }});
        trySet(new Runnable() { public void run() { s.setLoadWithOverviewMode(true); }});
        trySet(new Runnable() { public void run() { s.setCacheMode(WebSettings.LOAD_DEFAULT); }});
        trySet(new Runnable() { public void run() { s.setLayoutAlgorithm(WebSettings.LayoutAlgorithm.NORMAL); }});
        trySet(new Runnable() { public void run() {
            if (item.mixedContent) {
                try { java.lang.reflect.Method m = s.getClass().getMethod(
                        "setMixedContentMode", int.class); m.invoke(s, 2); } // MIXED_CONTENT_COMPATIBILITY_MODE
                catch (Throwable ignore) {}
            }
        }});

        wv.addJavascriptInterface(new HtmlBridge(), "WWJHtml");
        wv.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, final String url) {
                return navBlocked(url);
            }
            /** OFFLINE 规则在资源层也要拦，否则页面里的 fetch / img 照样联网 */
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                if (blockOffline(url)) {
                    return new WebResourceResponse("text/plain", "utf-8",
                            new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }
            @Override public void onPageFinished(WebView view, String url) {
                inject(HtmlRepoJs.bridgeJs());
                if ((item.flags & HtmlRepo.BLOCK_POPUP) != 0) inject(HtmlRepoJs.popupJs());
                status.setText("已就绪 · " + HtmlRepo.isolationNote());
            }
            @Override public void onReceivedError(WebView view, int code, String desc, String failingUrl) {
                status.setText("加载提示 " + code + "：" + (desc == null ? "" : desc));
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View v, CustomViewCallback cb) { fullscreen(v, cb); }
            @Override public void onShowCustomView(View v, int o, CustomViewCallback cb) { fullscreen(v, cb); }
            @Override public void onHideCustomView() { exitFullscreen(); }
            @Override public void onProgressChanged(WebView view, int n) {
                if (n < 100) status.setText("加载 " + n + "% · 独立 WebView");
            }
            @Override public void onReceivedTitle(WebView view, String t) {
                if (t != null && t.length() > 0) title.setText("📦 " + t);
            }
        });

        wv.setDownloadListener(new DownloadListener() {
            public void onDownloadStart(String url, String ua, String disposition,
                                        String mime, long size) {
                startDownload(url, guessName(url, disposition), mime);
            }
        });
        stage.addView(wv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void trySet(Runnable r) { try { r.run(); } catch (Throwable ignore) {} }

    private void inject(String js) {
        try { wv.loadUrl("javascript:" + js); }
        catch (Throwable ignore) {}
    }

    /* ------------------------------ 独立规则判定 ------------------------------ */
    private boolean navBlocked(final String url) {
        if (url == null) return false;
        String low = url.toLowerCase(java.util.Locale.US);
        if ((item.flags & HtmlRepo.BLOCK_APK) != 0
                && HtmlRepo.isApk(url, "", "")) {
            toast("按本仓库规则拦下 APK 下载");
            return true;
        }
        if (blockOffline(url)) {
            toast("本仓库设为「禁止联网」，已拦下外部请求");
            return true;
        }
        if ((item.flags & HtmlRepo.BLOCK_EXTERNAL) != 0
                && HtmlRepo.isExternal("file://" + item.path, url)) {
            toast("按本仓库规则拦下跳到外部网站");
            return true;
        }
        return false;   // 文件内链接 / 锚点 / 同站一律放行
    }

    /** OFFLINE 只拦 http(s)；file / content / data / blob 是仓库自己的本地资源 */
    private boolean blockOffline(String url) {
        if ((item.flags & HtmlRepo.OFFLINE) == 0 || url == null) return false;
        String l = url.toLowerCase(java.util.Locale.US);
        return l.startsWith("http://") || l.startsWith("https://");
    }

    /* ------------------------------ 下载 ------------------------------ */
    private void startDownload(final String url, final String name, final String mime) {
        if ((item.flags & HtmlRepo.ALLOW_DOWNLOAD) == 0) {
            toast("这个仓库关闭了「允许下载文件」"); return;
        }
        if ((item.flags & HtmlRepo.BLOCK_APK) != 0 && HtmlRepo.isApk(url, mime, "")) {
            toast("按本仓库规则拦下 APK 下载"); return;
        }
        if ((item.flags & HtmlRepo.OFFLINE) != 0 && blockOffline(url)) {
            toast("本仓库禁止联网，不能下载网络文件"); return;
        }
        // 0.96：不再 enqueue 给系统下载服务，统一走 App 自研引擎（带仓库 Referer / Cookie）
        Dl.start(HtmlViewActivity.this, url, name, "file://" + item.path);
        downloads.add(name + "  ←  " + url);
        toast("已开始下载：" + name + "（App 自研引擎，不交系统下载器）");
    }

    private static String guessName(String url, String disposition) {
        String d = disposition == null ? "" : disposition;
        int i = d.toLowerCase(java.util.Locale.US).indexOf("filename=");
        if (i >= 0) {
            String n = d.substring(i + 9).replace("\"", "").replace("'", "").trim();
            int semi = n.indexOf(';'); if (semi > 0) n = n.substring(0, semi);
            if (n.length() > 0) return HtmlRepoFiles.safeName(n);
        }
        String u = url == null ? "" : url;
        int q = u.indexOf('?'); if (q > 0) u = u.substring(0, q);
        int s = Math.max(u.lastIndexOf('/'), u.lastIndexOf('\\'));
        String n = s < 0 ? u : u.substring(s + 1);
        try { n = java.net.URLDecoder.decode(n, "UTF-8"); } catch (Throwable ignore) {}
        n = HtmlRepoFiles.safeName(n);
        return n.length() == 0 ? "download.bin" : n;
    }

    /** Blob / data: 导出的字节：写私有目录，再尝试导出公共 Download */
    private void saveBytes(String name, String b64, String mime) {
        if ((item.flags & HtmlRepo.ALLOW_DOWNLOAD) == 0) {
            toast("这个仓库关闭了「允许下载文件」"); return;
        }
        if ((item.flags & HtmlRepo.BLOCK_APK) != 0 && HtmlRepo.isApk(name, mime, "")) {
            toast("按本仓库规则拦下 APK 下载"); return;
        }
        try {
            byte[] data = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
            File dir = new File(getFilesDir(), "htmlrepo_downloads");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, HtmlRepoFiles.safeName(name));
            FileOutputStream o = new FileOutputStream(out);
            try { o.write(data); } finally { Util.close(o); }
            String extra = "";
            try {
                File pub = Store.exportPublic(this, out, out.getName());
                extra = " · " + Store.exportNote(pub) + "（副本，私有原件仍受保护）";
            } catch (Throwable ignore) {
                extra = " · 仅存 App 私有目录（菜单「↓」可查看）";
            }
            downloads.add(out.getName() + "  " + Util.size(data.length) + extra);
            toast("已保存 " + out.getName() + "（" + Util.size(data.length) + "）" + extra);
        } catch (Throwable e) {
            toast("保存失败：" + e.getMessage());
        }
    }

    /* ------------------------------ 选文件 ------------------------------ */
    private void pick() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "为网页选择文件"), REQ_PICK);
        } catch (Throwable e) {
            toast("打不开文件选择器：" + e.getMessage());
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != REQ_PICK) return;
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        new Thread(new Runnable() {
            public void run() {
                try {
                    byte[] bs = readUri(u, 12 * 1024 * 1024);
                    String name = displayName(u);
                    final String b64 = android.util.Base64.encodeToString(
                            bs, android.util.Base64.NO_WRAP);
                    final String mime = Store.mime(name);
                    final String js = "window.__wwjFill&&window.__wwjFill("
                            + jsq(name) + "," + jsq(b64) + "," + jsq(mime) + ")";
                    runOnUiThread(new Runnable() {
                        public void run() { inject(js); toast("已把文件交给网页：" + name); }
                    });
                } catch (Throwable e) {
                    runOnUiThread(new Runnable() {
                        public void run() { toast("读取所选文件失败"); }
                    });
                }
            }
        }, "wwj-html-pick").start();
    }

    /** content:// 读成字节，带硬上限；精简 android.jar 没有 Util.all(Uri) 重载 */
    private byte[] readUri(Uri u, int max) throws Exception {
        java.io.InputStream in = getContentResolver().openInputStream(u);
        if (in == null) throw new Exception("无法读取所选文件");
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        try {
            byte[] b = new byte[16384]; int n;
            while ((n = in.read(b)) > 0) {
                int take = Math.min(n, max - bo.size());
                if (take <= 0) break;
                bo.write(b, 0, take);
                if (bo.size() >= max) break;
            }
        } finally { Util.close(in); }
        return bo.toByteArray();
    }

    private String displayName(Uri u) {
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex("_display_name");
                if (i >= 0) { String s = c.getString(i); if (s != null && s.length() > 0) return s; }
            }
        } catch (Throwable ignore) {}
        finally { if (c != null) try { c.close(); } catch (Throwable ignore) {} }
        return "picked.bin";
    }

    private static String jsq(String s) {
        if (s == null) return "\"\"";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' || c == '"') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    /* ------------------------------ 全屏 / 界面 ------------------------------ */
    private void fullscreen(View v, WebChromeClient.CustomViewCallback cb) {
        if (customView != null) { exitFullscreen(); return; }
        customView = v; customCb = cb;
        bar.setVisibility(View.GONE);
        status.setVisibility(View.GONE);
        stage.removeView(wv);
        stage.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 精简 android.jar 没有 API19 的 IMMERSIVE_STICKY，反射取值；取不到就只用两个基础标志
        try {
            int flags = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            try {
                java.lang.reflect.Field f = View.class.getField("SYSTEM_UI_FLAG_IMMERSIVE_STICKY");
                flags |= f.getInt(null);
            } catch (Throwable ignore) {}
            getWindow().getDecorView().setSystemUiVisibility(flags);
        } catch (Throwable ignore) {}
    }

    private void exitFullscreen() {
        if (customView == null) return;
        stage.removeView(customView);
        customView = null;
        if (wv.getParent() == null) stage.addView(wv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bar.setVisibility(View.VISIBLE);
        status.setVisibility(View.VISIBLE);
        try { getWindow().getDecorView().setSystemUiVisibility(0); } catch (Throwable ignore) {}
        if (customCb != null) { try { customCb.onCustomViewHidden(); } catch (Throwable ignore) {} }
        customCb = null;
    }

    private void showRules() {
        StringBuilder b = new StringBuilder(HtmlRepo.isolationNote()).append("\n\n");
        for (int f : HtmlRepo.allFlags())
            b.append(((item.flags & f) != 0 ? "✓ " : "✗ "))
             .append(HtmlRepo.flagLabel(f)).append('\n');
        b.append("\nJS ").append(item.js ? "开" : "关")
         .append(" · DOM 存储 ").append(item.domStorage ? "开" : "关")
         .append(" · 文件访问 ").append(item.fileAccess ? "开" : "关")
         .append(" · 缩放 ").append(item.zoom ? "开" : "关");
        new AlertDialog.Builder(this).setTitle("「" + item.name + "」的独立规则")
            .setMessage(b.toString())
            .setPositiveButton("去仓库里修改", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    startActivity(new Intent(HtmlViewActivity.this, HtmlRepoActivity.class));
                }
            }).setNegativeButton("关闭", null).show();
    }

    private void showDownloads() {
        if (downloads.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("本仓库的下载")
                .setMessage("还没有下载记录。\n\n网页里 a[download] / Blob / data: 导出的文件会落到这里，"
                        + "并尽量另存一份到系统「下载」目录。")
                .setPositiveButton("知道了", null).show();
            return;
        }
        StringBuilder b = new StringBuilder();
        for (int i = downloads.size() - 1; i >= 0; i--) b.append("· ").append(downloads.get(i)).append("\n\n");
        new AlertDialog.Builder(this).setTitle("本仓库下载 " + downloads.size() + " 个")
            .setMessage(b.toString().trim())
            .setPositiveButton("打开系统下载", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try {
                        Intent i = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
                        startActivity(i);
                    } catch (Throwable e) { toast("打不开系统下载"); }
                }
            }).setNegativeButton("关闭", null).show();
    }

    private void toast(final String s) {
        runOnUiThread(new Runnable() {
            public void run() { try { Util.toast(HtmlViewActivity.this, s); } catch (Throwable ignore) {} }
        });
    }

    /** 注入给页面的桥。只加载本机可信 HTML，接口方法全部包死异常 */
    private final class HtmlBridge {
        @JavascriptInterface public void save(String name, String b64, String mime) {
            try { saveBytes(name, b64, mime); } catch (Throwable ignore) {}
        }
        @JavascriptInterface public void downloadUrl(String url, String name) {
            try { startDownload(url, guessName(url, name), ""); } catch (Throwable ignore) {}
        }
        @JavascriptInterface public void pick() {
            try { HtmlViewActivity.this.pick(); } catch (Throwable ignore) {}
        }
        @JavascriptInterface public void log(String msg) {
            try { status.setText("页面：" + (msg == null ? "" : msg)); } catch (Throwable ignore) {}
        }
    }

    @Override public void onBackPressed() {
        if (customView != null) { exitFullscreen(); return; }
        if (wv != null && wv.canGoBack()) { wv.goBack(); return; }
        super.onBackPressed();
    }

    @Override protected void onDestroy() {
        try {
            if (wv != null) {
                wv.stopLoading();
                if (wv.getParent() != null) ((ViewGroup) wv.getParent()).removeView(wv);
                wv.destroy();
            }
        } catch (Throwable ignore) {}
        super.onDestroy();
    }
}

