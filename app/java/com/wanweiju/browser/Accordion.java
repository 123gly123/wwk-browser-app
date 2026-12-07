
package com.wanweiju.browser;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.40：设置改「手风琴式」—— 一长条 100 多项的设置页折成可展开分组，
 * 同一时刻只展开一组，点标题切换；再次点已展开的标题可全部收起。
 *
 * 关键取舍：**不改动 settingsDialog 里任何一处 addView，也不动保存逻辑**。
 * 所有 CheckBox / RadioGroup / EditText 都是 Java 局部变量，detach 再 attach
 * 不会丢 checked / 文本状态，保存按钮照常读变量，零回归风险。
 * 只在最后把 box 的直接子 View 重新分组装进新容器。
 *
 * 分组标题识别：短 TextView（无换行、2~46 字）+ 主文字色 + >=12sp。
 * 说明文字是 SUB 色 / 字号更小 / 含换行，不会误判成标题。
 * 开头没有标题的一段自动归到「常规 / 浏览」，并默认展开。
 */
public final class Accordion {
    private Accordion() {}

    private static final class Panel {
        final Button head;
        final LinearLayout body;
        final String name;
        Panel(Button h, LinearLayout b, String n) { head = h; body = b; name = n; }
    }

    public static LinearLayout wrap(final Context c, LinearLayout box) {
        int n = box.getChildCount();
        final View[] kids = new View[n];
        for (int i = 0; i < n; i++) kids[i] = box.getChildAt(i);
        box.removeAllViews();

        final LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        final List<Panel> panels = new ArrayList<Panel>();

        for (int i = 0; i < n; i++) {
            final View v = kids[i];
            if (i == 0 && isMainTitle(v)) { root.addView(v); continue; }  // 顶部「设置」总标题
            if (isHeading(v)) {
                addPanel(c, root, panels, shortName(((TextView) v).getText().toString()));
            } else {
                if (panels.isEmpty()) addPanel(c, root, panels, "常规 / 浏览");
                panels.get(panels.size() - 1).body.addView(v);
            }
        }
        if (panels.isEmpty()) addPanel(c, root, panels, "常规 / 浏览");

        // 第一组默认展开，其余折叠；单开模式
        for (int i = 0; i < panels.size(); i++) setOpen(panels.get(i), i == 0);
        for (int i = 0; i < panels.size(); i++) {
            final int idx = i;
            panels.get(i).head.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) {
                    boolean wasOpen = panels.get(idx).body.getVisibility() == View.VISIBLE;
                    for (int j = 0; j < panels.size(); j++) setOpen(panels.get(j), false);
                    if (!wasOpen) setOpen(panels.get(idx), true);
                }
            });
        }
        return root;
    }

    private static void addPanel(Context c, LinearLayout root, List<Panel> panels, String name) {
        Button h = new Button(c);
        h.setTextSize(13);
        h.setAllCaps(false);
        h.setBackgroundColor(Util.CARD);
        h.setTextColor(Util.ACCENT);
        h.setPadding(Util.dp(c, 10), Util.dp(c, 6), Util.dp(c, 10), Util.dp(c, 6));
        h.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Util.dp(c, 8), Util.dp(c, 4), Util.dp(c, 8), Util.dp(c, 10));
        Panel p = new Panel(h, body, name);
        panels.add(p);
        root.addView(h, new LinearLayout.LayoutParams(-1, -2));
        root.addView(body, new LinearLayout.LayoutParams(-1, -2));
        setOpen(p, false);
    }

    private static void setOpen(Panel p, boolean open) {
        p.body.setVisibility(open ? View.VISIBLE : View.GONE);
        p.head.setText((open ? "▾  " : "▸  ") + p.name
                + (open ? "" : "   （点击展开）"));
    }

    private static boolean isMainTitle(View v) {
        if (!(v instanceof TextView) || v instanceof Button) return false;
        float sp = ((TextView) v).getTextSize()
                / v.getResources().getDisplayMetrics().scaledDensity;
        return sp >= 16;
    }

    private static boolean isHeading(View v) {
        if (!(v instanceof TextView)) return false;
        if (v instanceof Button || v instanceof CheckBox || v instanceof RadioButton
                || v instanceof EditText) return false;
        TextView t = (TextView) v;
        CharSequence cs = t.getText();
        if (cs == null) return false;
        String s = cs.toString().trim();
        if (s.length() < 2 || s.length() > 46 || s.indexOf('\n') >= 0) return false;
        float sp = t.getTextSize() / v.getResources().getDisplayMetrics().scaledDensity;
        return sp >= 12 && t.getCurrentTextColor() == Util.TEXT;
    }

    /** 标题太长时截断，按钮上不换行 */
    public static String shortName(String s) {
        String x = s.trim();
        return x.length() > 20 ? x.substring(0, 20) + "…" : x;
    }

    /** 单测用：纯逻辑，判断一段文字像不像分组标题 */
    public static boolean looksLikeHeading(String s, float sp, int color) {
        if (s == null) return false;
        String x = s.trim();
        return x.length() >= 2 && x.length() <= 46 && x.indexOf('\n') < 0
                && sp >= 12 && color == Util.TEXT;
    }

    public static String note() {
        return "手风琴设置：同一次只展开一组，标题可点开 / 收起；\n"
             + "控件只是换了父容器，勾选与输入不会丢，保存逻辑原样。";
    }
}

