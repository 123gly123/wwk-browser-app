
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class FileActivity extends Activity {
    private LinearLayout list;
    private EditText urlBox, nameBox;
    /** 列表一次最多异步生成 8 张缩略图，避免首屏一上来就全量解码（0.52） */
    private int thumbBudget;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildUi();
        if (getIntent().getBooleanExtra("pick", false)) pick();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);
        int p = Util.dp(this, 10);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackgroundColor(Util.CARD);
        head.setPadding(p, p, p, p);
        head.addView(Util.tv(this, "下载文件 · 打开文件", 18, Util.TEXT));
        TextView tip = Util.tv(this,
                "App 自己直连把字节流写进手机（不走系统下载器）；图片 / 视频 / 音频现在能直接看图、播放，"
                + "按内容魔数识别，改了后缀也认得",
                12, Util.SUB);
        tip.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
        head.addView(tip);

        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        urlBox = Util.edit(this, "粘贴任意文件地址（APK / ZIP / BIN / 文档…）");
        r1.addView(urlBox, new LinearLayout.LayoutParams(0, Util.dp(this, 40), 1));
        Button dl = Util.btn(this, "下载");
        dl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String u = urlBox.getText().toString().trim();
                if (u.length() == 0) { Util.toast(FileActivity.this, "先填地址"); return; }
                String n = nameBox.getText().toString().trim();
                Dl.start(FileActivity.this, u, n.length() > 0 ? n : null);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Util.dp(this, 64), Util.dp(this, 40));
        lp.leftMargin = p;
        r1.addView(dl, lp);
        head.addView(r1);

        nameBox = Util.edit(this, "文件名（留空自动推断；可改成 .apk / .bin / .WCT / .WWK）");
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, Util.dp(this, 38));
        nlp.topMargin = Util.dp(this, 6);
        head.addView(nameBox, nlp);

        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        Button pk = Util.ghost(this, "选择本机任意文件");
        pk.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pick(); } });
        r2.addView(pk, new LinearLayout.LayoutParams(0, Util.dp(this, 38), 1));
        Button cl = Util.ghost(this, "清空下载记录");
        cl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { Store.clearRecs(FileActivity.this); reload(); }
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, Util.dp(this, 38), 1);
        lp2.leftMargin = p;
        r2.addView(cl, lp2);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(-1, -2);
        r2lp.topMargin = p;
        head.addView(r2, r2lp);

        // 0.125：「打开文件」页里直接有搜索 —— 贴一段代码/文本去搜，并查 JS/HTML/CSS 语法
        Button cs = Util.btn(this, "🔍 贴代码 / 文本搜寻 + JS/HTML/CSS 查错（报第几行）");
        cs.setTextSize(12);
        cs.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            startActivity(new Intent(FileActivity.this, CodeSearchActivity.class));
        }});
        // 0.126：不打开文件也能先测「JS 到底跑不跑、按钮点不点得动」
        Button sd = Util.btn(this, "🧪 JS 自检 / 真内核诊断（按钮点不点得动）");
        sd.setTextSize(12);
        sd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Intent i = new Intent(FileActivity.this, HtmlRuntimeActivity.class);
            i.putExtra(HtmlRuntimeActivity.EXTRA_SELFTEST, true);
            startActivity(i);
        }});
        LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(-1, -2);
        cslp.topMargin = p;
        head.addView(cs, cslp);
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        reload();
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "选择任意文件"), 1);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res == RESULT_OK && data != null && data.getData() != null) {
            try {
                File f = Store.copyFrom(this, data.getData(), "selected_" + System.currentTimeMillis());
                Util.toast(this, "已载入：" + f.getName());
                reload();
            } catch (Exception e) { Util.toast(this, "读取失败：" + e.getMessage()); }
        }
    }

    public void reload() { refresh(); }

    private void refresh() {
        thumbBudget = 0;
        list.removeAllViews();
        list.addView(Util.tv(this, "本机已下载 / 载入文件（App 自己写的）", 14, Util.TEXT));
        File dir = Store.sharedDir(this);
        File[] fs = dir.listFiles();
        if (fs == null) fs = new File[0];
        Arrays.sort(fs, new Comparator<File>() {
            public int compare(File a, File b) { return b.getName().compareTo(a.getName()); }
        });
        int visible = 0;
        for (File f : fs) {
            if (f.isFile() && !f.getName().startsWith(".")) { list.addView(fileCard(f)); visible++; }
        }
        if (visible == 0) list.addView(hint("还没有文件，填地址点「下载」，或「选择本机任意文件」载入"));

        TextView h2 = Util.tv(this, "下载记录（文件名 / 地址 / 格式 / 本地路径）", 14, Util.TEXT);
        h2.setPadding(0, Util.dp(this, 14), 0, 0);
        list.addView(h2);
        List<Store.Rec> rs = Store.records(this);
        if (rs.size() == 0) list.addView(hint("还没有下载记录"));
        for (int i = rs.size() - 1; i >= 0 && i >= rs.size() - 30; i--) {
            list.addView(recCard(rs.get(i)));
        }
    }

    private TextView hint(String s) {
        TextView t = Util.tv(this, s, 12, Util.SUB);
        t.setPadding(Util.dp(this, 6), Util.dp(this, 16), Util.dp(this, 6), Util.dp(this, 16));
        return t;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.bottomMargin = Util.dp(this, 8);
        return l;
    }

    private View fileCard(final File f) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(Util.CARD);
        c.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 10)));
        int p = Util.dp(this, 10);
        c.setPadding(p, p, p, p);
        c.setLayoutParams(cardLp());

        String kind = Fmt.kind(f);
        if (Fmt.isZip(kind)) kind = Fmt.zipSubtype(f);
        TextView n = Util.tv(this, f.getName(), 15, Util.TEXT);
        n.setTextIsSelectable(true);
        c.addView(n);
        c.addView(Util.tv(this, "声明后缀：" + Util.ext(f.getName()) + "   ·   实际格式：" + kind
                + "   ·   " + Util.size(f.length()), 12, Util.ACCENT));
        TextView path = Util.tv(this, "路径：" + f.getAbsolutePath(), 11, Util.SUB);
        path.setTextIsSelectable(true);
        c.addView(path);
        mediaCard(c, f);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Util.dp(this, 8), 0, 0);
        row.addView(small("打开 / 解析", new View.OnClickListener() {
            public void onClick(View v) { open(f); }
        }));
        row.addView(small("改名 / 改后缀", new View.OnClickListener() {
            public void onClick(View v) { renameDlg(f); }
        }));
        row.addView(small("存到公共下载", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    File o = Store.exportPublic(FileActivity.this, f, f.getName());
                    Util.toast(FileActivity.this, Store.exportNote(o)
                            + "（副本；私有原件仍受保护，保护只挡第三方改写）");
                } catch (Exception e) { Util.toast(FileActivity.this, "另存失败：" + e.getMessage()); }
            }
        }));
        row.addView(small("系统打开", new View.OnClickListener() {
            public void onClick(View v) { Store.systemOpen(FileActivity.this, f); }
        }));
        c.addView(row, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        final String mk2 = Fmt.mediaKind(f);
        if (mk2.length() > 0) row2.addView(small(
                mk2.equals("image") ? "🖼 看图" : (mk2.equals("video") ? "▶ 播放" : "♫ 听音频"),
                new View.OnClickListener() { public void onClick(View v) { openMedia(f); } }));
        row2.addView(small("删除", new View.OnClickListener() {
            public void onClick(View v) {
                f.delete(); reload(); Util.toast(FileActivity.this, "已删除");
            }
        }));
        c.addView(row2, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    private View recCard(final Store.Rec r) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(Util.CARD);
        c.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 10)));
        int p = Util.dp(this, 10);
        c.setPadding(p, p, p, p);
        c.setLayoutParams(cardLp());
        c.addView(Util.tv(this, r.name, 14, Util.TEXT));
        String kind = "（文件已不在）";
        final File local = new File(r.path);
        if (r.path != null && r.path.length() > 0 && local.exists()) {
            String k = Fmt.kind(local);
            kind = Fmt.isZip(k) ? Fmt.zipSubtype(local) + " · " + Util.size(local.length()) : k + " · " + Util.size(local.length());
        }
        c.addView(Util.tv(this, "声明后缀：" + Util.ext(r.name) + "   ·   实际格式：" + kind, 12, Util.ACCENT));
        TextView u = Util.tv(this, "地址：" + r.url, 11, Util.SUB);
        u.setTextIsSelectable(true);
        c.addView(u);
        if (r.path != null && r.path.length() > 0) {
            TextView pa = Util.tv(this, "本地：" + r.path, 11, Util.SUB);
            pa.setTextIsSelectable(true);
            c.addView(pa);
        }
        if (local.exists()) mediaCard(c, local);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Util.dp(this, 8), 0, 0);
        if (local.exists()) {
            row.addView(small("打开 / 解析", new View.OnClickListener() {
                public void onClick(View v) { open(local); }
            }));
            final String mk3 = Fmt.mediaKind(local);
            if (mk3.length() > 0) row.addView(small(
                    mk3.equals("image") ? "🖼 看图" : (mk3.equals("video") ? "▶ 播放" : "♫ 听音频"),
                    new View.OnClickListener() { public void onClick(View v) { openMedia(local); } }));
        }
        row.addView(small("重新下载", new View.OnClickListener() {
            public void onClick(View v) { Dl.start(FileActivity.this, r.url, r.name); }
        }));
        row.addView(small("复制地址", new View.OnClickListener() {
            public void onClick(View v) {
                urlBox.setText(r.url);
                nameBox.setText(r.name);
                Util.toast(FileActivity.this, "已填入地址和文件名");
            }
        }));
        c.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    private Button small(String t, View.OnClickListener c) {
        Button b = Util.ghost(this, t);
        b.setTextSize(11);
        b.setPadding(Util.dp(this, 6), 0, Util.dp(this, 6), 0);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, Util.dp(this, 32), 1);
        l.rightMargin = Util.dp(this, 4);
        b.setLayoutParams(l);
        b.setOnClickListener(c);
        return b;
    }

    /** 0.52：列表里直接给图片缩略图 / 视频音频占位，点一下就进看图 / 播放 */
    private void mediaCard(final LinearLayout c, final File f) {
        final String mk = Fmt.mediaKind(f);
        if (mk.length() == 0) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Util.dp(this, 6), 0, 0);
        int w = Util.dp(this, 92), h = Util.dp(this, 64);

        FrameLayout thumb = new FrameLayout(this);
        thumb.setBackgroundColor(0xFF101014);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.addView(iv, new FrameLayout.LayoutParams(w, h));
        if (!mk.equals("image")) {
            TextView mark = Util.tv(this, mk.equals("video") ? "▶" : "♫", 24, Util.ACCENT);
            mark.setGravity(Gravity.CENTER);
            thumb.addView(mark, new FrameLayout.LayoutParams(w, h));
        }
        thumb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openMedia(f); }
        });
        row.addView(thumb);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(Util.dp(this, 8), 0, 0, 0);
        info.addView(Util.tv(this, Fmt.mediaLabel(f), 12, Util.ACCENT));
        info.addView(Util.tv(this, mk.equals("image") ? "点左边直接全屏看图" : "点左边直接播放", 11, Util.SUB));
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(row, new LinearLayout.LayoutParams(-1, -2));

        // 只解码前 8 张、单张 ≤12 MiB，后台跑，不拖首屏
        if (mk.equals("image") && f.length() > 0 && f.length() <= 12L * 1024 * 1024
                && ++thumbBudget <= 8) loadThumb(iv, f);
    }

    private void loadThumb(final ImageView iv, final File f) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                    if (o.outWidth <= 0 || o.outHeight <= 0) return;
                    int s = 1;
                    while (Math.max(o.outWidth, o.outHeight) / s > 320) s *= 2;
                    o.inJustDecodeBounds = false;
                    o.inSampleSize = s;
                    final Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                    if (bm == null) return;
                    runOnUiThread(new Runnable() {
                        public void run() { iv.setImageBitmap(bm); }
                    });
                } catch (Throwable ignore) {}
            }
        }, "wwj-thumb").start();
    }

    private void openMedia(File f) {
        // 0.54：图片一点就整屏显示完整图，不再先落到卡片式查看器；
        // 全屏页顶部有「查看器」按钮，可回到带 HEX / 系统打开的完整界面
        if (Fmt.mediaKind(f).equals("image")) {
            ImageFullActivity.open(this, f);
            return;
        }
        Intent i = new Intent(this, ViewerActivity.class);
        i.putExtra("path", f.getAbsolutePath());
        i.putExtra("media", true);
        startActivity(i);
    }

    private void open(File f) {
        Intent i = new Intent(this, ViewerActivity.class);
        i.putExtra("path", f.getAbsolutePath());
        // 0.121：点文件卡片直接进编辑，不用再在预览页里找「编辑 / 保存」
        i.putExtra("autoEdit", true);
        startActivity(i);
    }

    private void renameDlg(final File f) {
        final EditText e = Util.edit(this, "新文件名（可连末尾格式一起改）");
        e.setText(f.getName());
        LinearLayout box = new LinearLayout(this);
        box.setPadding(Util.dp(this, 14), Util.dp(this, 8), Util.dp(this, 14), 0);
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
            .setTitle("改文件名 / 末尾格式")
            .setMessage("改成 .WCT / .WWK / .BIN 都行：查看器按文件内容的魔数识别，不认后缀。")
            .setView(box)
            .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (Store.rename(FileActivity.this, f, e.getText().toString())) {
                        Util.toast(FileActivity.this, "已改名，实际格式仍按内容识别");
                        reload();
                    } else Util.toast(FileActivity.this, "改名失败或名字没变");
                }
            })
            .setNegativeButton("取消", null).show();
    }

    @Override protected void onResume() { super.onResume(); reload(); }
}

