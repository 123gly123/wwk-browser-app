
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 0.51 ⑯：所有下载在真正发起之前，先弹一个确认框。
 *
 * 之前 Dl.start 被 8 处入口直接调用（保存视频 / 音乐 / 图片 / 媒体、嗅探列表、
 * 下载当前地址、下载文件列表、查看器里自己填地址），点一下就静默开始下，
 * 既不能反悔也看不到要下的是什么。现在统一收口：
 *   · 自定义 View（不用 setMessage + setItems，避免 0.42 那种只渲染 message 的坑）
 *   · 写明文件名 / 类型 / 来源域名 / 保存位置 / 大小未知，不编造数字
 *   · 三个出口：先预览（任意格式）/ 确认下载 / 取消
 *   · 预览失败也仍可下载；设置里可关掉确认，回到点一下直接下
 *
 * 纯逻辑 summary() 供 JVM 真跑。
 */
public final class DownloadGate {
    private DownloadGate() {}

    public static final String PREF = "confirmDownload";

    public static boolean enabled(android.content.Context c) {
        return "1".equals(Prefs.raw(c, PREF, "1"));
    }

    public static String summary(String url, String name, String referer, boolean sysDownload) {
        String n = name == null || name.trim().length() == 0 ? guess(url) : name.trim();
        int kind = FilePreview.kindOf(n, null);
        StringBuilder b = new StringBuilder();
        b.append("文件名：").append(n).append('\n');
        b.append("类型：").append(FilePreview.kindName(kind))
         .append(" · ").append(FilePreview.mimeOf(n, kind)).append('\n');
        b.append("来源域名：").append(Index.hostOfCompat(url)).append('\n');
        if (referer != null && referer.startsWith("http"))
            b.append("当前页：").append(referer).append('\n');
        // 0.127：按真实后端写，不再一律自称「App 自研引擎写盘」
        if (sysDownload) {
            b.append("保存到：").append("手机 Download 目录（系统下载器 enqueue）").append('\n');
            b.append("引擎：").append("系统 DownloadManager（独立进程）").append('\n');
        } else {
            b.append("保存到：").append("App 私有目录 + 完成后同步一份到手机 Download（可关）").append('\n');
            b.append("引擎：").append(AppDownload.ENGINE).append("（万维局加速 · 自研）").append('\n');
        }
        b.append("大小：未知（下载完成后才显示真实大小，不预估）\n");
        long srv = LinkKeep.serverExpiryMs(url);
        b.append("地址有效期：").append(srv > 0
                ? "带签名直链，服务端签名 " + LinkKeep.beijing(srv)
                  + "（北京时间）到期；App 不能续签，只按设置保管（默认 24 小时）"
                : "无签名参数，按设置里的保管时长本机留存（默认 24 小时）").append('\n');
        b.append("地址：").append(url);
        return b.toString();
    }

    public static String guess(String url) {
        if (url == null) return "wwj_download.bin";
        try {
            int q = url.indexOf('?');
            String p = q > 0 ? url.substring(0, q) : url;
            int s = p.lastIndexOf('/');
            String n = s >= 0 ? p.substring(s + 1) : p;
            n = java.net.URLDecoder.decode(n, "UTF-8");
            if (n.length() > 0 && n.length() <= 80) return Store.safeName(n);
        } catch (Throwable ignore) {}
        return "wwj_download.bin";
    }

    /** 统一入口：所有 Dl.start 都先过这里 */
    public static void confirm(final Activity a, final String url, final String name,
                               final String referer) {
        // 0.127：按真实后端档位写，旧 Prefs.sysDownload 是 0.96 废弃开关，早就不准了
        final boolean sys = DownloadBackend.SYSTEM.equals(
                DownloadBackend.choose(DownloadBackend.mode(a), url));
        final String info = summary(url, name, referer, sys);
        final String fname = name == null || name.trim().length() == 0 ? guess(url) : name.trim();

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(a, 16);
        box.setPadding(p, p, p, p);
        box.addView(Util.tv(a, "下载前确认 · 可先看一眼再决定", 17, Util.TEXT));
        TextView tv = Util.tv(a, info, 12, Util.TEXT);
        tv.setTextIsSelectable(true);
        tv.setPadding(0, Util.dp(a, 10), 0, Util.dp(a, 6));
        box.addView(tv);
        TextView hint = Util.tv(a,
            "预览会在本机生成一个临时副本，不等于正式下载；视频 / 音频可直接播，"
          + "文本可看字数，图片可看图，其它给 HEX。超过 8 MiB 只取前 8 MiB 并明确标注截断。",
            11, Util.SUB);
        box.addView(hint);

        Button pv = Util.btn(a, "👁 先预览（任意格式）");
        pv.setTextSize(14);
        pv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            PreviewAny.open(a, url, fname, referer);
        }});
        box.addView(pv, new LinearLayout.LayoutParams(-1, -2));

        Button go = Util.ghost(a, "⬇️ 确认下载到手机");
        go.setTextSize(14);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Dl.startNow(a, url, fname, referer);
            Util.toast(a, "已开始下载 " + fname);
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));

        Button cp = Util.ghost(a, "复制下载地址");
        cp.setTextSize(13);
        cp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        a.getSystemService(Activity.CLIPBOARD_SERVICE);
                cm.setText(url);
                Util.toast(a, LinkKeep.copyAndSave(a, url, referer,
                        System.currentTimeMillis()));
            } catch (Throwable e) { Util.toast(a, "复制失败，可长按上面地址选择复制"); }
        }});
        box.addView(cp, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("下载前确认 · " + fname).setView(sv)
            .setNegativeButton("取消", null).show();
    }

    public static String note() {
        return "所有下载入口统一先弹确认：写明文件名 / 类型 / 来源 / 保存位置，"
             + "大小未知就如实说未知；给先预览 / 确认下载 / 复制地址 / 取消四个出口。"
             + "设置里可关掉确认回到直接下载；失败回退自连写盘不会重复弹窗。";
    }
}

