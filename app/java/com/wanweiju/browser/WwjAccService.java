
package com.wanweiju.browser;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * 0.60：无障碍辅助点击服务 —— 修 0.59「开了却没作用」。
 *
 * 三处真因对应三处改法：
 *  ① 进程内 static 状态会丢 → 每次事件 / 轮询先 sync() 从 Prefs 读回 App 写的状态；
 *  ② 纯事件驱动，arm 后没有新窗口事件就一次都不扫 → onServiceConnected 起「窗口期内
 *     有限次轮询」，并接受 App 发的 ACC_SCAN 广播立刻扫一次；
 *  ③ 看不出卡在哪 → 记录 connected / scans / rootOk / maxNodes / lastWindow，
 *     每次写回 Prefs，App 的「自检 / 诊断」能一屏显示。
 *
 * 0.67：修「点了第一下就不继续」。原来 walkAndCount 命中后 hit() 一律 DONE、
 * 立刻 return 收工；现在改调 hitAt()，链式模式点中一步后只停**本轮遍历**，
 * 等冷却 + 页面变化，下一次轮询/窗口事件继续下一步，直到走到「选文件」才停。
 * 命中那一轮不覆盖 AccClick 写下的「第 N 步已点中」reason，诊断才看得出进度。
 *
 * 严格边界：只在 AccClick.active（主动 arm + 180 秒窗口）为真时才取根节点；
 * 窗口外、流程走完（DONE / WAIT_PICK）、服务被中断，轮询全部停止，不常驻扫描。
 * 不读输入框、不收集页面文本、不上传、不自动导航、不连点、不替用户选文件、不代提交。
 */
public class WwjAccService extends AccessibilityService {

    public static final String ACTION_SCAN = "com.wanweiju.browser.ACC_SCAN";
    public static final String KEY = "accState";
    private static final long POLL_MS = 1200L;
    private static final int MAX_POLLS = 170;   // 180s / 1.2s ≈ 150，留一点余量后硬停

    private final Handler h = new Handler(Looper.getMainLooper());
    private int polls = 0;
    private boolean running = false, receiverOn = false;
    /** 本轮是否命中：命中后不再覆盖链式写下的分步 reason */
    private boolean hitThisScan = false;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!ACTION_SCAN.equals(i.getAction())) return;
            syncAndScan("广播触发", true);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!AccClick.active(System.currentTimeMillis()) || polls >= MAX_POLLS) {
                stopPolling();
                save();
                return;
            }
            polls++;
            syncAndScan("轮询", false);
            if (AccClick.active(System.currentTimeMillis()) && polls < MAX_POLLS)
                h.postDelayed(this, POLL_MS);
            else { stopPolling(); save(); }
        }
    };

    @Override public void onServiceConnected() {
        AccClick.onConnected();
        AccClick.setReason("服务已连上系统，等待作者主动点一次按钮组");
        if (!receiverOn) {
            try {
                registerReceiver(rx, new IntentFilter(ACTION_SCAN));
                receiverOn = true;
            } catch (Throwable ignore) {}
        }
        save();
        // 连上时不主动扫（还没 arm），只把「已连上」写回给 App 看
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null) return;
        int t = e.getEventType();
        // 精简 android.jar 没有 TYPE_WINDOWS_CHANGED；0.60 已用窗口期轮询兜底，
        // 不依赖「必须有新窗口事件」才会扫描
        if (t != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && t != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;
        String pkg = "";
        try { CharSequence p = e.getPackageName(); if (p != null) pkg = p.toString(); }
        catch (Throwable ignore) {}
        syncAndScan(pkg.length() == 0 ? "窗口事件" : pkg, true);
    }

    /** 每次扫之前都从磁盘读一次：App 可能刚重新 arm，或服务刚被系统冷启动 */
    private void syncAndScan(String window, boolean startPollingIfArmed) {
        try { AccClick.sync(Prefs.raw(this, KEY, "")); } catch (Throwable ignore) {}
        long now = System.currentTimeMillis();
        if (!AccClick.active(now)) { save(); return; }
        AccessibilityNodeInfo root = null;
        int nodes = 0;
        hitThisScan = false;
        try { root = getRootInActiveWindow(); } catch (Throwable ignore) {}
        boolean got = root != null;
        if (got) {
            try { nodes = walkAndCount(root, 0, now); }
            finally { try { root.recycle(); } catch (Throwable ignore) {} }
        }
        AccClick.onScanAt(window, got, nodes, now);
        if (hitThisScan) {
            // 保留 AccClick.hitAt 写的「已点中第 N 步 / 已到选文件」，不覆盖
        } else if (!AccClick.active(now)) {
            // DONE / WAIT_PICK / EXPIRED 的 reason 由 AccClick 自己写，不覆盖
        } else if (!got)
            AccClick.setReason("窗口期内扫过，但当前窗口不给无障碍节点（部分 ROM / WebView）");
        else
            AccClick.setReason("链式第 " + (AccClick.stepIndex() + 1) + " 步「"
                    + AccClick.currentStepName() + "」还没匹配到按钮文案；已扫 "
                    + AccClick.scans() + " 次，GitHub 改版或自定义组件时常见，可手动点网页按钮");
        save();
        if (startPollingIfArmed && AccClick.active(now)) startPolling();
    }

    /** 返回遍历到的节点数；命中只停本轮，链式靠下一轮轮询继续下一步 */
    private int walkAndCount(AccessibilityNodeInfo n, int depth, long now) {
        if (n == null || depth > 40) return 0;
        int count = 1;
        if (!AccClick.active(now)) return count;
        String label = textOf(n);
        if (label.length() > 0 && AccClick.acceptAt(label, System.currentTimeMillis())) {
            if (clickUp(n, 0)) {
                hitThisScan = true;
                if (AccClick.inFlow()) {
                    AccClick.hitAt(label, System.currentTimeMillis());
                } else {
                    AccClick.hit(label);   // 单步模式：点中即收工，旧行为
                }
                return count;   // 本轮停止，不连点；链式等冷却后由下一轮继续
            }
        }
        int c = 0;
        try { c = n.getChildCount(); } catch (Throwable ignore) {}
        for (int i = 0; i < c; i++) {
            AccessibilityNodeInfo ch = null;
            try { ch = n.getChild(i); } catch (Throwable ignore) {}
            if (ch == null) continue;
            try { count += walkAndCount(ch, depth + 1, now); }
            finally { try { ch.recycle(); } catch (Throwable ignore) {} }
            if (!AccClick.active(now) || hitThisScan) break;
        }
        return count;
    }

    private boolean clickUp(AccessibilityNodeInfo n, int up) {
        if (n == null || up > 2) return false;
        try { if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true; }
        catch (Throwable ignore) {}
        AccessibilityNodeInfo p = null;
        try { p = n.getParent(); } catch (Throwable ignore) {}
        if (p == null) return false;
        boolean r;
        try { r = clickUp(p, up + 1); }
        finally { try { p.recycle(); } catch (Throwable ignore) {} }
        return r;
    }

    /** 只取 text / contentDescription 匹配按钮文案，绝不读输入框内容并外传 */
    private String textOf(AccessibilityNodeInfo n) {
        CharSequence t = null;
        try { t = n.getText(); } catch (Throwable ignore) {}
        if (t == null || t.length() == 0) {
            try { t = n.getContentDescription(); } catch (Throwable ignore) {}
        }
        return t == null ? "" : t.toString();
    }

    private void startPolling() {
        if (running) return;
        running = true; polls = 0;
        h.removeCallbacks(tick);
        h.postDelayed(tick, POLL_MS);
    }

    private void stopPolling() {
        running = false;
        h.removeCallbacks(tick);
    }

    /** 诊断与状态写回磁盘，App 界面读得到；这是「没作用能看出卡在哪」的关键 */
    private void save() {
        try { Prefs.setRaw(this, KEY, AccClick.serialize()); }
        catch (Throwable ignore) {}
    }

    @Override public void onInterrupt() {
        stopPolling();
        AccClick.cancel();
        save();
    }

    @Override public boolean onUnbind(Intent intent) {
        stopPolling();
        if (receiverOn) { try { unregisterReceiver(rx); } catch (Throwable ignore) {} receiverOn = false; }
        return super.onUnbind(intent);
    }
}

