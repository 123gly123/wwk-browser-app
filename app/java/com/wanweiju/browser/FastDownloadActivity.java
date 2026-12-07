
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.91：从各个下载地址下载时的加速入口。
 * 一行贴一个地址（同一文件的多个镜像），三招一起上：
 * 分片并发 Range / HTTP·3 提权与系统栈 / 差分包只下变化块。
 */
public class FastDownloadActivity extends Activity {

    private EditText urls, name, oldPath, deltaPath, threads;
    private CheckBox useDelta, forceParallel;
    private TextView status, report;
    private volatile boolean cancel;
    private volatile FastDownload.Result last;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ProConfig.sync(this);
        // 0.92：下载加速入口已收进 Pro 版设置，普通模式不再单独开放
        if (!ProConfig.enabled(this)) {
            Util.toast(this, "请先在「设置」或主菜单里开启 Pro 版");
            finish();
            return;
        }
        long t0 = MicroLog.begin();
        OpLog.add("打开了 多源极速下载");
        Theme.apply(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.isDark() ? 0xFF0F1420 : 0xFFF5F7FA);
        int p = Util.dp(this, 12);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2, 1));
        setContentView(root);

        TextView h = Util.tv(this, "⚡ 多源极速下载", 19, Util.TEXT);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(h);
        TextView lead = Util.tv(this,
                "一行一个下载地址（同一文件的多个镜像）。引擎先探测每个源，"
              + "再把文件切片并发拉取，最后整包校验 SHA-256。", 11, Util.SUB);
        lead.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
        box.addView(lead);

        urls = multiEdit("https://镜像一/文件.apk\nhttps://镜像二/文件.apk\nhttps://镜像三/文件.apk", 6);
        box.addView(Util.tv(this, "下载地址（每行一个）", 12, Util.TEXT));
        box.addView(urls);

        LinearLayout row0 = new LinearLayout(this);
        row0.setOrientation(LinearLayout.HORIZONTAL);
        Button paste = Util.ghost(this, "📋 粘贴地址");
        paste.setTextSize(11);
        paste.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pasteUrls(); }});
        row0.addView(paste, new LinearLayout.LayoutParams(0, -2, 1));
        Button clear = Util.ghost(this, "清空");
        clear.setTextSize(11);
        clear.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { urls.setText(""); }});
        row0.addView(clear, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(row0);

        name = oneLine("保存文件名", "download.bin");
        box.addView(name);
        threads = oneLine("并发线程数（留空自动 = 源数 × 3，上限 16）", "");
        threads.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addView(threads);

        useDelta = new CheckBox(this);
        useDelta.setText("启用增量更新（差分包）：只下变化块");
        useDelta.setTextSize(12);
        useDelta.setTextColor(Util.TEXT);
        box.addView(useDelta);
        TextView why = Util.tv(this,
                "⚠ 0.93 实测：把文件切成 48 个 128 KiB 小片、每片一个请求，比单连接慢 5～16 倍。"
              + "现在默认改为零探测单连接（最快）；分片并发只在下面勾选后才启用，且按线程数切连续大段。",
                10, Util.SUB);
        why.setPadding(0, Util.dp(this, 2), 0, Util.dp(this, 6));
        box.addView(why);
        forceParallel = new CheckBox(this);
        forceParallel.setText("强制并发（默认关 · 先点对比测速再决定）");
        forceParallel.setTextSize(12);
        forceParallel.setTextColor(Util.TEXT);
        box.addView(forceParallel);
        oldPath = oneLine("本机旧文件完整路径", "");
        deltaPath = oneLine("差分包 .wwjdelta 完整路径", "");
        box.addView(oldPath);
        box.addView(deltaPath);
        TextView dh = Util.tv(this,
                "旧包与差分包里的 oldsha256 对得上才会复用；对不上自动退回全量，不假装省了流量。",
                10, Util.SUB);
        dh.setPadding(0, 0, 0, Util.dp(this, 8));
        box.addView(dh);

        Button go = Util.btn(this, "⚡ 开始极速下载");
        go.setTextSize(13);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { start(); }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button stop = Util.ghost(this, "■ 停止");
        stop.setTextSize(11);
        stop.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cancel = true; }});
        row.addView(stop, new LinearLayout.LayoutParams(0, -2, 1));
        Button cp = Util.ghost(this, "📋 复制报告");
        cp.setTextSize(11);
        cp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { copyReport(); }});
        row.addView(cp, new LinearLayout.LayoutParams(0, -2, 1));
        Button cmp = Util.ghost(this, "⚖ 对比测速");
        cmp.setTextSize(11);
        cmp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { compare(); }});
        row.addView(cmp, new LinearLayout.LayoutParams(0, -2, 1));
        Button about = Util.ghost(this, "❓ 原理与边界");
        about.setTextSize(11);
        about.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { about(); }});
        row.addView(about, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(row);

        status = Util.tv(this, "待命", 12, Util.ACCENT);
        status.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 4));
        box.addView(status);
        report = Util.tv(this, "", 11, Util.TEXT);
        report.setTextIsSelectable(true);
        box.addView(report);

        TextView note = Util.tv(this,
                "HTTP/3：探测 Alt-Svc h3 并把这类源提权；系统有 HttpEngine/Cronet 时由它走 QUIC，"
              + "0-RTT 会话复用由协议栈自动启用。没有该栈就回退 HttpURLConnection，不会谎称已走 QUIC。",
                10, Util.SUB);
        note.setPadding(0, Util.dp(this, 10), 0, 0);
        box.addView(note);
        MicroLog.end(t0, "打开了 多源极速下载");
    }

    private EditText oneLine(String hint, String def) {
        EditText e = Util.edit(this, hint);
        e.setText(def);
        e.setSingleLine(true);
        return e;
    }
    private EditText multiEdit(String hint, int lines) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(12);
        e.setTextColor(Util.TEXT);
        e.setHintTextColor(Util.SUB);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(lines);
        e.setGravity(android.view.Gravity.TOP);
        return e;
    }

    private void pasteUrls() {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData d = cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) { Util.toast(this, "剪贴板是空的"); return; }
            urls.setText(d.getItemAt(0).coerceToText(this).toString());
            Util.toast(this, "已粘贴");
        } catch (Throwable e) { Util.toast(this, "粘贴失败：" + e.getMessage()); }
    }

    private void start() {
        final List<String> list = new ArrayList<String>();
        for (String s : urls.getText().toString().split("\\r?\\n")) {
            s = s.trim();
            if (s.length() > 0 && (s.startsWith("http://") || s.startsWith("https://"))) list.add(s);
        }
        if (list.isEmpty()) { Util.toast(this, "先贴至少一行 http(s) 地址"); return; }
        final String fn = name.getText().toString().trim().length() > 0
                ? name.getText().toString().trim() : "download.bin";
        final int tc;
        try { tc = threads.getText().toString().trim().length() > 0
                ? Integer.parseInt(threads.getText().toString().trim()) : 0; }
        catch (Exception e) { Util.toast(this, "线程数得是数字"); return; }
        final FastDownload.Delta delta;
        final File oldFile;
        if (useDelta.isChecked()) {
            String op = oldPath.getText().toString().trim(), dp = deltaPath.getText().toString().trim();
            if (op.length() == 0 || dp.length() == 0) { Util.toast(this, "增量模式要填旧文件和差分包路径"); return; }
            oldFile = new File(op);
            try { delta = FastDownload.Delta.parse(readText(new File(dp))); }
            catch (Exception e) { Util.toast(this, "差分包读不了：" + e.getMessage()); return; }
        } else { delta = null; oldFile = null; }

        cancel = false;
        status.setText(forceParallel.isChecked() ? "并行探测 " + list.size() + " 个源…"
                                                 : "单连接整包下载（零探测）…");
        report.setText("");
        new Thread(new Runnable() { public void run() {
            String stack = FastDownload.initHttp3(FastDownloadActivity.this);
            final File dir = downloadDir();
            final File out = new File(dir, Store.safeName(fn));
            final FastDownload.Strategy st = forceParallel.isChecked()
                    ? FastDownload.Strategy.PARALLEL : FastDownload.Strategy.AUTO;
            FastDownload.Result r = FastDownload.fetch(list, out, oldFile, delta, tc,
                    new FastDownload.Progress() {
                        public void on(final long done, final long total, final String msg) {
                            runOnUiThread(new Runnable() { public void run() {
                                int pc = total > 0 ? (int) (done * 100 / total) : 0;
                                status.setText(pc + "% · " + msg);
                            }});
                        }
                    }, st, ProConfig.caps());
            last = r;
            runOnUiThread(new Runnable() { public void run() {
                report.setText(r.text());
                status.setText(r.error.length() > 0 ? "失败：" + r.error
                        : "完成 · " + (r.verified ? "校验通过" : "未校验")
                          + " · " + (out.exists() ? out.getAbsolutePath() : "未落盘"));
                OpLog.add("多源极速下载 " + (r.error.length() > 0 ? "失败" : "完成")
                        + " " + r.downloadedBytes + " B / " + r.requestCount + " 请求 / " + st);
            }});
        }}, "wwj-fast-dl").start();
    }

    private File downloadDir() {
        File d = android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS);
        if (d != null && !d.exists() && !d.mkdirs()) d = null;
        if (d == null) d = getExternalFilesDir(null);
        if (d == null) d = getFilesDir();
        return d;
    }
    private static String readText(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[16384]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
        return new String(o.toByteArray(), "UTF-8");
    }

    private void copyReport() {
        if (last == null) { Util.toast(this, "还没有报告"); return; }
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("极速下载报告", last.text()));
            Util.toast(this, "已复制报告");
        } catch (Throwable e) { Util.toast(this, "复制失败：" + e.getMessage()); }
    }

    /** 同一组地址真跑两次：默认单连接 vs 显式并发，把耗时摆出来让用户自己判断 */
    private void compare() {
        final List<String> list = new ArrayList<String>();
        for (String s : urls.getText().toString().split("\\r?\\n")) {
            s = s.trim();
            if (s.startsWith("http://") || s.startsWith("https://")) list.add(s);
        }
        if (list.isEmpty()) { Util.toast(this, "先贴至少一行 http(s) 地址"); return; }
        status.setText("对比测速中：单连接 → 并发，各下一次…");
        report.setText("");
        new Thread(new Runnable() { public void run() {
            final File dir = downloadDir();
            long a = 0, b = 0, ra = 0, rb = 0, sa = 0, sb = 0;
            String ea = "", eb = "";
            try {
                FastDownload.Result x = FastDownload.fetch(list,
                        new File(dir, ".cmp_single.bin"), null, null, 0, null,
                        FastDownload.Strategy.SINGLE, ProConfig.Caps.ALL);
                a = x.elapsedMs; ra = x.requestCount; sa = x.size; ea = x.error;
                FastDownload.Result y = FastDownload.fetch(list,
                        new File(dir, ".cmp_par.bin"), null, null, 0, null,
                        FastDownload.Strategy.PARALLEL, ProConfig.Caps.ALL);
                b = y.elapsedMs; rb = y.requestCount; sb = y.size; eb = y.error;
            } catch (Throwable e) { ea = ea + " / " + e; }
            final String txt =
                    "⚖ 对比测速（同一组地址，各完整下一次）\n"
                  + "单连接：" + a + " ms · " + ra + " 个请求 · " + sa + " B" + (ea.length() > 0 ? " · 失败 " + ea : "") + "\n"
                  + "并发：  " + b + " ms · " + rb + " 个请求 · " + sb + " B" + (eb.length() > 0 ? " · 失败 " + eb : "") + "\n"
                  + (a > 0 && b > 0
                        ? (b < a * 0.9 ? "→ 这次并发快 " + (100 - b * 100 / a) + "%，可以勾「强制并发」。"
                                       : "→ 这次并发没有更快（慢 " + (b * 100 / a - 100) + "%），保持默认单连接就好。")
                        : "→ 有一次没跑完，按上面失败原因处理。")
                  + "\n\n两个临时文件都在下载目录（.cmp_ 开头），可自行删除。\n"
                  + "注：对比忽略 Pro 开关，只比较两种传输方式本身。";
            runOnUiThread(new Runnable() { public void run() {
                report.setText(txt);
                status.setText("对比完成");
                OpLog.add("多源下载对比测速");
            }});
        }}, "wwj-fast-cmp").start();
    }

    private void about() {
        new AlertDialog.Builder(this).setTitle("三招怎么加速 · 边界也说清")
            .setMessage(
                "① 分片并发：对每个地址发 Range: bytes=0-0，只有回 206 的源参与分片；"
              + "文件按 128 KiB 切成全局队列，多源多线程抢占，各写各的偏移，失败自动换源重试。\n\n"
              + "② HTTP/3 / QUIC + 0-RTT：Java 层不自己实现 QUIC。响应头 Alt-Svc 带 h3 的源会被提权多拿分片；"
              + "系统有 android.net.http.HttpEngine（Cronet）时请求交给它，由协议栈协商 QUIC，"
              + "0-RTT 在会话票据复用时自动生效。没有该栈就回退 HttpURLConnection，报告里如实写。\n\n"
              + "③ 增量更新：差分包是新文件的块哈希清单。旧文件里哈希相同的块直接本地复制，"
              + "只有变化的块才转成 Range 分片去多源并发拉，最后整包 SHA-256 校验。"
              + "旧包与差分包记录不匹配时自动退回全量，不假装省了流量。\n\n"
              + "如实边界：源必须支持 206；浏览器 JS 侧还受 CORS 限制；"
              + "本页不联网上传任何本地文件，也不执行下载下来的代码。")
            .setPositiveButton("知道了", null).show();
    }
}

