
package com.wanweiju.browser;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 0.102：浏览器里直接解压 ZIP。
 *
 * 解压后「下面」按 ZIP 内原始顺序一条条平铺列出（目录节点不进列表、不分组），
 * 每条可点开（走 ViewerActivity 按内容识别格式）、可收藏，另有一键下载全部
 * （把解压出来的文件重新打包成一个 ZIP 落到下载目录，走 0.101 的完成消息）。
 *
 * 与 NovaIDE 里的 ZIP 工作台是两套独立实现：那边编辑代码、这边管文件。
 *
 * 0.103 严重 bug 修复：原用 ZipInputStream 顺序读 local header，
 * 遇到「STORED（图片/视频常用，因已压缩过不再压）+ data descriptor（流式写入 flag 0x08）」
 * 会抛 ZipException: only DEFLATED entries can have EXT descriptor，整包直接失败。
 * 改成先把 Uri 落成本地文件、用 ZipFile 读中央目录：csize/偏移都在 CD 里，
 * STORED + descriptor 也能逐条 getInputStream 正确读；二进制全程流式写盘不进内存。
 * 防 Zip Slip：条目名规范化，拒绝绝对路径与 ..，只落在本次解压目录内。
 */
public class ZipExtractActivity extends Activity {

    private static final int REQ_PICK = 7801;
    private static final String FAV = "wwj_zipfav";

    private static final class Row {
        String name;        // 只显示文件名，不铺目录
        String rel;         // 解压目录内相对路径
        File file;
        long size;
        String note = "";   // 0.104：压缩/加密/不支持的条目「只列不解压」，原因写这里
    }

    private final List<Row> rows = new ArrayList<Row>();
    private LinearLayout listBox;
    private TextView status, count;
    private File outDir;
    private String zipName = "";
    private boolean favOnly = false;
    private SharedPreferences fav;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        fav = getSharedPreferences(FAV, MODE_PRIVATE);
        OpLog.add("打开了 解压 ZIP / RAR");
        Theme.apply(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.isDark() ? 0xFF0F1420 : 0xFFF5F7FA);
        int pad = Util.dp(this, 12);
        root.setPadding(pad, pad, pad, pad);
        setContentView(root);

        TextView h = Util.tv(this, "🗜 解压 ZIP / RAR", 20, Util.TEXT);
        h.setPadding(0, 0, 0, Util.dp(this, 6));
        root.addView(h);

        status = Util.tv(this, "点「📥 选择压缩包」开始。ZIP 按包内顺序平铺列出；RAR 的 STORED 条目能取出，"
                + "压缩 / 加密条目只列不解压并写明原因。无目录、无分组。", 12, Util.SUB);
        status.setPadding(0, 0, 0, Util.dp(this, 8));
        root.addView(status);

        // 工具行 1
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.addView(small("📥 选择压缩包", new View.OnClickListener() {
            public void onClick(View v) { pick(); }
        }));
        tools.addView(small("⬇ 下载全部", new View.OnClickListener() {
            public void onClick(View v) { downloadAll(); }
        }));
        root.addView(tools, new LinearLayout.LayoutParams(-1, -2));

        // 工具行 2
        LinearLayout tools2 = new LinearLayout(this);
        tools2.setOrientation(LinearLayout.HORIZONTAL);
        tools2.addView(small("★ 只看收藏", new View.OnClickListener() {
            public void onClick(View v) {
                favOnly = !favOnly;
                render();
                Util.toast(ZipExtractActivity.this, favOnly ? "只看收藏" : "显示全部");
            }
        }));
        tools2.addView(small("📋 逐条另存", new View.OnClickListener() {
            public void onClick(View v) { saveEach(); }
        }));
        root.addView(tools2, new LinearLayout.LayoutParams(-1, -2));

        count = Util.tv(this, "", 12, Util.ACCENT);
        count.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 4));
        root.addView(count);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(listBox);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        String p = getIntent().getStringExtra("path");
        if (p != null && new File(p).exists()) {
            final File f = new File(p);
            new Thread(new Runnable() { public void run() { extract(f); } }).start();
        } else render();
    }

    private Button small(String s, View.OnClickListener l) {
        Button b = Util.ghost(this, s);
        b.setTextSize(11);
        b.setPadding(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Util.dp(this, 36), 1.0f);
        lp.leftMargin = lp.rightMargin = Util.dp(this, 2);
        b.setLayoutParams(lp);
        return b;
    }

    private void pick() {
        try {
            Intent i = new Intent("android.intent.action.OPEN_DOCUMENT");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_PICK);
        } catch (Throwable e) {
            try {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(Intent.createChooser(i, "选择 ZIP / RAR"), REQ_PICK);
            } catch (Throwable t) { Util.toast(this, "打不开文件选择器"); }
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri u = data.getData();
        Ui.toast(this, "正在复制到本机并解析…");
        new Thread(new Runnable() { public void run() {
            File f = null;
            try {
                f = Store.copyFrom(ZipExtractActivity.this, u, "import.zip");
                zipName = f.getName();
                extract(f);
            } catch (Throwable e) {
                Ui.toast(ZipExtractActivity.this, "读压缩包失败：" + e.getMessage());
            }
        }}).start();
    }

    /** 防 Zip Slip：只保留安全相对路径 */
    private static String safeRel(String name) {
        if (name == null) return null;
        String s = name.replace('\\', '/');
        while (s.startsWith("/")) s = s.substring(1);
        if (s.length() == 0 || s.contains("..") || s.startsWith("..")) return null;
        // 去掉空段，保留原始层级用于还原，但列表只显示文件名
        StringBuilder b = new StringBuilder();
        for (String part : s.split("/")) {
            if (part.length() == 0 || part.equals(".")) continue;
            if (b.length() > 0) b.append('/');
            b.append(part);
        }
        return b.length() == 0 ? null : b.toString();
    }

    private void extract(final File src) {
        if (RarOpen.isRar(src)) { extractRar(src); return; }   // 0.104：RAR 也能列条目
        final List<Row> got = new ArrayList<Row>();
        final List<String> errs = new ArrayList<String>();
        ZipFile zf = null;
        try {
            outDir = new File(getFilesDir(), "unzip/" + System.currentTimeMillis());
            if (!outDir.exists() && !outDir.mkdirs()) throw new Exception("建不了解压目录");
            // 0.103：读中央目录，不靠 local header 顺序流 —— STORED + data descriptor 也不会炸
            zf = new ZipFile(src);
            // 0.104：GBK 名的包在部分 ROM 上不抛异常、而是把名字解成一屏替换符，
            // 主动判一次，交给 ZipCompat 按 GB18030 重读（标准 UTF-8 包仍走这条快路径）
            if (!namesSane(zf)) throw new Exception("文件名不是 UTF-8，需按 GB18030 重读");
            Enumeration<? extends ZipEntry> es = zf.entries();
            byte[] buf = new byte[32768];
            while (es.hasMoreElements()) {
                ZipEntry e = es.nextElement();
                String raw = e.getName();
                if (raw == null || raw.endsWith("/") || e.isDirectory()) continue;
                String rel = safeRel(raw);
                if (rel == null) { errs.add(raw + "：路径不安全，已跳过"); continue; }
                File out = new File(outDir, rel);
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs())
                    throw new Exception("建子目录失败 " + parent);
                InputStream in = null;
                FileOutputStream fo = null;
                long total = 0;
                try {
                    in = zf.getInputStream(e);       // DEFLATED / STORED 都走这一条，逐条独立
                    fo = new FileOutputStream(out);
                    int n;
                    while ((n = in.read(buf)) > 0) { fo.write(buf, 0, n); total += n; }
                } catch (Throwable one) {
                    errs.add(rel + "：" + (one.getMessage() == null ? one.getClass().getSimpleName() : one.getMessage()));
                    try { if (out.exists()) out.delete(); } catch (Throwable ignore) {}
                    continue;                              // 单条失败不拖垮整包
                } finally {
                    try { if (fo != null) fo.close(); } catch (Throwable ignore) {}
                    try { if (in != null) in.close(); } catch (Throwable ignore) {}
                }
                long exp = e.getSize();
                if (exp > 0 && exp != total)
                    errs.add(rel + "：读出 " + total + " B，中央目录记 " + exp + " B（已保留，请核对）");
                Row r = new Row();
                r.file = out; r.rel = rel; r.size = total;
                int slash = rel.lastIndexOf('/');
                r.name = slash >= 0 ? rel.substring(slash + 1) : rel;
                got.add(r);                              // 顺序 = 中央目录登记顺序 = ZIP 内顺序
            }
        } catch (Throwable ex) {
            // 0.104：默认 ZipFile 读不了（GBK 名 / 自解压偏移 / 分卷）不再等于「解压失败」，
            // 交给兜底解析器，能读几条列几条，读不了的逐条写原因
            try { if (zf != null) zf.close(); } catch (Throwable ignore) {}
            extractFallback(src);
            return;
        } finally {
            try { if (zf != null) zf.close(); } catch (Throwable ignore) {}
        }
        final int bad = errs.size();
        Ui.post(new Runnable() { public void run() {
            synchronized (rows) { rows.clear(); rows.addAll(got); }
            render();
            String s = "✔ " + (zipName.length() == 0 ? "ZIP" : zipName) + " 解压完成 · "
                    + got.size() + " 条，按 ZIP 内原始顺序平铺，无目录 / 无分组";
            if (bad > 0) {
                s += " · ⚠ " + bad + " 条失败（如实列出，不假装全成功）";
                for (String x : errs) listBox.addView(Util.tv(ZipExtractActivity.this, "⚠ " + x, 11, Util.SUB));
            }
            status.setText(s);
        }});
    }

    /** 名字里出现替换符 / 私用区 = UTF-8 解码失败，交给兜底按 GB18030 重读 */
    private static boolean namesSane(ZipFile z) {
        try {
            Enumeration<? extends ZipEntry> e = z.entries();
            int n = 0;
            while (e.hasMoreElements() && n++ < 500) {
                String s = e.nextElement().getName();
                for (int i = 0; i < s.length(); i++) {
                    char c = s.charAt(i);
                    if (c == '\uFFFD' || (c >= '\uE000' && c <= '\uF8FF')) return false;
                }
            }
            return true;
        } catch (Throwable x) { return false; }
    }

    /** 0.104：GBK 名 / 自解压偏移 / 非标准前缀的 ZIP 兜底解压 */
    private void extractFallback(final File src) {
        final List<Row> got = new ArrayList<Row>();
        final List<String> errs = new ArrayList<String>();
        String report = "";
        try {
            outDir = new File(getFilesDir(), "unzip/" + System.currentTimeMillis());
            if (!outDir.exists() && !outDir.mkdirs()) throw new Exception("建不了解压目录");
            ZipCompat.Result c = ZipCompat.list(src);
            report = ZipCompat.report(c);
            for (ZipCompat.Item it : c.items) {
                String rel = safeRel(it.name);
                if (rel == null) { errs.add(it.name + "：路径不安全，已跳过"); continue; }
                File out = new File(outDir, rel);
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs())
                    throw new Exception("建子目录失败 " + parent);
                if (it.skip.length() > 0) {
                    Row r = new Row(); r.rel = rel; r.size = it.usize; r.file = null;
                    int slash = rel.lastIndexOf('/');
                    r.name = slash >= 0 ? rel.substring(slash + 1) : rel;
                    r.note = it.skip;                       // 只列不解压，原因摊开写
                    got.add(r); errs.add(rel + "：" + it.skip);
                    continue;
                }
                byte[] data = ZipCompat.read(src, it);
                FileOutputStream fo = new FileOutputStream(out);
                try { fo.write(data); } finally { fo.close(); }
                Row r = new Row(); r.file = out; r.rel = rel; r.size = data.length;
                int slash = rel.lastIndexOf('/');
                r.name = slash >= 0 ? rel.substring(slash + 1) : rel;
                got.add(r);                                  // 顺序 = CD 登记的物理顺序
            }
            for (String n : c.notes) errs.add("说明：" + n);
        } catch (Throwable ex) {
            final String m = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            Ui.post(new Runnable() { public void run() { status.setText("✖ 解压失败：" + m); }});
            return;
        }
        final String rep = report;
        Ui.post(new Runnable() { public void run() {
            synchronized (rows) { rows.clear(); rows.addAll(got); }
            render();
            status.setText("✔ 兼容模式解压 " + (zipName.length() == 0 ? "ZIP" : zipName) + " · "
                    + got.size() + " 条" + (rep.length() == 0 ? "" : " " + rep));
        }});
    }

    /** 0.104：RAR 也能打开 —— STORED 条目真取出，压缩 / 加密条目只列不解压 */
    private void extractRar(final File src) {
        final List<Row> got = new ArrayList<Row>();
        final List<String> notes = new ArrayList<String>();
        int ver = 0;
        try {
            outDir = new File(getFilesDir(), "unzip/" + System.currentTimeMillis());
            if (!outDir.exists() && !outDir.mkdirs()) throw new Exception("建不了解压目录");
            RarOpen.Result r = RarOpen.list(src);
            ver = r.version;
            for (RarOpen.Entry e : r.entries) {
                String rel = safeRel(e.name);
                if (rel == null) { notes.add(e.name + "：路径不安全，已跳过"); continue; }
                Row row = new Row(); row.rel = rel; row.size = e.unpacked;
                int slash = rel.lastIndexOf('/');
                row.name = slash >= 0 ? rel.substring(slash + 1) : rel;
                if (e.stored && e.note.length() == 0) {
                    File out = new File(outDir, rel);
                    File parent = out.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) continue;
                    byte[] d = RarOpen.read(src, e);
                    FileOutputStream fo = new FileOutputStream(out);
                    try { fo.write(d); } finally { fo.close(); }
                    row.file = out;
                } else {
                    row.file = null;
                    row.note = e.note.length() > 0 ? e.note : "不是存储型条目，只列不解压";
                    notes.add(rel + "：" + row.note);
                }
                got.add(row);                                // 顺序 = RAR 块顺序
            }
            notes.addAll(r.notes);
        } catch (Throwable ex) {
            final String m = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            Ui.post(new Runnable() { public void run() { status.setText("✖ RAR 解析失败：" + m); }});
            return;
        }
        final int v = ver;
        Ui.post(new Runnable() { public void run() {
            synchronized (rows) { rows.clear(); rows.addAll(got); }
            render();
            status.setText("✔ RAR" + v + " " + (zipName.length() == 0 ? "" : zipName) + " · "
                    + got.size() + " 条（STORED 已取出，压缩 / 加密只列不解压）");
            for (String n : notes) listBox.addView(Util.tv(ZipExtractActivity.this, "⚠ " + n, 11, Util.SUB));
        }});
    }

    private boolean isFav(Row r) { return fav.getBoolean(r.rel + "|" + r.size, false); }
    private void toggleFav(Row r) {
        fav.edit().putBoolean(r.rel + "|" + r.size, !isFav(r)).commit();
    }

    private void render() {
        if (listBox == null) return;
        listBox.removeAllViews();
        int shown = 0;
        synchronized (rows) {
            for (int i = 0; i < rows.size(); i++) {
                final Row r = rows.get(i);
                if (favOnly && !isFav(r)) continue;
                shown++;
                final int no = i + 1;
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setPadding(Util.dp(this, 4), Util.dp(this, 5), Util.dp(this, 4), Util.dp(this, 5));

                TextView t = Util.tv(this,
                        String.format("%03d  %s  ·  %s%s", no, r.name, Util.size(r.size),
                                r.note.length() > 0 ? "  ⚠ " + r.note : ""), 12,
                        r.note.length() > 0 ? Util.SUB : Util.TEXT);
                t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.0f));
                t.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        try {
                            if (r.file == null) {
                                Util.toast(ZipExtractActivity.this,
                                        r.note.length() > 0 ? r.note : "该条目只列不解压");
                                return;
                            }
                            Intent i = new Intent(ZipExtractActivity.this, ViewerActivity.class);
                            i.putExtra("path", r.file.getAbsolutePath());
                            startActivity(i);
                        } catch (Throwable e) { Util.toast(ZipExtractActivity.this, "打不开：" + e.getMessage()); }
                    }
                });
                line.addView(t);

                final TextView star = Util.tv(this, isFav(r) ? "★" : "☆", 16, Util.ACCENT);
                star.setPadding(Util.dp(this, 8), 0, 0, 0);
                star.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { toggleFav(r); render(); }
                });
                line.addView(star);
                listBox.addView(line);
            }
        }
        if (shown == 0) {
            listBox.addView(Util.tv(this, rows.size() == 0
                    ? "还没解压。点「📥 选择 ZIP」，下面会一条条列出来。"
                    : "没有收藏的条目，点「★ 只看收藏」切回全部。", 12, Util.SUB));
        }
        count.setText("共 " + rows.size() + " 条 · 显示 " + shown + " 条");
    }

    /** 一键下载全部：重新打包成一个 ZIP，落下载目录并弹 0.101 的完成消息 */
    private void downloadAll() {
        if (rows.isEmpty()) { Util.toast(this, "先解压一份压缩包"); return; }
        Ui.toast(this, "正在打包全部 " + rows.size() + " 条…");
        new Thread(new Runnable() { public void run() {
            File out = null;
            try {
                String base = zipName.replaceAll("(?i)\\.(zip|rar)$", "");
                if (base.length() == 0) base = "解压内容";
                String name = Store.safeName(base + "-全部-" + rows.size() + "条.zip");
                File pub = Store.publicDir();
                try {
                    if (pub == null) throw new Exception("拿不到下载目录");
                    out = new File(pub, name);
                    // 只试一次直接写公共目录；分区存储拒绝就回落到 App 私有共享目录
                    FileOutputStream probe = new FileOutputStream(out);
                    probe.close();
                } catch (Throwable e) {
                    File d = new File(getFilesDir(), "shared");
                    if (!d.exists() && !d.mkdirs()) throw new Exception("建不了共享目录");
                    out = new File(d, name);
                }
                ZipOutputStream zo = new ZipOutputStream(new FileOutputStream(out));
                final int[] packed = new int[1];
                try {
                    byte[] buf = new byte[32768];
                    synchronized (rows) {
                        for (Row r : rows) {
                            // 0.104：压缩/加密条目只有清单、没有本地文件，跳过而不是空指针崩
                            if (r.file == null || !r.file.exists()) continue;
                            ZipEntry en = new ZipEntry(r.rel);
                            zo.putNextEntry(en);
                            java.io.FileInputStream fi = new java.io.FileInputStream(r.file);
                            try { int n; while ((n = fi.read(buf)) > 0) zo.write(buf, 0, n); }
                            finally { fi.close(); }
                            zo.closeEntry();
                            packed[0]++;
                        }
                    }
                } finally { zo.close(); }
                final File f = out;
                final long size = f.length();
                DownloadNotice.done(ZipExtractActivity.this, f, size, null);
                Ui.post(new Runnable() { public void run() {
                    status.setText("✔ 已打包全部 " + rows.size() + " 条 → " + f.getAbsolutePath());
                }});
            } catch (Throwable e) {
                Ui.toast(ZipExtractActivity.this, "打包全部失败：" + e.getMessage());
            }
        }}).start();
    }

    /** 逐条另存到下载目录；写不进去如实说，不假装成功 */
    private void saveEach() {
        if (rows.isEmpty()) { Util.toast(this, "先解压一份 ZIP"); return; }
        new Thread(new Runnable() { public void run() {
            int ok = 0, fail = 0;
            File pub = Store.publicDir();
            synchronized (rows) {
                for (Row r : rows) {
                    try {
                        if (pub == null) throw new Exception("拿不到下载目录");
                        File out = new File(pub, Store.safeName(r.name));
                        java.io.FileInputStream fi = new java.io.FileInputStream(r.file);
                        java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
                        try { byte[] b = new byte[32768]; int n;
                              while ((n = fi.read(b)) > 0) fo.write(b, 0, n); }
                        finally { fi.close(); fo.close(); }
                        if (out.exists()) ok++; else fail++;
                    } catch (Throwable e) { fail++; }
                }
            }
            final int a = ok, b = fail;
            Ui.toast(ZipExtractActivity.this, "逐条另存：成功 " + a + " 条"
                    + (b > 0 ? "，失败 " + b + " 条（系统不让直接写公共目录，请用「⬇ 下载全部」）" : ""));
        }}).start();
    }

    public static String note() {
        return "浏览器里选 ZIP 即解压，按原始顺序一条条平铺列出（不列目录、不分组）；"
             + "每条可点开查看、可收藏；一键下载全部重新打包成 ZIP 并弹完成消息，"
             + "也可逐条另存。防 Zip Slip，写不进公共目录会回落到 App 共享目录并如实说明。";
    }
}

