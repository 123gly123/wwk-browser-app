
package com.wanweiju.browser;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * 0.68：音乐仓库的后台播放。
 *
 * 之前「离开本页仍继续播」只是因为 MediaPlayer 是静态单例、Activity 没 stop，
 * 进程一被系统回收就断，锁屏 / 切 App 也没有任何保活与控制手段。
 * 这里补一个标准前台服务：通知栏显示当前曲目与状态，带 上一首 / 播放暂停 /
 * 下一首 / 停止 四个按钮；持 PARTIAL_WAKE_LOCK、申请音频焦点、耳机拔出暂停。
 *
 * 严格边界：
 * · 不新建第二个 MediaPlayer —— 仍复用 MusicPlayer 的全局单例，服务只保活与控制；
 * · 只有用户主动点播放才 startForeground，点停止立刻 stopSelf，不常驻后台偷跑；
 * · 不读文件内容、不联网、不上传、不收集曲目之外的任何信息；
 * · Android 8+ 通知渠道用反射创建，精简 android.jar 没有 NotificationChannel 类。
 */
public class MusicPlayService extends Service {

    public static final String ACTION_REFRESH = "com.wanweiju.browser.MUSIC_REFRESH";
    public static final String ACTION_TOGGLE  = "com.wanweiju.browser.MUSIC_TOGGLE";
    public static final String ACTION_PREV    = "com.wanweiju.browser.MUSIC_PREV";
    public static final String ACTION_NEXT    = "com.wanweiju.browser.MUSIC_NEXT";
    public static final String ACTION_STOP    = "com.wanweiju.browser.MUSIC_STOP";

    private static final int NOTI_ID = 0x4d17;
    private static final String CHANNEL_ID = "wwj_music_bg";

    private PowerManager.WakeLock wake;
    private AudioManager audio;
    private AudioManager.OnAudioFocusChangeListener focus;
    private BroadcastReceiver noisy;
    private boolean foreground = false;

    /** 用户主动开始播放时调；服务已运行时只是刷新一次通知 */
    public static void ensure(Context c) {
        try {
            c.startService(new Intent(c, MusicPlayService.class).setAction(ACTION_REFRESH));
        } catch (Throwable ignore) {}
    }

    /** 用户点停止 / 释放播放器时调 */
    public static void shutdown(Context c) {
        try { c.stopService(new Intent(c, MusicPlayService.class)); }
        catch (Throwable ignore) {}
    }

    public static String actions() {
        return ACTION_REFRESH + "|" + ACTION_TOGGLE + "|" + ACTION_PREV + "|"
             + ACTION_NEXT + "|" + ACTION_STOP;
    }

    @Override public void onCreate() {
        super.onCreate();
        MusicPlayer.setServiceHook(new Runnable() {
            public void run() { refresh(); }
        });
        makeChannel();
        try { startForeground(NOTI_ID, notification()); foreground = true; }
        catch (Throwable ignore) {}

        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wwj:music");
            wake.setReferenceCounted(false);
            wake.acquire();
        } catch (Throwable ignore) {}

        try {
            audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            focus = new AudioManager.OnAudioFocusChangeListener() {
                public void onAudioFocusChange(int change) {
                    if (change == AudioManager.AUDIOFOCUS_LOSS
                            || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                        MusicPlayer.pause();       // 来电 / 别的应用出声时让路
                }
            };
            audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN);
        } catch (Throwable ignore) {}

        try {
            noisy = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    MusicPlayer.pause();          // 拔耳机暂停，不外放
                }
            };
            registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        } catch (Throwable ignore) {}
    }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? ACTION_REFRESH : i.getAction();
        if (ACTION_STOP.equals(a)) {
            MusicPlayer.stop();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_TOGGLE.equals(a)) MusicPlayer.toggle();
        else if (ACTION_PREV.equals(a)) MusicPlayer.prev();
        else if (ACTION_NEXT.equals(a)) MusicPlayer.next();
        refresh();
        // 进程被杀后不自动复活：静态队列已丢，假装能续播才是骗人
        return START_NOT_STICKY;
    }

    private void refresh() {
        if (!foreground) return;
        try {
            NotificationManager nm =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(NOTI_ID, notification());
        } catch (Throwable ignore) {}
    }

    private Notification notification() {
        String title = MusicPlayer.title() + " · " + PlaybackRate.fullLabel(MusicPlayer.rate());
        String state = MusicPlayer.isStopped() ? "已停止"
                     : MusicPlayer.isPlaying() ? "正在播放 · 后台继续"
                                               : "已暂停 · 后台待命";
        String sub = title + "\n" + state + " · 全局唯一播放器";
        Notification.Builder b = new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_media_play);
        b.setContentTitle("万维局浏览器 · 音乐后台播放");
        b.setContentText(sub);
        b.setOngoing(true);
        b.setOnlyAlertOnce(true);
        try {
            Intent open = new Intent(this, MusicActivity.class);
            open.putExtra("fromNotification", true);
            b.setContentIntent(PendingIntent.getActivity(this, 1, open,
                    PendingIntent.FLAG_UPDATE_CURRENT));
        } catch (Throwable ignore) {}
        b.addAction(android.R.drawable.ic_media_previous, "上一首", pi(ACTION_PREV, 2));
        b.addAction(MusicPlayer.isPlaying()
                        ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                    MusicPlayer.isPlaying() ? "暂停" : "播放", pi(ACTION_TOGGLE, 3));
        b.addAction(android.R.drawable.ic_media_next, "下一首", pi(ACTION_NEXT, 4));
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", pi(ACTION_STOP, 5));
        try {
            Notification.Builder.class.getMethod("setChannelId", String.class)
                    .invoke(b, CHANNEL_ID);
        } catch (Throwable ignore) {}
        return b.getNotification();
    }

    private PendingIntent pi(String action, int req) {
        return PendingIntent.getService(this, req,
                new Intent(this, MusicPlayService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Android 8+ 必须有渠道才显示通知；精简 android.jar 无此类，全部反射，失败就退回旧通道 */
    private void makeChannel() {
        try {
            Class<?> ch = Class.forName("android.app.NotificationChannel");
            Object c = ch.getConstructor(String.class, CharSequence.class, int.class)
                    .newInstance(CHANNEL_ID, "音乐后台播放", 2 /* IMPORTANCE_LOW */);
            Object nm = getSystemService(Context.NOTIFICATION_SERVICE);
            nm.getClass().getMethod("createNotificationChannel", ch).invoke(nm, c);
        } catch (Throwable ignore) {}
    }

    @Override public void onDestroy() {
        MusicPlayer.setServiceHook(null);
        try { if (noisy != null) unregisterReceiver(noisy); } catch (Throwable ignore) {}
        try { if (audio != null && focus != null) audio.abandonAudioFocus(focus); }
        catch (Throwable ignore) {}
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Throwable ignore) {}
        try { if (foreground) stopForeground(true); } catch (Throwable ignore) {}
        foreground = false;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}

