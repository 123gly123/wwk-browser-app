
package com.wanweiju.browser;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/**
 * 0.101：这个类**不再启动**。
 *
 * 上版用它做前台服务通知，结果成了「下载成功后卡退」的真凶：
 * startForegroundService 调用之后系统要求 5 秒内必须成功 startForeground，
 * 但渠道没建成功 / Notification 被拒时 onStartCommand 里 startForeground 抛异常 →
 * catch 后 stopSelf() → 系统抛 ForegroundServiceDidNotStartInTimeException 直接杀 App。
 *
 * 现在通知走「主线程 + 正确渠道 + 普通 notify」，可见消息走应用内对话框 + pending 补弹，
 * 不需要前台服务。类与注册保留但 begin() 是空操作，避免留一个会杀进程的开关。
 */
public final class DownloadFgService extends Service {
    @Deprecated
    public static void begin(android.content.Context c, int id, android.app.Notification n) {
        // 故意空操作：不再 startForegroundService，杜绝 5 秒超时杀应用
    }
    public static boolean active() { return false; }
    public static void update(int id, android.app.Notification n) {}
    public static void end(int id, android.app.Notification n) {}

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        stopSelf();
        return START_NOT_STICKY;
    }
    @Override public void onDestroy() { super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}

