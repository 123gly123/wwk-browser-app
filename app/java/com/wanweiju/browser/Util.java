
package com.wanweiju.browser;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Locale;

public final class Util {
    private Util() {}
    /** 0.48：改可写静态字段，由 Theme.apply() 按浅色/深色重设；全工程 600+ 处自动跟随 */
    public static int ACCENT = 0xFF3B6CF6;
    public static int LINE   = 0xFFE3E6EB;
    public static int CARD   = 0xFFFFFFFF;
    public static int BG     = 0xFFF5F7FA;
    public static int TEXT   = 0xFF1F2329;
    public static int SUB    = 0xFF8A9099;

    /* ---- UI 0.133：语义色。成功/警告/失败不再各处硬编码，深色模式自动跟随 ---- */
    public static int OK     = 0xFF2E7D32; // 成功·绿
    public static int WARN   = 0xFFB26A00; // 警告·橙
    public static int ERR    = 0xFFB42318; // 失败·红

    /* ---- UI 0.133：统一间距刻度（dp），替代散落的 8/12/16/24 魔法数字 ---- */
    public static final int SP_XS = 4, SP_SM = 8, SP_MD = 12, SP_LG = 16, SP_XL = 24;

    /**
     * UI 0.133：把任意颜色向目标混合，用于按钮按下态 / 浅色底。
     * ratio=0 返回 src，ratio=1 返回 dst。
     */
    public static int mix(int src, int dst, float ratio) {
        float t = ratio < 0f ? 0f : ratio > 1f ? 1f : ratio;
        int a = (int) (Color.alpha(src) + (Color.alpha(dst) - Color.alpha(src)) * t);
        int r = (int) (Color.red(src) + (Color.red(dst) - Color.red(src)) * t);
        int g = (int) (Color.green(src) + (Color.green(dst) - Color.green(src)) * t);
        int b = (int) (Color.blue(src) + (Color.blue(dst) - Color.blue(src)) * t);
        return Color.argb(a, r, g, b);
    }

    /**
     * UI 0.133：给控件背景加按下/禁用反馈。normal 为常态 drawable，
     * 自动生成「按下加深、禁用变灰」两态，全部复用同一形状，零布局抖动。
     */
    private static Drawable pressable(final int normalFill, final int stroke, int r) {
        StateListDrawable d = new StateListDrawable();
        int disabled = mix(normalFill, SUB, 0.55f);
        d.addState(new int[]{-android.R.attr.state_enabled},
                box(disabled, mix(stroke, SUB, 0.55f), r));
        d.addState(new int[]{android.R.attr.state_pressed},
                box(mix(normalFill, Color.BLACK, 0.16f), stroke, r));
        d.addState(new int[]{android.R.attr.state_focused},
                box(mix(normalFill, Color.BLACK, 0.08f), stroke, r));
        d.addState(new int[]{}, box(normalFill, stroke, r));
        return d;
    }

    public static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }
    public static void close(Closeable c) { if (c != null) try { c.close(); } catch (Exception e) {} }

    public static byte[] head(File f, int n) {
        byte[] b = new byte[n];
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            int r = in.read(b);
            if (r < n) b = Arrays.copyOf(b, Math.max(r, 0));
        } catch (Exception e) { return new byte[0]; }
        finally { close(in); }
        return b;
    }
    public static byte[] all(File f, int limit) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        InputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) {
                o.write(b, 0, n);
                if (limit > 0 && o.size() > limit) break;
            }
        } catch (Exception e) {}
        finally { close(in); }
        return o.toByteArray();
    }
    public static String size(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024L * 1024) return String.format("%.1f KB", n / 1024.0);
        if (n < 1024L * 1024 * 1024) return String.format("%.1f MB", n / (1024.0 * 1024));
        return String.format("%.2f GB", n / (1024.0 * 1024 * 1024));
    }
    public static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "无后缀" : name.substring(i + 1).toUpperCase(Locale.US);
    }
    public static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    /**
     * 0.82：统一走 TextCodec，不再「UTF-8 失败就直接 GBK」。
     * 旧写法会把 GBK / Big5 / UTF-16 错解成一屏生僻字、异体字，且保存时固化乱码。
     */
    public static String decode(byte[] b) {
        if (b == null || b.length == 0) return "";
        return TextCodec.decode(b).text;
    }
    /** 0.82：给界面显示实际字符集，不再让人对着乱码猜 */
    public static String charsetOf(byte[] b) { return TextCodec.label(b); }
    public static boolean looksText(byte[] b) {
        if (b.length == 0) return true;
        int bad = 0, n = Math.min(b.length, 4096);
        for (int i = 0; i < n; i++) {
            int x = b[i] & 0xFF;
            if (x == 0 || x < 8 || x == 11 || x == 12 || (x > 13 && x < 32)) bad++;
        }
        return (double) bad / n < 0.02;
    }
    public static String hex(byte[] b, int max) {
        StringBuilder s = new StringBuilder();
        int n = Math.min(b.length, max);
        for (int i = 0; i < n; i += 16) {
            s.append(String.format("%08X  ", i));
            StringBuilder a = new StringBuilder();
            for (int j = 0; j < 16; j++) {
                if (i + j < n) {
                    int x = b[i + j] & 0xFF;
                    s.append(String.format("%02X ", x));
                    a.append(x >= 32 && x < 127 ? (char) x : '.');
                } else { s.append("   "); a.append(' '); }
            }
            s.append(" |").append(a).append("|\n");
        }
        if (b.length > n) s.append("\n… 仅显示前 ").append(n).append(" 字节 / 共 ").append(b.length).append(" 字节");
        return s.toString();
    }
    public static String strip(String s) {
        if (s == null) return "";
        s = s.replaceAll("(?is)<script.*?</script>", " ")
             .replaceAll("(?is)<style.*?</style>", " ")
             .replaceAll("(?is)<!--.*?-->", " ")
             .replaceAll("(?s)<[^>]+>", " ")
             .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
             .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
             .replace("&lt;", "<");
        return s.replaceAll("[ \\t]+", " ").replaceAll("\\n\\s*\\n+", "\n\n").trim();
    }
    public static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
    public static GradientDrawable box(int fill, int stroke, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setStroke(Math.max(1, r / 8), stroke); g.setCornerRadius(r);
        return g;
    }
    public static TextView tv(Context c, String s, int sp, int color) {
        TextView t = new TextView(c); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        return t;
    }
    /** 0.48：统一 44dp 触摸目标 + 12dp 圆角，主按钮在深色下仍保持白字对比
     *  UI 0.133：按钮文字加粗、字号统一 15sp，新增按下/禁用态，禁用时不再「看着能点」。 */
    public static Button btn(Context c, String s) {
        Button b = new Button(c); b.setText(s); b.setAllCaps(false);
        b.setTextSize(15); b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextColor(new ColorStateList(
                new int[][]{{android.R.attr.state_enabled}, {}},
                new int[]{0xFFFFFFFF, mix(0xFFFFFFFF, SUB, 0.45f)}));
        b.setBackgroundDrawable(pressable(ACCENT, ACCENT, dp(c, 12)));
        b.setMinHeight(dp(c, 44)); b.setMinimumWidth(dp(c, 64));
        int px = dp(c, SP_MD); b.setPadding(px, dp(c, SP_SM), px, dp(c, SP_SM));
        return b;
    }
    public static Button ghost(Context c, String s) {
        Button b = new Button(c); b.setText(s); b.setAllCaps(false);
        b.setTextSize(15); b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextColor(ACCENT);
        b.setBackgroundDrawable(pressable(CARD, ACCENT, dp(c, 12)));
        b.setMinHeight(dp(c, 44)); b.setMinimumWidth(dp(c, 64));
        int px = dp(c, SP_MD); b.setPadding(px, dp(c, SP_SM), px, dp(c, SP_SM));
        return b;
    }

    /**
     * 0.83：密集工具栏专用小按钮 —— ghost() 的 minHeight 44dp + 上下 6dp padding
     * 在博物馆页堆三行工具条，直接把 WebView 正文挤到只剩两三行（用户截图「这么小能看见吗」）。
     * tiny 保留圆角与描边，但 10sp / 30dp 高 / minHeight 0 / minWidth 0，
     * 两行工具就能排完 7 个按钮，正文区域多出一倍。别处仍用 ghost，不受影响。
     */
    public static Button tiny(Context c, String s) {
        Button b = new Button(c); b.setText(s); b.setTextColor(ACCENT); b.setAllCaps(false);
        b.setBackgroundDrawable(pressable(CARD, ACCENT, dp(c, 8)));
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinimumWidth(0);
        b.setTextSize(10);
        int px = dp(c, SP_SM - 2); b.setPadding(px, 0, px, 0);
        b.setSingleLine(true);
        return b;
    }

    /* ---- UI 0.133：语义化字体层级。统一字号/字重/行距，替代各处随手写 sp ---- */
    /** 大标题 20sp 加粗 */
    public static TextView h1(Context c, String s) {
        TextView t = tv(c, s, 20, TEXT);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }
    /** 小标题 16sp 加粗 */
    public static TextView h2(Context c, String s) {
        TextView t = tv(c, s, 16, TEXT);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }
    /** 正文 14sp 常规色，行距 1.35 倍 */
    public static TextView body(Context c, String s) {
        TextView t = tv(c, s, 14, TEXT);
        t.setLineSpacing(0, 1.35f);
        return t;
    }
    /** 辅助说明 12sp 次要色，行距 1.3 倍 */
    public static TextView caption(Context c, String s) {
        TextView t = tv(c, s, 12, SUB);
        t.setLineSpacing(0, 1.3f);
        return t;
    }
    /** 语义状态文字：kind 取 OK / WARN / ERR，自动带上对应色与加粗 */
    public static TextView status(Context c, String s, int kind) {
        int col = kind == OK ? OK : kind == WARN ? WARN : kind == ERR ? ERR : TEXT;
        TextView t = tv(c, s, 13, col);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }
    /** 语义色胶囊标签：如「成功 / 警告 / 失败」，浅色底 + 语义色字与描边 */
    public static TextView tag(Context c, String s, int kind) {
        int col = kind == OK ? OK : kind == WARN ? WARN : kind == ERR ? ERR : ACCENT;
        TextView t = tv(c, s, 12, col);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setBackgroundDrawable(box(mix(CARD, col, 0.10f), col, dp(c, SP_SM)));
        int px = dp(c, SP_SM); t.setPadding(px, dp(c, SP_XS), px, dp(c, SP_XS));
        return t;
    }
    /** 分组标题：只做视觉分组，绝不折叠（0.40 的手风琴已撤掉） */
    public static TextView section(Context c, String s) {
        TextView t = tv(c, s, 12, ACCENT);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(c, 14), 0, dp(c, 4));
        return t;
    }
    public static EditText edit(Context c, String hint) {
        EditText e = new EditText(c); e.setHint(hint); e.setSingleLine(true);
        e.setTextSize(15); e.setTextColor(TEXT);
        e.setBackgroundDrawable(box(CARD, LINE, dp(c, 12)));
        int p = dp(c, 12); e.setPadding(p, p, p, p);
        e.setMinHeight(dp(c, 44));
        return e;
    }

    /**
     * 0.50：仓库地址 / 用户名 / 仓库名一律**明文**，不是密码。
     * 显式 URI 输入类型 + 清掉任何 TransformationMethod，
     * 杜绝被系统或输入法当成凭据而显示成圆点。
     */
    public static EditText plainEdit(Context c, String hint) {
        EditText e = edit(c, hint);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                     | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        try { e.setTransformationMethod(null); } catch (Throwable ignore) {}
        e.setSingleLine(true);
        return e;
    }

    /** 只有真正的访问令牌才用密码样式；可切换显示，别和仓库地址混在一起 */
    public static EditText tokenEdit(Context c, String hint) {
        EditText e = edit(c, hint);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                     | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    public static void showToken(EditText e, boolean show) {
        try {
            if (show) {
                e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                             | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            } else {
                e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                             | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            }
            e.setSelection(e.getText().length());
        } catch (Throwable ignore) {}
    }
    /** 0.50：明文可复制的地址卡（仓库地址不是凭据，不脱敏、不隐藏） */
    public static TextView addressCard(Context c, String url) {
        TextView v = tv(c, url, 14, ACCENT);
        v.setBackgroundDrawable(box(CARD, LINE, dp(c, 12)));
        int p = dp(c, 12); v.setPadding(p, p, p, p);
        v.setTextIsSelectable(true);
        v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 8);
        v.setLayoutParams(lp);
        return v;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }
}

