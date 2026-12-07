
package com.wanweiju.browser;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.126：用**真正的浏览器内核**跑本地 HTML，并给一条可自证的 JS 自检闭环。
 *
 * 真因（0.126 修）：本地 .html 在 ViewerActivity「预览」里走的是自研
 * WwkViewRenderer（把 HTML 解析成 Android 原生 View 树），而且
 * HtmlPreview.preStrip() 明确把 &lt;script&gt; 整段剥掉 —— 页面 JS 一行不执行，
 * inflate 出来的按钮也没绑网页 onclick，表现就是「压根点不动任何按钮」。
 *
 * 这里换真 WebView：JS / DOM 存储 / 本地文件访问全开，loadUrl(file://...) 加载
 * **整份原文件**（不再只读前 160 KB、不再剥 script），按钮事件照常生效。
 *
 * 诊断闭环：
 *   · 注入 window.onerror + console.error 钩子，把 JS 异常原文 / 行号回传 native 显示；
 *   · 「🔍 JS 自检」生成一份内置页面，三种绑定方式（addEventListener / onclick /
 *     setTimeout）各点一次，再故意抛一个错验证错误捕获 —— 用户点一下就能分清
 *     「JS 根本没跑」还是「页面自己写错了」。
 *
 * 0.128：补 WebChromeClient（alert / confirm 不再把 JS 卡死）、console 回传，
 * 并在就绪提示里点出「脚本放 <head> 导致 getElementById 为 null」这个最常见的
 * 「按钮点了跟没点一样」。
 *
 * 如实边界：不等于远程网页框架能在离线环境跑起来；ROM 的 WebView 版本决定 ES 支持度；
 * 不接管 blob / data: 下载、不注入主浏览器的翻译 / 广告脚本；错误钩子装在
 * onPageStarted，极早执行的脚本错误可能漏捕，会如实说明。
 */
public class HtmlRuntimeActivity extends Activity {

    public static final String EXTRA_PATH = "htmlPath";
    public static final String EXTRA_SELFTEST = "htmlSelfTest";
    private static final int MAX_LOGS = 60;

    private WebView wv;
    private TextView status, errText;
    private View errBox;
    private final List<String> logs = new ArrayList<String>();
    private String path;
    private boolean selfTest;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        path = getIntent().getStringExtra(EXTRA_PATH);
        selfTest = getIntent().getBooleanExtra(EXTRA_SELFTEST, false);
        OpLog.add(selfTest ? "打开了 JS 自检" : "打开了 真内核运行 HTML");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);
        int p = Util.dp(this, 10);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Util.CARD);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(p, Util.dp(this, 6), p, Util.dp(this, 6));
        TextView h = Util.tv(this, selfTest ? "🧪 JS 自检 · 真内核" : "▶ 运行 HTML · JS 全开", 12, Util.TEXT);
        h.setSingleLine(true);
        bar.addView(h, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(tiny("↻ 刷新", new View.OnClickListener() {
            public void onClick(View v) { wv.reload(); }
        }));
        bar.addView(tiny("🔍 自检", new View.OnClickListener() {
            public void onClick(View v) { loadSelfTest(); }
        }));
        bar.addView(tiny("📋 复制", new View.OnClickListener() {
            public void onClick(View v) { copyLogs(); }
        }));
        bar.addView(tiny("✕", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        }));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        status = Util.tv(this, "状态：正在装载浏览器内核…", 10, Util.SUB);
        status.setPadding(p, Util.dp(this, 4), p, Util.dp(this, 4));
        root.addView(status);

        errText = Util.tv(this, "", 10, Util.TEXT);
        errText.setTextIsSelectable(true);
        errText.setPadding(p, p, p, p);
        ScrollView esv = new ScrollView(this);
        esv.addView(errText);
        errBox = esv;
        errBox.setVisibility(View.GONE);
        root.addView(errBox, new LinearLayout.LayoutParams(-1, Util.dp(this, 120)));

        wv = new WebView(this);
        configure(wv);
        root.addView(wv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        if (selfTest || path == null || !new File(path).exists()) loadSelfTest();
        else wv.loadUrl(Uri.fromFile(new File(path)).toString());
    }

    private Button tiny(String s, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(11);
        b.setTextColor(Util.ACCENT); b.setBackgroundColor(0x00000000);
        b.setMinWidth(Util.dp(this, 34)); b.setMinimumWidth(0);
        b.setPadding(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        b.setOnClickListener(c);
        return b;
    }

    /** 真内核：JS / DOM / 本地文件 / 新窗口逐条放开，某个 ROM 缺 setter 不影响其余。 */
    private void configure(WebView v) {
        final WebSettings s = v.getSettings();
        trySet(new Runnable() { public void run() { s.setJavaScriptEnabled(true); }});
        trySet(new Runnable() { public void run() { s.setDomStorageEnabled(true); }});
        trySet(new Runnable() { public void run() { s.setDatabaseEnabled(true); }});
        trySet(new Runnable() { public void run() { s.setAllowFileAccess(true); }});
        trySet(new Runnable() { public void run() { s.setAllowContentAccess(true); }});
        trySet(new Runnable() { public void run() { s.setAllowFileAccessFromFileURLs(true); }});
        trySet(new Runnable() { public void run() { s.setAllowUniversalAccessFromFileURLs(true); }});
        trySet(new Runnable() { public void run() { s.setJavaScriptCanOpenWindowsAutomatically(true); }});
        trySet(new Runnable() { public void run() { s.setSupportMultipleWindows(false); }});
        trySet(new Runnable() { public void run() { s.setLoadsImagesAutomatically(true); }});
        trySet(new Runnable() { public void run() { s.setBlockNetworkLoads(false); }});
        trySet(new Runnable() { public void run() { s.setDefaultTextEncodingName("utf-8"); }});
        trySet(new Runnable() { public void run() { s.setUseWideViewPort(true); }});
        trySet(new Runnable() { public void run() { s.setLoadWithOverviewMode(true); }});
        trySet(new Runnable() { public void run() { s.setCacheMode(WebSettings.LOAD_DEFAULT); }});
        trySet(new Runnable() { public void run() { s.setSupportZoom(true); }});
        trySet(new Runnable() { public void run() { s.setBuiltInZoomControls(true); }});
        trySet(new Runnable() { public void run() { s.setDisplayZoomControls(false); }});
        try { v.addJavascriptInterface(new Diag(), "WWJDiag"); } catch (Throwable ignore) {}
        // 0.128：没有 WebChromeClient，页面里的 alert / confirm 在部分 ROM 上默认不处理，
        // JS 卡在那一行不再往下走，看起来就是「按钮点一下没反应」。
        try { v.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override public boolean onJsAlert(WebView vv, String u, String msg,
                                               final android.webkit.JsResult r) {
                new android.app.AlertDialog.Builder(HtmlRuntimeActivity.this)
                    .setTitle("网页提示").setMessage(msg)
                    .setPositiveButton("确定", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int i) { r.confirm(); }})
                    .setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
                        public void onCancel(android.content.DialogInterface d) { r.cancel(); }}).show();
                return true;
            }
            @Override public boolean onJsConfirm(WebView vv, String u, String msg,
                                                 final android.webkit.JsResult r) {
                new android.app.AlertDialog.Builder(HtmlRuntimeActivity.this)
                    .setTitle("网页确认").setMessage(msg)
                    .setPositiveButton("确定", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int i) { r.confirm(); }})
                    .setNegativeButton("取消", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int i) { r.cancel(); }})
                    .setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
                        public void onCancel(android.content.DialogInterface d) { r.cancel(); }}).show();
                return true;
            }
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage cm) {
                // 0.133：按 console 消息级别分级，error/warning 用对应前缀，着色与统计统一
                android.webkit.ConsoleMessage.MessageLevel lv = cm.messageLevel();
                String tag = "[info]";
                if (lv == android.webkit.ConsoleMessage.MessageLevel.ERROR) tag = "[error]";
                else if (lv == android.webkit.ConsoleMessage.MessageLevel.WARNING) tag = "[warn]";
                final String m = tag + "console：" + cm.message()
                        + (cm.lineNumber() > 0 ? " @ 第" + cm.lineNumber() + "行" : "");
                runOnUiThread(new Runnable() { public void run() { push(m); }});
                return true;
            }
        }); } catch (Throwable ignore) {}
        v.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap fav) {
                // 只依赖 window，不依赖 document，尽量早装上，能抓到加载期的脚本异常
                inject(view, hookJs());
            }
            @Override public void onPageFinished(WebView view, String url) {
                inject(view, hookJs());   // 幂等；换页 / 刷新后重新挂
                note("页面已就绪 · JS 全开 · 按钮事件由网页自己接管；"
                   + "点不动先看下方错误清单（常见：脚本放 <head> 里 getElementById 拿到 null）");
            }
            @Override public void onReceivedError(WebView view, int code, String desc, String failingUrl) {
                note("加载提示 " + code + "：" + (desc == null ? "" : desc));
                push("加载错误 " + code + "：" + desc + " " + failingUrl);
            }
        });
    }

    private static void trySet(Runnable r) { try { r.run(); } catch (Throwable ignore) {} }

    /** 与 MainActivity.injectJs 同款：优先 evaluateJavascript，旧 ROM 降级 loadUrl。 */
    private void inject(final WebView v, final String js) {
        final String script = js.startsWith("javascript:") ? js.substring("javascript:".length()) : js;
        try {
            v.post(new Runnable() { public void run() {
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 19) {
                        java.lang.reflect.Method m = v.getClass().getMethod(
                                "evaluateJavascript", String.class, android.webkit.ValueCallback.class);
                        m.invoke(v, script, null);
                    } else v.loadUrl("javascript:" + script);
                } catch (Throwable e) {
                    try { v.loadUrl("javascript:" + script); } catch (Throwable ignore) {}
                }
            }});
        } catch (Throwable ignore) {}
    }

    /**
     * 错误钩子（0.133 增强）：window.onerror + console.error + Promise 未捕获 +
     * 资源加载失败 + HTML 结构自检 → WWJDiag.report 回传 native。
     *
     * 每条消息带一个分级前缀（[error] / [warn] / [info] / [html]），
     * native 侧据此用语义色显示，用户一眼分清「致命 / 提醒 / 正常」。
     * 整段是 IIFE，所有可能缺的对象都 try 包住；幂等装载（window.__wwjDiag 去重）。
     */
    public static String hookJs() {
        return "(function(){try{"
             + "if(window.__wwjDiag)return;window.__wwjDiag=1;"
             + "function send(tag,s){try{WWJDiag.report(tag+s);}catch(x){}};"
             + "function clip(s){s=String(s);return s.length>400?s.slice(0,400)+'…':s;};"
             /* 1) 运行期 JS 异常 */
             + "window.onerror=function(m,u,l,c,e){"
             + "send('[error]','JS 错误：'+clip(m)+(l?' @ 第'+l+'行'+(c?' 第'+c+'列':''):'')"
             + "+(e&&e.stack?'\\n'+clip(e.stack):''));return false;};"
             /* 2) Promise 未捕获拒绝（window.onerror 抓不到，必须单列） */
             + "window.addEventListener('unhandledrejection',function(ev){"
             + "var r=ev&&ev.reason;var m=r&&r.message?r.message:String(r);"
             + "send('[error]','未捕获的 Promise 拒绝：'+clip(m)"
             + "+(r&&r.stack?'\\n'+clip(r.stack):''));});"
             /* 3) console.error / console.warn 都回传 */
             + "var ce=console.error,cw=console.warn;console.error=function(){"
             + "send('[error]','console.error：'+clip(Array.prototype.join.call(arguments,' ')));"
             + "try{return ce.apply(console,arguments);}catch(y){}};"
             + "console.warn=function(){"
             + "send('[warn]','console.warn：'+clip(Array.prototype.join.call(arguments,' ')));"
             + "try{return cw.apply(console,arguments);}catch(y){}};"
             /* 4) 资源加载失败：img / script / link / iframe，捕获阶段才能拿到 */
             + "window.addEventListener('error',function(ev){"
             + "var t=ev&&ev.target;if(!t||t===window)return;"
             + "var tag=(t.tagName||'ELEMENT').toLowerCase();"
             + "var src=t.src||t.href||'';"
             + "send('[warn]','资源加载失败：<'+tag+'> '+clip(src));"
             + "},true);"
             /* 5) HTML 结构自检：页面就绪后延时检查，抓「白屏 / 空 body / 脚本节点缺失」 */
             + "function htmlCheck(){try{"
             + "var b=document.body;if(!b){send('[html]','HTML 错误：没有 <body> 节点');return;}"
             + "var txt=(b.innerText||b.textContent||'').trim();"
             + "if(!txt&&!b.querySelector('img,canvas,video,svg'))"
             + "send('[html]','HTML 错误：页面正文为空（疑似白屏 / 脚本没渲染）');"
             + "var bad=b.querySelectorAll('img[src=\"\"],script[src=\"\"]');"
             + "if(bad.length)send('[html]','HTML 错误：'+bad.length+' 个标签 src 为空');"
             + "var scripts=document.scripts||[];"
             + "if(scripts.length)"
             + "send('[info]','页面含 '+scripts.length+' 段脚本，'+document.querySelectorAll('*').length+' 个节点');"
             + "}catch(x){send('[html]','HTML 自检异常：'+clip(x));}};"
             + "if(document.readyState==='complete')setTimeout(htmlCheck,300);"
             + "else window.addEventListener('load',function(){setTimeout(htmlCheck,300);});"
             + "send('[info]','错误钩子已装载（JS/Promise/资源/HTML 四类）');"
             + "}catch(e){send('[error]','钩子装载失败：'+clip(e));}})();";
    }

    /** 内置自检页：三种事件绑定 + 故意抛错，点一下就知道 JS 到底跑没跑。 */
    public static String selfTestHtml() { return selfTestHtml(Theme.isDark()); }

    /** 把 ARGB 整数转成 CSS #RRGGBB（忽略 alpha，HTML 侧只取可见色） */
    private static String hex(int argb) {
        return String.format("#%06X", 0xFFFFFF & argb);
    }

    /** 0.133：按深色模式生成自检页，深色底上文字/按钮全部可读，不再刺眼 */
    public static String selfTestHtml(boolean dark) {
        // 配色取自当前主题字段，保证与 App 其它界面一致
        String bg    = hex(Util.BG),    fg    = hex(Util.TEXT);
        String card  = hex(Util.CARD),  accent= hex(Util.ACCENT);
        String sub   = hex(Util.SUB),   warnBg= hex(Util.mix(Util.CARD, Util.WARN, 0.12f));
        String subColor = dark ? hex(Util.mix(Util.SUB, 0xFFFFFFFF, 0.18f)) : sub;
        return "<!DOCTYPE html><html><head><meta charset='utf-8'>"
             + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
             + "<title>JS 自检</title><style>"
             + "body{font-family:sans-serif;padding:14px;background:" + bg + ";color:" + fg + "}"
             + "button{display:block;width:100%;margin:8px 0;padding:12px;font-size:15px;"
             + "border:1px solid " + accent + ";border-radius:8px;background:" + card + ";color:" + accent + "}"
             + "#v{padding:10px;background:" + warnBg + ";border-radius:6px;color:" + fg + "}"
             + "#n{font-size:18px;color:" + accent + "}"
             + ".hint{font-size:12px;color:" + subColor + "}</style></head><body>"
             + "<h3>🧪 JS 自检 · 按钮点得动吗</h3>"
             + "<p id='v'>⏳ 这行一直不变 = JS 没执行</p>"
             + "<button id='a'>A · addEventListener</button>"
             + "<button id='b' onclick=\"hit('onclick')\">B · onclick 属性</button>"
             + "<button id='c'>C · setTimeout（异步）</button>"
             + "<button id='e'>D · 故意报错（验错误捕获）</button>"
             + "<p id='n'>点击 0 次</p>"
             + "<p class='hint'>四个按钮都应有反应；点 D 后下方应出现一条 JS 错误。 "
             + "任意一条没出现，就把「📋 复制」的内容发回来看。</p>"
             + "<script>"
             + "var n=0;"
             + "function hit(k){n=n+1;document.getElementById('n').textContent='点击 '+n+' 次（'+k+'）';"
             + "try{WWJDiag.report('按钮生效：'+k+' / 累计 '+n);}catch(x){}}"
             + "document.getElementById('v').textContent='✅ JS 已执行（本行由脚本写入）';"
             + "document.getElementById('a').addEventListener('click',function(){hit('addEventListener');});"
             + "document.getElementById('c').addEventListener('click',function(){"
             + "setTimeout(function(){hit('setTimeout');},300);});"
             + "document.getElementById('e').addEventListener('click',function(){"
             + "throw new Error('自检故意抛错，用来验证错误捕获');});"
             + "try{WWJDiag.report('自检页 JS 启动成功');}catch(x){}"
             + "</script></body></html>";
    }

    private void loadSelfTest() {
        try {
            File dir = new File(getFilesDir(), "diag");
            if (!dir.exists() && !dir.mkdirs()) throw new Exception("建不了 diag 目录");
            File f = new File(dir, "js_selftest.html");
            FileOutputStream o = new FileOutputStream(f);
            try { o.write(selfTestHtml().getBytes("UTF-8")); } finally { o.close(); }
            path = f.getAbsolutePath();
            selfTest = true;
            logs.clear();
            renderLogs();
            note("自检页：点 A / B / C / D 四个按钮，看下方计数与错误清单");
            wv.loadUrl(Uri.fromFile(f).toString());
        } catch (Throwable e) {
            note("自检页生成失败：" + (e.getMessage() == null ? e.toString() : e.getMessage()));
        }
    }

    private void note(String s) {
        try { status.setText("状态：" + s); } catch (Throwable ignore) {}
    }

    private void push(String s) {
        logs.add(s);
        while (logs.size() > MAX_LOGS) logs.remove(0);
        renderLogs();
    }

    private void renderLogs() {
        try {
            if (logs.isEmpty()) { errBox.setVisibility(View.GONE); return; }
            int errors = 0, warns = 0;
            for (String s : logs) {
                if (s.startsWith("[error]") || s.startsWith("[html]")) errors++;
                else if (s.startsWith("[warn]")) warns++;
            }
            StringBuilder b = new StringBuilder("JS / HTML 诊断：");
            b.append(errors > 0 ? errors + " 个错误" : "无错误");
            if (warns > 0) b.append(" · ").append(warns).append(" 条提醒");
            b.append("（共 ").append(logs.size()).append(" 条）\n");
            for (int i = logs.size() - 1; i >= 0; i--) {
                String s = logs.get(i);
                String mark = "· ";
                if (s.startsWith("[error]")) mark = "✕ ";
                else if (s.startsWith("[html]")) mark = "◈ ";
                else if (s.startsWith("[warn]")) mark = "⚠ ";
                else if (s.startsWith("[info]")) mark = "ℹ ";
                b.append(mark).append(stripTag(s)).append('\n');
            }
            errText.setText(b.toString().trim());
            // 有错误用语义红，仅提醒用橙，全正常用正文色
            errText.setTextColor(errors > 0 ? Util.ERR : warns > 0 ? Util.WARN : Util.TEXT);
            errBox.setVisibility(View.VISIBLE);
            // 诊断框底色：浅色用暖白提醒色，深色用比卡片略深的底，文字用对应语义色
            errBox.setBackgroundColor(Util.mix(Util.CARD, errors > 0 ? Util.ERR : Util.WARN,
                    Theme.isDark() ? 0.14f : 0.07f));
        } catch (Throwable ignore) {}
    }

    /** 去掉分级前缀用于显示（前缀只用于内部判定与着色） */
    private static String stripTag(String s) {
        if (s == null) return "";
        if (s.startsWith("[error]") || s.startsWith("[warn]")
                || s.startsWith("[info]") || s.startsWith("[html]"))
            return s.substring(s.indexOf(']') + 1).trim();
        return s;
    }

    private void copyLogs() {
        try {
            StringBuilder b = new StringBuilder();
            for (String s : logs) b.append(s).append('\n');
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("JS 诊断", b.toString()));
            Util.toast(this, logs.isEmpty() ? "还没有日志" : "已复制 " + logs.size() + " 条");
        } catch (Throwable e) { Util.toast(this, "复制失败：" + e.getMessage()); }
    }

    private final class Diag {
        @JavascriptInterface public void report(String msg) {
            final String s = msg == null ? "" : msg;
            runOnUiThread(new Runnable() { public void run() {
                push(s);
                if (s.startsWith("[error]") || s.startsWith("[html]"))
                    note("捕获到页面错误，见下方清单");
                else if (s.startsWith("[warn]"))
                    note("有资源加载提醒，见下方清单");
                else note(stripTag(s));
            }});
        }
    }

    @Override protected void onDestroy() {
        try {
            if (wv != null) {
                wv.stopLoading();
                if (wv.getParent() != null) ((android.view.ViewGroup) wv.getParent()).removeView(wv);
                wv.destroy();
            }
        } catch (Throwable ignore) {}
        super.onDestroy();
    }
}

