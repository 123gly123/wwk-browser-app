
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * 0.68：音乐仓库里的 MP4 / 视频曲目画面页。
 *
 * 仍然是 MusicPlayer 那一个 MediaPlayer 单例：这里只把 SurfaceHolder 交给它
 * setDisplay()，切歌时 reset + setDataSource + setDisplay，绝不 new 第二个实例。
 * 后台播放由 MusicPlayService 保活；本页退出只解绑 Surface，不停止播放。
 *
 * 如实边界：设备解码器播不了的编码（H.265 / VP9 / AV1 / 10bit 等）仍播不了，
 * 会给「网页播放 / 系统播放器打开」出口；视频没有画面时只出声也明确说明。
 */
public class MusicVideoActivity extends Activity implements SurfaceHolder.Callback, MusicPlayer.Listener {

    private SurfaceView surface;
    private TextView title, state;
    private SeekBar seek;
    private Button playBtn;
    private final Handler ui = new Handler();
    private Runnable tick;
    private boolean attached = false;
    private int requested = -1;

    public static void open(Activity a, int index) {
        MusicPlayService.ensure(a);
        android.content.Intent i = new android.content.Intent(a, MusicVideoActivity.class);
        i.putExtra("index", index);
        a.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        requested = getIntent().getIntExtra("index", -1);
        setTitle("🎬 视频播放 · 音乐仓库");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        int p = Util.dp(this, 8);
        root.setPadding(p, p, p, p);

        title = Util.tv(this, "", 14, Color.WHITE);
        title.setSingleLine(true);
        root.addView(title);
        state = Util.tv(this, "准备画面…", 11, 0xFFB0B0B0);
        root.addView(state);

        surface = new SurfaceView(this);
        SurfaceHolder h = surface.getHolder();
        h.addCallback(this);
        root.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));

        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                if (fromUser) MusicPlayer.seek(v);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(seek, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);
        ctrl.addView(small("⏮", new View.OnClickListener() {
            public void onClick(View v) { MusicPlayer.prev(); }
        }));
        playBtn = small("▶", new View.OnClickListener() {
            public void onClick(View v) { MusicPlayer.toggle(); }
        });
        ctrl.addView(playBtn);
        ctrl.addView(small("⏭", new View.OnClickListener() {
            public void onClick(View v) { MusicPlayer.next(); }
        }));
        ctrl.addView(small("⏹", new View.OnClickListener() {
            public void onClick(View v) { MusicPlayer.stop(); MusicPlayService.shutdown(MusicVideoActivity.this); }
        }));
        ctrl.addView(small("🌐 网页播放", new View.OnClickListener() {
            public void onClick(View v) { webPlay(); }
        }));
        ctrl.addView(small("⏩ 倍速", new View.OnClickListener() {
            public void onClick(View v) {
                PlaybackRate.showDialog(MusicVideoActivity.this, new Runnable() { public void run() {
                    MusicPlayer.setRate(PlaybackRate.read(MusicVideoActivity.this));
                }});
            }
        }));
        ctrl.addView(small("📂 系统打开", new View.OnClickListener() {
            public void onClick(View v) {
                String path = MusicPlayer.path();
                if (path.length() > 0) try {
                    java.io.File f = new java.io.File(path);
                    android.net.Uri u = new android.net.Uri.Builder().scheme("content")
                            .authority(Store.AUTHORITY).path("music/" + f.getName()).build();
                    android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                    i.setDataAndType(u, Store.mime(f.getName()));
                    i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(android.content.Intent.createChooser(i, "用系统播放器打开 " + f.getName()));
                } catch (Throwable e) { Util.toast(MusicVideoActivity.this, "打不开：" + e.getMessage()); }
            }
        }));
        root.addView(ctrl, new LinearLayout.LayoutParams(-1, -2));
        root.addView(Util.tv(this,
            "视频用同一个 MediaPlayer 单例；退出本页只解绑画面，后台声音继续播。设备解码器不支持的编码请用网页播放或系统播放器。",
            10, 0xFF909090));
        setContentView(root);
        MusicPlayer.setListener(this);
        onChange();
        startTick();
    }

    private Button small(String s, View.OnClickListener c) {
        Button b = Util.ghost(this, s);
        b.setTextSize(11);
        b.setMinHeight(Util.dp(this, 36));
        b.setMinimumWidth(0);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, Util.dp(this, 36), 1));
        b.setOnClickListener(c);
        return b;
    }

    @Override public void surfaceCreated(SurfaceHolder h) {
        attached = true;
        MusicPlayer.setDisplay(h);
        if (requested >= 0 && requested != MusicPlayer.index()) MusicPlayer.playAt(requested);
        else MusicPlayer.rebindDisplay();       // 已在播：重绑画面，不重置进度
        refresh();
    }
    @Override public void surfaceChanged(SurfaceHolder h, int fmt, int w, int hh) {}
    @Override public void surfaceDestroyed(SurfaceHolder h) {
        attached = false;
        MusicPlayer.setDisplay(null);           // 只解绑画面，不停止声音
        refresh();
    }

    private void webPlay() {
        String path = MusicPlayer.path();
        if (path.length() == 0) { Util.toast(this, "当前没有曲目"); return; }
        try {
            java.io.File f = new java.io.File(path);
            // 0.68：content:// 经 FilesProvider 的 music/ 白名单读取，Android 10+ 比 file:// 稳
            android.net.Uri u = new android.net.Uri.Builder().scheme("content")
                    .authority(Store.AUTHORITY).path("music/" + f.getName()).build();
            android.webkit.WebView w = new android.webkit.WebView(this);
            w.getSettings().setAllowContentAccess(true);
            // 0.74：HTML5 video.playbackRate 需要 JS；只加载本页自造 HTML，不导航到外部
            w.getSettings().setJavaScriptEnabled(true);
            // 精简 android.jar 无此方法（API17+）；反射调用，旧设备不生效也不报错
            try {
                android.webkit.WebSettings.class
                    .getMethod("setMediaPlaybackRequiresUserGesture", boolean.class)
                    .invoke(w.getSettings(), false);
            } catch (Throwable ignore) {}
            w.setBackgroundColor(0xFF000000);
            w.loadDataWithBaseURL(null,
                "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                + "<body style='margin:0;background:#000;display:flex;align-items:center;"
                + "justify-content:center;height:100vh'>"
                + "<video src='" + u.toString() + "' controls autoplay playsinline "
                + "style='max-width:100%;max-height:100%'></video>"
                + "<script>" + PlaybackRate.videoJs(PlaybackRate.read(this)) + "</script>"
                + "</body></html>", "text/html", "utf-8", null);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(0xFF000000);
            box.addView(Util.tv(this, "🌐 网页播放（HTML5 video）· 已按 "
                    + PlaybackRate.label(PlaybackRate.read(this)) + " 设 playbackRate；"
                    + "原生 VideoView 无公开变速接口，不假装能变速。", 11, 0xFFB0B0B0));
            box.addView(w, new LinearLayout.LayoutParams(-1, Util.dp(this, 280)));
            new AlertDialog.Builder(this).setTitle("网页播放").setView(box)
                .setPositiveButton("关闭", null).show();
        } catch (Throwable e) {
            new AlertDialog.Builder(this).setTitle("网页播放")
                .setMessage("内置网页播放打不开（" + e.getMessage() + "）。\n\n"
                    + "可点「📂 系统打开」交给支持该编码的播放器。")
                .setPositiveButton("知道了", null).show();
        }
    }

    /* ------------------------- MusicPlayer.Listener ------------------------- */
    public void onChange() { refresh(); }
    public void onTick() {
        int d = MusicPlayer.duration();
        if (d > 0) seek.setMax(d);
        seek.setProgress(Math.min(MusicPlayer.position(), seek.getMax()));
    }
    public void onError(String why) {
        state.setText("⚠ " + why);
        new AlertDialog.Builder(this).setTitle("播放不了")
            .setMessage(why + "\n\n文件本身多半没坏，是设备解码器不支持这个编码。")
            .setPositiveButton("知道了", null).show();
    }

    private void refresh() {
        if (title == null) return;
        title.setText(MusicPlayer.title());
        playBtn.setText(MusicPlayer.isPlaying() ? "⏸" : "▶");
        String s = MusicPlayer.isStopped() ? "已停止" : MusicPlayer.isPlaying() ? "正在播放" : "已暂停";
        state.setText(s + " · " + (attached ? "画面已挂载" : "无画面（后台只出声）")
                + " · " + MusicFiles.mediaBadge(MusicPlayer.title()));
    }

    private void startTick() {
        tick = new Runnable() {
            public void run() {
                onTick();
                ui.postDelayed(this, 400);
            }
        };
        ui.post(tick);
    }

    @Override protected void onDestroy() {
        if (tick != null) ui.removeCallbacks(tick);
        MusicPlayer.setDisplay(null);
        MusicPlayer.setListener(null);
        super.onDestroy();
    }
}

