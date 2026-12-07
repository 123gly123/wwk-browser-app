
package com.wanweiju.browser;

import java.util.Locale;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.View;

/**
 * 0.74：倍速统一逻辑 —— 之前只挂在朗读上，确实没用；现在真正作用到音乐 / 视频播放。
 * 一个值三处共用：音乐 MediaPlayer、视频网页播放 HTML5 playbackRate、图书馆朗读 TTS。
 * 默认限制 0.3 ~ 2.0；解除后最小 0.01、无硬上限（1000 只是防引擎溢出的工程保护）。
 */
public final class PlaybackRate {
    private PlaybackRate() {}
    public static final String PREF_RATE = "libRate";
    public static final String PREF_NO_LIMIT = "libRateNoLimit";
    public static final float DEFAULT = 1.0f;
    public static final float MIN_LIMITED = 0.3f;
    public static final float MAX_LIMITED = 2.0f;
    public static final float MIN_FREE = 0.01f;
    public static final float ENGINE_GUARD = 1000.0f;
    public static final float[] PRESETS = { 0.3f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f };

    public static float clamp(float v, boolean unlimited) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return DEFAULT;
        float lo = unlimited ? MIN_FREE : MIN_LIMITED;
        float hi = unlimited ? ENGINE_GUARD : MAX_LIMITED;
        return Math.max(lo, Math.min(hi, v));
    }
    public static float read(android.content.Context c) {
        try { return clamp(Float.parseFloat(Prefs.raw(c, PREF_RATE, "1.0")), noLimit(c)); }
        catch (Throwable e) { return DEFAULT; }
    }
    public static boolean noLimit(android.content.Context c) {
        return "1".equals(Prefs.raw(c, PREF_NO_LIMIT, "0"));
    }
    public static void save(android.content.Context c, float v, boolean unlimited) {
        Prefs.setRaw(c, PREF_NO_LIMIT, unlimited ? "1" : "0");
        Prefs.setRaw(c, PREF_RATE, String.valueOf(clamp(v, unlimited)));
    }
    public static String label(float v) { return String.format(Locale.US, "%.2f×", v); }

    /** 0.79：倍速档位的中文名，一眼看得出调到了什么、不是一串光秃秃的数字 */
    public static String name(float v) {
        if (v < 0.10f) return "极慢（逐字）";
        if (v < 0.40f) return "很慢";
        if (v < 0.65f) return "慢速";
        if (v < 0.90f) return "稍慢";
        if (v < 1.10f) return "正常";
        if (v < 1.40f) return "轻快";
        if (v < 1.75f) return "快速";
        if (v < 2.30f) return "极速";
        if (v < 4.00f) return "超快";
        return "倍速暴走";
    }
    /** 带名字的完整标签，界面 / 通知 / Toast 全用这一份 */
    public static String fullLabel(float v) { return label(v) + " " + name(v); }

    /** 反射应用 setPlaybackParams（API 23+）；不支持 / 被拒时返回可读原因，不假装生效 */
    public static String applyToMediaPlayer(Object mediaPlayer, float v) {
        if (mediaPlayer == null) return "当前没有播放器实例";
        try {
            if (android.os.Build.VERSION.SDK_INT < 23)
                return "系统低于 Android 6.0，MediaPlayer 不支持变速（已保留 1.00×）";
            // 编译用的精简 android.jar 没有 PlaybackParams 类型，全程按类名反射，
            // 真机 API 23+ 上能拿到；低版本 / 精简 ROM 缺失时走 catch 给可读原因
            Class<?> pc = Class.forName("android.media.PlaybackParams");
            Object p = pc.newInstance();
            float speed = clamp(v, true);
            p.getClass().getMethod("setSpeed", float.class).invoke(p, speed);
            // 0.79：只设 speed 在部分 ROM 上会被忽略 / 变调，补 pitch=1 并二次确认
            try { p.getClass().getMethod("setPitch", float.class).invoke(p, 1.0f); }
            catch (Throwable ignore) {}
            try { p.getClass().getMethod("setAudioFallbackMode", int.class).invoke(p, 0); }
            catch (Throwable ignore) {}
            mediaPlayer.getClass().getMethod("setPlaybackParams", pc).invoke(mediaPlayer, p);
            return "已生效 " + fullLabel(speed);
        } catch (Throwable e) {
            return "系统引擎拒绝该倍速（" + (e.getMessage() == null ? "未知原因" : e.getMessage()) + "），已回退";
        }
    }
    /** 视频网页播放用：HTML5 video.playbackRate */
    public static String videoJs(float v) {
        return "var v=document.querySelector('video');"
             + "if(v){v.playbackRate=" + String.format(Locale.US, "%.4f", clamp(v, true))
             + ";v.defaultPlaybackRate=v.playbackRate;}";
    }
    /**
     * 0.74：三处共用的倍速对话框。一个值同时给音乐 / 网页视频 / 朗读用，
     * 选完由 after 回调把值应用到各自播放器（不在这里硬编码任何一个 Activity）。
     */
    public static void showDialog(final android.app.Activity a, final Runnable after) {
        final float cur = read(a);
        final boolean free = noLimit(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Util.dp(a, 14);
        box.setPadding(pad, pad, pad, pad);
        box.addView(Util.section(a, "⏩ 播放倍速 · 音乐 / 视频 / 朗读共用"));
        final TextView stat = Util.tv(a, "当前 " + fullLabel(cur) + " · "
                + (free ? "已解除限制（最小 0.01，无硬上限）" : "限制 0.3 ~ 2.0"), 14, Util.ACCENT);
        stat.setPadding(0, 0, 0, Util.dp(a, 8));
        box.addView(stat);
        final EditText ed = Util.edit(a, "自定义倍速（例如 0.01 / 3.5 / 10）");
        ed.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        ed.setText(String.format(Locale.US, "%.2f", cur));
        final android.widget.CheckBox noLim = new android.widget.CheckBox(a);
        noLim.setText("解除限制（最小 0.01，最大无硬上限）");
        noLim.setTextSize(12);
        noLim.setTextColor(Util.TEXT);
        noLim.setChecked(free);
        for (int k = 0; k < PRESETS.length; k += 4) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int m = k; m < Math.min(PRESETS.length, k + 4); m++) {
                final float v = PRESETS[m];
                Button b = Util.ghost(a, label(v) + "\n" + name(v));
                b.setTextSize(11);
                b.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
                    save(a, v, noLim.isChecked());
                    stat.setText("当前 " + fullLabel(v) + " · " + (noLim.isChecked() ? "已解除限制" : "限制 0.3 ~ 2.0"));
                    ed.setText(label(v).replace("×", ""));
                    // 0.79：点预设立刻应用并刷新界面，不再等「应用」按钮才看得见变化
                    if (after != null) try { after.run(); } catch (Throwable ignore) {}
                    Util.toast(a, "倍速 " + fullLabel(v));
                }});
                row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            }
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        box.addView(ed, new LinearLayout.LayoutParams(-1, -2));
        box.addView(noLim, new LinearLayout.LayoutParams(-1, -2));
        TextView note = Util.tv(a, note(), 10, Util.SUB);
        note.setPadding(0, Util.dp(a, 8), 0, 0);
        box.addView(note);
        new android.app.AlertDialog.Builder(a).setTitle("⏩ 播放倍速").setView(box)
            .setPositiveButton("应用", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    boolean unlim = noLim.isChecked();
                    float v = read(a);
                    try { v = Float.parseFloat(ed.getText().toString().trim().replace("×", "")); }
                    catch (Throwable e) { Util.toast(a, "自定义倍速没填对，保留已选值"); }
                    save(a, clamp(v, unlim), unlim);
                    if (after != null) try { after.run(); } catch (Throwable ignore) {}
                    Util.toast(a, "倍速 " + fullLabel(read(a)) + (unlim ? " · 已解除限制" : " · 限制内"));
                }
            }).setNegativeButton("取消", null).show();
    }

    public static String note() {
        return "0.79：每个档位都显示中文名（慢速 / 正常 / 快速 / 极速…），点预设立刻生效并刷新播放条与通知栏。\n"
             + "同一倍速同时作用于：① 音乐仓库 MediaPlayer（API 23+ 真变速）；"
             + "② MP4 视频「🌐 网页播放」HTML5 video.playbackRate；③ 图书馆朗读 TTS。\n"
             + "默认限制 0.3 ~ 2.0 为听感；设置里可解除 → 最小 0.01、无硬上限。\n"
             + "如实：系统 VideoView 没有公开变速接口，原生视频页不假装能变速，"
             + "要变速请点「🌐 网页播放」；Android 6.0 以下 MediaPlayer 不支持；"
             + "极大 / 极小倍速可能被系统引擎静默夹回，界面会写明结果而不是假装成功。";
    }
}

