
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

/**
 * 0.73：插件独立入口 —— 不再挂在图书馆里。
 *
 * 图书馆只管「读书」：内置公版书、导入的 TXT 全文、章节阅读、翻译注释、导出。
 * 插件是「给 App 装东西」：翻译词库（TXT）与书籍全文（TXT），两者互不隶属，
 * 所以从图书馆目录里整块搬出来，主菜单单独一项「🧩 插件」。
 *
 * 三类插件都只是**纯 TXT**：不加载 dex、不反射、不执行插件代码。
 * 词库从 GitHub 运行时拉取；书籍全文按需导入；NovaIDE 源码包 0.89 起随包内置、可直接取出分发。
 */
public class PluginActivity extends Activity {

    private static final int REQ_DICT = 91, REQ_BOOK = 92;
    private LinearLayout root;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        long t0 = MicroLog.begin();
        OpLog.add("打开了 插件");
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.isDark() ? 0xFF0F1420 : 0xFFF7F9FC);
        setContentView(root);
        render();
        MicroLog.end(t0, "打开了 插件");
    }

    private LinearLayout padBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        box.setPadding(p, p, p, p);
        return box;
    }

    private void mount(LinearLayout box) {
        root.removeAllViews();
        ScrollView sv = new ScrollView(this); sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -2, 1));
    }

    private Button small(String s) {
        Button b = Util.ghost(this, s);
        b.setTextSize(11);
        b.setMinHeight(Util.dp(this, 30));
        b.setPadding(Util.dp(this, 4), Util.dp(this, 2), Util.dp(this, 4), Util.dp(this, 2));
        return b;
    }

    private void render() {
        LinearLayout box = padBox();
        TextView h = Util.tv(this, "🧩 插件 · 词库 / 书籍 / NovaIDE 源码", 18, Util.TEXT);
        h.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(h);
        TextView sub = Util.tv(this, "这里只管「取出 / 安装 / 校验插件」。读书去菜单「📚 图书馆」。\n"
                + "都是纯 TXT，不联网上传、不执行插件代码。", 11, Util.SUB);
        sub.setPadding(0, Util.dp(this, 5), 0, Util.dp(this, 10));
        box.addView(sub);

        /* ---------------- 翻译插件 ---------------- */
        box.addView(Util.section(this, "🌐 翻译词库插件 · 从 GitHub 拉，不写进 APK"));
        TextView dn = Util.tv(this, ReadPlugin.SOURCE_NOTE, 11, Util.SUB);
        dn.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
        box.addView(dn);
        final List<File> dfs = ReadPlugin.files(this);
        TextView dstat = Util.tv(this, "已装 " + dfs.size() + " 份 · 当前可用 "
                + ReadPlugin.active(this).size() + " 条离线词条", 12, Util.ACCENT);
        dstat.setPadding(0, 0, 0, Util.dp(this, 8));
        box.addView(dstat);
        Button dlocal = Util.btn(this, "＋ 导入本地翻译插件（纯 TXT 词库）");
        dlocal.setTextSize(12);
        dlocal.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickDict(); }});
        box.addView(dlocal, new LinearLayout.LayoutParams(-1, -2));
        Button dgh = Util.btn(this, "⬇ 从 GitHub 拉取词库（运行时下载）");
        dgh.setTextSize(12);
        dgh.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { githubDictDialog(); }});
        box.addView(dgh, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout drow = new LinearLayout(this);
        drow.setOrientation(LinearLayout.HORIZONTAL);
        Button look = small("🔎 查一个词");
        look.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dictLookupDialog(); }});
        drow.addView(look, new LinearLayout.LayoutParams(0, -2, 1));
        Button cpAll = small("📋 复制 GitHub 地址");
        cpAll.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { copySources(); }});
        drow.addView(cpAll, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(drow, new LinearLayout.LayoutParams(-1, -2));
        for (final File f : dfs) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button b = small("📄 " + f.getName() + " · " + (f.length() / 1024) + " KB");
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            Button del = small("卸载");
            del.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                ReadPlugin.remove(PluginActivity.this, f);
                Util.toast(PluginActivity.this, "已卸载 " + f.getName()); render();
            }});
            row.addView(del, new LinearLayout.LayoutParams(-2, -2));
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        if (dfs.size() == 0)
            box.addView(Util.tv(this, "还没装词库。对话里给了《翻译插件_英汉词典.txt》（13,633 词），"
                    + "还有一份 GBK 备用版；导入任意一份即可。", 11, Util.SUB));

        /* ---------------- 书籍插件 ---------------- */
        box.addView(Util.section(this, "📚 书籍全文插件 · 四大名著不写进 APK"));
        TextView bn = Util.tv(this, BookPlugin.slotsText(), 11, Util.SUB);
        bn.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 6));
        box.addView(bn);
        TextView bp = Util.tv(this, BookPlugin.note(), 10, Util.SUB);
        bp.setPadding(0, 0, 0, Util.dp(this, 8));
        box.addView(bp);
        Button add = Util.btn(this, "＋ 从本地安装（选一份 TXT 全文）");
        add.setTextSize(12);
        add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickBook(); }});
        box.addView(add, new LinearLayout.LayoutParams(-1, -2));
        List<BookPlugin.Meta> ps = BookPlugin.list(this);
        box.addView(Util.section(this, "✅ 已装 " + ps.size() + " 本"));
        for (final BookPlugin.Meta m : ps) {
            Button b = small("📖 " + m.label() + (BookPlugin.verify(this, m) ? " · 校验通过" : " · ⚠ 校验不符"));
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                // 阅读交给图书馆：插件只负责安装，不重复造一套章节阅读器
                Intent i = new Intent(PluginActivity.this, LibraryActivity.class);
                i.putExtra("openPlugin", m.id);
                startActivity(i);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button ex = small("导出 TXT");
            ex.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                try {
                    byte[] data = BookPlugin.exportTxt(PluginActivity.this, m.id);
                    saveBytes(m.title + ".txt", data);
                } catch (Throwable e) { Util.toast(PluginActivity.this, "导出失败：" + e.getMessage()); }
            }});
            row.addView(ex, new LinearLayout.LayoutParams(0, -2, 1));
            Button del = small("卸载");
            del.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                BookPlugin.remove(PluginActivity.this, m.id);
                Util.toast(PluginActivity.this, "已卸载 " + m.title); render();
            }});
            row.addView(del, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        if (ps.size() == 0)
            box.addView(Util.tv(this, "还没装书籍插件。选一份公版 TXT 全文即可自动分章离线读。", 11, Util.SUB));

        /* ---------------- NovaIDE 源码包（0.89 随包内置 / 可分发 / 零导入） ---------------- */
        box.addView(Util.section(this, "🧩 NovaIDE 源码包 · 随包内置，可直接给别人"));
        TextView nn = Util.tv(this, NovaPlugin.note(), 11, Util.SUB);
        nn.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
        box.addView(nn);
        long kb = 0;
        try { kb = NovaPlugin.assetBytes(this).length / 1024; } catch (Throwable ignore) {}
        TextView nstat = Util.tv(this, "✅ 已内置 " + kb + " KB · 75 个文件 · 随 APK / 官网源码包一起交付 · 不用导入",
                12, Util.ACCENT);
        nstat.setPadding(0, 0, 0, Util.dp(this, 8));
        box.addView(nstat);
        Button ntake = Util.btn(this, "⬇ 取出源码包 TXT（存到下载目录，可直接转发）");
        ntake.setTextSize(12);
        ntake.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { takeOutNova(); }});
        box.addView(ntake, new LinearLayout.LayoutParams(-1, -2));
        Button ngo = Util.ghost(this, "📦 去装完整 APK（已经编译好，能直接装）");
        ngo.setTextSize(11);
        ngo.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            startActivity(new Intent(PluginActivity.this, NovaInstallActivity.class));
        }});
        box.addView(ngo, new LinearLayout.LayoutParams(-1, -2));
        TextView nhint = Util.tv(this, "存好后到「文件管理 → Download」就能用微信 / QQ 发给别人；"
                + "别人拿到这一个 .txt 即可还原完整工程。", 10, Util.SUB);
        nhint.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 6));
        box.addView(nhint);
        LinearLayout nrow = new LinearLayout(this);
        nrow.setOrientation(LinearLayout.HORIZONTAL);
        Button nrep = small("🔍 校验内置包");
        nrep.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { novaReport(); }});
        nrow.addView(nrep, new LinearLayout.LayoutParams(0, -2, 1));
        Button ndel = small("🧹 清还原目录");
        ndel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            delTree(new java.io.File(getFilesDir(), NovaPlugin.DIR));
            Util.toast(PluginActivity.this, "已清掉还原出来的工程目录（内置包仍在）"); render();
        }});
        nrow.addView(ndel, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(nrow, new LinearLayout.LayoutParams(-1, -2));

        Button close = small("关闭");
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); }});
        box.addView(close, new LinearLayout.LayoutParams(-1, -2));
        mount(box);
    }

    /* ------------------------------ 导入 ------------------------------ */

    private void pickDict() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(Intent.createChooser(i, "选一份纯 TXT 词库插件"), REQ_DICT);
        } catch (Throwable e) { Util.toast(this, "打不开文件选择器：" + e.getMessage()); }
    }

    private void pickBook() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(Intent.createChooser(i, "选一份 TXT 全文（公版古籍）"), REQ_BOOK);
        } catch (Throwable e) { Util.toast(this, "打不开文件选择器：" + e.getMessage()); }
    }

    private void novaReport() {
        try {
            String txt = new String(NovaPlugin.assetBytes(this), "UTF-8");
            NovaPlugin.Report r = NovaPlugin.restoreTo(
                    new java.io.File(getFilesDir(), NovaPlugin.DIR), txt);
            new AlertDialog.Builder(this).setTitle("NovaIDE 源码包 · 还原校验报告")
                    .setMessage(r.text()).setPositiveButton("知道了", null).show();
        } catch (Throwable e) {
            new AlertDialog.Builder(this).setTitle("内置包读取失败")
                    .setMessage(e.getMessage() == null ? "未知错误" : e.getMessage())
                    .setPositiveButton("知道了", null).show();
        }
    }

    private void takeOutNova() {
        try {
            byte[] d = NovaPlugin.assetBytes(this);
            saveBytes(NovaPlugin.EXPORT_NAME, d);
            OpLog.add("取出 NovaIDE 源码包 " + d.length + " B");
        } catch (Throwable e) { Util.toast(this, "取出失败：" + e.getMessage()); }
    }

    private void delTree(File f) {
        if (f == null || !f.exists()) return;
        File[] c = f.listFiles();
        if (c != null) for (File x : c) delTree(x);
        f.delete();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res == RESULT_OK && data != null && data.getData() != null
                && (req == REQ_DICT || req == REQ_BOOK)) {
            final boolean dict = req == REQ_DICT;
            long t0 = MicroLog.begin();
            InputStream in = null;
            try {
                Uri u = data.getData();
                in = getContentResolver().openInputStream(u);
                if (in == null) throw new Exception("拿不到文件内容");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384]; int n, total = 0;
                int lim = dict ? ReadPlugin.MAX_BYTES : BookPlugin.MAX_BYTES;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > lim) throw new Exception("文件 " + (total / 1048576)
                            + " MiB，超过本类插件上限 " + (lim / 1048576) + " MiB");
                    bos.write(buf, 0, n);
                }
                String fn = LibraryImport.displayName(this, u);
                byte[] bytes = bos.toByteArray();
                if (dict) {
                    int cnt = ReadPlugin.install(this, fn, bytes);
                    Util.toast(this, "已装翻译插件 · " + cnt + " 条词条（只存本机）");
                    OpLog.add("安装翻译插件 " + cnt + " 条");
                } else {
                    BookPlugin.Meta m = BookPlugin.install(this, bytes, fn);
                    Util.toast(this, "已装《" + m.title + "》· " + m.chars + " 字");
                    OpLog.add("安装书籍插件 " + m.title);
                }
                render();
            } catch (Throwable e) {
                Util.toast(this, "安装失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
            } finally {
                if (in != null) try { in.close(); } catch (Throwable ignore) {}
                MicroLog.end(t0, dict ? "导入翻译插件" : "导入书籍插件");
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    /** 从 GitHub 拉词库：后台线程，失败写明原因，不假装装好 */
    private void githubDictDialog() {
        final String[][] src = ReadPlugin.GITHUB_SOURCES;
        String[] names = new String[src.length];
        for (int i = 0; i < src.length; i++) names[i] = src[i][0];
        new AlertDialog.Builder(this).setTitle("从 GitHub 拉取词库插件")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    final String[] pick = src[w];
                    final long t0 = MicroLog.begin();
                    Util.toast(PluginActivity.this, "正在从 GitHub 拉取 " + pick[0] + "…");
                    new Thread(new Runnable() { public void run() {
                        byte[] data = null; String err = ""; int cnt = 0;
                        try {
                            data = ReadPlugin.fetch(pick[1], 25000);
                            cnt = ReadPlugin.install(PluginActivity.this,
                                    "github_" + pick[0].replaceAll("[^0-9A-Za-z\\u4e00-\\u9fff]", "_") + ".txt", data);
                        } catch (Throwable e) { err = e.getMessage() == null ? "未知错误" : e.getMessage(); }
                        final int fc = cnt; final String fe = err;
                        runOnUiThread(new Runnable() { public void run() {
                            if (fe.length() == 0 && fc > 0)
                                Util.toast(PluginActivity.this, "已从 GitHub 装好 " + pick[0] + " · " + fc + " 条");
                            else
                                new AlertDialog.Builder(PluginActivity.this).setTitle("拉取失败")
                                    .setMessage((fe.length() > 0 ? fe : "拉回来没有可用词条")
                                        + "\n\n这不表示插件坏了：当前网络可能到不了该 GitHub 镜像。"
                                        + "可复制地址自己下载，再用「＋ 导入本地翻译插件」装。")
                                    .setPositiveButton("知道了", null).show();
                            render();
                        }});
                        MicroLog.end(t0, "GitHub 拉取 " + pick[0]);
                    }}, "wwj-gh-dict").start();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void dictLookupDialog() {
        final ReadPlugin.Dict d = ReadPlugin.active(this);
        final EditText e = Util.edit(this, "输入一个英文单词，例如 world / change");
        new AlertDialog.Builder(this).setTitle("🔎 查词（离线词典 " + d.size() + " 条）")
            .setView(e)
            .setPositiveButton("查", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface x, int w) {
                    String k = e.getText().toString().trim();
                    String v = d.lookup(k);
                    new AlertDialog.Builder(PluginActivity.this).setTitle(k.length() == 0 ? "没输入" : k)
                        .setMessage(v.length() > 0 ? v : "没查到。词库只收常见英文词，不联网、不调用在线翻译。")
                        .setPositiveButton("好", null).show();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void copySources() {
        StringBuilder b = new StringBuilder("GitHub 词库地址（MIT 上游数据）：\n");
        for (String[] s : ReadPlugin.GITHUB_SOURCES) b.append(s[0]).append('\n').append(s[1]).append("\n\n");
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("GitHub 词库地址", b.toString()));
            Util.toast(this, "已复制全部 GitHub 地址");
        } catch (Throwable e) { Util.toast(this, "复制失败：" + e.getMessage()); }
    }

    private void saveBytes(String name, byte[] data) {
        try {
            String safe = name.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_");
            File dir = android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS);
            if (dir != null && !dir.exists() && !dir.mkdirs()) dir = null;
            if (dir == null) dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            File f = new File(dir, safe);
            FileOutputStream o = new FileOutputStream(f);
            try { o.write(data); } finally { o.close(); }
            Util.toast(this, "已保存 " + f.getAbsolutePath());
        } catch (Throwable e) { Util.toast(this, "保存失败：" + e.getMessage()); }
    }
}

