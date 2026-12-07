# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag):
    global t
    assert old in t, tag
    t = t.replace(old, new, 1)

# ---------- ① 字段 ----------
rep('''    private volatile boolean bareNav = false, hotInteractive = true;''',
'''    private volatile boolean bareNav = false, hotInteractive = true;
    /** 0.46：GitHub 裸域失败只自动试一次 www.github.com，带预算防循环 */
    private volatile boolean ghAltTried = false;''', 'field')

# ---------- ② openUrl 换 URL 时重置预算 ----------
rep('''            progressSince = 0L; lastProgressSeen = 0; bareNav = false; stallRescued = 0;''',
'''            progressSince = 0L; lastProgressSeen = 0; bareNav = false; stallRescued = 0;
            ghAltTried = false;''', 'reset alt')

# ---------- ③ 错误回调：GitHub 失败先试真实 www 备选 ----------
rep('''                                Peak.setLoading(false);
                                showError(target, code, desc);''',
'''                                // 0.46：GitHub 裸域失败只自动试一次真实 www 域名。
                                // 不编造镜像、不 reload、不带 stop、不写代发名单；
                                // 用 ghAltTried 卡死预算，绝不重演 abort 循环。
                                if (GithubGuard.isGithub(target) && !ghAltTried
                                        && GithubGuard.hasAlt(target)) {
                                    ghAltTried = true;
                                    final String alt = GithubGuard.altUrl(target);
                                    if (!liveNav(view, genDelay)) return;
                                    hideError(); lastPageFinishedAt = 0L;
                                    try { view.loadUrl(alt); } catch (Throwable ignore) {}
                                    try { Util.toast(MainActivity.this,
                                            "主域连不上：已改试 www.github.com 一次（真实域名）"); }
                                    catch (Throwable ignore) {}
                                    return;
                                }
                                Peak.setLoading(false);
                                showError(target, code, desc);''', 'alt retry')

# ---------- ④ showError 分流：GitHub 用轻量底部卡 ----------
rep('''    private void showError(final String url, final int code, final String desc) {
        try {
            hideError();''',
'''    private void showError(final String url, final int code, final String desc) {
        // 0.46：「黑灯瞎火」的字面根因 —— 旧版用 MATCH_PARENT + 不透明背景的
        // 整块 View 盖住 WebView，GitHub 一失败页面一点都看不见。
        // 改为贴底轻量诊断卡，页面内容仍可见可滑。
        if (GithubGuard.isGithub(url)) { showGithubError(url, code, desc); return; }
        try {
            hideError();''', 'showError split')

# ---------- ⑤ 新增轻量卡方法 ----------
anchor = '''    private void hideError() {'''
panel = '''    /** 0.46：GitHub 失败只贴一张底部卡，不全屏遮盖，页面仍可见可滑。 */
    private void showGithubError(final String url, final int code, final String desc) {
        try {
            hideError();
            final LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(0xF2FFFFFF);
            int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
            box.addView(Util.tv(this, "GitHub 没能加载完（页面没有被遮住）", 15, Util.TEXT));
            box.addView(Util.tv(this, GithubGuard.stage(code, desc), 12, 0xFFB26A00));
            final TextView diag = Util.tv(this, "正在读取自研 DNS 与系统解析结果…", 11, Util.SUB);
            box.addView(diag);
            // 系统解析最多 1.2s，放后台算，绝不卡 UI 线程
            new Thread(new Runnable() { public void run() {
                String tmp;
                try { tmp = GithubGuard.diagnose(url, code, desc); }
                catch (Throwable e) { tmp = GithubGuard.stage(code, desc) + "\\n" + Dns.note(); }
                final String s = tmp;
                ui(new Runnable() { public void run() {
                    try { diag.setText(s); } catch (Throwable ignore) {}
                }});
            }}, "wwj-gh-diag").start();

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button retry = Util.btn(this, "重试");
            retry.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                hideError();
                ghAltTried = false;
                try { if (curTab < tabs.size() && tabs.get(curTab).bv != null)
                          tabs.get(curTab).bv.load(url); }
                catch (Throwable ignore) {}
            }});
            row.addView(retry, new LinearLayout.LayoutParams(0, -2, 1f));
            if (GithubGuard.hasAlt(url)) {
                Button alt = Util.ghost(this, "改试 www");
                alt.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    hideError();
                    String a = GithubGuard.altUrl(url);
                    try { if (a != null && curTab < tabs.size() && tabs.get(curTab).bv != null)
                              tabs.get(curTab).bv.load(a); }
                    catch (Throwable ignore) {}
                }});
                row.addView(alt, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            Button ext = Util.ghost(this, "用系统浏览器打开");
            ext.setTextSize(12);
            ext.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable e) { Util.toast(MainActivity.this, "没有能打开这个网址的应用"); }
            }});
            box.addView(ext, new LinearLayout.LayoutParams(-1, -2));
            Button close = Util.ghost(this, "撤掉提示，继续看页面");
            close.setTextSize(12);
            close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { hideError(); }});
            box.addView(close, new LinearLayout.LayoutParams(-1, -2));

            errorOverlay = box;
            // 关键：WRAP_CONTENT + Gravity.BOTTOM，不是 MATCH_PARENT 全屏不透明盖层
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM);
            webBox.addView(box, lp);
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

'''
assert anchor in t, 'panel anchor'
t = t.replace(anchor, panel + anchor, 1)

# ---------- ⑥ 网络面板补自研 DNS 状态 ----------
rep('''          + PerSiteRules.note() + "\\n"''',
'''          + PerSiteRules.note() + "\\n"
          + "0.46 自研 DNS：" + Dns.note() + "\\n"
          + Dns.poolStats() + "\\n"
          + GithubGuard.note() + "\\n"''', 'network panel')

open(p, 'w', encoding='utf-8').write(t)
print('patch46_main 完成')
