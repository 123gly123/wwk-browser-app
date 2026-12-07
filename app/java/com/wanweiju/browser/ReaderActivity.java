
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 0.102：全屏阅读重做 —— 「直接把文章弄到全屏」。
 *
 * 上版三个真因（截图里全看得见）：
 * ① 标题和 4 个按钮挤在同一行 HORIZONTAL，标题是 (0, weight=1)；
 *    Util.ghost 每个按钮 minWidth 64dp / minHeight 44dp，四个至少 256dp，
 *    再叠加系统的超大字体缩放 → 标题被压到宽度接近 0，每个汉字换行，
 *    就成了左边那一列竖排单字。各种 ROM 的 Button 默认最小尺寸 / 字体缩放都不一样，
 *    写死 dp 必然爆版。
 * ② 统计行 + 一大段 Reader.note() 说明放在正文 ScrollView 之外，各占固定一行，
 *    系统字体一大就膨胀成灰色大字压在文章上，正文反而没地方。
 * ③ 所谓「全屏」只是隐藏状态栏，界面上仍铺满按钮 / 统计 / 说明 —— 不是文章全屏。
 *
 * 这版：FrameLayout 里 ScrollView 直接 MATCH_PARENT 铺满整屏，标题作为文章头部
 * 完整换行、跟正文一起滚；统计与说明收进「ⓘ」弹窗；工具默认收起，
 * 只剩右上 ✕ / 右下 ⚙ 两个自绘小圆点。所有控件用 GradientDrawable 自己画、
 * 字号按 px（dp 换算）设定，不随系统字体缩放爆版 —— 不同系统 UI 长得一样。
 */
public class ReaderActivity extends Activity {
    private static final String EX_TITLE = "wwj_title", EX_TEXT = "wwj_text";
    private TextView body, percentBox, titleView;
    private ScrollView scroller;
    private LinearLayout tools;
    private View fabTools, fabExit;
    private int sp;
    private boolean percentMode = false, toolsOpen = false;
    private float downX = 0, downY = 0;
    private int screenW = 0, screenH = 0;

    public static void open(Context c, String title, String text) {
        open(c, title, text, false);
    }

    /** 0.51 ⑲：从「打开文件」工具条直接进百分之模式 */
    public static void openPercent(Context c, String title, String text) {
        open(c, title, text, true);
    }

    private static void open(Context c, String title, String text, boolean percent) {
        Intent i = new Intent(c, ReaderActivity.class);
        i.putExtra(EX_TITLE, title == null ? "全文阅读" : title);
        i.putExtra(EX_TEXT, text == null ? "" : text);
        i.putExtra("wwj_percent", percent);
        c.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { requestWindowFeature(Window.FEATURE_NO_TITLE); } catch (Throwable ignore) {}
        try { getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN); } catch (Throwable ignore) {}
        hideBars();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        String title = getIntent().getStringExtra(EX_TITLE);
        final String text = getIntent().getStringExtra(EX_TEXT);
        sp = Reader.clamp(readSp());
        percentMode = getIntent().getBooleanExtra("wwj_percent", false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Util.BG);

        // ① 文章本体：ScrollView 直接铺满整屏，标题是文章第一行，完整显示、自动换行
        LinearLayout article = new LinearLayout(this);
        article.setOrientation(LinearLayout.VERTICAL);
        int pad = px(16);
        article.setPadding(pad, pad, pad, px(24));

        titleView = new TextView(this);
        titleView.setText("📖 " + (title == null ? "全文阅读" : title));
        titleView.setTextColor(Util.TEXT);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(21));   // px：不吃系统字体缩放
        titleView.setSingleLine(false);
        titleView.setEllipsize(null);                                  // 一个字都不截断
        titleView.setIncludeFontPadding(false);
        titleView.setLineSpacing(px(3), 1.15f);
        titleView.setTextIsSelectable(true);
        article.addView(titleView, new LinearLayout.LayoutParams(-1, -2));

        View rule = new View(this);                                    // 自绘细分隔线
        rule.setBackgroundColor(Util.ACCENT);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        rlp.topMargin = px(12); rlp.bottomMargin = px(14);
        article.addView(rule, rlp);

        body = new TextView(this);
        body.setTextColor(Util.TEXT);
        body.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(sp));
        body.setTextIsSelectable(true);
        body.setTypeface(Typeface.SERIF);
        body.setLineSpacing(px(4), 1.15f);
        body.setText(text == null ? "" : text);
        article.addView(body, new LinearLayout.LayoutParams(-1, -2));

        scroller = new ScrollView(this);
        scroller.setFillViewport(true);
        scroller.addView(article, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroller, new FrameLayout.LayoutParams(-1, -1));

        // ② 悬浮小圆点：默认全屏只留这两个，不挡文章
        fabExit = dot("✕", new View.OnClickListener() { public void onClick(View v) { finish(); } });
        FrameLayout.LayoutParams ep = dotLp(Gravity.TOP | Gravity.RIGHT);
        ep.topMargin = px(10); ep.rightMargin = px(10);
        root.addView(fabExit, ep);

        fabTools = dot("⚙", new View.OnClickListener() { public void onClick(View v) {
            toolsOpen = !toolsOpen;
            tools.setVisibility(toolsOpen ? View.VISIBLE : View.GONE);
        }});
        FrameLayout.LayoutParams tp = dotLp(Gravity.BOTTOM | Gravity.RIGHT);
        tp.bottomMargin = px(14); tp.rightMargin = px(10);
        root.addView(fabTools, tp);

        // ③ 工具面板：一个按钮都没删，只是默认收起，点 ⚙ 才展开
        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setBackgroundDrawable(rounded(Util.CARD, Util.ACCENT, px(14)));
        int tp2 = px(8);
        tools.setPadding(tp2, tp2, tp2, tp2);
        tools.addView(tool("％ 百分之", new View.OnClickListener() { public void onClick(View v) { togglePercent(); } }));
        tools.addView(tool("A−", new View.OnClickListener() { public void onClick(View v) { zoom(-2); } }));
        tools.addView(tool("A+", new View.OnClickListener() { public void onClick(View v) { zoom(2); } }));
        tools.addView(tool("ⓘ 信息", new View.OnClickListener() { public void onClick(View v) { infoDialog(); } }));
        tools.addView(tool("✕ 收起", new View.OnClickListener() { public void onClick(View v) {
            toolsOpen = false; tools.setVisibility(View.GONE);
        }}));
        tools.addView(tool("退出", new View.OnClickListener() { public void onClick(View v) { finish(); } }));
        tools.setVisibility(View.GONE);
        FrameLayout.LayoutParams toolsLp = new FrameLayout.LayoutParams(-1, -2);
        toolsLp.gravity = Gravity.BOTTOM;
        toolsLp.leftMargin = px(10); toolsLp.rightMargin = px(10);
        toolsLp.bottomMargin = px(56);
        root.addView(tools, toolsLp);

        // ④ 百分之卡片：只在开模式时悬浮，不占文章布局
        percentBox = new TextView(this);
        percentBox.setTextColor(Util.TEXT);
        percentBox.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(13));
        percentBox.setTextIsSelectable(true);
        percentBox.setBackgroundDrawable(rounded(Util.CARD, Util.ACCENT, px(12)));
        int pb = px(10);
        percentBox.setPadding(pb, pb, pb, pb);
        percentBox.setVisibility(View.GONE);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, -2);
        pp.gravity = Gravity.TOP;
        pp.leftMargin = px(10); pp.rightMargin = px(46); pp.topMargin = px(10);
        root.addView(percentBox, pp);

        setContentView(root);
        applyPercentMode();
        // 点文章任意处收起工具，回到纯文章全屏
        scroller.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (toolsOpen) { toolsOpen = false; tools.setVisibility(View.GONE); }
        }});
        root.setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
            public void onSystemUiVisibilityChange(int v) {
                if ((v & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) hideBars();
            }
        });
    }

    /** 按屏幕宽度自适应：不同系统密度 / 字体缩放下尺寸一致 */
    private int px(int dp) {
        float f = getResources().getDisplayMetrics().density;
        return Math.round(dp * (f <= 0 ? 1f : f));
    }

    private GradientDrawable rounded(int fill, int stroke, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setStroke(Math.max(1, px(1)), stroke); g.setCornerRadius(r);
        return g;
    }

    /** 自绘圆形小悬浮按钮，不用系统 Button 默认样式（各 ROM 最小宽度不一样） */
    private View dot(String s, View.OnClickListener c) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextColor(Util.ACCENT);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(15));
        v.setGravity(Gravity.CENTER);
        int d = Math.max(px(30), Math.min(px(40), screenW / 10));
        GradientDrawable g = rounded(Util.CARD, Util.ACCENT, d / 2);
        v.setBackgroundDrawable(g);
        v.setOnClickListener(c);
        return v;
    }

    private FrameLayout.LayoutParams dotLp(int gravity) {
        int d = Math.max(px(30), Math.min(px(40), screenW / 10));
        return new FrameLayout.LayoutParams(d, d, gravity);
    }

    /** 工具按钮：自绘背景 + 按屏宽均分，不再用 ghost() 的 64dp 最小宽度 */
    private Button tool(String s, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextColor(Util.ACCENT);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(11));
        b.setBackgroundDrawable(rounded(Util.CARD, Util.ACCENT, px(8)));
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinimumWidth(0);
        b.setSingleLine(true);
        int p = px(4);
        b.setPadding(p, 0, p, 0);
        b.setOnClickListener(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(32), 1);
        lp.leftMargin = px(2); lp.rightMargin = px(2);
        b.setLayoutParams(lp);
        return b;
    }

    private int readSp() {
        try { return Integer.parseInt(Prefs.raw(this, Reader.PREF_SP, String.valueOf(Reader.DEFAULT_SP))); }
        catch (Throwable e) { return Reader.DEFAULT_SP; }
    }

    private void zoom(int d) {
        sp = Reader.clamp(sp + d);
        Prefs.setRaw(this, Reader.PREF_SP, String.valueOf(sp));
        body.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(sp));
        Util.toast(this, "字号 " + sp + "sp");
    }

    /** 统计与说明不再占正文空间，点「ⓘ 信息」才看 */
    private void infoDialog() {
        String txt = body.getText().toString();
        Reader.Stats s = Reader.of(txt, txt.getBytes().length);
        String msg = Reader.line(s) + "  ·  字号 " + sp + "sp\n\n"
                + Reader.note() + "\n\n"
                + "0.102：标题完整显示、文章直接全屏；统计与说明收进本弹窗，不再压在正文上。";
        try {
            new AlertDialog.Builder(this).setTitle("本页信息").setMessage(msg)
                    .setPositiveButton("好", null).show();
        } catch (Throwable ignore) {}
    }

    private void hideBars() {
        try {
            View d = getWindow().getDecorView();
            int f = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LOW_PROFILE;
            // 0x1000 = IMMERSIVE_STICKY（API 19+）；编译用的 framework stub 较旧，写本地常量
            if (Build.VERSION.SDK_INT >= 19)
                f |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | 0x1000;
            d.setSystemUiVisibility(f);
        } catch (Throwable ignore) {}
    }

    /* ---------------- 0.51 ⑲：百分之模式 ---------------- */
    private void togglePercent() {
        percentMode = !percentMode;
        applyPercentMode();
        Util.toast(this, percentMode ? "百分之模式已开：点任意字 / 句 / 段" : "百分之模式已关");
    }

    private void applyPercentMode() {
        if (percentBox == null) return;
        if (!percentMode) {
            percentBox.setVisibility(View.GONE);
            body.setOnTouchListener(null);
            return;
        }
        percentBox.setVisibility(View.VISIBLE);
        percentBox.setText("％ 百分之模式 · 点全文任意一处\n" + Percent.note());
        body.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent ev) {
                if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    downX = ev.getX(); downY = ev.getY();
                } else if (ev.getAction() == android.view.MotionEvent.ACTION_UP) {
                    float dx = ev.getX() - downX, dy = ev.getY() - downY;
                    if (dx * dx + dy * dy < 400f) showPercent(ev.getX(), ev.getY());
                }
                return false;   // 不消费：ScrollView 照常滚、长按照常选字
            }
        });
    }

    private void showPercent(float x, float y) {
        try {
            android.text.Layout lo = body.getLayout();
            if (lo == null) return;
            int yy = (int) y - body.getTotalPaddingTop()
                   + (scroller != null ? scroller.getScrollY() : 0);
            int xx = (int) x - body.getTotalPaddingLeft();
            int line = lo.getLineForVertical(Math.max(0, yy));
            int off = lo.getOffsetForHorizontal(line, Math.max(0, xx));
            String txt = body.getText().toString();
            off = Math.max(0, Math.min(txt.length(), off));
            percentBox.setText("％ " + Percent.line(Percent.at(txt, off)));
        } catch (Throwable e) {
            percentBox.setText("％ 取不到点击位置：" + e.getClass().getSimpleName());
        }
    }

    @Override protected void onResume() { super.onResume(); hideBars(); }
    @Override public void onBackPressed() { finish(); }
}

