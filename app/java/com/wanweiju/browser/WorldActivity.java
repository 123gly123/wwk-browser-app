
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * 0.88：世界之最 **独立入口** —— 与图书馆、博物馆互不隶属。
 * 顶层固定（标题 / 统计 / 搜索 / 两行筛选 / 工具），卡片区 ScrollView weight=1，
 * 不再像 0.83 博物馆那样两头把正文挤没；按钮 12sp / 36dp 小尺寸。
 */
public class WorldActivity extends Activity {

    private LinearLayout cards;
    private EditText search;
    private TextView stat;
    private String statusFilter = "", catFilter = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        long t0 = MicroLog.begin();
        OpLog.add("打开了 世界之最（独立）");
        Theme.apply(this);
        int bg = Theme.isDark() ? 0xFF0F1420 : 0xFFF5F7FA;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        setContentView(root);
        int pad = Util.dp(this, 12);

        TextView h = Util.tv(this, "🌍 世界之最 · 独立资料库", 20, Util.TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(pad, Util.dp(this, 8), pad, 0);
        root.addView(h);

        stat = Util.tv(this, WorldBests.statLine(), 12, Util.ACCENT);
        stat.setPadding(pad, Util.dp(this, 3), pad, Util.dp(this, 3));
        root.addView(stat);

        TextView tip = Util.tv(this, "只收现行 / 最新 / 有来源的条目 · 点这行看已下线的旧数据", 11, Util.SUB);
        tip.setPadding(pad, 0, pad, Util.dp(this, 5));
        tip.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showRetired(); } });
        root.addView(tip);

        search = Util.edit(this, "搜项目 / 数值 / 保持者 / 地点 / 说明");
        search.setSingleLine(true);
        search.setTextSize(12);
        search.setPadding(pad, Util.dp(this, 4), pad, Util.dp(this, 4));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { render(); }
            public void afterTextChanged(Editable s) {}
        });
        root.addView(search, new LinearLayout.LayoutParams(-1, -2));

        // 状态筛选：5 个小按钮一行
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setPadding(pad, Util.dp(this, 3), pad, 0);
        final String[] sKeys = { "", WorldBests.S_RATIFIED, WorldBests.S_CURRENT,
                                 WorldBests.S_UNRATIFIED, WorldBests.S_APPROX };
        String[] sLabels = { "全部", "已批准", "现行", "未批准", "约数" };
        for (int i = 0; i < sKeys.length; i++) {
            final String k = sKeys[i];
            Button x = small(sLabels[i]);
            x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                statusFilter = k; render();
            }});
            r1.addView(x, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(r1, new LinearLayout.LayoutParams(-1, -2));

        // 分类筛选：5 个小按钮一行
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setPadding(pad, Util.dp(this, 2), pad, Util.dp(this, 4));
        final String[] cKeys = { "", WorldBests.C_TRACK, WorldBests.C_SWIM,
                                 WorldBests.C_GEO, WorldBests.C_REJECT };
        String[] cLabels = { "全类", "田径", "游泳", "地理", "反例" };
        for (int i = 0; i < cKeys.length; i++) {
            final String k = cKeys[i];
            Button x = small(cLabels[i]);
            x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                catFilter = k; render();
            }});
            r2.addView(x, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(r2, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout r3 = new LinearLayout(this);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        r3.setPadding(pad, 0, pad, Util.dp(this, 6));
        Button ex = small("⬇ 导出 TXT");
        ex.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { exportTxt(); } });
        r3.addView(ex, new LinearLayout.LayoutParams(0, -2, 1));
        Button cp = small("📋 复制统计");
        cp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            copy("世界之最 · " + WorldBests.statLine());
        }});
        r3.addView(cp, new LinearLayout.LayoutParams(0, -2, 1));
        Button cl = small("✕ 关闭");
        cl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        r3.addView(cl, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(r3, new LinearLayout.LayoutParams(-1, -2));

        cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.VERTICAL);
        cards.setPadding(pad, 0, pad, pad);
        ScrollView sv = new ScrollView(this);
        sv.addView(cards);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        render();
        MicroLog.end(t0, "打开了 世界之最（独立）");
    }

    private Button small(String s) {
        Button b = Util.ghost(this, s);
        b.setTextSize(11);
        b.setSingleLine(true);
        b.setMinHeight(Util.dp(this, 34));
        b.setPadding(Util.dp(this, 3), Util.dp(this, 2), Util.dp(this, 3), Util.dp(this, 2));
        return b;
    }

    private int statusColor(String s) {
        if (WorldBests.S_RATIFIED.equals(s)) return 0xFF16803C;
        if (WorldBests.S_CURRENT.equals(s)) return 0xFF3B6CF6;
        if (WorldBests.S_UNRATIFIED.equals(s)) return 0xFFB0402A;
        return 0xFFB8781A;
    }

    private void render() {
        cards.removeAllViews();
        String q = search.getText().toString();
        List<WorldBests.E> all = WorldBests.all();
        int shown = 0;
        String lastCat = "";
        for (final WorldBests.E e : all) {
            if (statusFilter.length() > 0 && !e.status.equals(statusFilter)) continue;
            if (catFilter.length() > 0 && !e.cat.equals(catFilter)) continue;
            if (!e.match(q)) continue;
            if (!e.cat.equals(lastCat)) {
                lastCat = e.cat;
                TextView sec = Util.section(this, lastCat);
                sec.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 2));
                cards.addView(sec);
            }
            Button card = new Button(this);
            card.setText("【" + e.status + "】" + e.item + "   " + e.value + "\n"
                    + e.holder + "\n" + e.place + " · " + e.date);
            card.setTextSize(12);
            card.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            card.setSingleLine(false);
            card.setPadding(Util.dp(this, 10), Util.dp(this, 6), Util.dp(this, 10), Util.dp(this, 6));
            GradientDrawable g = Util.box(Theme.isDark() ? 0xFF182030 : 0xFFFFFFFF,
                    statusColor(e.status), Util.dp(this, 6));
            card.setBackgroundDrawable(g);
            card.setTextColor(Theme.isDark() ? 0xFFE8ECF4 : 0xFF1F2329);
            card.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { detail(e); } });
            cards.addView(card, new LinearLayout.LayoutParams(-1, -2));
            shown++;
        }
        if (shown == 0)
            cards.addView(Util.tv(this, "没有符合的条目。清空搜索或点「全部 / 全类」再看。", 12, Util.SUB));
        stat.setText(WorldBests.statLine() + " · 当前显示 " + shown + " 条"
                + (statusFilter.length() > 0 ? " · " + statusFilter : "")
                + (catFilter.length() > 0 ? " · " + catFilter : ""));
    }

    private void detail(final WorldBests.E e) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(e.item + "  " + e.value)
                .setMessage(e.detail())
                .setNegativeButton("关闭", null);
        if (e.url.length() > 0) {
            b.setNeutralButton("🌐 打开来源", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(e.url))); }
                    catch (Throwable x) { Util.toast(WorldActivity.this, "打不开浏览器：" + x.getMessage()); }
                }
            });
        }
        b.setPositiveButton("📋 复制", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { copy(e.detail()); }
        }).show();
    }

    private void showRetired() {
        new AlertDialog.Builder(this)
                .setTitle("🧹 已下线的旧数据（0.88）")
                .setMessage(WorldBests.retiredNote())
                .setPositiveButton("知道了", null).show();
    }

    private void exportTxt() {
        try {
            BookExporter.Result r = BookExporter.export(this, "世界之最", WorldBests.exportTxt(),
                    BookExporter.FORMAT_TXT);
            Util.toast(this, r.ok ? ("已导出：" + r.path) : ("导出失败：" + r.message));
        } catch (Throwable e) {
            Util.toast(this, "导出失败：" + e.getMessage());
        }
    }

    private void copy(String s) {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("世界之最", s));
            Util.toast(this, "已复制");
        } catch (Throwable e) { Util.toast(this, "复制失败：" + e.getMessage()); }
    }
}

