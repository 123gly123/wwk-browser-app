
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public class ViewerActivity extends Activity {
    private File f;
    private String kind, sub, article;
    private FrameLayout stage;
    private TextView head;
    private LinearLayout tools;
    private boolean sourceMode = false;
    /* 0.140：ZIP→TXT 完整正文（分页看全文，所有页拼回来就是未截断的 TXT） */
    private ZipToTxt.Result zipTxt;
    private int zipTxtPage = 0;
    private View contentRoot, headBox, toolsBox;
    /* 0.54：音频改用 MediaPlayer 直播，离开页面必须释放，不能后台继续响 */
    private MediaPlayer audioMp;
    private final Handler uiH = new Handler();
    private Runnable audioTick;
    private boolean videoFull = false;
    private View videoTip, videoRow, videoRow2, videoExit;
    private FrameLayout videoFrame;
    private VideoView videoView;
    private int videoNormalH;
    /* 0.55：HTML 预览全部走后台；代次用于丢弃迟到的旧任务，防连点堆积 */
    private volatile int renderGen = 0;
    /* 0.126：markup 默认走真 WebView，离开预览时销毁，避免 WebView 泄漏 */
    private WebView htmlWv;
    /* 0.125：从代码搜索点进来时，把命中词标黄并滚到第一处 */
    private String highlight;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String p = getIntent().getStringExtra("path");
        if (p == null || !new File(p).exists()) { finish(); return; }
        f = new File(p);
        highlight = getIntent().getStringExtra(CodeSearchActivity.EXTRA_HIGHLIGHT);
        refreshKind();
        article = "";
        buildUi();
        // 0.52：图片 / 视频 / 音频一打开就直接看图 / 播放，不再先甩一屏字符串让人自己找「预览」
        if (Fmt.mediaKind(f).length() > 0 || getIntent().getBooleanExtra("media", false)) {
            sourceMode = false;
            showPreview();
        } else if (ApkGuard.isApkSub(sub)) {
            // 0.129：APK 默认进「安装包信息」页，不进可抽取字节的容器页、也不进 HEX。
            // 看二进制 ≠ 反编译，但旧版那条「按名抽 classes.dex → 转 HEX → 可复制」
            // 确实方便把字节码带走，这里收掉。
            showApkInfo();
        } else if (kind.equals("RAR 压缩包")) {
            // 0.104：RAR 直接进容器条目清单，不再被当二进制 HEX（旧版「RAR 打不开」就是这个）
            showEntries();
        } else if (Fmt.isZip(kind)) {
            // 0.140：ZIP 不用再解压、不用先点导入 —— 打开就直接看 ZIP→TXT 完整正文
            // （目录清单在最开头、可切带/不带目录、每段标第几段 + 代码名字、分页不截断）
            showZipTxt();
        } else showArticle();
        // 0.121：「打开文件」与「新建文件」带 autoEdit 进来，直接弹编辑器，
        // 不必再在预览页里找一次「编辑 / 保存」按钮
        if (getIntent().getBooleanExtra("autoEdit", false))
            new android.os.Handler().post(new Runnable() { public void run() {
                try { editDialog(); } catch (Throwable ignore) {}
            }});
    }

    private void refreshKind() {
        kind = Fmt.kind(f);
        sub = Fmt.isZip(kind) ? Fmt.zipSubtype(f) : kind;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);
        int p = Util.dp(this, 10);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(Util.CARD);
        top.setPadding(p, p, p, p);
        head = Util.tv(this, "", 12, Util.TEXT);
        head.setTextIsSelectable(true);
        top.addView(head);
        updateHead();
        headBox = top;
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setPadding(p, Util.dp(this, 6), p, Util.dp(this, 6));
        final String extTool = Util.ext(f.getName()).toLowerCase(java.util.Locale.US);
        final boolean markupTool = Fmt.isHtmlContent(f)
                || extTool.equals("html") || extTool.equals("htm") || extTool.equals("xhtml")
                || extTool.equals("js") || extTool.equals("css") || extTool.equals("json")
                || extTool.equals("svg") || extTool.equals("xml") || extTool.equals("mhtml");
        final boolean apkMode = ApkGuard.isApkSub(sub);
        if (apkMode) {
            // 0.129：APK 只留「看结构 / 装 / 导出」三条，不把任何会把字节摊开的按钮挂出来
            addTool("📦 安装包信息", new View.OnClickListener() { public void onClick(View v) { showApkInfo(); } });
            addTool("📋 条目清单（只名字与大小）", new View.OnClickListener() {
                public void onClick(View v) { showApkListing(); } });
            addTool("⬇ 安装 / 系统打开", new View.OnClickListener() {
                public void onClick(View v) { Store.systemOpen(ViewerActivity.this, f); } });
            addTool("💾 存到公共下载（导出安装包本身）", new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        File o = Store.exportPublic(ViewerActivity.this, f, f.getName());
                        Util.toast(ViewerActivity.this, Store.exportNote(o)
                                + " · 导出的是公开分发的安装包本身，不是反编译结果");
                    } catch (Exception e) { Util.toast(ViewerActivity.this, "另存失败：" + e.getMessage()); }
                }});
            if (Prefs.apkHexDebug(this)) {
                addTool("🔧 HEX（调试 · 不吐 dex）", new View.OnClickListener() {
                    public void onClick(View v) { showHex(); } });
                addTool("🔧 按名抽取（调试）", new View.OnClickListener() {
                    public void onClick(View v) { showEntries(); } });
            }
        } else {
        // 0.130：这整段只属「非 APK」。0.129 把 markupTool 留在 if(apkMode) 之前，
        // 结果把 APK 改名成 .html / .xml 就能绕过收敛挂上「运行 JS」——挪进来堵掉。
        // TXT / 图片 / 视频 / 普通 ZIP / HTML 全部照旧，见 ApkGuard.nonApkTools()。
        if (markupTool) {
            addTool("▶ 运行 JS（真内核 · 带错误清单）", new View.OnClickListener() {
                public void onClick(View v) {
                    android.content.Intent i = new android.content.Intent(
                            ViewerActivity.this, HtmlRuntimeActivity.class);
                    i.putExtra(HtmlRuntimeActivity.EXTRA_PATH, f.getAbsolutePath());
                    startActivity(i);
                }});
            addTool("🔍 JS 自检（按钮点不点得动）", new View.OnClickListener() {
                public void onClick(View v) {
                    android.content.Intent i = new android.content.Intent(
                            ViewerActivity.this, HtmlRuntimeActivity.class);
                    i.putExtra(HtmlRuntimeActivity.EXTRA_SELFTEST, true);
                    startActivity(i);
                }});
        }
        // 0.132：打开 canvas 游戏 HTML 直接给全屏运行按钮，不用绕「保存 → 找运行 JS」
        if (GameDetect.isCanvasGameFile(f)) {
            addTool("🎮 全屏运行游戏（真内核 · 不注入翻译）", new View.OnClickListener() {
                public void onClick(View v) {
                    android.content.Intent gi = new android.content.Intent(
                            ViewerActivity.this, GameActivity.class);
                    gi.putExtra(GameActivity.EXTRA_HTML, f.getAbsolutePath());
                    startActivity(gi);
                }});
        }
        if (Fmt.isZip(kind)) {
            // 0.140：ZIP 转 TXT 三件套 —— 重看全文 / 切带不带目录 / 存成一份 TXT
            addTool("📄 ZIP 转 TXT（完整）", new View.OnClickListener() {
                public void onClick(View v) { showZipTxt(); } });
            addTool("🔀 带目录 / 不带目录", new View.OnClickListener() {
                public void onClick(View v) {
                    boolean now = Prefs.rawBool(ViewerActivity.this, "zipTxtWithPaths", true);
                    Prefs.setRawBool(ViewerActivity.this, "zipTxtWithPaths", !now);
                    Util.toast(ViewerActivity.this, "已切成「" + (!now ? "带目录" : "不带目录") + "」，重新转换");
                    showZipTxt();
                }});
            addTool("💾 存成 TXT", new View.OnClickListener() {
                public void onClick(View v) { saveZipTxt(); } });
        }
        addTool("文章内容", new View.OnClickListener() { public void onClick(View v) { showArticle(); } });
        // 0.125：贴一段代码/文本搜 + 查语法，带当前文件路径
        addTool("🔍 贴代码搜 + 查语法", new View.OnClickListener() { public void onClick(View v) {
            android.content.Intent i = new android.content.Intent(ViewerActivity.this, CodeSearchActivity.class);
            i.putExtra(CodeSearchActivity.EXTRA_PATH, f.getAbsolutePath());
            startActivity(i);
        }});
        // 0.51 ⑯：统计字数 / 缩放 / 全屏沉浸式阅读
        addTool("📖 全屏阅读", new View.OnClickListener() {
            public void onClick(View v) { ReaderActivity.open(ViewerActivity.this, f.getName(), loadText()); }
        });
        // 0.51 ⑲：进了阅读页就直接是百分之模式，点字 / 句 / 段都给占比
        addTool("％ 百分之模式", new View.OnClickListener() {
            public void onClick(View v) { ReaderActivity.openPercent(ViewerActivity.this, f.getName(), loadText()); }
        });
        final String mk = Fmt.mediaKind(f);
        if (mk.length() > 0) addTool(mk.equals("image") ? "🖼 看图" : (mk.equals("video") ? "▶ 播放" : "♫ 听音频"),
                new View.OnClickListener() {
                    public void onClick(View v) { sourceMode = false; showPreview(); }
                });
        addTool("预览", new View.OnClickListener() { public void onClick(View v) { sourceMode = false; showPreview(); } });
        addTool("源码", new View.OnClickListener() { public void onClick(View v) { sourceMode = true; showPreview(); } });
        addTool("HEX", new View.OnClickListener() { public void onClick(View v) { showHex(); } });
        addTool("容器条目", new View.OnClickListener() { public void onClick(View v) { showEntries(); } });
        addTool("编辑 / 保存", new View.OnClickListener() { public void onClick(View v) { editDialog(); } });
        addTool("翻译", new View.OnClickListener() { public void onClick(View v) { showTranslate(); } });
        addTool("词典", new View.OnClickListener() { public void onClick(View v) { showDict(); } });
        addTool("改名/改后缀", new View.OnClickListener() { public void onClick(View v) { renameDlg(); } });
        addTool("系统打开", new View.OnClickListener() { public void onClick(View v) { Store.systemOpen(ViewerActivity.this, f); } });
        addTool("存到公共下载", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    File o = Store.exportPublic(ViewerActivity.this, f, f.getName());
                    Util.toast(ViewerActivity.this, Store.exportNote(o)
                            + "（副本；私有原件仍受保护，保护只挡第三方改写）");
                } catch (Exception e) { Util.toast(ViewerActivity.this, "另存失败：" + e.getMessage()); }
            }
        });
        addTool("下载此文件", new View.OnClickListener() { public void onClick(View v) { downloadDlg(); } });
        }   // end if (!apkMode)
        hs.addView(tools);
        toolsBox = hs;
        root.addView(hs, new LinearLayout.LayoutParams(-1, -2));

        stage = new FrameLayout(this);
        stage.setBackgroundColor(Util.CARD);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        contentRoot = root;
        setContentView(root);
    }

    /** 0.54：切到别的页 / 退出时释放音频，避免后台还在响 */
    private void releaseAudio() {
        if (audioTick != null) { uiH.removeCallbacks(audioTick); audioTick = null; }
        if (audioMp != null) {
            try { if (audioMp.isPlaying()) audioMp.stop(); } catch (Throwable ignore) {}
            try { audioMp.release(); } catch (Throwable ignore) {}
            audioMp = null;
        }
    }
    @Override protected void onStop() {
        renderGen++;   // 0.55：离开页面后后台解析结果一律不贴回，避免迟到的回调操作已销毁的 View
        releaseAudio(); super.onStop();
    }
    @Override protected void onDestroy() {
        renderGen++; releaseAudio();
        if (htmlWv != null) {
            try { htmlWv.stopLoading(); htmlWv.destroy(); } catch (Throwable ignore) {}
            htmlWv = null;
        }
        super.onDestroy();
    }
    @Override public void onBackPressed() {
        if (videoFull) { exitVideoFull(); return; }
        super.onBackPressed();
    }

    private void hideBars() {
        try {
            View d = getWindow().getDecorView();
            int fl = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LOW_PROFILE;
            if (Build.VERSION.SDK_INT >= 19)
                fl |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | 0x1000; // IMMERSIVE_STICKY
            d.setSystemUiVisibility(fl);
        } catch (Throwable ignore) {}
    }
    private void showBars() {
        try { getWindow().getDecorView().setSystemUiVisibility(0); }
        catch (Throwable ignore) {}
    }

    private String loadText() {
        String s = Fmt.content(f, kind);
        if (s == null || s.length() == 0) s = Util.decode(Util.all(f, HtmlPreview.READ_LIMIT));
        s = HtmlPreview.cap(s, HtmlPreview.TEXT_LIMIT);
        if (Fmt.isBinary(kind))
            Util.toast(this, "二进制文件只显示可打印字符串，统计的不是正文全文");
        return s;
    }

    private void updateHead() {
        int mode = Fmt.editMode(f, kind);
        String editable = mode == 0 ? "不可编辑（APK / 图片 / 视频 / 音频）"
                : mode == 1 ? "可编辑：文本" : mode == 2 ? "可编辑：HEX 字节" : "可编辑：容器条目";
        head.setText(f.getName() + "\n" + Util.size(f.length())
                + "   ·   声明后缀 ." + Util.ext(f.getName())
                + "   ·   实际格式：" + sub
                + "\n识别按内容魔数，不认后缀   ·   " + editable
                + "\n预览内核：" + Kernel.label(Prefs.kernel(this))
                + (Prefs.protectFiles(this) ? "   ·   只读保护已开启（只挡第三方，自己仍可另存副本）" : ""));
    }

    private void addTool(String t, View.OnClickListener c) {
        Button b = Util.ghost(this, t);
        b.setTextSize(12);
        b.setPadding(Util.dp(this, 10), 0, Util.dp(this, 10), 0);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, Util.dp(this, 34));
        l.rightMargin = Util.dp(this, 6);
        b.setLayoutParams(l);
        b.setOnClickListener(c);
        tools.addView(b);
    }

    private void clear() {
        releaseAudio();
        if (htmlWv != null) {
            try { htmlWv.stopLoading(); htmlWv.destroy(); } catch (Throwable ignore) {}
            htmlWv = null;
        }
        if (videoFull) {
            videoFull = false;
            if (headBox != null) headBox.setVisibility(View.VISIBLE);
            if (toolsBox != null) toolsBox.setVisibility(View.VISIBLE);
            showBars();
        }
        // 0.128：清舞台时真正销毁上一轮真内核，别让旧 WebView 还挂在内存里跑 JS / 吃触摸
        if (htmlWv != null) {
            try { htmlWv.stopLoading(); htmlWv.destroy(); } catch (Throwable ignore) {}
            htmlWv = null;
        }
        stage.removeAllViews();
    }
    private void fill(View v) { clear(); stage.addView(v, new FrameLayout.LayoutParams(-1, -1)); }

    /** 0.55：任何塞进 TextView 的字符串都过硬上限，超大文本关掉可选中（它极贵） */
    private void text(String s, boolean mono) {
        final String capped = HtmlPreview.cap(s, HtmlPreview.TEXT_LIMIT);
        boolean cut = s != null && s.length() > HtmlPreview.TEXT_LIMIT;
        final TextView t = Util.tv(this, capped, 13, Util.TEXT);
        if (mono) t.setTypeface(Typeface.MONOSPACE);
        if (!cut) t.setTextIsSelectable(true);
        int p = Util.dp(this, 12);
        t.setPadding(p, p, p, p);
        final ScrollView sv = new ScrollView(this);
        sv.addView(t);
        fill(sv);
        // 0.125：命中词标黄 + 滚到第一处；不截断时才有完整文本可高亮
        if (!cut && highlight != null && highlight.length() > 0) {
            SpannableString sp = new SpannableString(capped);
            int idx = 0, cnt = 0, first = -1;
            while ((idx = capped.indexOf(highlight, idx)) >= 0 && cnt < 200) {
                sp.setSpan(new BackgroundColorSpan(0xFFFFE082), idx, idx + highlight.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (first < 0) first = idx;
                idx += highlight.length(); cnt++;
            }
            if (cnt > 0) {
                t.setText(sp);
                final int firstIdx = first;
                sv.post(new Runnable() { public void run() {
                    int ln = 1;
                    for (int k = 0; k < firstIdx && k < capped.length(); k++)
                        if (capped.charAt(k) == '\n') ln++;
                    int y = (ln - 1) * t.getLineHeight() - sv.getHeight() / 3;
                    sv.scrollTo(0, Math.max(0, y));
                }});
            }
        }
    }

    /* ---------------- 0.55：HTML 预览不再在 UI 线程跑解析 ---------------- */
    /** 立即出占位，主线程不等任何读文件 / 正则 / DOM / inflate */
    private void showBusy(final int gen, String msg) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        int p = Util.dp(this, 14);
        TextView t = Util.tv(this, "⏳ " + msg + "\n\n"
            + "文件解析已放到后台线程；大文件默认走轻量文本，不会再卡住界面。",
            13, Util.TEXT);
        t.setPadding(p, p, p, p);
        box.addView(t);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(p, 0, p, p);
        row.addView(smallBtn("取消解析", new View.OnClickListener() {
            public void onClick(View v) { renderGen++; text("已取消本次解析。", false); }
        }));
        row.addView(smallBtn("系统打开", new View.OnClickListener() {
            public void onClick(View v) { Store.systemOpen(ViewerActivity.this, f); }
        }));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        fill(box);
    }

    /** 只有代次仍有效的后台结果才允许贴回 UI */
    private void postUi(final int gen, final Runnable r) {
        if (gen != renderGen || isFinishing()) return;
        runOnUiThread(new Runnable() {
            public void run() {
                if (gen != renderGen || isFinishing()) return;
                try { r.run(); }
                catch (Throwable e) { text("预览解析失败：" + e.getClass().getSimpleName(), false); }
            }
        });
    }

    /** 稳定文本预览：后台算线性文本，UI 只贴一段限长文字 + 两个出口 */
    private void textFallback(final int gen, final String html, final String base,
                              final long fileSize, final String head) {
        FastRender.submit(new Runnable() {
            public void run() {
                if (gen != renderGen || isFinishing()) return;
                final String out = head + "\n"
                    + "⚠ 当前是静态 / 文本预览：不执行 <script>，页面按钮点不动是正常的。\n"
                    + "点工具行「▶ 运行 JS（真内核 · 带错误清单）」用浏览器内核打开整份文件，"
                    + "JS 全开、按钮就能点；点「🔍 JS 自检」可先验证内核本身。\n\n"
                    + HtmlPreview.note(fileSize, html.length(),
                            HtmlPreview.MODE_TEXT, false) + "\n\n"
                    + HtmlPreview.lightText(html, HtmlPreview.TEXT_LIMIT);
                postUi(gen, new Runnable() {
                    public void run() { textPreviewBox(out, html, base, fileSize); }
                });
            }
        });
    }

    /** 文本预览容器：一段限长正文 + 「试轻量静态 UI（不跑 JS）」/「系统打开」 */
    private void textPreviewBox(String out, final String html, final String base,
                                final long fileSize) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Util.CARD);
        TextView t = Util.tv(this, HtmlPreview.cap(out, HtmlPreview.TEXT_LIMIT), 13, Util.TEXT);
        int p = Util.dp(this, 12);
        t.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(p, 4, p, p);
        row.addView(smallBtn("试轻量静态 UI（不跑 JS）", new View.OnClickListener() {
            public void onClick(View x) {
                final int g2 = ++renderGen;
                showBusy(g2, "正在尝试真 UI 渲染（大文件可能慢）…");
                renderHtml(g2, html, base, true, fileSize);
            }
        }));
        row.addView(smallBtn("系统打开", new View.OnClickListener() {
            public void onClick(View x) { Store.systemOpen(ViewerActivity.this, f); }
        }));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        fill(box);
    }

    /**
     * 0.55：WWK 的 plan（tokenize / DOM / CSS / JS 子集 / SpaCards）放后台，
     * 主线程只做 inflate；大文件默认不跑 plan，直接走稳定文本。
     */
    /** 0.126：真浏览器内核预览。整份原文件 loadUrl(file://)，不截断、不剥 script。 */
    private void realPreview(final String html, final String base) {
        final String ext = Util.ext(f.getName()).toLowerCase(java.util.Locale.US);
        final boolean htmlFile = Fmt.isHtmlContent(f) || ext.equals("html")
                || ext.equals("htm") || ext.equals("xhtml") || ext.equals("mhtml");
        WebView w = new WebView(this);
        final WebSettings st = w.getSettings();
        trySetHtml(new Runnable() { public void run() { st.setJavaScriptEnabled(true); }});
        trySetHtml(new Runnable() { public void run() { st.setDomStorageEnabled(true); }});
        trySetHtml(new Runnable() { public void run() { st.setDatabaseEnabled(true); }});
        trySetHtml(new Runnable() { public void run() { st.setAllowFileAccess(true); }});
        trySetHtml(new Runnable() { public void run() { st.setAllowContentAccess(true); }});
        trySetHtml(new Runnable() { public void run() { st.setAllowFileAccessFromFileURLs(true); }});
        trySetHtml(new Runnable() { public void run() { st.setAllowUniversalAccessFromFileURLs(true); }});
        trySetHtml(new Runnable() { public void run() { st.setJavaScriptCanOpenWindowsAutomatically(true); }});
        trySetHtml(new Runnable() { public void run() { st.setSupportMultipleWindows(false); }});
        trySetHtml(new Runnable() { public void run() { st.setDefaultTextEncodingName("utf-8"); }});
        trySetHtml(new Runnable() { public void run() { st.setUseWideViewPort(true); }});
        trySetHtml(new Runnable() { public void run() { st.setLoadWithOverviewMode(true); }});
        trySetHtml(new Runnable() { public void run() { st.setCacheMode(WebSettings.LOAD_DEFAULT); }});
        try { w.setWebViewClient(new WebViewClient()); } catch (Throwable ignore) {}
        // 0.128：没有 WebChromeClient 时，部分 ROM 上页面里的 alert/confirm/prompt
        // 默认不被处理，JS 会卡在那一行 —— 表现正是「按钮点一下没反应」。
        try { w.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String u, String msg,
                                               final android.webkit.JsResult r) {
                new AlertDialog.Builder(ViewerActivity.this).setTitle("网页提示").setMessage(msg)
                    .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int i) { r.confirm(); }})
                    .setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
                        public void onCancel(DialogInterface d) { r.cancel(); }}).show();
                return true;
            }
            @Override public boolean onJsConfirm(WebView v, String u, String msg,
                                                 final android.webkit.JsResult r) {
                new AlertDialog.Builder(ViewerActivity.this).setTitle("网页确认").setMessage(msg)
                    .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int i) { r.confirm(); }})
                    .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int i) { r.cancel(); }})
                    .setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
                        public void onCancel(DialogInterface d) { r.cancel(); }}).show();
                return true;
            }
        }); } catch (Throwable ignore) {}

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFFFFFFFF);
        TextView tip = Util.tv(this,
                "▶ 浏览器内核预览 · JS 全开 · 按钮事件由网页自己接管\n"
              + "（旧版这里是 WWK 静态渲染，会剥掉 <script>，所以按钮全点不动）\n"
              + "若仍点不动，点工具行「🔍 JS 自检」或「▶ 运行 JS」看具体报错。", 10, Util.SUB);
        tip.setPadding(Util.dp(this, 10), Util.dp(this, 6), Util.dp(this, 10), Util.dp(this, 6));
        box.addView(tip);
        box.addView(w, new LinearLayout.LayoutParams(-1, 0, 1));
        try {
            if (htmlFile) {
                // 整份原文件交给内核，不读 160 KB 截断、不剥 script
                w.loadUrl(Uri.fromFile(f).toString());
            } else {
                // 0.128：旧版用 loadDataWithBaseURL 喂的是被截断到 160 KB 的字符串，
                // 且 data: 里的 % / # / 中文会被当 URL 编码破坏，JS 直接坏掉。
                // 改成把整份字节落一份临时 .html，再让内核按 file:// 读整份。
                File dir = new File(getFilesDir(), "preview");
                if (!dir.exists() && !dir.mkdirs()) throw new Exception("建不了 preview 目录");
                File t = new File(dir, "run_" + f.getName().replaceAll("[^A-Za-z0-9._-]", "_") + ".html");
                java.io.FileOutputStream o = new java.io.FileOutputStream(t);
                try { o.write(Util.all(f, 0)); } finally { Util.close(o); }
                w.loadUrl(Uri.fromFile(t).toString());
            }
        } catch (Throwable e) {
            box.addView(Util.tv(this, "真内核装载失败：" + e.getMessage(), 12, Util.TEXT));
        }
        fill(box);
        htmlWv = w;   // fill→clear 销毁的是上一轮的实例
    }
    private static void trySetHtml(Runnable r) { try { r.run(); } catch (Throwable ignore) {} }

    private void renderHtml(final int gen, final String html, final String base,
                            final boolean forceWwk, final long fileSize) {
        final int mode = HtmlPreview.decide(fileSize, html.length());
        // 0.128 真因修复：0.126 只在 decide()==MODE_WWK 时才进真 WebView，可那个
        // 分级是给「把文本塞进 TextView / WWK 解析」用的（>512 KiB 或 >120000 字符
        // 就 MODE_TEXT）。真 WebView 用 loadUrl 读整份文件，根本不受这限制 ——
        // 用户自己写的 HTML 稍长一点就掉进纯文本兜底，<script> 不执行、按钮全点不动。
        // 现在 markup 一律真内核；大文件保护只留给「试轻量静态 UI」那条 WWK 路。
        if (!forceWwk) { realPreview(html, base); return; }
        if (mode == HtmlPreview.MODE_TEXT) {
            textFallback(gen, html, base, fileSize, "【HTML 文本预览 · 大文件保护已生效】");
            return;
        }
        if (!RenderHealth.wwkPreview(this)) {
            textFallback(gen, html, base, fileSize,
                    "【HTML 文本预览 · WWK 已自动停用（连续渲染失败）】");
            return;
        }
        FastRender.submit(new Runnable() {
            public void run() {
                if (gen != renderGen || isFinishing()) return;
                // 先线性减负再喂内核：script / canvas / svg / 超长 base64 不再进 tokenize
                final String safe = HtmlPreview.preStrip(html);
                WwkViewRenderer.Plan plan = null;
                String err = null;
                try { plan = WwkViewRenderer.plan(safe, null, base); }
                catch (Throwable e) { err = e.getClass().getSimpleName(); }
                final WwkViewRenderer.Plan p = plan;
                final String why = err;
                postUi(gen, new Runnable() {
                    public void run() {
                        if (p == null || why != null) {
                            RenderHealth.fail(ViewerActivity.this, base,
                                RenderHealth.PREVIEW + "：" + (why == null ? "空结果" : why));
                            textFallback(gen, html, base, fileSize,
                                "【WWK 真 UI 预览失败 · 已自动降级为文本】");
                            return;
                        }
                        try {
                            View v = WwkViewRenderer.inflate(ViewerActivity.this, p,
                                new WwkViewRenderer.OnLink() {
                                    public void open(String u) {
                                        try { startActivity(new android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(u))); }
                                        catch (Throwable ignore) {}
                                    }
                                });
                            fill(v);
                            RenderHealth.success(ViewerActivity.this);
                        } catch (Throwable e) {
                            RenderHealth.fail(ViewerActivity.this, base,
                                RenderHealth.PREVIEW + "：" + e.getClass().getSimpleName());
                            textFallback(gen, html, base, fileSize,
                                "【WWK inflate 失败 · 已自动降级为文本】");
                        }
                    }
                });
            }
        });
    }

    private String fileBase() { return "file://" + f.getParentFile().getAbsolutePath() + "/"; }

    /* -------------------- 0.140：ZIP → TXT 完整正文 -------------------- */
    /** 打开 ZIP 默认走这里：不用解压、不用导入，直接逐段把完整代码摊成 TXT。 */
    private void showZipTxt() {
        final int gen = ++renderGen;
        showBusy(gen, "正在把 ZIP 转成完整 TXT…");
        FastRender.submit(new Runnable() { public void run() {
            if (gen != renderGen || isFinishing()) return;
            try {
                ZipToTxt.Options o = new ZipToTxt.Options();
                o.withPaths = Prefs.rawBool(ViewerActivity.this, "zipTxtWithPaths", true);
                final ZipToTxt.Result r = ZipToTxt.convert(f, o);
                postUi(gen, new Runnable() { public void run() {
                    zipTxt = r; zipTxtPage = 0; renderZipTxtPage();
                }});
            } catch (Throwable e) {
                final String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                postUi(gen, new Runnable() { public void run() {
                    text("ZIP 转 TXT 失败：" + m
                       + "\n\n可点「容器条目」看原清单，或「文章内容」看旧解析；"
                       + "加密 ZIP / RAR 专有压缩不在支持范围。", false);
                }});
            }
        }});
    }

    /** 一页 12000 字，逐页翻；目录清单固定落在第 1 页最开头。 */
    private void renderZipTxtPage() {
        final ZipToTxt.Result r = zipTxt;
        if (r == null) { showZipTxt(); return; }
        if (zipTxtPage < 0) zipTxtPage = 0;
        if (zipTxtPage >= r.pageCount()) zipTxtPage = r.pageCount() - 1;
        final boolean withPaths = Prefs.rawBool(this, "zipTxtWithPaths", true);

        LinearLayout box = padBox();
        box.addView(Util.tv(this, "📄 ZIP → TXT · 不用解压直接看完整正文", 14, Util.ACCENT));
        box.addView(Util.tv(this, r.summary(), 11, Util.SUB));
        box.addView(Util.tv(this, ZipToTxt.note(), 10, Util.SUB));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button sw = Util.btn(this, "🔀 目录：" + (withPaths ? "带" : "不带") + "（点切换）");
        sw.setTextSize(12);
        sw.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs.setRawBool(ViewerActivity.this, "zipTxtWithPaths", !withPaths);
            Util.toast(ViewerActivity.this, "已切成「" + (!withPaths ? "带目录" : "不带目录") + "」，重新转换");
            showZipTxt();
        }});
        row.addView(sw);
        Button save = Util.btn(this, "💾 存成 TXT");
        save.setTextSize(12);
        save.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { saveZipTxt(); } });
        row.addView(save);
        box.addView(row);

        LinearLayout pgbar = new LinearLayout(this);
        pgbar.setOrientation(LinearLayout.HORIZONTAL);
        final TextView pgTv = Util.tv(this, "", 12, Util.TEXT);
        pgTv.setText("第 " + (zipTxtPage + 1) + " / " + r.pageCount() + " 页 · 全文 "
                + r.txt.length() + " 字 · 分页未截断 · 目录在第 1 页开头");
        Button prev = Util.btn(this, "◀ 上一页"); prev.setTextSize(12);
        Button next = Util.btn(this, "下一页 ▶"); next.setTextSize(12);
        View.OnClickListener go = new View.OnClickListener() { public void onClick(View v) {
            int to = v == prev ? zipTxtPage - 1 : zipTxtPage + 1;
            if (to < 0 || to >= r.pageCount()) { Util.toast(ViewerActivity.this, "已经是第一页 / 最后一页"); return; }
            zipTxtPage = to; renderZipTxtPage();
        }};
        prev.setOnClickListener(go); next.setOnClickListener(go);
        pgbar.addView(prev); pgbar.addView(pgTv); pgbar.addView(next);
        box.addView(pgbar);

        TextView body = Util.tv(this, r.page(zipTxtPage), 12, Util.TEXT);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        int pd = Util.dp(this, 10); body.setPadding(pd, pd, pd, pd);
        ScrollView sv = new ScrollView(this); sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        fill(box);
    }

    /** 落一份 UTF-8 纯 TXT 到公共下载：文件管理器 / AI 都能直接解析。 */
    private void saveZipTxt() {
        final ZipToTxt.Result r = zipTxt;
        if (r == null) { Util.toast(this, "先等转换完成再存"); return; }
        try {
            File tmp = new File(getCacheDir(), "zip2txt_" + System.currentTimeMillis() + ".txt");
            ZipToTxt.write(tmp, r.txt);
            String out = f.getName().replaceFirst("\\.[^.]+$", "") + "_转TXT.txt";
            File o = Store.exportPublic(ViewerActivity.this, tmp, out);
            Util.toast(ViewerActivity.this, Store.exportNote(o) + " · "
                    + r.segs.size() + " 段 / " + r.txt.length() + " 字 · UTF-8 纯文本");
        } catch (Exception e) {
            Util.toast(ViewerActivity.this, "存 TXT 失败：" + e.getMessage());
        }
    }

    /* ---------------------------- 文章内容 ---------------------------- */
    /** 0.55：Fmt.content 可能读 200 KB 并做全文抽取，同样搬离 UI 线程 */
    private void showArticle() {
        final int gen = ++renderGen;
        showBusy(gen, "正在按内容抽取文本…");
        FastRender.submit(new Runnable() {
            public void run() {
                if (gen != renderGen || isFinishing()) return;
                final String a = Fmt.content(f, kind);
                String prefix = "【" + sub + "】按文件内容解析\n";
                if (Fmt.isBinary(kind)) prefix += "（二进制：以下为原始字节里的可打印字符串，不是文档渲染；结构请切 HEX）\n";
                if (Fmt.isZip(kind)) prefix += "（容器按内容解析：条目完整列出、未截断；完整清单可切「容器条目」）\n";
                final String out = prefix + "\n" + a;
                postUi(gen, new Runnable() {
                    public void run() { article = a; text(out, false); }
                });
            }
        });
    }

    /* ------------------------------ 预览 ------------------------------ */
    /**
     * 0.55：读文件 / 格式判定 / HTML 构造 / WWK plan 全在后台，
     * UI 线程只出占位、贴结果与 inflate。媒体分支仍直接走各自的预览页。
     */
    private void showPreview() {
        // 媒体按内容魔数判定（只读 64 字节），不进后台，保持 0.54 的直接预览体验
        String mk0 = Fmt.mediaKind(f);
        if (mk0.equals("image")) { renderGen++; showImage(); return; }
        if (mk0.equals("audio")) { renderGen++; showAudio(); return; }
        if (mk0.equals("video")) { renderGen++; showVideo(); return; }

        final int gen = ++renderGen;
        showBusy(gen, "正在读取并解析文件…");
        FastRender.submit(new Runnable() {
            public void run() {
                if (gen != renderGen || isFinishing()) return;
                final String raw = Util.decode(Util.all(f, HtmlPreview.READ_LIMIT));
                final String ext = Util.ext(f.getName()).toLowerCase(java.util.Locale.US);
                final boolean markup = Fmt.isHtmlContent(f) || Fmt.isHtml(kind)
                        || ext.equals("html") || ext.equals("htm") || ext.equals("xhtml")
                        || ext.equals("svg") || ext.equals("xml") || ext.equals("mhtml");
                final long size = f.length();
                final String base = fileBase();
                postUi(gen, new Runnable() {
                    public void run() {
                        if (markup && !sourceMode) {
                            renderHtml(gen, raw, base, false, size);
                            return;
                        }
                        if (markup && sourceMode) { text(raw, true); return; }

                        if (ext.equals("css")) {
                            String h = "<html><head><meta name='viewport' content='width=device-width'><style>"
                                + HtmlPreview.cap(raw, 40000) + "</style></head><body>"
                                + "<h1>标题 H1</h1><h2>小标题 H2</h2>"
                                + "<p>用于检验 CSS 的正文，包含 <a href='#'>链接</a>、<b>加粗</b>、<code>代码</code>。</p>"
                                + "<button>按钮</button><ul><li>列表项一</li><li>列表项二</li></ul></body></html>";
                            renderHtml(gen, h, base, false, size);
                            return;
                        }
                        if (ext.equals("js") || ext.equals("json")) {
                            String r = HtmlPreview.cap(raw, 30000);
                            String js = r.replace("</script>", "<\\/script>");
                            String h = "<html><head><meta name='viewport' content='width=device-width'></head><body>"
                                + "<pre style='background:#f5f7fa;padding:10px;font-size:12px;white-space:pre-wrap'>"
                                + Util.esc(r) + "</pre><div id='out' style='color:#3b6cf6;font-size:14px'></div>"
                                + "<script>console.log=function(s){document.getElementById('out').innerHTML+=String(s)+'<br>'};"
                                + "document.write=function(s){document.getElementById('out').innerHTML+=String(s)};</script>"
                                + "<script>" + js + "</script></body></html>";
                            renderHtml(gen, h, base, false, size);
                            return;
                        }
                        if (Fmt.isText(kind) || Fmt.isHtml(kind) || sub.equals("未知二进制")) {
                            text(raw, true); return;
                        }
                        if (Fmt.isZip(kind)) {
                            text("容器 / 二进制文件（" + sub + "）。\n\n点「容器条目」看内部清单，点「HEX」看原始字节，"
                                    + "点「编辑 / 保存」可改里面的文本条目，点「系统打开」交给对应应用。", false);
                            return;
                        }
                        text("没有内建可视化预览：" + sub + "\n\n可用「HEX」看原始字节，或「系统打开」。", false);
                    }
                });
            }
        });
    }

    /* ---------------- 0.52 / 0.54：下载文件里直接看图 + 全屏 ---------------- */
    private void showImage() {
        String ext = Util.ext(f.getName()).toLowerCase(java.util.Locale.US);
        String hint = "🖼 " + Fmt.mediaLabel(f) + " · " + Util.size(f.length())
                + " · 点「⛶ 全屏看图」整屏显示完整图；双指缩放 / 双击还原 / 放大后拖动";
        if (ext.equals("gif")) hint += "\n动图只显示第一帧，点「网页看动图」或「系统打开」看动画";
        if (ext.equals("heic") || ext.equals("heif") || ext.equals("avif"))
            hint += "\nHEIC / AVIF 能否解码取决于设备系统；解不出会自动降级";

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        TextView tip = Util.tv(this, hint, 12, Util.SUB);
        int p = Util.dp(this, 10);
        tip.setPadding(p, p, p, 4);
        box.addView(tip);

        Bitmap bm = null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > 2048) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Throwable ignore) {}

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(p, 4, p, p);
        // 0.54：真全屏 —— 沉浸式 + 整屏 fit-center 完整图，不再是卡片里的一小块
        row.addView(smallBtn("⛶ 全屏看图", new View.OnClickListener() {
            public void onClick(View v) { ImageFullActivity.open(ViewerActivity.this, f); }
        }));
        row.addView(smallBtn("适应屏幕", new View.OnClickListener() {
            public void onClick(View v) { sourceMode = false; showPreview(); }
        }));
        row.addView(smallBtn("网页看动图", new View.OnClickListener() {
            public void onClick(View v) { webImage(); }
        }));
        row.addView(smallBtn("系统打开", new View.OnClickListener() {
            public void onClick(View v) { Store.systemOpen(ViewerActivity.this, f); }
        }));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));

        if (bm == null) {
            // HEIC / AVIF / 损坏图：交给系统 WebView 的 <img>，仍支持双指缩放与 GIF 动画
            webImageInto(box);
            fill(box);
            return;
        }
        ZoomImageView iv = new ZoomImageView(this);
        iv.setImageBitmap(bm);
        box.addView(iv, new LinearLayout.LayoutParams(-1, 0, 1));
        fill(box);
    }

    /** 把 WebView 图片视图加进指定容器（解码失败兜底用，不另起页面） */
    private void webImageInto(LinearLayout box) {
        try {
            WebView w = new WebView(this);
            w.getSettings().setAllowContentAccess(true);
            w.getSettings().setBuiltInZoomControls(true);
            w.getSettings().setDisplayZoomControls(false);
            w.getSettings().setJavaScriptEnabled(false);
            w.setBackgroundColor(0xFF000000);
            // 0.54：content:// 经 FilesProvider 读取，比 file:// 在 Android 10+ 稳
            String u = Store.uriFor(this, f).toString();
            w.loadDataWithBaseURL(null,
                "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                + "<body style='margin:0;background:#101014;display:flex;align-items:center;"
                + "justify-content:center;height:100vh'>"
                + "<img src='" + u + "' style='max-width:100%;max-height:100%;object-fit:contain'>"
                + "</body></html>", "text/html", "utf-8", null);
            box.addView(w, new LinearLayout.LayoutParams(-1, 0, 1));
        } catch (Throwable e) {
            box.addView(Util.tv(this, "设备解不出这张图（" + e.getClass().getSimpleName()
                    + "）。点「系统打开」交给相册，或切 HEX 看字节。", 13, Util.TEXT));
        }
    }

    private void webImage() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF101014);
        box.addView(Util.tv(this, "网页渲染：" + f.getName(), 12, Util.SUB));
        webImageInto(box);
        fill(box);
    }

    private Button smallBtn(String t, View.OnClickListener c) {
        Button b = Util.ghost(this, t);
        b.setTextSize(11);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, Util.dp(this, 32), 1));
        b.setOnClickListener(c);
        return b;
    }

    /* 0.54：缩放视图已抽成公共类 ZoomImageView.java，查看器与全屏看图页共用 */

    /* ---------------- 0.54：音频用 MediaPlayer 直播，不再塞进 VideoView ---------------- */
    /**
     * 之前 MP3 / M4A / FLAC / WAV / OGG 全走 VideoView.setVideoPath()，
     * 纯音频没有视频轨，很多 ROM 上 VideoView 拿不到 surface 就直接不播或报错 ——
     * 这就是「MP3 解决不了」的根因。改用 MediaPlayer + 自建进度条，离开页面必释放。
     */
    private void showAudio() {
        final String fmt = Fmt.mediaFormatLabel(f);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        int p = Util.dp(this, 10);

        final TextView tip = Util.tv(this,
                "♫ 音频 · " + fmt + " · " + Util.size(f.length())
                + " · 直接走 MediaPlayer（不再用 VideoView）", 12, Util.SUB);
        tip.setPadding(p, p, p, 4);
        box.addView(tip);

        final TextView time = Util.tv(this, "00:00 / --:--", 13, Color.WHITE);
        time.setPadding(p, Util.dp(this, 8), p, 0);
        box.addView(time);

        final SeekBar seek = new SeekBar(this);
        seek.setPadding(p, 0, p, 0);
        box.addView(seek, new LinearLayout.LayoutParams(-1, -2));

        final Button play = smallBtn("⏸ 暂停", null);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(p, Util.dp(this, 6), p, p);
        row.addView(play);
        row.addView(smallBtn("重新播放", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    if (audioMp != null) { audioMp.seekTo(0); audioMp.start(); play.setText("⏸ 暂停"); }
                    else { sourceMode = false; showPreview(); }
                } catch (Throwable e) { tip.setText("重播失败：" + e.getMessage()); }
            }
        }));
        row.addView(smallBtn("系统播放器", new View.OnClickListener() {
            public void onClick(View v) { Store.systemOpen(ViewerActivity.this, f); }
        }));
        row.addView(smallBtn("存到公共下载", new View.OnClickListener() {
            public void onClick(View v) { exportPublic(); }
        }));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));

        // fill → clear → releaseAudio（旧的），必须在创建 MediaPlayer 之前
        fill(box);

        play.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    if (audioMp == null) return;
                    if (audioMp.isPlaying()) { audioMp.pause(); play.setText("▶ 播放"); }
                    else { audioMp.start(); play.setText("⏸ 暂停"); }
                } catch (Throwable e) { tip.setText("播放控制失败：" + e.getMessage()); }
            }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser && audioMp != null) try { audioMp.seekTo(progress); } catch (Throwable ignore) {}
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });

        try {
            final MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(this, Uri.fromFile(f));
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer m) {
                    int d = m.getDuration();
                    seek.setMax(Math.max(d, 1));
                    tip.setText("♫ 正在播放 · " + fmt + " · 时长 " + mmss(d));
                    m.start();
                    play.setText("⏸ 暂停");
                    startAudioTick(seek, time);
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer m, int what, int extra) {
                    tip.setText("设备解码器播不了这个音频（" + what + "/" + extra + "）。\n"
                            + "识别到的格式：" + fmt + "。这不是文件损坏；\n"
                            + "点「系统播放器」交给支持该编码的应用，或「存到公共下载」后用别的播放器打开。");
                    return true;
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer m) {
                    tip.setText("♫ 播放完毕 · 可点「重新播放」");
                    play.setText("▶ 播放");
                }
            });
            mp.prepareAsync();
            audioMp = mp;
        } catch (Throwable e) {
            tip.setText("内建音频播放器起不来：" + e.getMessage()
                    + "\n请点「系统播放器」，或切 HEX 确认文件头是不是真的音频。");
        }
    }

    private static String mmss(int ms) {
        if (ms < 0) return "--:--";
        int s = ms / 1000;
        return String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    private void startAudioTick(final SeekBar seek, final TextView time) {
        if (audioTick != null) uiH.removeCallbacks(audioTick);
        audioTick = new Runnable() {
            public void run() {
                MediaPlayer m = audioMp;
                if (m == null) return;
                try {
                    int pos = m.getCurrentPosition(), dur = m.getDuration();
                    seek.setProgress(Math.min(pos, Math.max(1, seek.getMax())));
                    time.setText(mmss(pos) + " / " + mmss(dur));
                } catch (Throwable ignore) {}
                uiH.postDelayed(this, 400);
            }
        };
        uiH.post(audioTick);
    }

    /* ---------------- 0.54：视频补全屏、网页播放、明确格式诊断 ---------------- */
    private void showVideo() {
        if (videoFull) exitVideoFull();
        final String fmt = Fmt.mediaFormatLabel(f);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        int p = Util.dp(this, 10);

        final TextView tip = Util.tv(this,
                "▶ 视频 · " + fmt + " · " + Util.size(f.length())
                + " · 内建播放器，进度条可拖 · 可点「⛶ 全屏播放」", 12, Util.SUB);
        tip.setPadding(p, p, p, 4);
        box.addView(tip);

        final VideoView v = new VideoView(this);
        MediaController mc = new MediaController(this);
        mc.setAnchorView(v);                    // 显式挂 anchor，进度条才一定出得来
        v.setMediaController(mc);

        final FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(0xFF000000);
        frame.addView(v, new FrameLayout.LayoutParams(-1, -1));
        final Button exit = new Button(this);
        exit.setText("✕ 退出全屏");
        exit.setTextColor(Color.WHITE);
        exit.setAllCaps(false);
        exit.setTextSize(11);
        exit.setBackgroundColor(0x99000000);
        exit.setVisibility(View.GONE);
        exit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { exitVideoFull(); }
        });
        frame.addView(exit, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));

        videoNormalH = Util.dp(this, 260);
        box.addView(frame, new LinearLayout.LayoutParams(-1, videoNormalH));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(p, 4, p, p);
        row.addView(smallBtn("⛶ 全屏播放", new View.OnClickListener() {
            public void onClick(View x) { toggleVideoFull(); }
        }));
        row.addView(smallBtn("重新播放", new View.OnClickListener() {
            public void onClick(View x) {
                try { v.setVideoURI(Uri.fromFile(f)); v.start(); }
                catch (Throwable e) { tip.setText("重播失败：" + e.getMessage()); }
            }
        }));
        // 换一条解码管线：部分 ROM 的 WebView <video> 走的路和 VideoView 不一样
        row.addView(smallBtn("网页播放", new View.OnClickListener() {
            public void onClick(View x) { webVideo(); }
        }));
        row.addView(smallBtn("系统播放器", new View.OnClickListener() {
            public void onClick(View x) { Store.systemOpen(ViewerActivity.this, f); }
        }));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(p, 0, p, p);
        row2.addView(smallBtn("存到公共下载", new View.OnClickListener() {
            public void onClick(View x) { exportPublic(); }
        }));
        row2.addView(smallBtn("看格式诊断", new View.OnClickListener() {
            public void onClick(View x) {
                new AlertDialog.Builder(ViewerActivity.this)
                    .setTitle("媒体格式诊断")
                    .setMessage("识别到的容器 / 编码：" + fmt + "\n\n"
                        + "内建播放器调用的是设备系统解码器，只支持系统能解的编码。\n"
                        + "常见不支持：MKV / WebM / AVI / FLV 容器、H.265(HEVC) / VP9 / AV1、"
                        + "10bit 片源、部分高码率 4K。\n\n"
                        + "这不是文件坏了，也不是 DNS 或下载问题。可点「网页播放」换管线，"
                        + "或「系统播放器」交给带软解的应用（如 VLC / MX Player）。")
                    .setPositiveButton("知道了", null).show();
            }
        }));
        box.addView(row2, new LinearLayout.LayoutParams(-1, -2));

        videoTip = tip; videoRow = row; videoRow2 = row2;
        videoView = v; videoFrame = frame; videoExit = exit;

        try {
            // 0.54：用 Uri 而不是路径字符串，文件名带空格 / 中文 / # 时不再解析失败
            v.setVideoURI(Uri.fromFile(f));
            v.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    tip.setText("▶ 正在播放 · " + fmt + " · 时长 " + mmss(mp.getDuration()));
                    v.start();
                }
            });
            v.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    tip.setText("设备解码器播不了这个文件（" + what + "/" + extra + "）。\n"
                            + "识别到的容器：" + fmt + "。这不是文件损坏；\n"
                            + "常见不支持：MKV / WebM / AVI / FLV、H.265 / VP9 / AV1、10bit。\n"
                            + "点「网页播放」换一条解码管线，或「系统播放器」交给带软解的应用。");
                    return true;
                }
            });
            v.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) { tip.setText("播放完毕 · 可点「重新播放」"); }
            });
        } catch (Throwable e) {
            tip.setText("内建播放器起不来：" + e.getMessage() + " · 请点「网页播放」或「系统播放器」。");
        }
        fill(box);
    }

    /** WebView 的 HTML5 video，作为 VideoView 之外的第二条解码管线 */
    private void webVideo() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        int p = Util.dp(this, 10);
        TextView h = Util.tv(this, "网页 <video> 播放（换一条解码管线）· " + Fmt.mediaFormatLabel(f),
                12, Util.SUB);
        h.setPadding(p, p, p, 4);
        box.addView(h);
        try {
            WebView w = new WebView(this);
            w.setBackgroundColor(0xFF000000);
            w.getSettings().setAllowContentAccess(true);
            w.getSettings().setJavaScriptEnabled(false);
            String u = Store.uriFor(this, f).toString();
            w.loadDataWithBaseURL(null,
                "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                + "<body style='margin:0;background:#000;display:flex;align-items:center;"
                + "justify-content:center;height:100vh'>"
                + "<video controls playsinline style='width:100%;max-height:100%' src='" + u + "'>"
                + "此 WebView 不支持 video 标签</video></body></html>", "text/html", "utf-8", null);
            box.addView(w, new LinearLayout.LayoutParams(-1, 0, 1));
        } catch (Throwable e) {
            box.addView(Util.tv(this, "网页播放器起不来：" + e.getMessage()
                    + "\n请点「系统播放器」，或存到公共下载后用带软解的播放器打开。", 13, Color.WHITE));
        }
        LinearLayout back = new LinearLayout(this);
        back.setOrientation(LinearLayout.HORIZONTAL);
        back.setPadding(p, p, p, p);
        back.addView(smallBtn("返回内建播放器", new View.OnClickListener() {
            public void onClick(View x) { sourceMode = false; showPreview(); }
        }));
        box.addView(back, new LinearLayout.LayoutParams(-1, -2));
        fill(box);
    }

    /** 真全屏：顶栏 / 工具条 / 提示全收起，VideoView 不 detach，所以播放不中断 */
    private void toggleVideoFull() {
        if (videoFrame == null) return;
        if (!videoFull) {
            videoTip.setVisibility(View.GONE);
            videoRow.setVisibility(View.GONE);
            videoRow2.setVisibility(View.GONE);
            if (headBox != null) headBox.setVisibility(View.GONE);
            if (toolsBox != null) toolsBox.setVisibility(View.GONE);
            videoFrame.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1));
            videoExit.setVisibility(View.VISIBLE);
            hideBars();
            videoFull = true;
        } else exitVideoFull();
    }

    private void exitVideoFull() {
        if (videoFrame == null) return;
        if (videoTip != null) videoTip.setVisibility(View.VISIBLE);
        if (videoRow != null) videoRow.setVisibility(View.VISIBLE);
        if (videoRow2 != null) videoRow2.setVisibility(View.VISIBLE);
        if (headBox != null) headBox.setVisibility(View.VISIBLE);
        if (toolsBox != null) toolsBox.setVisibility(View.VISIBLE);
        videoFrame.setLayoutParams(new LinearLayout.LayoutParams(-1, videoNormalH));
        videoExit.setVisibility(View.GONE);
        showBars();
        videoFull = false;
    }

    private void exportPublic() {
        try {
            File o = Store.exportPublic(ViewerActivity.this, f, f.getName());
            Util.toast(ViewerActivity.this, Store.exportNote(o)
                    + "（副本；私有原件仍受保护，保护只挡第三方改写）");
        } catch (Exception e) { Util.toast(ViewerActivity.this, "另存失败：" + e.getMessage()); }
    }

    /* ------------------------------ HEX ------------------------------ */
    private void showHex() {
        if (ApkGuard.isApkSub(sub) && !ApkGuard.allowHexDump(Prefs.apkHexDebug(this))) {
            text(ApkGuard.hexDenied(), false);
            return;
        }
        byte[] b = Util.head(f, 65536);
        StringBuilder s = new StringBuilder();
        s.append("原始字节 · 共 ").append(f.length()).append(" 字节，显示前 ").append(b.length)
         .append(" 字节\n二进制不按文档渲染：偏移 + 十六进制 + ASCII\n\n");
        s.append(Util.hex(b, b.length));
        text(s.toString(), true);
    }

    /* ---------------- 0.129：APK 安装包信息（不还原代码） ---------------- */
    /** 只读 ZIP 中央目录做统计；不解析二进制 AXML、不解 dex、不验签内容。 */
    private void showApkInfo() {
        int entries = 0, dex = 0, so = 0; boolean cert = false;
        try {
            ZipFile z = new ZipFile(f);
            java.util.Enumeration<? extends ZipEntry> e = z.entries();
            while (e.hasMoreElements()) {
                ZipEntry en = e.nextElement(); entries++;
                String n = en.getName().toLowerCase(java.util.Locale.US);
                if (n.startsWith("classes") && n.endsWith(".dex")) dex++;
                if (n.endsWith(".so")) so++;
                if (n.endsWith(".rsa") || n.endsWith(".dsa") || n.endsWith(".ec")) cert = true;
            }
            z.close();
        } catch (Throwable ignore) {}
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "📦 " + f.getName(), 15, Util.ACCENT));
        TextView t = Util.tv(this, ApkGuard.info(f.length(), entries, dex, so, cert,
                Prefs.apkHexDebug(this)), 12, Util.TEXT);
        t.setTextIsSelectable(true);
        t.setPadding(Util.dp(this, 8), Util.dp(this, 10), Util.dp(this, 8), Util.dp(this, 10));
        ScrollView sv0 = new ScrollView(this); sv0.addView(t);
        box.addView(sv0, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(smallBtn("⬇ 安装 / 系统打开", new View.OnClickListener() {
            public void onClick(View v) { Store.systemOpen(ViewerActivity.this, f); } }));
        row.addView(smallBtn("📋 只看条目清单", new View.OnClickListener() {
            public void onClick(View v) { showApkListing(); } }));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        fill(box);
    }

    /** 只列名字与大小，不给抽取输入框、不吐任何条目字节。 */
    private void showApkListing() {
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "📋 条目清单 · 只名字与大小", 14, Util.ACCENT));
        box.addView(Util.tv(this, ApkGuard.note(), 10, Util.SUB));
        TextView body = Util.tv(this, Fmt.containerListing(f, kind), 11, Util.TEXT);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextIsSelectable(true);   // 这里只有名字与大小，没有字节码
        ScrollView sv = new ScrollView(this); sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        fill(box);
    }

    /* --------------------------- 容器条目 --------------------------- */
    private void showEntries() {
        LinearLayout box = padBox();
        box.addView(Util.tv(this, Fmt.isContainer(kind) ? "容器：" + sub : "非容器文件：" + sub, 14, Util.ACCENT));
        if (sub.startsWith("APK")) box.addView(Util.tv(this,
                "仅列条目名与大小 · 没有反编译、没有还原 dex / Java 代码、没有解析二进制 AXML。", 12, Util.SUB));
        if (kind.equals("RAR 压缩包")) box.addView(Util.tv(this,
                "RAR" + RarOpen.version(f) + " · STORED 条目可抽取；压缩 / 加密条目只列不解压（App 内没有 RAR 解码器）。",
                12, Util.SUB));
        final boolean apkHere = ApkGuard.isApkSub(sub);
        if (!apkHere) {
            final EditText in = Util.edit(this, "输入条目名可单独查看 / 编辑其文本");
            box.addView(in, new LinearLayout.LayoutParams(-1, -2));
            Button b = Util.btn(this, "抽取该条目");
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    String n = in.getText().toString().trim();
                    if (n.length() == 0) { Util.toast(ViewerActivity.this, "先填条目名"); return; }
                    text("──── " + n + " ────\n\n" + entryText(n), false);
                }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
            blp.topMargin = Util.dp(this, 6);
            box.addView(b, blp);
        } else {
            box.addView(Util.tv(this, "APK 不提供按名抽取：条目清单只给名字与大小，"
                  + "不给 dex / .so / resources.arsc 的字节，也不给可复制的 HEX。", 11, Util.SUB));
        }
        TextView body = Util.tv(this, "", 12, Util.TEXT);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        body.setText(Fmt.containerListing(f, kind));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = Util.dp(this, 10);
        box.addView(body, tlp);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        fill(sv);
    }

    private String entryText(String name) {
        if (kind.equals("RAR 压缩包")) {
            try {
                RarOpen.Result r = RarOpen.list(f);
                for (RarOpen.Entry e : r.entries) {
                    if (!e.name.equals(name) && !e.name.endsWith("/" + name)) continue;
                    if (!e.stored || e.note.length() > 0)
                        return "「" + e.name + "」" + (e.note.length() > 0 ? e.note : "不是存储型条目") + "\n\n只列出名字与大小，不假装解出来了。";
                    byte[] b = RarOpen.read(f, e);
                    if (Util.looksText(b)) return Util.decode(b);
                    return "（该条目是二进制，共 " + b.length + " 字节）\n" + Util.hex(b, 4096);
                }
                return "未找到该条目（可填清单里的完整名字）";
            } catch (Exception ex) { return "RAR 读取失败：" + ex.getMessage(); }
        }
        // 0.129：APK 按名抽取先过策略；受保护条目只给长度，一个字节都不吐
        if (ApkGuard.isApkSub(sub)) {
            int vd = ApkGuard.verdict(name, Prefs.apkHexDebug(this));
            if (vd == ApkGuard.DENY)
                return "APK 默认不按名抽取。要看结构点「📦 安装包信息」，"
                     + "要调试先在设置里开「🔧 APK 允许以 HEX 查看原始字节」。";
            if (vd == ApkGuard.SIZE_ONLY) {
                long len = 0;
                try { ZipFile zz = new ZipFile(f); ZipEntry ee = zz.getEntry(name);
                      if (ee != null) len = ee.getSize(); zz.close(); } catch (Throwable ignore) {}
                return ApkGuard.sizeOnlyNote(name, len);
            }
        }
        ZipFile z = null; InputStream in = null;
        try {
            z = new ZipFile(f);
            ZipEntry e = z.getEntry(name);
            if (e == null) {
                // 0.104：GBK 名的包里 getEntry(中文名) 也可能找不到，走兜底按名字逐条找
                try {
                    ZipCompat.Result c = ZipCompat.list(f);
                    for (ZipCompat.Item it : c.items) {
                        if (!it.name.equals(name) && !it.name.endsWith("/" + name)) continue;
                        if (it.skip.length() > 0) return "「" + it.name + "」" + it.skip;
                        byte[] d = ZipCompat.read(f, it);
                        if (Util.looksText(d)) return Util.decode(d);
                        return "（该条目是二进制）\n" + Util.hex(d, 4096);
                    }
                } catch (Exception ignore) {}
                return "未找到该条目";
            }
            in = z.getInputStream(e);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0 && o.size() < 300000) o.write(buf, 0, n);
            byte[] b = o.toByteArray();
            if (Util.looksText(b)) return Util.decode(b);
            return "（该条目是二进制）\n" + Util.hex(b, 4096);
        } catch (Exception ex) { return "读取失败：" + ex.getMessage(); }
        finally { Util.close(in); try { if (z != null) z.close(); } catch (Exception e) {} }
    }

    /* ============================== 编辑 ============================== */
    private void editDialog() {
        final int mode = Fmt.editMode(f, kind);
        if (mode == 0) {
            new AlertDialog.Builder(this).setTitle("这个文件不能改")
                .setMessage("按作者的要求，APK 安装包、图片、视频、音频一律禁止编辑。\n\n"
                        + "当前识别结果：" + sub + "（按内容魔数，改后缀也拦得住）")
                .setPositiveButton("知道了", null).show();
            return;
        }
        if (mode == 3) { editContainerDialog(); return; }
        if (mode == 2) { editHexDialog(); return; }
        editTextDialog();
    }

    private void editTextDialog() {
        // 0.82：取消 200 KB 硬拒绝。旧版怕「只读前 2 MB 保存会丢尾部」，干脆不让编辑；
        // 现在整份读入 + 按 60000 字符分页，EditText 只放当前页，保存时整份拼回，
        // 并用 TextCodec 按原字符集写回（GBK 仍写 GBK），既不卡也不丢尾部、不固化乱码。
        final byte[] raw = Util.all(f, 0);
        if (raw.length == 0) { Util.toast(this, "文件是空的，没有可编辑内容"); return; }
        final TextEdit.Session[] holder = new TextEdit.Session[1];
        final LinearLayout box = padBox();
        final TextView info = Util.tv(this, "正在读取 " + Util.size(raw.length) + " …", 12, Util.ACCENT);
        box.addView(info);
        final EditText e = new EditText(this);
        e.setTextSize(13);
        e.setTypeface(Typeface.MONOSPACE);
        e.setGravity(Gravity.TOP);
        e.setBackgroundColor(0xFFF7F9FC);
        int p = Util.dp(this, 8);
        e.setPadding(p, p, p, p);
        e.setEnabled(false);
        box.addView(e, new LinearLayout.LayoutParams(-1, Util.dp(this, 340)));
        final int[] page = { 0 };
        final LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        final Button prev = Util.ghost(this, "◀ 上一页");
        final TextView pg = Util.tv(this, "—", 11, Util.SUB);
        final Button next = Util.ghost(this, "下一页 ▶");
        prev.setTextSize(11); next.setTextSize(11);
        nav.addView(prev, new LinearLayout.LayoutParams(0, -2, 1f));
        nav.addView(pg, new LinearLayout.LayoutParams(0, -2, 1f));
        nav.addView(next, new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(nav, new LinearLayout.LayoutParams(-1, -2));

        final View.OnClickListener go = new View.OnClickListener() {
            public void onClick(View v) {
                TextEdit.Session s = holder[0];
                if (s == null) return;
                s.keep(page[0], e.getText().toString());
                int to = v == prev ? page[0] - 1 : page[0] + 1;
                if (to < 0 || to >= s.pageCount()) { Util.toast(ViewerActivity.this, "已经是第一页 / 最后一页"); return; }
                page[0] = to;
                e.setText(s.page(to));
                e.setSelection(0);
                pg.setText((to + 1) + " / " + s.pageCount() + " 页");
            }
        };
        prev.setOnClickListener(go); next.setOnClickListener(go);

        // 0.128 头号真因：旧版保存后**不 dismiss 这个模态对话框**。
        // afterEdit() 在它背后把预览刷成了真 WebView，可用户眼前仍是编辑器，
        // 之后点页面 / 点工具行全被对话框吃掉 —— 就是「点了跟没点一样」。
        final AlertDialog[] dlg = new AlertDialog[1];
        final boolean[] saved = { false };
        final Runnable[] persist = new Runnable[1];
        persist[0] = new Runnable() { public void run() {
            TextEdit.Session s = holder[0];
            if (s == null) { Util.toast(ViewerActivity.this, "还在读取，稍等一下"); return; }
            s.keep(page[0], e.getText().toString());
            try {
                byte[] out = s.saveBytes();
                File tmp = new File(f.getParentFile(), f.getName() + ".wwjtmp");
                Store.writeBytes(ViewerActivity.this, tmp, out);
                Store.replaceWith(ViewerActivity.this, f, tmp);
                saved[0] = true;
                if (dlg[0] != null) dlg[0].dismiss();       // 关键：把模态框收掉
                afterEdit("已保存 " + out.length + " 字节 · " + s.charsetLabel()
                        + " · 整份写回，尾部未截断");
            } catch (Exception ex) {
                saved[0] = false;
                Util.toast(ViewerActivity.this, "保存失败：" + ex.getMessage());
            }
        }};
        Button save = Util.btn(this, "保存到原文件（整份写回，不丢尾部）");
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { persist[0].run(); }
        });
        box.addView(save, new LinearLayout.LayoutParams(-1, -2));
        if (isMarkupFile()) {
            Button run = Util.btn(this, "✅ 保存并运行 JS（真内核 · 带错误清单）");
            run.setTextSize(13);
            run.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    persist[0].run();
                    if (!saved[0]) return;
                    android.content.Intent i = new android.content.Intent(
                            ViewerActivity.this, HtmlRuntimeActivity.class);
                    i.putExtra(HtmlRuntimeActivity.EXTRA_PATH, f.getAbsolutePath());
                    startActivity(i);
                }
            });
            box.addView(run, new LinearLayout.LayoutParams(-1, -2));
            box.addView(Util.tv(this, "脚本要放在 body 末尾再绑定按钮；放 <head> 里 "
                    + "getElementById 会拿到 null，整段 JS 抛错、按钮就全点不动。", 10, Util.SUB));
        }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        dlg[0] = new AlertDialog.Builder(this).setTitle("编辑文件内容").setView(sv)
                .setNegativeButton("取消", null).show();

        // 大文件在后台解码，主线程不会被几十万字符卡住
        new Thread(new Runnable() { public void run() {
            final TextEdit.Session s = TextEdit.Session.open(raw);
            runOnUiThread(new Runnable() { public void run() {
                holder[0] = s;
                info.setText(s.note());
                e.setEnabled(true);
                e.setText(s.page(0));
                e.setSelection(0);
                pg.setText("1 / " + s.pageCount() + " 页");
            }});
        }}, "wwj-edit-decode").start();
    }

    private void editHexDialog() {
        final byte[] head = Util.head(f, 65536);
        final StringBuilder hex = new StringBuilder();
        for (int i = 0; i < head.length; i++) {
            hex.append(String.format("%02X ", head[i] & 0xFF));
            if ((i + 1) % 16 == 0) hex.append('\n');
        }
        final LinearLayout box = padBox();
        box.addView(Util.tv(this, "HEX 字节编辑（前 " + head.length + " 字节）", 14, Util.ACCENT));
        TextView note = Util.tv(this, "只改十六进制字符，空格/换行随便留；保存后仅覆盖这段，文件其余字节不变。", 11, Util.SUB);
        box.addView(note);
        final EditText e = new EditText(this);
        e.setText(hex.toString());
        e.setTextSize(12);
        e.setTypeface(Typeface.MONOSPACE);
        e.setGravity(Gravity.TOP);
        e.setBackgroundColor(0xFFF7F9FC);
        int p = Util.dp(this, 8);
        e.setPadding(p, p, p, p);
        box.addView(e, new LinearLayout.LayoutParams(-1, Util.dp(this, 320)));
        Button save = Util.btn(this, "写回字节");
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    String s = e.getText().toString().replaceAll("[^0-9A-Fa-f]", "");
                    if (s.length() % 2 != 0) throw new Exception("十六进制字符数必须是偶数");
                    if (s.length() == 0) throw new Exception("内容为空");
                    byte[] nb = new byte[Math.min(s.length() / 2, head.length)];
                    for (int i = 0; i < nb.length; i++)
                        nb[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
                    Store.writeHead(ViewerActivity.this, f, nb);
                    afterEdit("已写回 " + nb.length + " 字节，重新解析");
                } catch (Exception ex) { Util.toast(ViewerActivity.this, "写回失败：" + ex.getMessage()); }
            }
        });
        box.addView(save, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("编辑原始字节").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    private void editContainerDialog() {
        final List<String> names = Fmt.zipNames(f);
        if (names.isEmpty()) { Util.toast(this, "容器里没有可编辑条目"); return; }
        final List<String> textEntries = new java.util.ArrayList<String>();
        for (String n : names) {
            String low = n.toLowerCase();
            if (low.endsWith(".xml") || low.endsWith(".txt") || low.endsWith(".md")
                    || low.endsWith(".json") || low.endsWith(".csv") || low.endsWith(".html")
                    || low.endsWith(".htm") || low.endsWith(".opf") || low.endsWith("sharedstrings.xml")
                    || low.endsWith("content.xml") || low.endsWith("manifest.mf")) textEntries.add(n);
        }
        if (textEntries.isEmpty()) { Util.toast(this, "容器里没有文本条目可编辑"); return; }
        new AlertDialog.Builder(this).setTitle("选择要编辑的条目")
            .setItems(textEntries.toArray(new String[0]), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    editZipEntry(textEntries.get(which));
                }
            }).setNegativeButton("取消", null).show();
    }

    private void editZipEntry(final String entryName) {
        ZipFile z = null; InputStream in = null;
        String before;
        final TextCodec.Decoded[] entryDec = new TextCodec.Decoded[1];
        try {
            z = new ZipFile(f);
            ZipEntry en = z.getEntry(entryName);
            if (en == null) throw new Exception("条目不存在");
            in = z.getInputStream(en);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0 && o.size() < 400000) o.write(b, 0, n);
            // 0.82：容器条目也按原字符集回写，GBK 条目不再被改成 UTF-8 后错解成生僻字
            entryDec[0] = TextCodec.decode(o.toByteArray());
            before = entryDec[0].text;
        } catch (Exception e) {
            Util.toast(this, "读取失败：" + e.getMessage()); return;
        } finally { Util.close(in); try { if (z != null) z.close(); } catch (Exception e) {} }

        final LinearLayout box = padBox();
        box.addView(Util.tv(this, "编辑条目：" + entryName, 14, Util.ACCENT));
        final EditText e = new EditText(this);
        e.setText(before);
        e.setTextSize(12);
        e.setTypeface(Typeface.MONOSPACE);
        e.setGravity(Gravity.TOP);
        e.setBackgroundColor(0xFFF7F9FC);
        int p = Util.dp(this, 8);
        e.setPadding(p, p, p, p);
        box.addView(e, new LinearLayout.LayoutParams(-1, Util.dp(this, 340)));
        Button save = Util.btn(this, "回写并重新打包");
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    repackEntry(entryName, TextCodec.encode(e.getText().toString(), entryDec[0]));
                    afterEdit("已回写 " + entryName + "（" + entryDec[0].label()
                            + "），容器重新打包完成");
                } catch (Exception ex) { Util.toast(ViewerActivity.this, "回写失败：" + ex.getMessage()); }
            }
        });
        box.addView(save, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("编辑容器条目").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    /** 保留全部其它条目原字节，只替换目标条目，再原子替换原文件 */
    private void repackEntry(String entryName, byte[] data) throws Exception {
        File tmp = new File(f.getParentFile(), ".tmp_" + System.currentTimeMillis());
        ZipFile zin = null; ZipOutputStream zout = null; InputStream in = null;
        try {
            zin = new ZipFile(f);
            zout = new ZipOutputStream(new FileOutputStream(tmp));
            Enumeration<? extends ZipEntry> en = zin.entries();
            byte[] buf = new byte[16384];
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                ZipEntry ne = new ZipEntry(e.getName());
                ne.setTime(e.getTime());
                zout.putNextEntry(ne);
                if (e.getName().equals(entryName)) zout.write(data);
                else if (!e.isDirectory()) {
                    in = zin.getInputStream(e);
                    int n;
                    while ((n = in.read(buf)) > 0) zout.write(buf, 0, n);
                    Util.close(in); in = null;
                }
                zout.closeEntry();
            }
        } finally {
            Util.close(in);
            if (zout != null) try { zout.close(); } catch (Exception e) {}
            if (zin != null) try { zin.close(); } catch (Exception e) {}
        }
        Store.replaceWith(this, f, tmp);
    }

    /** 0.128：按后缀也认 markup，别让用户把 HTML 存成 .txt 就掉回纯文本页 */
    private boolean isMarkupFile() {
        String e = Util.ext(f.getName()).toLowerCase(java.util.Locale.US);
        return Fmt.isHtmlContent(f) || Fmt.isHtml(kind) || e.equals("html")
            || e.equals("htm") || e.equals("xhtml") || e.equals("mhtml")
            || e.equals("js") || e.equals("css");
    }
    private void afterEdit(String msg) {
        refreshKind();
        updateHead();
        article = Util.decode(Util.all(f, 16000));   // 0.55：只给翻译框预填用，别在 UI 线程抽全文
        sourceMode = false;
        if (isMarkupFile()) showPreview();   // 0.128：保存后直接回真内核预览，不停在文本页
        else showArticle();
        Util.toast(this, msg + " · 已回到可点击的预览");
    }

    /* ------------------------------ 翻译 ------------------------------ */
    private void showTranslate() {
        final LinearLayout box = padBox();
        box.addView(Util.tv(this, "长句 / 长段落翻译", 14, Util.ACCENT));
        final EditText in = Util.edit(this, "待翻译文本");
        in.setSingleLine(false); in.setMaxLines(8); in.setMinLines(4); in.setGravity(Gravity.TOP);
        // 0.55：输入框最多展示 4000 字，只读 16 KB，别在 UI 线程抽整份 200 KB
        if (article == null || article.length() == 0)
            article = Util.decode(Util.all(f, 16000));
        in.setText(article.length() > 4000 ? article.substring(0, 4000) : article);
        box.addView(in, new LinearLayout.LayoutParams(-1, -2));
        final EditText lang = Util.edit(this, "目标语言：zh-CN / en / ja / ko");
        lang.setText("zh-CN");
        box.addView(lang, new LinearLayout.LayoutParams(-1, -2));
        final TextView out = Util.tv(this, "译文", 14, Util.TEXT);
        out.setTextIsSelectable(true);
        box.addView(out, new LinearLayout.LayoutParams(-1, -2));
        Button b = Util.btn(this, "翻译");
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String t = in.getText().toString();
                final String to = lang.getText().toString().trim().length() > 0
                        ? lang.getText().toString().trim() : "zh-CN";
                if (t.trim().length() == 0) return;
                out.setText("处理中…");
                new Thread(new Runnable() { public void run() {
                    try {
                        final String r = Net.translate(t, to, Prefs.translateEndpoint(ViewerActivity.this));
                        runOnUiThread(new Runnable() { public void run() { out.setText(r); }});
                    } catch (final Exception e) {
                        runOnUiThread(new Runnable() { public void run() { out.setText("失败：" + e.getMessage()); }});
                    }
                }}).start();
            }
        });
        box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box); fill(sv);
    }

    private void showDict() {
        final LinearLayout box = padBox();
        box.addView(Util.tv(this, "词典", 14, Util.ACCENT));
        final EditText in = Util.edit(this, "输入英文单词");
        box.addView(in, new LinearLayout.LayoutParams(-1, -2));
        final TextView out = Util.tv(this, "释义", 14, Util.TEXT);
        out.setTextIsSelectable(true);
        box.addView(out, new LinearLayout.LayoutParams(-1, -2));
        Button b = Util.btn(this, "查词");
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String q = in.getText().toString().trim();
                if (q.length() == 0) return;
                out.setText("查询中…");
                new Thread(new Runnable() { public void run() {
                    try {
                        final String r = Net.dict(q, Prefs.translateEndpoint(ViewerActivity.this));
                        runOnUiThread(new Runnable() { public void run() { out.setText(r); }});
                    } catch (final Exception e) {
                        runOnUiThread(new Runnable() { public void run() { out.setText("失败：" + e.getMessage()); }});
                    }
                }}).start();
            }
        });
        box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box); fill(sv);
    }

    private LinearLayout padBox() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 12);
        b.setPadding(p, p, p, p);
        return b;
    }

    /* ---------------------------- 改名 / 下载 ---------------------------- */
    private void renameDlg() {
        final EditText e = Util.edit(this, "新文件名（可把后缀改成 .WCT / .WWK / .BIN）");
        e.setText(f.getName());
        LinearLayout box = new LinearLayout(this);
        box.setPadding(Util.dp(this, 14), Util.dp(this, 8), Util.dp(this, 14), 0);
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
            .setTitle("改文件名 / 末尾格式")
            .setMessage("改完仍按内容魔数识别：「实际格式」不会跟着变。")
            .setView(box)
            .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    String n = Store.safeName(e.getText().toString());
                    File nf = new File(f.getParentFile(), n);
                    boolean ro = Prefs.protectFiles(ViewerActivity.this);
                    if (ro) f.setWritable(true, false);
                    if (f.renameTo(nf)) {
                        if (ro) nf.setReadOnly();
                        f = nf;
                        refreshKind();
                        updateHead();
                        Util.toast(ViewerActivity.this, "已改名为 " + n + "，实际格式仍是 " + sub);
                        showArticle();
                    } else {
                        if (ro) f.setReadOnly();
                        Util.toast(ViewerActivity.this, "改名失败");
                    }
                }
            }).setNegativeButton("取消", null).show();
    }

    private void downloadDlg() {
        final EditText e = Util.edit(this, "下载地址（APK / ZIP / 任意二进制）");
        final EditText nm = Util.edit(this, "落盘文件名（可改末尾格式）");
        String guess = "";
        try {
            List<Store.Rec> rs = Store.records(this);
            for (Store.Rec r : rs) {
                if (r.name.equals(f.getName())) { guess = r.url; break; }
            }
        } catch (Exception ex) {}
        e.setText(guess);
        nm.setText(f.getName());
        LinearLayout box = padBox();
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
        nlp.topMargin = Util.dp(this, 6);
        box.addView(nm, nlp);
        new AlertDialog.Builder(this).setTitle("自己下载到手机")
            .setView(box)
            .setPositiveButton("下载", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    String u = e.getText().toString().trim();
                    if (u.length() == 0) return;
                    String n = nm.getText().toString().trim();
                    Dl.start(ViewerActivity.this, u, n.length() > 0 ? n : null);
                }
            }).setNegativeButton("取消", null).show();
    }

}

