package com.wanweiju.browser;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.133：菜单「🐍 运行 Python」的页面。
 *
 * 能真跑的：PyLite 子集（离线、纯 Java），点 ▶ 就出输出，错带行号；
 * ⏗ 并行 3 份走 PyRunner 线程池，每份独立 Env，验证不串状态；
 * 🔍 查语法走 CodeLint.checkPython，逐条报「第几行 · 什么错」。
 * 0.136：接收 GitHub 爬虫送来的 .py 脚本（EXTRA_TEXT），查错走自包含 PyLint。
 * 0.134：**手机一个外部 App 都不装也照跑** —— 打开页面 / 打开 .py 就自动跑一次，
 * 顶部写明「本机已内置」。完整 CPython 转发降级成「可选增强」，不再是前置条件。
 *
 * 页面按 0.106 的规矩做：外层 ScrollView、所有文字固定 px（不吃系统超大字体），
 * 按钮横排可横滑，底部如实边界整段能滑到，不再「字太大挡住下面、往下滑不了」。
 */
public class PyCodeActivity extends Activity {

    public static final String EXTRA_PATH = "pyPath";
    /** 0.136：GitHub 爬虫把结果变成 .py 脚本直接送进来，零依赖跑。 */
    public static final String EXTRA_TEXT = "pyText";
    private static final int REQ_PICK = 7742;
    private static final String[] PY_APPS = {
        "org.qpython.qpy", "org.qpython.qpy3", "ru.iiec.pydroid3", "com.termux"
    };

    private EditText input;
    private TextView out, status;
    private volatile long seq = 0;

    private static final String DEMO_OK =
        "# PyLite 离线可跑的 Python 子集\n"
      + "def fib(n):\n"
      + "    a = 0\n"
      + "    b = 1\n"
      + "    for i in range(n):\n"
      + "        t = a + b\n"
      + "        a = b\n"
      + "        b = t\n"
      + "    return a\n"
      + "print('fib(10) =', fib(10))\n"
      + "print('列表', [3, 1, 2], '排序', sorted([3, 1, 2]))\n";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(this);
        OpLog.add("打开了 运行 Python");
        ScrollView outer = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.isDark() ? 0xFF0F1420 : 0xFFF5F7FA);
        int pad = Util.dp(this, 12);
        root.setPadding(pad, pad, pad, pad);
        outer.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.MATCH_PARENT));
        setContentView(outer);

        root.addView(px("🐍 运行 Python（离线子集 · 可并行）", 18, true));
        root.addView(px("✅ 本机已内置 PyLite，无需安装 QPython / Pydroid / Termux，断网也照跑。"
                + "打开页面就先跑一遍示例；写错报第几行；⏗ 并行 3 份不串状态；🔍 查语法报缩进 / 冒号 / 括号。", 12, false));

        input = new EditText(this);
        input.setHint("贴一段 Python，或点 📂 打开 .py 文件…");
        input.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        input.setTextColor(Theme.isDark() ? 0xFFE6EAF2 : 0xFF1B2230);
        input.setHintTextColor(0xFF8A93A6);
        input.setGravity(Gravity.TOP);
        input.setSingleLine(false);
        input.setMinLines(10);
        input.setMaxLines(16);
        input.setVerticalScrollBarEnabled(true);
        input.setMovementMethod(new ScrollingMovementMethod());
        input.setText(DEMO_OK);
        root.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Util.dp(this, 230)));

        // 按钮横排，可横滑
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(bar);
        root.addView(hs, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        addBtn(bar, "▶ 运行", new View.OnClickListener(){ public void onClick(View v){ runOne(); }});
        addBtn(bar, "⏗ 并行 3 份", new View.OnClickListener(){ public void onClick(View v){ runParallel(); }});
        addBtn(bar, "🧪 自检", new View.OnClickListener(){ public void onClick(View v){ selfTest(); }});
        addBtn(bar, "🔍 查语法", new View.OnClickListener(){ public void onClick(View v){ lint(); }});
        addBtn(bar, "📂 打开 .py", new View.OnClickListener(){ public void onClick(View v){ pick(); }});
        addBtn(bar, "💾 存成 TXT", new View.OnClickListener(){ public void onClick(View v){ saveTxt(); }});
        addBtn(bar, "📤 可选：外部 CPython", new View.OnClickListener(){ public void onClick(View v){ share(); }});
        addBtn(bar, "🧹 清空", new View.OnClickListener(){ public void onClick(View v){ out.setText(""); }});

        status = px("就绪", 12, false);
        status.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 4));
        root.addView(status);

        out = px("", 12, false);
        out.setBackgroundColor(Theme.isDark() ? 0xFF11182A : 0xFF0E1420);
        out.setTextColor(0xFFB8F5C8);
        out.setPadding(Util.dp(this, 10), Util.dp(this, 10), Util.dp(this, 10), Util.dp(this, 10));
        out.setMinHeight(Util.dp(this, 170));
        out.setMovementMethod(new ScrollingMovementMethod());
        root.addView(out, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        root.addView(px("【如实边界】" + PyLite.NOTE + "\n" + PyRunner.note()
                + "\n· 查语法是轻量词法 / 缩进检查，不是 pylint / CPython 编译器；没报错不等于能跑。"
                + "\n· **不装任何外部 App 也能跑**：本机 PyLite 零依赖；外部转发只是可选增强，不代跑、不读回它的输出。",
                12, false));

        String path = getIntent().getStringExtra(EXTRA_PATH);
        if (path != null) loadFile(new File(path));
        String extraText = getIntent().getStringExtra(EXTRA_TEXT);
        if (extraText != null && extraText.length() > 0) input.setText(extraText);
        // 0.134：不点任何按钮就先出结果，证明「没装外部也能跑」
        autoRun();
    }

    /** 打开即跑一次（同步、毫秒级），不让页面看着像「没作用 / 点不动」。 */
    private void autoRun() {
        final String src = input.getText().toString();
        if (src.length() > 32768) {          // 大 .py 不卡界面：后台本机跑
            status.setText("文件较大，本机后台运行中…（无需安装任何 App）");
            final long my = ++seq;
            new Thread(new Runnable(){ public void run(){
                final PyLite.Result r = PyRunner.runOne(src);
                runOnUiThread(new Runnable(){ public void run(){
                    if (my != seq) return;
                    out.setText(r.text());
                    status.setText(r.err.length()>0 ? "本机已运行（有错，见下方行号）· 无需外部 App"
                                                    : "✅ 本机内置已运行 · 没装任何外部 App 也照跑");
                }});
            }}).start();
            return;
        }
        PyLite.Result r = PyRunner.runOne(src);
        out.setText(r.text());
        status.setText(r.err.length() > 0
                ? "本机已运行（有错，见下方行号）· 无需安装任何 App"
                : "✅ 本机内置 PyLite 已运行 · 没装任何外部 App 也照跑");
    }

    private TextView px(String s, int dpSize, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, dpSize));
        t.setTextColor(Theme.isDark() ? 0xFFE6EAF2 : 0xFF1B2230);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private void addBtn(LinearLayout bar, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        b.setAllCaps(false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 0, Util.dp(this, 6), 0);
        bar.addView(b, p);
    }

    /* ---------------- 运行 ---------------- */

    private void runOne() {
        final String src = input.getText().toString();
        final long my = ++seq;
        status.setText("运行中…");
        new Thread(new Runnable(){ public void run(){
            final PyLite.Result r = PyRunner.runOne(src);
            runOnUiThread(new Runnable(){ public void run(){
                if (my != seq) return;
                status.setText(r.err.length()>0 ? "运行出错（见下方行号）" : "运行完成");
                out.setText(r.text());
            }});
        }}).start();
    }

    private void runParallel() {
        final String src = input.getText().toString();
        final long my = ++seq;
        status.setText("并行跑 3 份中…（线程池 " + PyRunner.MAX_PARALLEL + "）");
        new Thread(new Runnable(){ public void run(){
            final List<PyLite.Result> rs = PyRunner.sameCode(src, 3);
            final StringBuilder b = new StringBuilder();
            boolean same = true;
            for (int i=0;i<rs.size();i++) {
                PyLite.Result r = rs.get(i);
                b.append("── 第 ").append(i+1).append(" 份 ──\n").append(r.text()).append('\n');
                if (i>0 && !rs.get(0).out.equals(r.out)) same = false;
            }
            b.append(same ? "✔ 3 份输出逐字一致，Env 没串状态"
                          : "✗ 3 份输出不一致（不该发生，请把代码发作者）");
            final boolean ok = same;
            runOnUiThread(new Runnable(){ public void run(){
                if (my != seq) return;
                status.setText(ok ? "并行完成 · 3 份互不串状态" : "并行完成 · 输出不一致");
                out.setText(b.toString());
            }});
        }}).start();
    }

    private void selfTest() {
        final long my = ++seq;
        status.setText("自检中…");
        new Thread(new Runnable(){ public void run(){
            List<String> cases = new ArrayList<String>();
            cases.add("print('A', 1+2*3)");
            cases.add("s = 0\nfor i in range(1, 5):\n    s += i\nprint('B', s)");
            cases.add("def f(n):\n    if n <= 1:\n        return 1\n    return n * f(n-1)\nprint('C', f(6))");
            final List<PyLite.Result> rs = PyRunner.runParallel(cases);
            final StringBuilder b = new StringBuilder("【三份不同代码并行】\n");
            boolean ok = true;
            String[] want = {"A 7\n", "B 10\n", "C 720\n"};
            for (int i=0;i<rs.size();i++) {
                PyLite.Result r = rs.get(i);
                b.append("── ").append(i+1).append(" ──\n").append(r.text()).append('\n');
                if (!want[i].equals(r.out) || r.err.length()>0) ok = false;
            }
            b.append(ok ? "✔ 自检通过：三份并行各自输出正确、互不串状态"
                        : "✗ 自检未通过，请把这段发作者");
            final boolean pass = ok;
            runOnUiThread(new Runnable(){ public void run(){
                if (my != seq) return;
                status.setText(pass ? "自检通过" : "自检未通过");
                out.setText(b.toString());
            }});
        }}).start();
    }

    private void lint() {
        // 0.136：以用户修过 bug 的源码为基线，CodeLint 里没有 PY 分支；
        // Python 查错改走自包含的 PyLint，不碰用户改过的类。
        PyLint.Report r = PyLint.check(input.getText().toString());
        status.setText("语法检查：" + (r.issues.isEmpty() ? "没发现硬错" : r.issues.size() + " 处"));
        out.setText(r.text());
    }

    /* ---------------- 文件 / 转发 ---------------- */

    private void pick() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "选一个 .py / .txt"), REQ_PICK);
        } catch (Throwable e) { Util.toast(this, "打不开文件选择器：" + e.getMessage()); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                java.io.InputStream in = getContentResolver().openInputStream(data.getData());
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384]; int k;
                while ((k = in.read(buf)) > 0) o.write(buf, 0, k);
                in.close();
                input.setText(new String(o.toByteArray(), "UTF-8"));
                status.setText("已载入，点 ▶ 运行");
            } catch (Throwable e) { Util.toast(this, "读取失败：" + e.getMessage()); }
        }
    }

    private void loadFile(File f) {
        try {
            byte[] b = Util.all(f, 2 * 1024 * 1024);
            input.setText(new String(b, "UTF-8"));
            status.setText("已载入 " + f.getName());
        } catch (Throwable e) { Util.toast(this, "读取失败：" + e.getMessage()); }
    }

    private File writePrivate(String name, String body) throws Exception {
        File d = new File(getFilesDir(), "shared");
        if (!d.exists()) d.mkdirs();
        File f = new File(d, name);
        f.setWritable(true, false);
        FileOutputStream o = new FileOutputStream(f);
        o.write(body.getBytes("UTF-8")); o.flush(); o.close();
        f.setReadOnly();     // 配合 0.127 的「禁止第三方修改」只读保证
        return f;
    }

    private Uri uriFor(File f) {
        return Uri.parse("content://com.wanweiju.browser.files/shared/" + f.getName());
    }

    private void saveTxt() {
        try {
            File f = writePrivate("python_output.txt", out.getText().toString());
            Util.toast(this, "已存：" + f.getAbsolutePath());
            status.setText("输出已存 TXT（" + f.length() + " B）");
        } catch (Throwable e) { Util.toast(this, "存盘失败：" + e.getMessage()); }
    }

    private void share() {
        try {
            File f = writePrivate("wanwei_script.py", input.getText().toString());
            Uri u = uriFor(f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/x-python");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.putExtra(Intent.EXTRA_SUBJECT, "wanwei_script.py");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { i.setClipData(ClipData.newRawUri("PY", u)); } catch (Throwable ignore) {}
            try {
                for (ResolveInfo ri : getPackageManager()
                        .queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY))
                    grantUriPermission(ri.activityInfo.packageName, u,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignore) {}
            String installed = installedNote();
            status.setText(installed);
            startActivity(Intent.createChooser(i, "交给外部 Python"));
            OpLog.add("转发 .py 给外部 Python " + f.length() + " B");
        } catch (Throwable e) {
            Util.toast(this, "转发失败：" + e.getMessage());
        }
    }

    private String installedNote() {
        List<String> found = new ArrayList<String>();
        PackageManager pm = getPackageManager();
        for (PackageInfo pi : pm.getInstalledPackages(0))
            for (String p : PY_APPS)
                if (p.equals(pi.packageName)) { found.add(p); break; }
        if (found.isEmpty())
            return "没检测到外部 CPython App —— **不影响本机运行**，PyLite 已在上面跑出结果；"
                 + "外部转发只是可选增强（想用 import / numpy 才需要装）。";
        return "已检测到：" + found.toString() + "（可选增强；不装也不影响本机 PyLite 运行）";
    }
}
