
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/**
 * 0.81：《博物馆》专用图文展陈页 —— 与图书馆的纯文字阅读器彻底分开。
 * 0.82：从图书馆移出，改为主菜单独立入口。
 * 0.83：放大字号、章节导航改弹窗、加 A− / A+。
 * 0.85：按截图重排 —— 0.83 把 8 个按钮放大到 14sp / 46dp 并留在**底部 4 行**，
 *       顶部又铺了 6 行蓝色 403 说明，两头一夹，中间 WebView 只剩「开馆信息 · 摘要」
 *       一行，正文根本看不见。这轮：
 *         · 底部工具组**整体上移到 WebView 之上**，9 个控件排 3 行 × 3 列；
 *         · 按钮 14sp/46dp → **12sp / 36dp**，padding 收窄，仍单行不折行；
 *         · 顶部长说明收成一行短状态，点一下弹完整说明（原文一个字没删）；
 *         · 章节信息并进目录按钮文字，删掉单独占两行的 15sp 标签；
 *         · WebView 最后 addView 且 weight=1，**占满剩余全部高度**。
 *       九个控件一个没删：章节目录 / 上一章 / 下一章 / 本章链接 / 全部 84 条 /
 *       导出清单 / 关闭 / A− / A+。
 *
 * 图片逻辑不变：真实 <img> 尝试，403 自动降级图注卡片，不显示破图、不冒充内置。
 */
public class MuseumActivity extends Activity {

    private static final String PREF = "museum_view";
    private static final String KEY_ZOOM = "zoom";

    private WebView web;
    private int chapter = 0;
    private float zoom = 1.0f;
    private TextView stat;
    private Button tocBtn;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { OpLog.add("打开了 博物馆图文展陈"); } catch (Throwable ignore) {}
        SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
        zoom = clamp(sp.getFloat(KEY_ZOOM, 1.0f));
        final boolean dark = Theme.isDark();
        final int bg = dark ? 0xFF0F1420 : 0xFFF7F9FC;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        int pad = Util.dp(this, 12);

        // ① 标题：保留大字，但上下留白收窄
        TextView h = Util.tv(this, "🏛 博物馆", 22, Util.TEXT);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        h.setPadding(pad, Util.dp(this, 8), pad, 0);
        root.addView(h);

        // ② 副标题：12sp 单行，不再占三行
        TextView sub = Util.tv(this,
                "综合性线上博物馆 · 第一辑 · 208 件展品 / 9 章 / "
              + MuseumAssets.IMG_COUNT + " 张图片 · 独立图文展陈（不在图书馆里）", 12, Util.SUB);
        sub.setSingleLine(true);
        sub.setPadding(pad, Util.dp(this, 2), pad, Util.dp(this, 2));
        root.addView(sub);

        // ③ 状态：一行短状态 + 点击看完整说明。原文全部收进弹窗，不删不改写
        stat = Util.tv(this, shortStatus(), 12, Util.ACCENT);
        stat.setSingleLine(true);
        stat.setPadding(pad, Util.dp(this, 2), pad, Util.dp(this, 4));
        stat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showStatus(); }
        });
        root.addView(stat);

        // ④ 工具矩阵：0.85 从底部整体上移到这里，3 行 × 3 列，全部保留
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setPadding(pad, 0, pad, Util.dp(this, 6));
        tocBtn = compactBtn("📖 章节目录", new View.OnClickListener() {
            public void onClick(View v) { showToc(); }
        });
        addRow(tools, tocBtn,
                compactBtn("◀ 上一章", new View.OnClickListener() { public void onClick(View v) { go(chapter - 1); } }),
                compactBtn("下一章 ▶", new View.OnClickListener() { public void onClick(View v) { go(chapter + 1); } }));
        addRow(tools,
                compactBtn("📋 本章链接", new View.OnClickListener() { public void onClick(View v) { copyChapterLinks(); } }),
                compactBtn("📋 全部 " + MuseumAssets.IMG_COUNT + " 条", new View.OnClickListener() { public void onClick(View v) {
                    copy(MuseumAssets.allLinksText()); } }),
                compactBtn("💾 导出清单", new View.OnClickListener() { public void onClick(View v) { exportLinks(); } }));
        addRow(tools,
                compactBtn("A− 字小", new View.OnClickListener() { public void onClick(View v) { zoomBy(-0.15f); } }),
                compactBtn("A＋ 字大", new View.OnClickListener() { public void onClick(View v) { zoomBy(0.15f); } }),
                compactBtn("✕ 关闭", new View.OnClickListener() { public void onClick(View v) { finish(); } }));
        root.addView(tools, new LinearLayout.LayoutParams(-1, -2));

        // ⑤ WebView 最后加、weight=1：上面全固定，剩下全给正文，不再被两头挤掉
        web = new WebView(this);
        try {
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);          // 只用于 img onerror 降级，不加载外部脚本
            s.setBlockNetworkLoads(false);
            s.setAllowFileAccess(false);
            s.setDomStorageEnabled(false);
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            s.setLoadWithOverviewMode(false);
            s.setUseWideViewPort(false);
            s.setDefaultTextEncodingName("UTF-8");
            web.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView v, String u) {
                    if (u == null) return true;
                    if (u.startsWith("copy:")) { copy(u.substring(5)); return true; }
                    if (u.startsWith("open:")) { openOutside(u.substring(5)); return true; }
                    if (u.startsWith("http://") || u.startsWith("https://")) { openOutside(u); return true; }
                    return true;
                }
            });
        } catch (Throwable ignore) {}
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
        go(0);
    }

    /** 0.85：紧凑按钮 —— 12sp / 最小 36dp / 单行不折行，比 0.83 小一圈 */
    private Button compactBtn(String label, View.OnClickListener l) {
        Button b = Util.ghost(this, label);
        b.setTextSize(12);
        b.setSingleLine(true);
        b.setMinimumHeight(Util.dp(this, 36));
        b.setPadding(Util.dp(this, 4), Util.dp(this, 3), Util.dp(this, 4), Util.dp(this, 3));
        b.setOnClickListener(l);
        return b;
    }

    /** 一行 N 列等宽，列间 4dp，不再两列折行 */
    private void addRow(LinearLayout box, Button... bs) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < bs.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i < bs.length - 1) lp.setMargins(0, 0, Util.dp(this, 4), 0);
            row.addView(bs[i], lp);
        }
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** 一行短状态；完整 403 说明原文放进弹窗，不丢不改写 */
    private static String shortStatus() {
        return "🖼 " + MuseumAssets.IMG_COUNT + " 张图片链接已内置（第一辑 84 + 第二辑 73） · "
             + MuseumAssets.PROBE_DENIED + "/" + MuseumAssets.PROBE_TOTAL
             + " 原站 403 · 点此看完整说明";
    }

    private void showStatus() {
        new AlertDialog.Builder(this).setTitle("🖼 图片说明（原文）")
                .setMessage(MuseumAssets.statusNote())
                .setPositiveButton("知道了", null).show();
    }

    /** 章节目录弹窗：9 章各一行大字，点中即跳，不再横向挤 chip */
    private void showToc() {
        final List<LibraryImport.Chapter> cs = Museum.chapters();
        String[] items = new String[cs.size()];
        for (int i = 0; i < cs.size(); i++)
            // 0.87：第二辑 8 章在目录里加「第二辑 ·」前缀便于区分，
            // 原文标题本身逐字不改、只改显示
            items[i] = (i + 1) + ". " + (i >= 9 ? "第二辑 · " : "")
                     + shortTitle(cs.get(i).title)
                     + (i == chapter ? "   ✓ 当前" : "");
        new AlertDialog.Builder(this).setTitle("📖 章节目录 · 共 " + cs.size() + " 章")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { go(which); }
                }).setNegativeButton("关闭", null).show();
    }

    private static String shortTitle(String s) {
        String t = s.replace("开馆信息 · ", "").replace("：一座没有围墙的综合性博物馆", "");
        if (t.length() > 18) t = t.substring(0, 18);
        return t;
    }

    private static float clamp(float z) { return z < 0.75f ? 0.75f : (z > 1.75f ? 1.75f : z); }

    private void zoomBy(float d) {
        zoom = clamp(zoom + d);
        try { getSharedPreferences(PREF, MODE_PRIVATE).edit().putFloat(KEY_ZOOM, zoom).commit(); }
        catch (Throwable ignore) {}
        render();
        Util.toast(this, "正文字号 " + Math.round(zoom * 100) + "%");
    }

    private void go(int c) {
        if (c < 0 || c >= Museum.chapterCount()) { Util.toast(this, "已经到头了"); return; }
        chapter = c;
        render();
    }

    private void render() {
        try { web.loadDataWithBaseURL(null, MuseumAssets.pageHtml(chapter, Theme.isDark(), zoom),
                "text/html", "utf-8", null); } catch (Throwable e) {
            Util.toast(this, "本章渲染失败：" + e.getMessage());
        }
        int[] im = MuseumAssets.imagesOfChapter(chapter);
        stat.setText(shortStatus());
        tocBtn.setText("📖 章节目录 " + (chapter + 1) + "/" + Museum.chapterCount()
                + " · " + im.length + "图 · " + Math.round(zoom * 100) + "%");
    }

    private void copyChapterLinks() {
        int[] im = MuseumAssets.imagesOfChapter(chapter);
        StringBuilder b = new StringBuilder();
        for (int k : im) b.append(MuseumAssets.alt(k)).append("\n").append(MuseumAssets.url(k)).append("\n\n");
        if (b.length() == 0) b.append("本章没有图片条目。");
        copy(b.toString().trim());
    }

    private void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("博物馆图片链接", s));
            Util.toast(this, "已复制 " + s.length() + " 字符到剪贴板");
        } catch (Throwable e) { Util.toast(this, "复制失败：" + e.getMessage()); }
    }

    private void openOutside(String u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable e) { Util.toast(this, "没有可用的浏览器，地址已可复制"); copy(u); }
    }

    private void exportLinks() {
        try {
            File dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            File f = new File(dir, "博物馆_图片链接清单.txt");
            FileOutputStream o = new FileOutputStream(f);
            // 0.82 起 TXT 只写纯正文、UTF-8 无 BOM
            o.write(MuseumAssets.allLinksText().getBytes("UTF-8"));
            o.close();
            Util.toast(this, "已导出：" + f.getAbsolutePath());
        } catch (Throwable e) { Util.toast(this, "导出失败：" + e.getMessage()); }
    }

    @Override protected void onDestroy() {
        try { if (web != null) web.destroy(); } catch (Throwable ignore) {}
        super.onDestroy();
    }
}

