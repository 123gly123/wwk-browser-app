package com.wanweiju.browser;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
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
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.141：菜单「🕷 GitHub 爬虫」页面。
 *
 * **全链路不调官方 API（api.github.com 一次都不请求）**：
 * `用户:仓库` / `用户/仓库` / 仓库主页 URL → 仓库主页 HTML + codeload 整包 ZIP + raw 兜底，
 * 逐文件真爬完整代码；用户名 → `github.com/用户?tab=repositories` 网页；
 * 搜索词 → `github.com/search?q=...&type=repositories` 网页（从 embeddedData 抽条目）；
 * https 直链 → 原样正文。结果逐条列、能存 TXT、能复制、
 * **能一键变成 Python 脚本交给本机零依赖 PyLite 跑**。
 *
 * UI 0.141 改版（对齐全工程 Theme/Util 语汇，不再各写各的）：
 *   · 卡片分区 —— 输入 / 操作 / 参数 / 状态 / 输出，每块一张卡，卡间 10dp；
 *   · 语义色 —— 成功/警告/失败改用 Util.OK / WARN / ERR，深浅色主题自动跟随；
 *   · 间距刻度 —— 全部走 Util.dp + Util.SP_* 刻度，不再散落 12/8 魔数；
 *   · 参数行 —— 上限 / 模式 / 过滤从「一排长得一样的按钮」变成「标签 + 右侧值胶囊」；
 *   · 进度条 —— 有总量时显示确定进度，不再只有一行会跳的字符串；
 *   · 防重复点击 —— 抓取期间主按钮置灰，避免连点起多个线程互相打脸；
 *   · 大正文查找 —— 几 MB 正文里按关键词定位到具体行号，比人肉翻屏靠谱。
 *
 * 页面沿用统一 UI 口径：外层 ScrollView、全部文字固定 px（不吃系统超大字体）、
 * 按钮横排可横滑、如实边界整段能滑到，不会「字太大挡住下面、往下滑不了」。
 */
public class GitHubSpiderActivity extends Activity {

    private EditText input, tokenEdit, findEdit;
    private TextView out, status, outMeta;
    private ProgressBar bar;
    private Button btnStart, btnLimit, btnMode, btnFilter;

    private int modeIdx = 0;                 // 0 自动 1 仓库详情 2 用户 3 搜索 4 直链 5 完整代码 6 仓库信息
    private static final String[] MODE_LABELS = {"自动识别","仓库详情","用户","搜索","直链","完整代码","仓库信息"};
    /**
     * 0.140 修复：模式下标 → 真实 mode 的映射表。
     * 旧写法 `modeIdx==5 ? MODE_REPO_PAGE : modeIdx-1` 在 modeIdx==6（仓库信息）时算出 mode=5，
     * 而 GitHubSpider 只定义了 0..4，5 是未定义值 —— 会掉进 apiUrl 的 default 分支，
     * 把用户输入原样当 URL 去 GET，等于「仓库信息」这个模式根本没用。
     */
    private static final int[] MODE_MAP = {
        -1,                          // 0 自动识别（运行时 classify）
        GitHubSpider.MODE_REPO,      // 1 仓库详情
        GitHubSpider.MODE_USER,      // 2 用户
        GitHubSpider.MODE_SEARCH,    // 3 搜索
        GitHubSpider.MODE_URL,       // 4 直链
        GitHubSpider.MODE_REPO_PAGE, // 5 完整代码
        GitHubSpider.MODE_REPO       // 6 仓库信息（走仓库详情，拿主页 embeddedData）
    };
    /** 0.140 新增：抓取过滤开关（跳过 node_modules/dist 等噪音目录） */
    private boolean filterOn = true;
    /** 0.140 新增：正文显示上限，避免几 MB 文本一次性塞进 TextView 卡死 UI 线程 */
    private static final int DISPLAY_CAP = 200 * 1024;
    private int limIdx = 1;                  // 默认「大」档，尽量爬全
    private GitHubSpider.Result last;
    private RepoClone.Result lastClone;
    private RepoCrawl.Result lastCrawl;
    private volatile long seq = 0;
    /** 0.141：最近一次抓取的完整正文（可能是几 MB），查找/切视图都不必重跑 */
    private String fullOut = "";
    private boolean running = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(this);
        OpLog.add("打开了 GitHub 爬虫");

        ScrollView outer = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);
        int pad = Util.dp(this, 14);
        root.setPadding(pad, pad, pad, pad);
        outer.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.MATCH_PARENT));
        setContentView(outer);

        root.addView(headerCard());
        root.addView(inputCard());
        root.addView(toolbarCard());
        root.addView(settingsCard());
        root.addView(statusCard());
        root.addView(outputCard());
        root.addView(footerCard());
    }

    /* ================= 卡片骨架 ================= */

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 14)));
        int p = Util.dp(this, 14);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Util.dp(this, 10);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView px(String s, int dp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, dp));
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.35f);
        return t;
    }

    /** 小标题：分组用，不折叠 */
    private TextView label(String s) {
        TextView t = px(s, 12, true, Util.SUB);
        t.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 4));
        return t;
    }

    /** 轻量胶囊按钮（次操作、参数值） */
    private Button chip(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        b.setTextColor(Util.ACCENT);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setBackgroundDrawable(Util.box(Util.mix(Util.CARD, Util.ACCENT, 0.08f),
                Util.ACCENT, Util.dp(this, 20)));
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinimumWidth(0);
        int px = Util.dp(this, 12), py = Util.dp(this, 7);
        b.setPadding(px, py, px, py);
        b.setSingleLine(true);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Util.dp(this, 8);
        b.setLayoutParams(lp);
        return b;
    }

    /** 主操作按钮：实心 ACCENT，抓取期间置灰 */
    private Button solid(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
        b.setTextColor(0xFFFFFFFF);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setBackgroundDrawable(Util.box(Util.ACCENT, Util.ACCENT, Util.dp(this, 12)));
        int px = Util.dp(this, 16), py = Util.dp(this, 10);
        b.setPadding(px, py, px, py);
        b.setSingleLine(true);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Util.dp(this, 8);
        b.setLayoutParams(lp);
        return b;
    }

    private HorizontalScrollView scrollBar(LinearLayout bar) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(bar);
        return hs;
    }

    private LinearLayout hbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        return bar;
    }

    /* ================= 各分区 ================= */

    private View headerCard() {
        LinearLayout c = card();
        c.addView(px("🕷 GitHub 爬虫", 19, true, Util.TEXT));
        TextView sub = px("仓库 / 用户 / 搜索 / 直链 —— 全链路不调官方 API", 12, false, Util.SUB);
        sub.setPadding(0, Util.dp(this, 4), 0, 0);
        c.addView(sub);
        LinearLayout tags = hbar();
        tags.setPadding(0, Util.dp(this, 10), 0, 0);
        tags.addView(pill("主页 embeddedData", Util.ACCENT));
        tags.addView(pill("codeload 整包", Util.OK));
        tags.addView(pill("raw 兜底", Util.WARN));
        tags.addView(pill("无 60 次/时", Util.OK));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(tags);
        c.addView(hs, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return c;
    }

    private TextView pill(String s, int color) {
        TextView t = px(s, 11, true, color);
        t.setBackgroundDrawable(Util.box(Util.mix(Util.CARD, color, 0.10f), color, Util.dp(this, 8)));
        int px = Util.dp(this, 8), py = Util.dp(this, 3);
        t.setPadding(px, py, px, py);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Util.dp(this, 6);
        t.setLayoutParams(lp);
        return t;
    }

    private View inputCard() {
        LinearLayout c = card();
        c.addView(label("仓库地址（一行一个，多行 = 连续爬）"));
        input = new EditText(this);
        input.setHint("123gly123:wwk-browser-app  或  https://github.com/jingyaogong/minimind");
        input.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        input.setTextColor(Util.TEXT);
        input.setHintTextColor(Util.SUB);
        input.setBackgroundDrawable(Util.box(Util.mix(Util.CARD, Util.BG, 0.7f), Util.LINE, Util.dp(this, 10)));
        int ip = Util.dp(this, 10);
        input.setPadding(ip, ip, ip, ip);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setMaxLines(6);
        input.setGravity(Gravity.TOP);
        c.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout tokenRow = hbar();
        tokenRow.setPadding(0, Util.dp(this, 8), 0, 0);
        tokenEdit = new EditText(this);
        tokenEdit.setHint("可选 token（只进本次请求头，不落盘 / 不打印 / 不上传）");
        tokenEdit.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        tokenEdit.setTextColor(Util.TEXT);
        tokenEdit.setHintTextColor(Util.SUB);
        tokenEdit.setBackgroundDrawable(Util.box(Util.mix(Util.CARD, Util.BG, 0.7f), Util.LINE, Util.dp(this, 10)));
        tokenEdit.setPadding(ip, ip, ip, ip);
        tokenEdit.setSingleLine(true);
        tokenEdit.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        tokenRow.addView(tokenEdit, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tokenRow.addView(chip("👁 显示", new View.OnClickListener() {
            public void onClick(View v) {
                boolean show = "👁 显示".contentEquals(((Button) v).getText());
                Util.showToken(tokenEdit, show);
                ((Button) v).setText(show ? "🙈 隐藏" : "👁 显示");
            }
        }));
        c.addView(tokenRow);
        return c;
    }

    private View toolbarCard() {
        LinearLayout c = card();
        c.addView(label("操作"));
        LinearLayout bar = hbar();
        btnStart = solid("🕷 开始抓取", new View.OnClickListener() {
            public void onClick(View v) { crawl(); }
        });
        bar.addView(btnStart);
        bar.addView(chip("📦 爬完整代码", new View.OnClickListener() {
            public void onClick(View v) { crawlFull(); }
        }));
        bar.addView(chip("📚 多仓库连续（通知）", new View.OnClickListener() {
            public void onClick(View v) { startQueue(); }
        }));
        c.addView(scrollBar(bar), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return c;
    }

    private View settingsCard() {
        LinearLayout c = card();
        c.addView(label("参数"));

        btnLimit = settingRow(c, "上限", "⚠ " + RepoClone.PRESETS[limIdx].label,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        limIdx = (limIdx + 1) % RepoClone.PRESETS.length;
                        btnLimit.setText("⚠ " + RepoClone.PRESETS[limIdx].label);
                    }
                });
        btnMode = settingRow(c, "模式", "🔀 " + MODE_LABELS[modeIdx],
                new View.OnClickListener() {
                    public void onClick(View v) {
                        modeIdx = (modeIdx + 1) % MODE_LABELS.length;
                        btnMode.setText("🔀 " + MODE_LABELS[modeIdx]);
                    }
                });
        btnFilter = settingRow(c, "过滤噪音目录", "🧲 " + (filterOn ? "开" : "关"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        filterOn = !filterOn;
                        btnFilter.setText("🧲 " + (filterOn ? "开" : "关"));
                        Util.toast(GitHubSpiderActivity.this, filterOn
                                ? "已开：跳过 node_modules / dist / .git 等依赖与产物目录"
                                : "已关：连依赖与产物目录一起爬（更慢、更大）");
                    }
                });
        c.addView(px("· 上限决定文件数与总量；过滤开着能少爬一大半依赖产物，并如实标注「略过 N 个」。",
                11, false, Util.SUB));
        return c;
    }

    /** 一行「标签 + 右侧值胶囊」，返回胶囊本身以便改文案 */
    private Button settingRow(LinearLayout card, String name, String value, View.OnClickListener l) {
        LinearLayout row = hbar();
        row.addView(px(name, 13, false, Util.TEXT), new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button b = chip(value, l);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Util.dp(this, 6);
        card.addView(row, lp);
        return b;
    }

    private View statusCard() {
        LinearLayout c = card();
        status = px("就绪 · 不填 token 也能用（未认证 60 次/小时）", 12, true, Util.SUB);
        c.addView(status);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Util.dp(this, 4));
        blp.topMargin = Util.dp(this, 8);
        c.addView(bar, blp);
        return c;
    }

    private View outputCard() {
        LinearLayout c = card();
        LinearLayout head = hbar();
        head.addView(px("输出", 15, true, Util.TEXT), new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        outMeta = px("空", 11, false, Util.SUB);
        head.addView(outMeta);
        c.addView(head);

        LinearLayout findRow = hbar();
        findRow.setPadding(0, Util.dp(this, 8), 0, 0);
        findEdit = new EditText(this);
        findEdit.setHint("在结果里查找关键词（看行号）");
        findEdit.setTextSize(TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
        findEdit.setTextColor(Util.TEXT);
        findEdit.setHintTextColor(Util.SUB);
        findEdit.setBackgroundDrawable(Util.box(Util.mix(Util.CARD, Util.BG, 0.7f), Util.LINE, Util.dp(this, 10)));
        findEdit.setPadding(ip(), ip(), ip(), ip());
        findEdit.setSingleLine(true);
        findRow.addView(findEdit, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        findRow.addView(chip("🔎 查找", new View.OnClickListener() {
            public void onClick(View v) { doFind(); }
        }));
        c.addView(findRow);

        LinearLayout tools = hbar();
        tools.addView(chip("💾 存成 TXT", new View.OnClickListener() { public void onClick(View v) { saveTxt(); } }));
        tools.addView(chip("📋 复制", new View.OnClickListener() { public void onClick(View v) { copyOut(); } }));
        tools.addView(chip("🐍 交给内置 Py", new View.OnClickListener() { public void onClick(View v) { toPy(); } }));
        tools.addView(chip("🌐 浏览器打开", new View.OnClickListener() { public void onClick(View v) { openUrl(); } }));
        tools.addView(chip("⚠ 仅问题清单", new View.OnClickListener() { public void onClick(View v) { showIssues(); } }));
        tools.addView(chip("↩ 返回正文", new View.OnClickListener() { public void onClick(View v) { renderOut(fullOut); } }));
        tools.addView(chip("🧹 清空", new View.OnClickListener() {
            public void onClick(View v) { fullOut = ""; out.setText(""); outMeta.setText("空"); findEdit.setText(""); }
        }));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(tools);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Util.dp(this, 8);
        c.addView(hs, tlp);

        out = px("", 12, false, Util.TEXT);
        out.setBackgroundDrawable(Util.box(Util.mix(Util.CARD, Util.BG, 0.85f), Util.LINE, Util.dp(this, 10)));
        out.setTextColor(Util.TEXT);
        int op = Util.dp(this, 10);
        out.setPadding(op, op, op, op);
        out.setMinHeight(Util.dp(this, 180));
        out.setTextIsSelectable(true);
        out.setMovementMethod(new ScrollingMovementMethod());
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        olp.topMargin = Util.dp(this, 10);
        c.addView(out, olp);
        return c;
    }

    private int ip() { return Util.dp(this, 10); }

    private View footerCard() {
        LinearLayout c = card();
        c.addView(label("口径与边界"));
        c.addView(px("【完整代码口径】" + RepoCrawl.note(), 11, false, Util.SUB));
        c.addView(px("【连续爬取 / 通知】" + RepoQueueService.note(), 11, false, Util.SUB));
        c.addView(px("【如实边界】" + GitHubSpider.note(), 11, false, Util.SUB));
        c.addView(px("· 抓到的结果可一键变成 Python 脚本，交给本机 PyLite 零依赖运行（不装任何外部 App 也照跑）；"
                + "App 不代跑外部解释器、不回读它的输出。", 11, false, Util.SUB));
        c.addView(px("· 只存作者主动点「存成 TXT」的那一份，写进 files/shared 并置只读；"
                + "token 用完即弃，不进日志、不进备份、不进导出。", 11, false, Util.SUB));
        return c;
    }

    /* ================= 抓取 ================= */

    private void crawl() {
        if (running) { Util.toast(this, "正在抓取，等这一次结束再点"); return; }
        final String in = input.getText().toString().trim();
        if (in.length() == 0) {
            Util.toast(this, "先填一个仓库 / 用户 / 搜索词 / 直链");
            return;
        }
        final String tk = tokenEdit.getText().toString();
        final long my = ++seq;
        // 0.140 修复：用 MODE_MAP 查表，不再用 modeIdx-1 硬算（modeIdx==6 会算出未定义的 5）
        final int mode = modeIdx == 0 ? GitHubSpider.classify(in) : MODE_MAP[modeIdx];
        final RepoClone.Progress pgb = new RepoClone.Progress() {
            public void on(final int done, final int total, final String path) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (my != seq) return;
                        status.setText("逐文件下载 " + done + "/" + total + " · " + path);
                        status.setTextColor(Util.ACCENT);
                        if (total > 0) {
                            bar.setVisibility(View.VISIBLE);
                            bar.setProgress(Math.min(100, done * 100 / total));
                        }
                    }
                });
            }
        };
        final RepoClone.Limits lim = RepoClone.PRESETS[limIdx];
        final RepoCrawl.Filter filter = filterOn
                ? new RepoCrawl.Filter() : new RepoCrawl.Filter().keepNoiseDirs();

        running = true;
        btnStart.setEnabled(false);
        btnStart.setAlpha(0.45f);
        bar.setVisibility(View.GONE);
        status.setTextColor(Util.ACCENT);
        status.setText("抓取中… " + GitHubSpider.modeLabel(mode) + " · 结果如实回报，抓不到不编造");

        new Thread(new Runnable() {
            public void run() {
                final GitHubSpider.Result r = GitHubSpider.fetchWithEndpoints(in, tk, mode, 10000,
                        GitHubSpider.API, GitHubSpider.RAW, lim, filter, pgb);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (my != seq) return;
                        running = false;
                        btnStart.setEnabled(true);
                        btnStart.setAlpha(1f);
                        bar.setVisibility(View.GONE);
                        last = r; lastClone = r.clone; lastCrawl = r.crawl;
                        // 0.140 修复：几 MB 正文一次性 setText 会阻塞 UI 线程（ANR）。
                        // 现在只显示前 DISPLAY_CAP 字节，并明确告知已截断、完整内容在「存成 TXT」里。
                        fullOut = r.text();
                        renderOut(fullOut);
                        if (lastCrawl != null) {
                            if (lastCrawl.complete()) {
                                status.setTextColor(Util.OK);
                                status.setText("✅ 完整代码 " + lastCrawl.okCount + " 个文件 · 0 漏 0 失败 · ★"
                                        + lastCrawl.info.stars);
                            } else {
                                status.setTextColor(Util.WARN);
                                status.setText("· " + lastCrawl.completeness());
                            }
                        } else if (lastClone != null) {
                            if (lastClone.complete()) {
                                status.setTextColor(Util.OK);
                                status.setText("✅ 完整代码 " + lastClone.okCount + " 个文件 · 0 漏 0 失败");
                            } else {
                                status.setTextColor(Util.WARN);
                                status.setText("· 已逐文件爬，但有跳过/失败（见清单）· " + lastClone.completeness());
                            }
                        } else if (r.ok()) {
                            status.setTextColor(Util.OK);
                            status.setText("✅ 抓到 " + r.rows.size() + " 条 · HTTP " + r.code);
                        } else {
                            status.setTextColor(Util.ERR);
                            status.setText("✗ 没抓到 · " + (r.code > 0
                                    ? HttpStatus.shortLabel(r.code) : "请求没发出去"));
                        }
                    }
                });
            }
        }).start();
    }

    /** 把完整正文按显示上限渲染到输出区；空内容如实说「空」 */
    private void renderOut(String s) {
        if (s == null) s = "";
        if (s.length() > DISPLAY_CAP) {
            out.setText(s.substring(0, DISPLAY_CAP)
                    + "\n\n…（正文过长，界面只显示前 " + DISPLAY_CAP / 1024 + " KB；"
                    + "完整 " + s.length() + " 字符请点「💾 存成 TXT」或「📋 复制」）");
        } else {
            out.setText(s.length() == 0 ? "（暂无内容）" : s);
        }
        outMeta.setText(s.length() == 0 ? "空" : s.length() + " 字符 · " + Util.size(s.getBytes().length));
    }

    /** 0.141：大正文里按关键词定位行号 —— 4 MB 文本靠人肉翻屏找一段几乎不可能 */
    private void doFind() {
        if (fullOut == null || fullOut.length() == 0) {
            Util.toast(this, "先抓一次再查找");
            return;
        }
        String q = findEdit.getText().toString().trim();
        if (q.length() == 0) {
            Util.toast(this, "先填要查找的关键词");
            return;
        }
        String low = fullOut.toLowerCase(java.util.Locale.US);
        String ql = q.toLowerCase(java.util.Locale.US);
        int idx = 0, hits = 0;
        List<Integer> lines = new ArrayList<Integer>();
        while ((idx = low.indexOf(ql, idx)) >= 0) {
            hits++;
            if (lines.size() < 200) {
                lines.add(countLines(fullOut, idx));
            }
            idx += Math.max(1, ql.length());
        }
        StringBuilder b = new StringBuilder();
        b.append("🔎 查找「").append(q).append("」 · 共 ").append(hits).append(" 处");
        if (lines.size() >= 200) b.append("（只列前 200 行的行号）");
        b.append("\n\n");
        if (hits == 0) {
            b.append("没有匹配。换关键词，或先点「↩ 返回正文」把完整内容交给「存成 TXT」再在电脑上搜。");
        } else {
            String[] all = fullOut.split("\n", -1);
            for (int i = 0; i < lines.size(); i++) {
                int ln = lines.get(i);
                String text = ln >= 1 && ln <= all.length ? all[ln - 1] : "";
                if (text.length() > 160) text = text.substring(0, 160) + "…";
                b.append("第 ").append(ln).append(" 行： ").append(text).append('\n');
            }
        }
        out.setText(b.toString());
        outMeta.setText(hits + " 处匹配");
        status.setTextColor(Util.ACCENT);
        status.setText("查找完成 · 点「↩ 返回正文」回到完整内容");
    }

    /** 第 n 个字符所在的行号（1 起） */
    private static int countLines(String s, int pos) {
        int n = 1;
        int end = Math.min(pos, s.length());
        for (int i = 0; i < end; i++) {
            if (s.charAt(i) == '\n') n++;
        }
        return n;
    }

    private String currentFull() {
        if (lastCrawl != null && lastCrawl.txt != null && lastCrawl.txt.length() > 0) return lastCrawl.txt;
        if (last != null) return last.text();
        return "";
    }

    /** 0.141：只列跳过 / 失败的文件 —— 逐条带原因，不必在大正文里找 */
    private void showIssues() {
        if (lastCrawl == null) {
            Util.toast(this, last == null ? "先抓一次" : "这一档结果没有逐文件清单");
            return;
        }
        StringBuilder b = new StringBuilder();
        b.append("⚠ 问题清单 · ").append(lastCrawl.info.owner).append('/').append(lastCrawl.info.repo).append('\n');
        b.append(lastCrawl.completeness()).append("\n\n");
        int shown = 0;
        for (int i = 0; i < lastCrawl.rows.size(); i++) {
            RepoCrawl.FileRow f = lastCrawl.rows.get(i);
            if (f.ok()) continue;
            shown++;
            b.append("第 ").append(i + 1).append(" 条 · ").append(f.path).append('\n');
            b.append("  状态：").append(f.status);
            if (f.reason != null && f.reason.length() > 0) b.append(" · ").append(f.reason);
            b.append('\n');
        }
        if (shown == 0) b.append("没有跳过、没有失败 —— 这一档 0 漏 0 失败。\n");
        b.append("\n统计：源码 ").append(lastCrawl.okCount).append(" · 跳过 ").append(lastCrawl.skipCount)
                .append(" · 失败 ").append(lastCrawl.errCount).append(" · 二进制 ").append(lastCrawl.binaryCount)
                .append(" · 过滤略过 ").append(lastCrawl.noiseCount);
        out.setText(b.toString());
        outMeta.setText(shown + " 个问题");
        status.setTextColor(shown == 0 ? Util.OK : Util.WARN);
        status.setText(shown == 0 ? "0 漏 0 失败" : "有 " + shown + " 条跳过/失败，原因已逐条写出");
    }

    /** 0.137：多行地址 → 前台服务连续爬，逐仓库通知 + 结束汇总。 */
    private void startQueue() {
        String all = input.getText().toString().trim();
        if (all.length() == 0) {
            Util.toast(this, "一行一个仓库地址，填好再点");
            return;
        }
        // Android 13+ 通知权限：只申请这一项，不索要与爬取无关的权限
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            boolean granted = false;
            try {
                java.lang.reflect.Method m = getClass().getMethod("checkSelfPermission", String.class);
                granted = ((Integer) m.invoke(this, "android.permission.POST_NOTIFICATIONS")) == 0;
            } catch (Throwable ignore) {}
            if (!granted) {
                try {
                    java.lang.reflect.Method m = getClass().getMethod("requestPermissions", String[].class, int.class);
                    m.invoke(this, new String[]{"android.permission.POST_NOTIFICATIONS"}, 7302);
                } catch (Throwable ignore) {}
                Util.toast(this, "先允许通知，再点一次「多仓库连续」");
                return;
            }
        }
        NoticePerm.ensure(this);
        Intent i = new Intent(this, RepoQueueService.class);
        i.putExtra(RepoQueueService.EXTRA_URLS, all);
        i.putExtra(RepoQueueService.EXTRA_LIMIT, limIdx);
        i.putExtra(RepoQueueService.EXTRA_TOKEN, tokenEdit.getText().toString());
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                // 反射调 startForegroundService：本发版 android.jar 较旧，编译期无该方法
                java.lang.reflect.Method m = getClass().getMethod("startForegroundService", Intent.class);
                m.invoke(this, i);
            } else startService(i);
            status.setTextColor(Util.ACCENT);
            status.setText("已排入连续爬取队列 · 进度与完成会发通知 · " + RepoQueueService.note());
            Util.toast(this, "已开始，通知会告诉作者每个仓库的结果");
        } catch (Throwable e) {
            try {
                startService(i);
                status.setTextColor(Util.ACCENT);
                status.setText("已用兼容方式启动连续爬取");
            } catch (Throwable e2) {
                status.setTextColor(Util.ERR);
                status.setText("启动失败：" + e2.getMessage());
                Util.toast(this, "启动失败：" + e2.getMessage());
            }
        }
    }

    /** 不加 @Override：本发版 android.jar 较旧无该方法，真机框架运行时按动态分派照样命中。 */
    public void onRequestPermissionsResult(int req, String[] perms, int[] grants) {
        NoticePerm.onResult(this, req, grants);
        if (req == 7302 && grants != null && grants.length > 0 && grants[0] == 0) {
            Util.toast(this, "通知已允许，再点一次「多仓库连续」即可");
        }
    }

    /** 0.137：不管输入是 URL 还是 owner/repo，强制按完整代码逐文件爬。 */
    private void crawlFull() {
        String in = input.getText().toString().trim();
        if (in.length() == 0) {
            Util.toast(this, "先填仓库地址或 owner/repo");
            return;
        }
        if (!RepoClone.parse(in).valid()) {
            // 0.139：用户:仓库 / 用户/仓库 / 主页 URL 都能解析；仍不行就如实报错
            Util.toast(this, "没认出仓库地址，填 用户:仓库（如 123gly123:wwk-browser-app）或主页 URL");
            return;
        }
        modeIdx = 5;
        if (btnMode != null) btnMode.setText("🔀 " + MODE_LABELS[modeIdx]);
        crawl();
    }

    private void saveTxt() {
        if (last == null) {
            Util.toast(this, "先抓一次再存");
            return;
        }
        try {
            File d = new File(getFilesDir(), "shared");
            if (!d.exists()) d.mkdirs();
            boolean full = lastCrawl != null && lastCrawl.txt.length() > 0;
            File f = new File(d, full ? "github_full_code.txt" : "github_crawl.txt");
            f.setWritable(true, false);
            Store.writeBytes(this, f, (full ? lastCrawl.txt : last.text()).getBytes("UTF-8"));
            f.setReadOnly();
            Util.toast(this, "已存：" + f.getAbsolutePath());
            status.setTextColor(Util.OK);
            status.setText(full
                    ? "已存完整代码纯 TXT（" + lastCrawl.okCount + " 文件 / " + f.length() + " B）· 不建目录只写正文"
                    : "已存 TXT（" + f.length() + " B）· 内容只读");
        } catch (Throwable e) {
            status.setTextColor(Util.ERR);
            status.setText("存盘失败：" + e.getMessage());
            Util.toast(this, "存盘失败：" + e.getMessage());
        }
    }

    private void copyOut() {
        String s = out.getText().toString();
        if (s.length() == 0) {
            Util.toast(this, "还没有结果");
            return;
        }
        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("GitHub 爬虫结果", s));
        Util.toast(this, "已复制");
    }

    private void toPy() {
        if (last == null) {
            Util.toast(this, "先抓一次再交给 Py");
            return;
        }
        String script = GitHubSpider.toPyScript(last);
        Intent i = new Intent(this, PyCodeActivity.class);
        i.putExtra(PyCodeActivity.EXTRA_TEXT, script);
        startActivity(i);
        OpLog.add("GitHub 爬虫结果交给本机 PyLite（" + last.rows.size() + " 条）");
    }

    private void openUrl() {
        String u = last != null && last.url.length() > 0 ? last.url : input.getText().toString().trim();
        if (!u.startsWith("http")) {
            Util.toast(this, "没有可打开的网址");
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
        } catch (Throwable e) {
            Util.toast(this, "打不开：" + e.getMessage());
        }
    }
}

