
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.content.ClipData;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.util.TypedValue;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * 0.90：把 NovaIDE 编译成**完整可安装 APK**后放进浏览器的独立入口。
 * 别人拿到这台手机：菜单 →「📦 NovaIDE 完整包」→ 直接安装 / 取出转发，
 * 不必先还原源码、不必自己编译。
 */
public class NovaInstallActivity extends Activity {

    public static final String ASSET = "nova_ide.apk";
    /** 0.122：V4 是伴随签名文件，APK 本体不变；同目录放 <apk>.idsig 供安装器识别。 */
    public static final String ASSET_IDSIG = "nova_ide.apk.idsig";
    public static final String ASSET_ZIP = "nova_src.zip";
    public static final String ASSET_TXT = "nova_full.txt";
    public static final String FILE_NAME = "NovaIDE-release.apk";
    public static final String FLAT_ZIP_NAME = "NovaIDE-源码_无目录.zip";
    public static final String FLAT_TXT_NAME = "NovaIDE-源码正文.txt";
    public static final String PKG = "com.nova.ide";
    public static final String VER = "1.1.0（含 ZIP 代码工作台 · Android 5.0+）";
    private static final int REQ_SRC = 8801;

    /** 0.131：固定 px 字号，不吃系统「超大字体」缩放，底部不再被挤没。 */
    private TextView tvPx(String s, int dp, int color) {
        TextView t = Util.tv(this, s, dp, color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, dp));
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        long t0 = MicroLog.begin();
        OpLog.add("打开了 NovaIDE 完整安装包");
        Theme.apply(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.isDark() ? 0xFF0F1420 : 0xFFF5F7FA);
        // 0.131：包 ScrollView，超大字体下底部不再被裁、不再和上一屏文字叠在一起
        android.widget.ScrollView svPage = new android.widget.ScrollView(this);
        svPage.addView(root, new android.widget.ScrollView.LayoutParams(-1, -2));
        setContentView(svPage);
        int pad = Util.dp(this, 14);

        TextView h = tvPx("📦 NovaIDE 完整安装包", 20, Util.TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(pad, Util.dp(this, 8), pad, 0);
        root.addView(h);

        final byte[] apk;
        try { apk = bytes(); }
        catch (Throwable e) {
            root.addView(tvPx("内置安装包读取失败：" + e.getMessage(), 13, Util.SUB));
            return;
        }
        final String sha = sha256(apk);

        TextView info = tvPx(
                "版本：" + VER + "\n"
              + "包名：" + PKG + "\n"
              + "大小：" + apk.length + " B\n"
              + "SHA-256：" + sha + "\n"
              + "签名：独立发布证书 · V1 + V2 + V3 + V4（.idsig 伴随）", 12, Util.TEXT);
        info.setPadding(pad, Util.dp(this, 8), pad, Util.dp(this, 6));
        info.setTextIsSelectable(true);
        root.addView(info);

        TextView sub = tvPx(
                "这是编译好的**完整可安装 IDE**（内置 Monaco 编辑器 / 工程打包器 / ZIP 代码工作台），"
              + "不是上一版那个源码 TXT。\n"
              + "点「直接安装」交给系统安装器；或「取出」存到下载目录，用微信 / QQ 发给别人装。"
              + "V4 的 .idsig 会一起写到同目录，低版本系统自动忽略。\n"
              + "首次安装系统可能要求先允许本浏览器「安装未知应用」，按提示开一下即可。\n"
              + "0.131：上次保护留下的只读已放开，二次安装不再 EACCES；取出走三级落盘且重名不覆盖。",
                11, Util.SUB);
        sub.setPadding(pad, 0, pad, Util.dp(this, 8));
        root.addView(sub);

        Button install = Util.btn(this, "📲 直接安装 NovaIDE");
        install.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
        install.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            installApk(apk);
        }});
        root.addView(install, new LinearLayout.LayoutParams(-1, -2));

        Button take = Util.btn(this, "⬇ 取出到下载目录（可转发给别人）");
        take.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
        take.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { takeOut(apk); } catch (Throwable t) { Util.toast(NovaInstallActivity.this, "取出失败：" + t.getMessage()); }
        }});
        root.addView(take, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button cp = Util.ghost(this, "📋 复制校验值");
        cp.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        cp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            copy("NovaIDE-release.apk\nSHA-256: " + sha + "\n" + apk.length + " B");
        }});
        row.addView(cp, new LinearLayout.LayoutParams(0, -2, 1));
        Button src = Util.ghost(this, "🧩 去看源码包");
        src.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        src.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            startActivity(new Intent(NovaInstallActivity.this, PluginActivity.class));
        }});
        row.addView(src, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(row, new LinearLayout.LayoutParams(-1, -2));

        // 0.122：ZIP / TXT 源码导入 —— 一律平铺正文，不写路径、不建任何目录
        Button imp = Util.btn(this, "📥 导入 ZIP / TXT 源码（平铺正文 · 不建目录）");
        imp.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
        imp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickSrc(); }});
        root.addView(imp, new LinearLayout.LayoutParams(-1, -2));

        Button builtin = Util.btn(this, "📦 内置 ZIP / TXT 源码包（无目录 · 看正文 / 取出）");
        builtin.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
        builtin.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { builtinDialog(); }});
        root.addView(builtin, new LinearLayout.LayoutParams(-1, -2));

        TextView note = tvPx(
                "如实边界（0.122 更正）：NovaIDE 是 WebView 里的代码编辑器 + 纯 Java APK 打包器，"
              + "本机可编译 C++；签名 V1 / V2 / V3 均已实现，本版补上 V4（.idsig 伴随签名，APK 本体不变）。"
              + "V4 需 Android 11+ 且安装器支持，低版本系统自动忽略 .idsig，V1/V2/V3 照常生效。"
              + "ZIP / TXT 源码导入后一律平铺成正文：不写路径、不建目录、只保留文件名当分隔；"
              + "二进制条目逐条写明原因跳过。本页为 0.122 更正版，0.90 那版的错话已在日志 / README / 官网如实记下并改掉。",
                10, Util.SUB);
        note.setPadding(pad, Util.dp(this, 8), pad, 0);
        root.addView(note);

        Button close = Util.ghost(this, "关闭");
        close.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); }});
        root.addView(close, new LinearLayout.LayoutParams(-1, -2));
        MicroLog.end(t0, "打开了 NovaIDE 完整安装包");
    }

    private byte[] bytes() throws Exception { return bytes(ASSET); }

    private byte[] bytes(String asset) throws Exception {
        InputStream in = getAssets().open(asset);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
        return o.toByteArray();
    }

    private static String sha256(byte[] d) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(d);
            StringBuilder b = new StringBuilder();
            for (byte x : h) b.append(String.format("%02x", x & 0xff));
            return b.toString();
        } catch (Throwable e) { return "计算失败"; }
    }

    /** 写到 FilesProvider 白名单目录（filesDir/shared），再用 content:// 交给系统安装器。
     *  0.131：先放开上次保护留下的只读，临时文件 + 原子替换；读权限授给真正的安装器包名。 */
    private void installApk(byte[] d) {
        try {
            File dir = new File(getFilesDir(), "shared");
            if (!dir.exists() && !dir.mkdirs()) throw new Exception("建不了 shared 目录");
            File f = writeShared(new File(dir, FILE_NAME), d);
            // 0.122：V4 伴随签名与 APK 同目录同名 + .idsig，安装器按需读取；读不到就如实退化 V1/V2/V3
            try { writeShared(new File(dir, FILE_NAME + ".idsig"), bytes(ASSET_IDSIG)); }
            catch (Throwable ignore) {}
            Uri u = Uri.parse("content://com.wanweiju.browser.files/shared/" + FILE_NAME);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            try { i.setClipData(ClipData.newRawUri("APK", u)); } catch (Throwable ignore) {}
            // 旧版 grantUriPermission(getPackageName(), ...) 授给了自己，等于没授；
            // 这里把读权限逐个授给能处理这个 Intent 的安装器。
            try {
                for (ResolveInfo ri : getPackageManager()
                        .queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY))
                    grantUriPermission(ri.activityInfo.packageName, u,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignore) {}
            startActivity(i);
            OpLog.add("发起安装 NovaIDE-release.apk " + d.length + " B");
            Util.toast(this, "已交给系统安装器");
        } catch (Throwable e) {
            String msg = e.getMessage() == null ? "未知错误" : e.getMessage();
            String fallback;
            try { fallback = takeOut(d); }
            catch (Throwable t) { fallback = "自动取出也失败：" + t.getMessage(); }
            new AlertDialog.Builder(this).setTitle("直接安装没起来")
                    .setMessage(msg + "\n\n" + NovaShare.eaccesCause()
                       + "\n\n这版已先放开只读再原子替换、把读权限授给安装器，并自动改走：\n"
                       + fallback + "\n\n去文件管理里点一下即可安装。")
                    .setPositiveButton("知道了", null).show();
        }
    }

    /** 覆盖前先 setWritable，写临时文件再原子替换；产物保持可读，不再被设只读。 */
    private File writeShared(File f, byte[] d) throws Exception {
        File dir = f.getParentFile();
        if (dir != null) dir.setWritable(true, false);
        if (f.exists()) { f.setWritable(true, false); }
        File tmp = new File(dir, f.getName() + ".tmp");
        if (tmp.exists()) { tmp.setWritable(true, false); if (!tmp.delete()) throw new Exception("删不掉旧临时文件"); }
        FileOutputStream o = new FileOutputStream(tmp);
        try { o.write(d); o.flush(); } finally { o.close(); }
        if (f.exists() && !f.delete()) throw new Exception("旧只读文件删不掉：" + f.getPath());
        if (!tmp.renameTo(f)) {
            FileOutputStream o2 = new FileOutputStream(f);
            try { o2.write(d); o2.flush(); } finally { o2.close(); }
            tmp.delete();
        }
        f.setReadable(true, false);
        return f;
    }

    /** 0.131：走 Store.exportPublic 三级落盘（公共 → MediaStore → 私有），
     *  重名不覆盖，.idsig 一起导出；不再裸写公共 Download 吃分区存储 EACCES。 */
    private String takeOut(byte[] d) throws Exception {
        File cache = new File(getCacheDir(), "nova_take.apk");
        FileOutputStream co = new FileOutputStream(cache);
        try { co.write(d); co.flush(); } finally { co.close(); }
        java.util.Set<String> existing = new java.util.HashSet<String>();
        File pd = Store.publicDir();
        if (pd != null && pd.list() != null)
            for (String n : pd.list()) existing.add(n);
        String name = NovaShare.uniqueName(FILE_NAME, existing);
        File o = Store.exportPublic(this, cache, name, true);
        try {
            File ci = new File(getCacheDir(), "nova_take.idsig");
            FileOutputStream io = new FileOutputStream(ci);
            try { io.write(bytes(ASSET_IDSIG)); io.flush(); } finally { io.close(); }
            Store.exportPublic(this, ci, name + ".idsig", true);
        } catch (Throwable ignore) {}
        String note = Store.exportNote(o);
        OpLog.add("取出 " + name + " + .idsig → " + o.getAbsolutePath());
        Util.toast(this, note + "（未覆盖旧文件）");
        return note + "（" + name + "，未覆盖旧文件）";
    }

    /* ---------------- 0.122：ZIP / TXT 源码 → 平铺正文 ---------------- */

    private void pickSrc() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "选 ZIP 或无目录 TXT 源码"), REQ_SRC);
        } catch (Throwable e) { Util.toast(this, "打不开文件选择器：" + e.getMessage()); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_SRC && res == RESULT_OK && data != null && data.getData() != null) {
            InputStream in = null;
            try {
                in = getContentResolver().openInputStream(data.getData());
                if (in == null) throw new Exception("拿不到文件内容");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) {
                    if (bos.size() > 20 * 1024 * 1024) throw new Exception("超过 20 MiB 上限");
                    bos.write(buf, 0, n);
                }
                byte[] d = bos.toByteArray();
                String name = LibraryImport.displayName(this, data.getData());
                SourceFlat.Result r = SourceFlat.flatten(d, name);
                OpLog.add("平铺导入源码 " + r.kind + " " + r.files + " 文件");
                flatDialog("📥 导入结果 · " + name, r, null, null);
            } catch (Throwable e) {
                Util.toast(this, "导入失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage()));
            } finally {
                if (in != null) try { in.close(); } catch (Throwable ignore) {}
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    /** 内置包：平铺 ZIP（77 条目，只有文件名）与单 TXT 源码包，都按「只写正文」展示。 */
    private void builtinDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        box.setPadding(p, p, p, p);
        box.addView(tvPx("📦 内置源码包（无目录版）", 16, Util.TEXT));
        box.addView(tvPx(SourceFlat.note(), 10, Util.SUB));
        Button bz = Util.btn(this, "📄 看 ZIP 源码包的平铺正文");
        bz.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        bz.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { flatDialog("📦 内置 ZIP · 平铺正文",
                    SourceFlat.flatten(bytes(ASSET_ZIP), FLAT_ZIP_NAME), bytes(ASSET_ZIP), FLAT_ZIP_NAME); }
            catch (Throwable e) { Util.toast(NovaInstallActivity.this, "读取失败：" + e.getMessage()); }
        }});
        box.addView(bz, new LinearLayout.LayoutParams(-1, -2));
        Button bt = Util.btn(this, "📄 看单 TXT 源码包的平铺正文");
        bt.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        bt.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { flatDialog("📄 内置 TXT · 平铺正文",
                    SourceFlat.flatten(bytes(ASSET_TXT), "nova_full.txt"), null, null); }
            catch (Throwable e) { Util.toast(NovaInstallActivity.this, "读取失败：" + e.getMessage()); }
        }});
        box.addView(bt, new LinearLayout.LayoutParams(-1, -2));
        Button take = Util.ghost(this, "⬇ 取出无目录 ZIP / 正文 TXT 到下载目录");
        take.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        take.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                saveOut(FLAT_ZIP_NAME, bytes(ASSET_ZIP));
                SourceFlat.Result r = SourceFlat.flatten(bytes(ASSET_TXT), "nova_full.txt");
                java.io.File f = exportFlat("源码正文.txt", r);
                Util.toast(NovaInstallActivity.this, "已存 " + FLAT_ZIP_NAME + " 和 " + f.getName()
                        + "（同目录，没有任何子目录；均未覆盖旧文件）");
            } catch (Throwable e) { Util.toast(NovaInstallActivity.this, "取出失败：" + e.getMessage()); }
        }});
        box.addView(take, new LinearLayout.LayoutParams(-1, -2));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle("📦 内置源码包").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    /** 只写正文：标题行只有文件名，没有路径、没有目录树；全文太长时页面只截前段，全量落盘。 */
    private void flatDialog(String title, final SourceFlat.Result r,
                            final byte[] zipBytes, final String zipName) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        box.setPadding(p, p, p, p);
        box.addView(tvPx(r.summary(), 10, Util.SUB));
        final int LIMIT = 12000;
        String shown = r.body.length() > LIMIT
                ? r.body.substring(0, LIMIT) + "\n\n……（全文 " + r.bytes
                  + " 字节，页面只截前 " + LIMIT + " 字；点「💾 存成一份正文 TXT」拿全量，不带目录，"
                  + "全量靠落盘，不假装显示了全文）"
                : r.body;
        TextView body = tvPx(shown, 11, Util.TEXT);
        body.setTextIsSelectable(true);
        box.addView(body);
        Button cp = Util.ghost(this, "📋 复制全文（" + r.bytes + " 字节）");
        cp.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        cp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("源码正文", r.body));
                Util.toast(NovaInstallActivity.this, "已复制全文 " + r.body.length() + " 字");
            } catch (Throwable e) { Util.toast(NovaInstallActivity.this, "复制失败：" + e.getMessage()); }
        }});
        box.addView(cp, new LinearLayout.LayoutParams(-1, -2));
        Button save = Util.btn(this, "💾 存成一份正文 TXT（无目录）");
        save.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        save.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                java.io.File f = exportFlat("源码正文.txt", r);
                Util.toast(NovaInstallActivity.this, Store.exportNote(f) + "（未覆盖旧文件）");
            } catch (Throwable e) { Util.toast(NovaInstallActivity.this, "保存失败：" + e.getMessage()); }
        }});
        box.addView(save, new LinearLayout.LayoutParams(-1, -2));
        if (zipBytes != null && zipName != null) {
            Button tz = Util.ghost(this, "⬇ 取出无目录 ZIP");
            tz.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
            tz.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                try { saveOut(zipName, zipBytes); }
                catch (Throwable e) { Util.toast(NovaInstallActivity.this, "取出失败：" + e.getMessage()); }
            }});
            box.addView(tz, new LinearLayout.LayoutParams(-1, -2));
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle(title).setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    /** 0.131：平铺正文 TXT 也走三级落盘 + 重名不覆盖，先写 cache 再导出，不再裸写公共 Download。 */
    private java.io.File exportFlat(String name, SourceFlat.Result r) throws Exception {
        java.io.File cf = SourceFlat.writeOne(getCacheDir(), r);
        java.util.Set<String> existing = new java.util.HashSet<String>();
        java.io.File pd = Store.publicDir();
        if (pd != null && pd.list() != null)
            for (String n : pd.list()) existing.add(n);
        return Store.exportPublic(this, cf, NovaShare.uniqueName(name, existing), true);
    }

    /** 0.131：底部「内置 ZIP / TXT 源码包 · 取出」也走三级落盘 + 重名不覆盖，
     *  不再裸写公共 Download 吃分区存储 EACCES，也不盖掉上一次取出的那份。 */
    private void saveOut(String name, byte[] d) throws Exception {
        java.io.File cache = new java.io.File(getCacheDir(), "nova_src_take.bin");
        FileOutputStream co = new FileOutputStream(cache);
        try { co.write(d); co.flush(); } finally { co.close(); }
        java.util.Set<String> existing = new java.util.HashSet<String>();
        java.io.File pd = Store.publicDir();
        if (pd != null && pd.list() != null)
            for (String n : pd.list()) existing.add(n);
        String outName = NovaShare.uniqueName(name, existing);
        java.io.File o = Store.exportPublic(this, cache, outName, true);
        Util.toast(this, Store.exportNote(o) + "（未覆盖旧文件）");
    }

    private void copy(String s) {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("NovaIDE 校验值", s));
            Util.toast(this, "已复制");
        } catch (Throwable e) { Util.toast(this, "复制失败：" + e.getMessage()); }
    }
}

