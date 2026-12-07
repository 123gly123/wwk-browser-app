
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;

/**
 * 0.58：HTML 仓库列表。
 * 导入一个 .html 就成为一个可运行的仓库；默认内置两份示例。
 * 每个仓库有**自己独立**的规则与 WebView 设置，和主网页互不连通。
 */
public class HtmlRepoActivity extends Activity {

    private HtmlRepo db;
    private LinearLayout list;
    private TextView head;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("📦 HTML 仓库");
        db = HtmlRepoFiles.load(this);
        buildUi();
        render();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);
        int p = Util.dp(this, 10);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(Util.CARD);
        top.setPadding(p, p, p, p);
        top.addView(Util.tv(this, "📦 HTML 仓库", 18, Util.TEXT));
        head = Util.tv(this, "", 11, Util.SUB);
        head.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 6));
        top.addView(head);
        TextView iso = Util.tv(this, HtmlRepo.isolationNote(), 11, Util.ACCENT);
        iso.setPadding(0, Util.dp(this, 2), 0, Util.dp(this, 8));
        top.addView(iso);
        TextView how = Util.tv(this,
                "点「＋ 导入 HTML」选本机 .html / .htm；导入后点「打开」就是一个完整网页："
              + "JS、DOM 存储、全屏、文件选择、下载文件（含 Blob / data: 导出）都能用。"
              + "规则只归这个仓库自己管，主网页里设的禁止项在这里一律不生效。", 11, Util.SUB);
        top.addView(how);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Util.dp(this, 8), 0, 0);
        row.addView(tool("＋ 导入 HTML", new View.OnClickListener() {
            public void onClick(View v) { importHtml(); }
        }));
        row.addView(tool("ℹ 隔离说明", new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(HtmlRepoActivity.this)
                    .setTitle("设置互不连通")
                    .setMessage(HtmlRepo.isolationNote()
                        + "\n\n主网页的「当前网页规则」、翻译、广告隐藏、自研 DNS、全天加速、"
                        + "深色模式网页开关等，都不会注入到 HTML 仓库的 WebView；"
                        + "这里改用一套独立的 WebView 实例与独立客户端，"
                        + "规则存独立文件 html_repo.txt。"
                        + "\n\n反过来，在仓库里改规则也不会影响主浏览器。")
                    .setPositiveButton("知道了", null).show();
            }
        }));
        top.addView(row, new LinearLayout.LayoutParams(-1, -2));
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private Button tool(String s, View.OnClickListener c) {
        Button b = Util.ghost(this, s);
        b.setTextSize(12);
        b.setMinHeight(Util.dp(this, 38));
        b.setLayoutParams(new LinearLayout.LayoutParams(0, Util.dp(this, 38), 1));
        b.setOnClickListener(c);
        return b;
    }

    private void render() {
        head.setText("仓库 " + db.count() + " 个（内置 2 个仅作示例，可任意改名 / 删除）");
        list.removeAllViews();
        if (db.items.isEmpty()) {
            list.addView(Util.tv(this, "还没有仓库。点「＋ 导入 HTML」选一个 .html 文件即可运行。", 13, Util.TEXT));
            return;
        }
        for (final HtmlRepo.Item it : db.items) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(Util.CARD);
            int p = Util.dp(this, 10);
            card.setPadding(p, p, p, p);

            TextView t = Util.tv(this, (HtmlRepo.BUILTIN.equals(it.origin) ? "◆ " : "◇ ") + it.name,
                    14, Util.TEXT);
            t.setSingleLine(true);
            card.addView(t);
            File f = new File(it.path);
            String meta = (HtmlRepo.BUILTIN.equals(it.origin) ? "内置示例" : "本机导入")
                    + " · " + (f.isFile() ? Util.size(f.length()) : "⚠ 文件已不在")
                    + " · " + rulesBrief(it);
            TextView sub = Util.tv(this, meta, 10, Util.SUB);
            sub.setPadding(0, Util.dp(this, 3), 0, Util.dp(this, 6));
            card.addView(sub);

            LinearLayout ops = new LinearLayout(this);
            ops.setOrientation(LinearLayout.HORIZONTAL);
            ops.setGravity(Gravity.CENTER_VERTICAL);
            ops.addView(op("▶ 打开", new View.OnClickListener() {
                public void onClick(View v) {
                    if (!HtmlRepoFiles.exists(it)) {
                        Util.toast(HtmlRepoActivity.this, "这个仓库的 HTML 文件已不在，请重新导入");
                        return;
                    }
                    HtmlViewActivity.open(HtmlRepoActivity.this, it.id);
                }
            }));
            ops.addView(op("⚙ 规则", new View.OnClickListener() {
                public void onClick(View v) { rulesDialog(it); }
            }));
            ops.addView(op("✎ 改名", new View.OnClickListener() {
                public void onClick(View v) { renameDialog(it); }
            }));
            ops.addView(op("🗑 删除", new View.OnClickListener() {
                public void onClick(View v) { deleteDialog(it); }
            }));
            card.addView(ops, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Util.dp(this, 6);
            list.addView(card, lp);
        }
    }

    private Button op(String s, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(11);
        b.setTextColor(Util.ACCENT); b.setBackgroundColor(0x00000000);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(Util.dp(this, 34)); b.setPadding(0, 0, 0, 0);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, Util.dp(this, 34), 1));
        b.setOnClickListener(c);
        return b;
    }

    private String rulesBrief(HtmlRepo.Item it) {
        StringBuilder b = new StringBuilder();
        if ((it.flags & HtmlRepo.ALLOW_DOWNLOAD) != 0) b.append("可下载 ");
        if ((it.flags & HtmlRepo.BLOCK_APK) != 0) b.append("禁APK ");
        if ((it.flags & HtmlRepo.BLOCK_POPUP) != 0) b.append("禁弹窗 ");
        if ((it.flags & HtmlRepo.BLOCK_EXTERNAL) != 0) b.append("禁外链 ");
        if ((it.flags & HtmlRepo.OFFLINE) != 0) b.append("纯本地 ");
        return b.length() == 0 ? "无限制" : b.toString().trim();
    }

    /* ------------------------------ 规则（独立） ------------------------------ */
    private void rulesDialog(final HtmlRepo.Item it) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "「" + it.name + "」的规则", 15, Util.TEXT));
        TextView iso = Util.tv(this, HtmlRepo.isolationNote(), 11, Util.ACCENT);
        iso.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
        box.addView(iso);

        final int[] flags = HtmlRepo.allFlags();
        final CheckBox[] cbs = new CheckBox[flags.length];
        for (int i = 0; i < flags.length; i++) {
            CheckBox c = new CheckBox(this);
            c.setText(HtmlRepo.flagLabel(flags[i]));
            c.setTextSize(13);
            c.setTextColor(Util.TEXT);
            c.setChecked((it.flags & flags[i]) != 0);
            box.addView(c);
            cbs[i] = c;
        }
        box.addView(Util.section(this, "这个仓库自己的 WebView 设置"));
        final boolean[] settings = { it.js, it.domStorage, it.fileAccess, it.zoom, it.mixedContent };
        final String[] names = { "JavaScript（关了页面基本跑不起来）", "DOM 存储 / localStorage",
                "本地文件访问", "缩放", "允许混合内容（http 子资源）" };
        final CheckBox[] scbs = new CheckBox[names.length];
        for (int i = 0; i < names.length; i++) {
            CheckBox c = new CheckBox(this);
            c.setText(names[i]); c.setTextSize(13); c.setTextColor(Util.TEXT);
            c.setChecked(settings[i]);
            box.addView(c);
            scbs[i] = c;
        }
        TextView note = Util.tv(this,
                "说明：「禁止弹到另一个网页」只拦弹出来的新窗口与自动打开，"
              + "真人点击后 900ms 内的登录 / 分享窗口会放行；"
              + "「禁止跳到外部网站」与「禁止联网」在导航层拦，"
              + "仓库 HTML 文件内部的锚点 / file: 链接不受影响。", 10, Util.SUB);
        note.setPadding(0, Util.dp(this, 8), 0, 0);
        box.addView(note);

        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("仓库规则（独立）").setView(sv)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    for (int i = 0; i < flags.length; i++)
                        db.setFlag(it.id, flags[i], cbs[i].isChecked());
                    it.js = scbs[0].isChecked();
                    it.domStorage = scbs[1].isChecked();
                    it.fileAccess = scbs[2].isChecked();
                    it.zoom = scbs[3].isChecked();
                    it.mixedContent = scbs[4].isChecked();
                    HtmlRepoFiles.save(HtmlRepoActivity.this, db);
                    render();
                    Util.toast(HtmlRepoActivity.this, "已保存，只对这个仓库生效");
                }
            }).setNegativeButton("取消", null).show();
    }

    private void renameDialog(final HtmlRepo.Item it) {
        final EditText e = Util.edit(this, "新名字");
        e.setText(it.name);
        new AlertDialog.Builder(this).setTitle("重命名仓库").setView(e)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (!db.rename(it.id, e.getText().toString())) {
                        Util.toast(HtmlRepoActivity.this, "名字不能为空"); return;
                    }
                    HtmlRepoFiles.save(HtmlRepoActivity.this, db); render();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void deleteDialog(final HtmlRepo.Item it) {
        new AlertDialog.Builder(this).setTitle("删除「" + it.name + "」")
            .setMessage("会把这个仓库的私有 HTML 文件一起删掉（内置示例删了不会自动恢复）。"
                    + "\n" + HtmlRepo.isolationNote())
            .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    db.remove(it.id);
                    HtmlRepoFiles.deleteFile(it);
                    HtmlRepoFiles.save(HtmlRepoActivity.this, db);
                    render();
                }
            }).setNegativeButton("取消", null).show();
    }

    private void importHtml() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "选择 .html / .htm 文件"), 58);
        } catch (Throwable e) {
            Util.toast(this, "打不开文件选择器：" + e.getMessage());
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != 58 || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        try {
            String[] r = HtmlRepoFiles.importFrom(this, u, "imported.html");
            if (!HtmlRepoFiles.isHtmlName(r[1])) {
                Util.toast(this, "这看起来不是 HTML 文件（.html / .htm / .mhtml）");
                return;
            }
            long id = db.add(r[0], r[1], HtmlRepo.IMPORTED);
            HtmlRepoFiles.save(this, db);
            render();
            Util.toast(this, "已导入「" + r[0] + "」· 按 " + (r.length > 2 ? r[2] : "UTF-8")
                    + " 解码，点「▶ 打开」即可运行");
        } catch (Throwable e) {
            Util.toast(this, "导入失败：" + e.getMessage());
        }
    }

    @Override protected void onResume() { super.onResume(); db = HtmlRepoFiles.load(this); render(); }
}

