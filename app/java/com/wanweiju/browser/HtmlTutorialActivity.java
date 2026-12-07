
package com.wanweiju.browser;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 0.120：HTML 小白教程页面（替换下线的「GitHub 小白助手」入口）。
 *
 * 界面按前几轮踩过的坑来做：
 *  · 外层永远有 ScrollView，章节默认折叠成一行标题，字号按 dp→px 固定，
 *    不随系统「超大字体」缩放 —— 不会再出现「字太大挡住下面、往下滑不了」。
 *  · 圆点 / 按钮 / 卡片全用 GradientDrawable 自绘，各种 ROM 的 UI 不串味。
 *  · A− / A+ 按像素调字号，展开 / 收起全部、复制全文、复制单段代码都在自己界面里。
 */
public final class HtmlTutorialActivity extends Activity {

    private int textPx;
    private final List<TextView> bodies = new ArrayList<TextView>();
    private final List<View> foldables = new ArrayList<View>();
    private boolean allOpen = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(this);
        textPx = Util.dp(this, 13);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Util.dp(this, 12);
        root.setPadding(pad, pad, pad, pad);

        TextView title = Util.tv(this, "📖 HTML 小白教程", 18, Util.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 18));
        root.addView(title);
        TextView sub = Util.tv(this, HtmlTutorial.note(), 10, Util.SUB);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 10));
        sub.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
        root.addView(sub);

        // 工具条放横向滚动里，窄屏也不会互相压扁
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.addView(tool("A−", new View.OnClickListener() { public void onClick(View v) {
            textPx = Math.max(Util.dp(HtmlTutorialActivity.this, 10), textPx - Util.dp(HtmlTutorialActivity.this, 1));
            applyTextSize();
        }}));
        tools.addView(tool("A+", new View.OnClickListener() { public void onClick(View v) {
            textPx = Math.min(Util.dp(HtmlTutorialActivity.this, 22), textPx + Util.dp(HtmlTutorialActivity.this, 1));
            applyTextSize();
        }}));
        tools.addView(tool("展开 / 收起全部", new View.OnClickListener() { public void onClick(View v) {
            allOpen = !allOpen;
            for (View x : foldables) x.setVisibility(allOpen ? View.VISIBLE : View.GONE);
        }}));
        tools.addView(tool("复制全文", new View.OnClickListener() { public void onClick(View v) {
            copy("HTML 小白教程", HtmlTutorial.fullText());
        }}));
        tools.addView(tool("📦 去 HTML 仓库试", new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent(HtmlTutorialActivity.this, HtmlRepoActivity.class)); }
            catch (Throwable e) { Util.toast(HtmlTutorialActivity.this, "打不开 HTML 仓库：" + e.getMessage()); }
        }}));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(tools);
        root.addView(hs);

        // 章节：标题可点，正文与示例代码默认收起
        for (int i = 0; i < HtmlTutorial.CHAPTERS.length; i++) {
            final String[] ch = HtmlTutorial.CHAPTERS[i];
            final String code = HtmlTutorial.exampleOf(i);
            final List<View> group = new ArrayList<View>();

            Button head = Util.ghost(this, ch[0]);
            head.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
            head.setPadding(pad, Util.dp(this, 6), pad, Util.dp(this, 6));
            root.addView(head, new LinearLayout.LayoutParams(-1, -2));

            TextView body = fixedText(ch[1], false);
            root.addView(body); group.add(body); bodies.add(body);

            if (code.length() > 0) {
                TextView tv = fixedText(code, true);
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 10)));
                tv.setPadding(pad, pad, pad, pad);
                root.addView(tv); group.add(tv); bodies.add(tv);
                Button cp = Util.ghost(this, "⬆ 复制这段示例代码");
                cp.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
                cp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    copy(ch[0] + " · 示例代码", code);
                }});
                root.addView(cp); group.add(cp);
            }

            for (View v : group) { v.setVisibility(View.GONE); foldables.add(v); }
            head.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                boolean open = group.get(0).getVisibility() != View.VISIBLE;
                for (View x : group) x.setVisibility(open ? View.VISIBLE : View.GONE);
            }});
        }

        TextView end = Util.tv(this, HtmlTutorial.note(), 10, Util.SUB);
        end.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 10));
        end.setPadding(0, Util.dp(this, 12), 0, 0);
        root.addView(end);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        setTitle("HTML 小白教程");
    }

    private TextView fixedText(String s, boolean code) {
        TextView v = Util.tv(this, s, 12, code ? Util.TEXT : Util.TEXT);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, code ? Math.max(Util.dp(this, 10), textPx - 1) : textPx);
        v.setTextIsSelectable(true);
        v.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 6));
        return v;
    }

    private void applyTextSize() {
        for (TextView v : bodies) {
            boolean mono = v.getTypeface() != null && v.getTypeface() == Typeface.MONOSPACE;
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                    mono ? Math.max(Util.dp(this, 10), textPx - 1) : textPx);
        }
        Util.toast(this, "正文字号 " + textPx + " px");
    }

    private Button tool(String s, View.OnClickListener l) {
        Button b = Util.ghost(this, s);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        b.setOnClickListener(l);
        return b;
    }

    private void copy(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            Util.toast(this, "已复制：" + label);
        } catch (Throwable e) {
            Util.toast(this, "复制失败：" + e.getMessage());
        }
    }
}

