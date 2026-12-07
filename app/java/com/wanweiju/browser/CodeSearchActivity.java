
package com.wanweiju.browser;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.125：「打开文件」里的搜索面板 —— 贴一段代码 / 文本，搜寻 + JS/HTML/CSS 查错。
 *
 * 两件事共用一个输入框：
 *   · 🔍 搜寻：在当前打开的文件、或下载 / 私有目录的全部文本文件里逐行找，
 *     给文件名、第几行、原文；命中文件可点开，查看器里把命中词标黄并滚到第一处。
 *   · 🧪 查语法：把这段当成 JS / HTML / CSS（自动识别，可手动切）跑 CodeLint，
 *     逐条报「第几行 · 什么错」。
 *
 * 如实边界写在页面底部：轻量检查不是 ESLint / 浏览器编译器，字面匹配不是模糊搜索。
 */
public class CodeSearchActivity extends Activity {

    public static final String EXTRA_PATH = "codeSearchPath";
    public static final String EXTRA_TEXT = "codeSearchText";
    public static final String EXTRA_HIGHLIGHT = "highlight";

    private static final String[] TYPES = { CodeLint.AUTO, CodeLint.JS, CodeLint.HTML,
                                           CodeLint.CSS, CodeLint.TEXT };
    private static final String[] TYPE_LABELS = { "自动识别", "JavaScript", "HTML", "CSS", "纯文本" };

    private EditText input;
    private TextView status, result;
    private LinearLayout hitBox;
    private String curPath;
    private int typeIdx = 0;
    private boolean wholeFiles = false;     // false=当前文件, true=全部文件
    private boolean ignoreCase = false;
    private String lastReport = "";
    private final Handler ui = new Handler();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        OpLog.add("打开了 代码搜索 / 语法检查");
        curPath = getIntent().getStringExtra(EXTRA_PATH);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.isDark() ? 0xFF0F1420 : 0xFFF5F7FA);
        int p = Util.dp(this, 12);

        TextView h = Util.tv(this, "🔍 贴代码 / 文本 · 搜寻 + 查错", 18, Util.TEXT);
        h.setPadding(p, Util.dp(this, 8), p, 0);
        root.addView(h);
        TextView tip = Util.tv(this,
                "把一段代码或文本贴进下面，点「🔍 搜寻」找它在哪些文件第几行；"
              + "点「🧪 查语法」按 JS / HTML / CSS 报哪行怎么错了。", 11, Util.SUB);
        tip.setPadding(p, Util.dp(this, 4), p, Util.dp(this, 6));
        root.addView(tip);

        input = new EditText(this);
        input.setHint("贴一段 JS / HTML / CSS 代码，或任意一段要找的文字…");
        input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        input.setTextColor(Util.TEXT);
        input.setGravity(Gravity.TOP);
        input.setSingleLine(false);
        input.setMinLines(6);
        input.setMaxLines(10);
        input.setBackgroundColor(Theme.isDark() ? 0xFF1B2230 : 0xFFFFFFFF);
        input.setPadding(p, p, p, p);
        String pre = getIntent().getStringExtra(EXTRA_TEXT);
        if (pre != null) input.setText(pre);
        root.addView(input, new LinearLayout.LayoutParams(-1, Util.dp(this, 160)));

        LinearLayout row0 = new LinearLayout(this);
        row0.setOrientation(LinearLayout.HORIZONTAL);
        final Button typeB = small("类型：自动识别");
        typeB.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            typeIdx = (typeIdx + 1) % TYPES.length;
            typeB.setText("类型：" + TYPE_LABELS[typeIdx]);
        }});
        row0.addView(typeB, new LinearLayout.LayoutParams(0, -2, 1));
        final Button scopeB = small(curPath == null ? "范围：全部文件" : "范围：当前文件");
        scopeB.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            wholeFiles = !wholeFiles;
            scopeB.setText("范围：" + (wholeFiles ? "全部文件" : "当前文件"));
        }});
        row0.addView(scopeB, new LinearLayout.LayoutParams(0, -2, 1));
        final Button caseB = small("区分大小写");
        caseB.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            ignoreCase = !ignoreCase;
            caseB.setText(ignoreCase ? "不区分大小写" : "区分大小写");
        }});
        row0.addView(caseB, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(row0, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        Button go = Util.btn(this, "🔍 搜寻");
        go.setTextSize(12);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { doSearch(); }});
        row1.addView(go, new LinearLayout.LayoutParams(0, -2, 1));
        Button lint = Util.btn(this, "🧪 查语法");
        lint.setTextSize(12);
        lint.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { doLint(); }});
        row1.addView(lint, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(row1, new LinearLayout.LayoutParams(-1, -2));

        status = Util.tv(this, "状态：等待输入。", 11, Util.ACCENT);
        status.setPadding(p, Util.dp(this, 6), p, Util.dp(this, 4));
        root.addView(status);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button cp = small("📋 复制报告");
        cp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { copyReport(); }});
        row2.addView(cp, new LinearLayout.LayoutParams(0, -2, 1));
        Button sv = small("💾 存成 TXT");
        sv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { saveReport(); }});
        row2.addView(sv, new LinearLayout.LayoutParams(0, -2, 1));
        Button cl = small("🧹 清空");
        cl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            lastReport = ""; result.setText(""); hitBox.removeAllViews(); status.setText("状态：已清空。");
        }});
        row2.addView(cl, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(row2, new LinearLayout.LayoutParams(-1, -2));

        result = Util.tv(this, "", 11, Util.TEXT);
        result.setTextIsSelectable(true);
        result.setPadding(p, Util.dp(this, 6), p, Util.dp(this, 4));
        root.addView(result);

        hitBox = new LinearLayout(this);
        hitBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(hitBox);

        TextView note = Util.tv(this, CodeLint.note() + "\n" + CodeSearch.note(), 10, Util.SUB);
        note.setPadding(p, Util.dp(this, 6), p, Util.dp(this, 8));
        root.addView(note);
        Button close = Util.ghost(this, "关闭");
        close.setTextSize(11);
        close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); }});
        root.addView(close, new LinearLayout.LayoutParams(-1, -2));

        ScrollView outer = new ScrollView(this);
        outer.addView(root);
        setContentView(outer);
    }

    private Button small(String s) {
        Button b = Util.ghost(this, s);
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 10));
        b.setMinHeight(Util.dp(this, 34));
        return b;
    }

    private void setStatus(String s) { status.setText("状态：" + s); }

    /* ------------------------------ 搜寻 ------------------------------ */

    private void doSearch() {
        final String q = input.getText().toString();
        if (q.trim().length() == 0) { setStatus("先贴一段代码或文字"); return; }
        setStatus("正在搜寻…（文件读取在后台）");
        final boolean ig = ignoreCase, all = wholeFiles;
        final String path = curPath;
        new Thread(new Runnable() { public void run() {
            final CodeSearch.Result r = new CodeSearch.Result();
            r.query = q; r.ignoreCase = ig;
            final String[] err = { null };
            try {
                if (!all && path != null && new File(path).exists()) {
                    File f = new File(path);
                    if (f.length() > CodeSearch.MAX_FILE_BYTES) {
                        r.skippedLarge++;
                    } else {
                        byte[] d = readFile(f);
                        if (!CodeSearch.isText(d)) r.skippedBinary++;
                        else {
                            r.filesScanned = 1;
                            List<CodeSearch.Hit> hs = CodeSearch.searchText(
                                    new String(d, "UTF-8"), q, ig);
                            for (CodeSearch.Hit h : hs) { h.file = f.getAbsolutePath(); r.hits.add(h); }
                            if (r.hits.size() >= CodeSearch.MAX_HITS) r.hitLimitHit = true;
                        }
                    }
                } else {
                    List<File> roots = new ArrayList<File>();
                    roots.add(android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS));
                    roots.add(getExternalFilesDir(null));
                    roots.add(getFilesDir());
                    CodeSearch.Result rr = CodeSearch.searchFiles(roots, q, ig);
                    r.hits.addAll(rr.hits);
                    r.filesScanned = rr.filesScanned; r.skippedLarge = rr.skippedLarge;
                    r.skippedBinary = rr.skippedBinary; r.skippedDeep = rr.skippedDeep;
                    r.fileLimitHit = rr.fileLimitHit; r.hitLimitHit = rr.hitLimitHit;
                }
            } catch (Throwable e) {
                r.hits.clear();
                err[0] = "搜寻失败：" + (e.getMessage() == null ? e.toString() : e.getMessage());
            }
            final String report = err[0] != null ? err[0] : r.text();
            ui.post(new Runnable() { public void run() {
                lastReport = report;
                result.setText(report);
                setStatus("搜寻完成 · 命中 " + r.hits.size() + " 处"
                        + (r.filesScanned > 0 ? " · 扫了 " + r.filesScanned + " 个文件" : ""));
                fillHits(r.hits, q);
                OpLog.add("代码搜索 命中 " + r.hits.size() + " 处");
            }});
        }}, "wwj-code-search").start();
    }

    private byte[] readFile(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        byte[] b = new byte[(int) f.length()];
        int off = 0, n;
        try { while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n; }
        finally { in.close(); }
        return b;
    }

    private void fillHits(List<CodeSearch.Hit> hits, final String q) {
        hitBox.removeAllViews();
        if (hits.isEmpty()) return;
        java.util.LinkedHashMap<String, Integer> seen = new java.util.LinkedHashMap<String, Integer>();
        for (CodeSearch.Hit h : hits) {
            if (seen.containsKey(h.file)) continue;
            seen.put(h.file, h.line);
            if (seen.size() > 12) break;
        }
        final String hl = firstLine(q);
        for (final java.util.Map.Entry<String, Integer> e : seen.entrySet()) {
            final File f = new File(e.getKey());
            Button b = small("📄 " + f.getName() + " · 第 " + e.getValue() + " 行（点开并标黄）");
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Intent i = new Intent(CodeSearchActivity.this, ViewerActivity.class);
                i.putExtra("path", f.getAbsolutePath());
                i.putExtra(EXTRA_HIGHLIGHT, hl);
                startActivity(i);
            }});
            hitBox.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private static String firstLine(String q) {
        String s = q.trim();
        int n = s.indexOf('\n');
        if (n >= 0) s = s.substring(0, n);
        s = s.trim();
        return s.length() > 60 ? s.substring(0, 60) : s;
    }

    /* ------------------------------ 查语法 ------------------------------ */

    private void doLint() {
        final String src = input.getText().toString();
        if (src.length() == 0) { setStatus("先贴一段代码"); return; }
        final String type = TYPES[typeIdx];
        CodeLint.Report r = CodeLint.check(src, type);
        lastReport = r.text();
        result.setText(lastReport);
        hitBox.removeAllViews();
        setStatus("语法检查完成 · " + r.issues.size() + " 处 · 类型 " + CodeLint.label(r.type)
                + "（" + r.detectedBy + "）");
        OpLog.add("代码语法检查 " + r.type + " " + r.issues.size() + " 处");
    }

    /* ------------------------------ 工具 ------------------------------ */

    private void copyReport() {
        if (lastReport.length() == 0) { setStatus("还没有报告"); return; }
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("代码搜索 / 语法报告", lastReport));
            setStatus("已复制报告 " + lastReport.length() + " 字");
        } catch (Throwable e) { setStatus("复制失败：" + e.getMessage()); }
    }

    private void saveReport() {
        if (lastReport.length() == 0) { setStatus("还没有报告"); return; }
        try {
            File dir = android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS);
            if (dir != null && !dir.exists() && !dir.mkdirs()) dir = null;
            if (dir == null) dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            File f = new File(dir, "代码搜索_语法报告_" + System.currentTimeMillis() + ".txt");
            java.io.FileOutputStream o = new java.io.FileOutputStream(f);
            try { o.write(lastReport.getBytes("UTF-8")); } finally { o.close(); }
            setStatus("已存 " + f.getAbsolutePath());
        } catch (Throwable e) { setStatus("保存失败：" + e.getMessage()); }
    }
}

