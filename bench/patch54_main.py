# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag, cnt=1):
    global t
    assert o in t, '未命中: ' + tag
    t = t.replace(o, n, cnt)

# ---------- 1. Host 接口 + 回调 ----------
rep('public class MainActivity extends Activity {',
    'public class MainActivity extends Activity implements PreviewAny.Host {', 'class')

# ---------- 2. showFilePreview 增加 onlineUrl 重载 ----------
rep('''    private void showFilePreview(final android.net.Uri u, final String name, final int target) {
        byte[] head = headOf(u, 64 * 1024);''',
'''    private void showFilePreview(final android.net.Uri u, final String name, final int target) {
        showFilePreview(u, name, target, null);
    }

    /** 0.51 ⑯：PreviewAny 从网络取来的临时副本，也走同一个预览对话框 */
    @Override public void onPreview(android.net.Uri u, String name, boolean truncated,
                                    long size, String onlineUrl) {
        OpLog.add("预览网络文件 " + name);
        Util.toast(this, PreviewAny.headersNote(truncated, size));
        showFilePreview(u, name, -1, onlineUrl);
    }

    private void showFilePreview(final android.net.Uri u, final String name, final int target,
                                 final String onlineUrl) {
        byte[] head = headOf(u, 64 * 1024);''', 'showFilePreview header')

# ---------- 3. 顶部：临时副本 + 字数统计 ----------
rep('''        TextView meta = Util.tv(this, FilePreview.headLine(name, kind, size, canUpload), 12, Util.SUB);
        meta.setTextIsSelectable(true);
        box.addView(meta);
''',
'''        TextView meta = Util.tv(this, FilePreview.headLine(name, kind, size, canUpload), 12, Util.SUB);
        meta.setTextIsSelectable(true);
        box.addView(meta);
        if (onlineUrl != null)
            box.addView(Util.tv(this, "这是网络临时预览副本，未正式下载；确认后才落 Download。", 11, Util.SUB));
        if (kind == FilePreview.TEXT) {
            final String previewText = Util.decode(size <= 2 * 1024 * 1024 ? readPicked(u) : head);
            box.addView(Util.tv(this, "📊 " + Reader.line(
                    Reader.of(previewText, previewText.getBytes().length)), 11, Util.SUB));
        }
''', 'meta')

# ---------- 4. 文本分支：全屏阅读 ----------
rep('''        if (kind == FilePreview.TEXT) {
            byte[] bs = size <= 2 * 1024 * 1024 ? readPicked(u) : head;
            String s = FilePreview.textSummary(Util.decode(bs == null ? head : bs),
                    FilePreview.PREVIEW_CHARS);
            TextView tv = Util.tv(this, s, 11, Util.TEXT);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextIsSelectable(true);
            tv.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 10)));
            int q = Util.dp(this, 10); tv.setPadding(q, q, q, q);
            box.addView(tv);
        } else if (kind == FilePreview.VIDEO || kind == FilePreview.AUDIO) {''',
'''        if (kind == FilePreview.TEXT) {
            byte[] bs = size <= 2 * 1024 * 1024 ? readPicked(u) : head;
            if (bs == null) bs = head;
            final String rawText = Util.decode(bs);
            String s = FilePreview.textSummary(rawText, FilePreview.PREVIEW_CHARS);
            TextView tv = Util.tv(this, s, 11, Util.TEXT);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextIsSelectable(true);
            tv.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 10)));
            int q = Util.dp(this, 10); tv.setPadding(q, q, q, q);
            box.addView(tv);
            Button rd = Util.ghost(this, "📖 全屏阅读（统计字数 / 缩放 / 沉浸式）");
            rd.setTextSize(13);
            rd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                ReaderActivity.open(MainActivity.this, name, rawText);
                OpLog.add("全屏阅读 " + name);
            }});
            box.addView(rd, new LinearLayout.LayoutParams(-1, -2));
        } else if (kind == FilePreview.VIDEO || kind == FilePreview.AUDIO) {''', 'text branch')

# ---------- 5. 视频/音频：在线完整播放出口 ----------
rep('''            } catch (Throwable e) {
                box.addView(Util.tv(this, "这台设备不能内嵌播放，可点下面「用系统播放器打开」。", 11, 0xFFB42318));
            }
        } else {''',
'''            } catch (Throwable e) {
                box.addView(Util.tv(this, "这台设备不能内嵌播放，可点下面「用系统播放器打开」。", 11, 0xFFB42318));
            }
            if (onlineUrl != null) {
                Button live = Util.ghost(this, "▶ 在线播放完整文件（临时副本可能被截断时用）");
                live.setTextSize(13);
                live.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW);
                        i.setDataAndType(android.net.Uri.parse(onlineUrl),
                                FilePreview.mimeOf(name, FilePreview.kindOf(name, headOf(u, 4096))));
                        startActivity(i);
                    } catch (Throwable e) { Util.toast(MainActivity.this, "没有能播这个地址的 App"); }
                }});
                box.addView(live, new LinearLayout.LayoutParams(-1, -2));
            }
        } else if (kind == FilePreview.IMAGE) {
            // 0.51 ⑯：图片不再是 HEX，真渲染；解码失败才回落 HEX 并如实说明
            byte[] img = size <= 2 * 1024 * 1024 ? readPicked(u) : head;
            if (img == null) img = head;
            android.graphics.Bitmap bm = null;
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(img, 0, img.length, o);
                int scale = 1;
                while (o.outWidth / scale > 1400 || o.outHeight / scale > 1400) scale *= 2;
                o.inJustDecodeBounds = false; o.inSampleSize = scale;
                bm = android.graphics.BitmapFactory.decodeByteArray(img, 0, img.length, o);
            } catch (Throwable ignore) {}
            if (bm != null) {
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setImageBitmap(bm);
                iv.setAdjustViewBounds(true);
                iv.setBackgroundColor(0xFF111111);
                box.addView(iv, new LinearLayout.LayoutParams(-1, Util.dp(this, 220)));
            } else {
                box.addView(Util.tv(this, "图片解码失败，只给前 512 字节 HEX，不编造画面。", 11, 0xFFB42318));
                TextView hex = Util.tv(this, FilePreview.hex(head, 512), 10, Util.TEXT);
                hex.setTypeface(Typeface.MONOSPACE); hex.setTextIsSelectable(true);
                box.addView(hex);
            }
        } else {''', 'video/image branch')

# 原 else 分支里 IMAGE 的提示三元仍留着不影响（kind==IMAGE 已先走上面），改一下文案避免歧义
rep('''            TextView tv = Util.tv(this, kind == FilePreview.IMAGE
                    ? "图片不在这个对话框里渲染，只给前 512 字节 HEX。"
                    : "不是文本也不是视频，只给前 512 字节 HEX，不编造画面。", 11, Util.SUB);''',
'''            TextView tv = Util.tv(this,
                    "不是文本 / 视频 / 音频 / 图片，只给前 512 字节 HEX，不编造画面。", 11, Util.SUB);''', 'binary hint')

# ---------- 6. 设置页：下载前确认开关 ----------
rep('''        final CheckBox sysdl = check("用系统下载器下载（APK / ZIP 直接进手机 Download）", Prefs.sysDownload(this));''',
'''        final CheckBox sysdl = check("用系统下载器下载（APK / ZIP 直接进手机 Download）", Prefs.sysDownload(this));
        final CheckBox cdl = check("下载前先确认 / 可先预览（任意格式；关掉则点一下直接下）", DownloadGate.enabled(this));''', 'setting checkbox')

rep('''        box.addView(sysdl); box.addView(imgb); box.addView(videob); box.addView(retry);''',
'''        box.addView(sysdl); box.addView(cdl); box.addView(imgb); box.addView(videob); box.addView(retry);''', 'setting addView')

rep('''                    Prefs.setSysDownload(MainActivity.this, sysdl.isChecked());''',
'''                    Prefs.setSysDownload(MainActivity.this, sysdl.isChecked());
                    Prefs.setRaw(MainActivity.this, DownloadGate.PREF, cdl.isChecked() ? "1" : "0");''', 'setting save')

# ---------- 7. 网络面板加一行状态 ----------
rep('''          + "0.51 媒体嗅探：" + MediaSniff.describe(curUrl()) + "\\n"''',
'''          + "0.51 媒体嗅探：" + MediaSniff.describe(curUrl()) + "\\n"
          + "下载前确认：" + (DownloadGate.enabled(this) ? "开（可先预览任意格式）" : "关") + "\\n"''', 'net panel')

open(p, 'w', encoding='utf-8').write(t)
print('MainActivity 0.51 ⑯ 补丁完成')

# ---------- 8. ViewerActivity：打开文件里加全屏阅读 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/ViewerActivity.java'
t = open(p, encoding='utf-8').read()
old = '''        addTool("文章内容", new View.OnClickListener() { public void onClick(View v) { showArticle(); } });'''
new = '''        addTool("文章内容", new View.OnClickListener() { public void onClick(View v) { showArticle(); } });
        // 0.51 ⑯：统计字数 / 缩放 / 全屏沉浸式阅读
        addTool("📖 全屏阅读", new View.OnClickListener() {
            public void onClick(View v) {
                String s = Fmt.content(f, kind);
                if (s == null || s.length() == 0) s = Util.decode(Util.all(f, 400000));
                if (Fmt.isBinary(kind))
                    Util.toast(ViewerActivity.this, "二进制文件只显示可打印字符串，统计的不是正文全文");
                ReaderActivity.open(ViewerActivity.this, f.getName(), s);
            }
        });'''
assert old in t, 'ViewerActivity 工具锚点'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('ViewerActivity 全屏阅读入口完成')

# ---------- 9. Manifest 注册 ----------
p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
old = '''        <activity android:name=".ViewerActivity" android:exported="false"'''
assert old in t, 'Manifest ViewerActivity'
t = t.replace(old, '''        <activity android:name=".ReaderActivity" android:exported="false"
                  android:label="全屏阅读" />
''' + old, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Manifest 注册 ReaderActivity 完成')
