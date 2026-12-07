
package com.wanweiju.browser;

import android.media.MediaPlayer;
import android.os.Handler;
import android.view.SurfaceHolder;
import android.os.Looper;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 0.56：全局只有一个播放器。
 * 网页里那句「全局只有一个 <audio> 元素，切歌换 src，不重复建实例」，
 * 在 Android 原生里对应一个 MediaPlayer 单例：切歌走 reset() + setDataSource()，
 * 永远不 new 第二个实例。App 内所有仓库、所有入口共用这一份。
 *
 * 顺序 / 单曲循环 / 随机（避己）全部交给 PlayOrder 的纯逻辑决定，
 * 这里只执行结果，方便 JVM 单独验证模式切换。
 */
public final class MusicPlayer {
    private MusicPlayer() {}

    public interface Listener {
        void onChange();            // 曲目 / 播放状态变化，UI 重画
        void onTick();              // 进度刷新
        void onError(String why);   // 解码器 / 文件问题，如实说
    }

    private static MediaPlayer MP;                 // 唯一实例，进程内只创建一次
    private static Listener listener;
    private static final List<String> PATHS  = new ArrayList<String>();
    private static final List<String> TITLES = new ArrayList<String>();
    private static int index = -1;
    private static int mode = PlayOrder.SEQUENCE;
    private static boolean playing = false, stopped = true;
    private static Handler ui;
    private static Runnable tick;
    /** 0.68：视频画面（同一个 MediaPlayer，只换 Surface，不 new 第二个实例） */
    private static SurfaceHolder display;
    /** 前台服务注册：状态变化时刷新通知栏，不额外建播放器 */
    private static Runnable serviceHook;
    private static final Random RND = new Random();
    /** 0.74：真正的播放倍速。切歌 / 恢复播放都会重新应用，不只在朗读上 */
    private static float rate = 1.0f;
    private static String rateNote = "未应用";

    private static MediaPlayer mp() {
        if (MP == null) MP = new MediaPlayer();
        return MP;
    }
    private static Handler h() {
        if (ui == null) ui = new Handler(Looper.getMainLooper());
        return ui;
    }

    public static void setListener(Listener l) { listener = l; }
    public static void setServiceHook(Runnable r) { serviceHook = r; }

    /** 视频页 surfaceCreated / destroyed 调；null 表示只出声、不要画面 */
    public static void setDisplay(SurfaceHolder h) {
        display = h;
        try { mp().setDisplay(h); } catch (Throwable ignore) {}
    }
    /** 已在播时重新挂画面：不 reset、不丢进度 */
    public static void rebindDisplay() {
        try { mp().setDisplay(display); } catch (Throwable ignore) {}
    }
    public static boolean isVideoCurrent() { return MusicFiles.isVideoName(title()); }
    public static int mode() { return mode; }
    public static void setMode(int m) { mode = m < 0 || m > 2 ? PlayOrder.SEQUENCE : m; fire(); }
    public static int index() { return index; }
    public static int size() { return PATHS.size(); }
    public static boolean isPlaying() { return playing; }
    public static float rate() { return rate; }
    public static String rateNote() { return rateNote; }
    /** 保存并立刻应用到全局唯一的 MediaPlayer；返回可读结果，不假装生效 */
    public static void setRate(float v) {
        rate = v;
        if (MP != null && playing) rateNote = PlaybackRate.applyToMediaPlayer(MP, rate);
        else rateNote = "已保存 " + PlaybackRate.fullLabel(rate) + "；起播时自动应用";
        fire();
    }
    public static boolean isStopped() { return stopped; }
    public static String title() {
        return index >= 0 && index < TITLES.size() ? TITLES.get(index) : "（未选择曲目）";
    }
    public static String path() {
        return index >= 0 && index < PATHS.size() ? PATHS.get(index) : "";
    }
    public static int duration() {
        try { return playing || !stopped ? mp().getDuration() : 0; } catch (Throwable e) { return 0; }
    }
    public static int position() {
        try { return playing || !stopped ? mp().getCurrentPosition() : 0; } catch (Throwable e) { return 0; }
    }

    /** 用当前仓库的 rows() 结果替换队列；顺序播放就是 order 升序的这份队列 */
    public static void setQueue(List<MusicRepo.Row> rows) {
        PATHS.clear(); TITLES.clear();
        if (rows != null) for (MusicRepo.Row r : rows) {
            if (MusicFiles.exists(r.path)) { PATHS.add(r.path); TITLES.add(r.title); }
        }
        if (index >= PATHS.size()) index = PATHS.size() - 1;
        fire();
    }

    public static boolean hasQueue() { return !PATHS.isEmpty(); }

    public static void playAt(int i) {
        if (i < 0 || i >= PATHS.size()) { stop(); return; }
        index = i;
        stopped = false;
        try {
            MediaPlayer m = mp();               // ← 复用同一个实例
            m.reset();                          // ← 切歌换 src，不 new
            m.setDataSource(PATHS.get(i));
            try { m.setDisplay(display); } catch (Throwable ignore) {}  // 0.68：reset 会清 Surface，重新挂上
            m.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer x) {
                    try {
                        // 0.79：先变速再 start —— 部分 ROM 在 start() 之后才设 PlaybackParams 不生效
                        rateNote = PlaybackRate.applyToMediaPlayer(x, rate);
                        x.start(); playing = true;
                        // 起播后再确认一次，确保被系统夹回时 rateNote 写的是真实结果
                        rateNote = PlaybackRate.applyToMediaPlayer(x, rate);
                        startTick(); fire();
                    }
                    catch (Throwable e) { err("起播失败：" + e.getMessage()); }
                }
            });
            m.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer x) { onComplete(); }
            });
            m.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer x, int what, int extra) {
                    playing = false; stopTick();
                    err("设备解码器播不了这首（" + what + "/" + extra
                        + "）。文件本身没坏，可点「系统打开」用支持该编码的播放器。");
                    return true;
                }
            });
            m.prepareAsync();
            fire();
        } catch (Throwable e) {
            playing = false; stopped = true;
            err("打开失败：" + e.getMessage());
        }
    }

    private static void onComplete() {
        if (PATHS.isEmpty()) { stop(); return; }
        int rnd = PATHS.isEmpty() ? 0 : RND.nextInt(PATHS.size());
        PlayOrder.Step s = PlayOrder.next(mode, PATHS.size(), index, rnd);
        if (s.stop) { stop(); return; }                 // 顺序到尾停，不回绕
        if (s.restart) {                               // 单曲循环：不动 index，currentTime=0
            try { mp().seekTo(0); mp().start(); playing = true;
                  rateNote = PlaybackRate.applyToMediaPlayer(mp(), rate); startTick(); fire(); }
            catch (Throwable e) { err("重播失败：" + e.getMessage()); }
            return;
        }
        playAt(s.index);                               // 随机避己 / 顺序下一首
    }

    public static void toggle() {
        if (stopped || index < 0) { if (hasQueue()) playAt(0); return; }
        try {
            MediaPlayer m = mp();
            if (playing) { m.pause(); playing = false; stopTick(); }
            else { m.start(); playing = true;
                   rateNote = PlaybackRate.applyToMediaPlayer(m, rate); startTick(); }
            fire();
        } catch (Throwable e) { err("播放控制失败：" + e.getMessage()); }
    }

    public static void pause() {
        try { if (playing) { mp().pause(); playing = false; stopTick(); fire(); } }
        catch (Throwable ignore) {}
    }

    public static void next() {
        PlayOrder.Step s = PlayOrder.manualNext(PATHS.size(), index);
        if (s.stop) { stop(); return; }
        playAt(s.index);
    }
    public static void prev() { if (hasQueue()) playAt(PlayOrder.prev(PATHS.size(), index)); }

    public static void seek(int ms) {
        try { mp().seekTo(Math.max(0, ms)); } catch (Throwable ignore) {}
    }

    /** 到尾停 / 用户点停止：只停不改队列，实例仍在，下次直接复用 */
    public static void stop() {
        try { if (playing) mp().stop(); } catch (Throwable ignore) {}
        playing = false; stopped = true; stopTick(); fire();
    }

    /** 0.68：用户点播放就请前台服务保活，点停止由服务自己 stopSelf */
    public static void ensureBackground(android.content.Context c) {
        if (c != null) MusicPlayService.ensure(c);
    }

    /** 明确释放唯一实例；只在用户主动「释放播放器」时调，之后再用会重新建一个 */
    public static void release() {
        stop();
        try { if (MP != null) { MP.reset(); MP.release(); } } catch (Throwable ignore) {}
        MP = null;
    }

    private static void startTick() {
        stopTick();
        tick = new Runnable() {
            public void run() {
                if (!playing) return;
                if (listener != null) try { listener.onTick(); } catch (Throwable ignore) {}
                h().postDelayed(this, 400);
            }
        };
        h().post(tick);
    }
    private static void stopTick() {
        if (tick != null) { try { h().removeCallbacks(tick); } catch (Throwable ignore) {} tick = null; }
    }
    private static void fire() {
        if (listener != null) try { listener.onChange(); } catch (Throwable ignore) {}
        if (serviceHook != null) try { serviceHook.run(); } catch (Throwable ignore) {}
    }
    private static void err(String why) {
        if (listener != null) try { listener.onError(why); } catch (Throwable ignore) {}
        fire();
    }
}

