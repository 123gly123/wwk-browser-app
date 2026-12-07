
package com.wanweiju.browser;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 0.116：菜单最上头「⬇ 当前下载 / 往日下载」。
 *
 * 数据都来自本机真实状态，不编：
 *  · 进行中：DlBanner 里那条常驻状态（百分比 / 已下 / 总长 / 当前速度 / 预计剩余 / 保存路径）
 *  · 往日：Store.records() 里 App 自研引擎落过盘的记录，倒序列最近 20 条，
 *    文件还在就标真实字节数，不在了就写「文件已不在」，不假装还在
 *  · 复制 / 清空都走系统已有入口，不新增权限
 *
 * 纯格式化方法 formatLine / emptyText 不碰 Android，JVM 单测可真跑。
 */
public final class DownloadCenter {
    private DownloadCenter() {}

    public static final int MAX_RECENT = 20;

    /** 纯函数：往日记录的一行，文件不存在就如实写。 */
    public static String formatLine(String name, String path, long size, boolean exists) {
        return "· " + name + "\n    " + (exists ? Util.size(size) : "文件已不在")
                + "  ·  " + path;
    }

    public static String emptyText() {
        return "（还没有下载记录；从这里点「下载当前地址」或到官网点「立即下载」就会产生）";
    }

    public static String currentText(Context c) {
        String s = DlBanner.snapshot();
        if (s.length() > 0) return s;
        return "（当前没有正在下载的任务）\n"
             + "公平带宽：" + FairShare.label(FairShare.pct(c))
             + " · " + FairShare.global().summary(FairShare.pct(c));
    }

    public static String historyText(Context c) {
        List<Store.Rec> rs;
        try { rs = Store.records(c); } catch (Throwable e) { return emptyText(); }
        if (rs == null || rs.isEmpty()) return emptyText();
        StringBuilder b = new StringBuilder();
        int n = Math.min(MAX_RECENT, rs.size());
        for (int i = 0; i < n; i++) {
            Store.Rec r = rs.get(rs.size() - 1 - i);       // 倒序：最近一条在最上
            if (r == null) continue;
            File f = null;
            long size = 0; boolean exists = false;
            try { f = new File(r.path); exists = f.exists(); if (exists) size = f.length(); }
            catch (Throwable ignore) {}
            if (i > 0) b.append('\n');
            b.append(formatLine(r.name, r.path, size, exists));
        }
        if (rs.size() > n) b.append("\n… 另有 ").append(rs.size() - n).append(" 条更早记录未列出");
        return b.toString();
    }

    /** 0.118：记录里未完成 / 已暂停的任务，最近一条在最上；按钮逐条挂在这些行下面。 */
    public static List<DownloadBook.Task> openTasks(Context c) {
        List<DownloadBook.Task> out = new ArrayList<DownloadBook.Task>();
        try {
            for (DownloadBook.Task t : DownloadBook.list(c))
                if (!DownloadBook.DONE.equals(t.state)) out.add(t);
        } catch (Throwable ignore) {}
        Collections.reverse(out);
        return out;
    }

    public static String openText(Context c) {
        List<DownloadBook.Task> l = openTasks(c);
        if (l.isEmpty()) return "（没有未完成 / 已暂停的任务）";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) b.append('\n');
            b.append(DownloadBook.taskLine(l.get(i)));
        }
        return b.toString();
    }

    /** 一屏文本：当前在前，任务簿居中，历史在后，与用户要的顺序一致。 */
    public static String text(Context c) {
        return "【当前正在下载】\n" + currentText(c)
             + "\n\n当前下载后端：" + DownloadBackend.label(DownloadBackend.mode(c))
             + "\n\n【未完成任务 · 可暂停 / 可继续】\n" + openText(c)
             + "\n\n【往日下载 · 最近 " + MAX_RECENT + " 条】\n" + historyText(c)
             + "\n\n（速度按最近 2 秒滑动窗口实测，预计时间按剩余字节估算，"
             + "不是承诺；服务端限速 / 签名过期 / 冷片回源都会影响实际结果。\n"
             + "系统下载器：独立进程，划掉 App 后台也继续，系统自己出通知，但没有暂停 / 续传接口，只能取消。\n"
             + "App 自研：划掉后台线程会停，任务留成「已暂停」，点继续从已下字节接着下，"
             + "安卓不允许它真在后台继续传。）";
    }

    public static String note() {
        return "0.116：菜单最上头给「当前下载 / 往日下载」，进行中列出百分比 / 当前速度 / "
             + "预计剩余时间 / 完整路径，历史倒序列最近 20 条并标明文件是否还在；"
             + "0.118：加入任务簿，未完成 / 已暂停的任务逐条列出并挂「暂停 / 继续 / 移除记录」按钮，"
             + "进度落盘、进程重启自动把残留运行中改成已暂停；"
             + "0.119：系统下载器任务回查真实状态、显示后端与切换入口，并如实给「取消」而非暂停；"
             + "数据都是本机真实状态，不编速度、不编完成时间。";
    }
}

