# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag, cnt=1):
    global t
    assert o in t, '未命中: ' + tag
    t = t.replace(o, n, cnt)

# ---------- 1. 一次用户名 helper ----------
anchor = '''    private byte[] readAssetBytes(String name) {'''
add = '''    /* ==================== 0.51：只填一次用户名 ==================== */
    private String ghUser() { return Prefs.raw(this, "githubUser", "").trim(); }

    /** 仓库名留空时按官方用户站点规则确定性推导，不猜列表、不回到 0.48 的 404 */
    private String ghRepoFor(String u, String r) {
        String rr = r == null ? "" : r.trim();
        if (rr.length() == 0) rr = GitHubHelper.siteRepoFor(u);
        return rr;
    }

    private String ghRepoAuto() { return GitHubHelper.siteRepoFor(ghUser()); }

    /** 一次输入存本机；之后所有面板自动带出，并同步推导的仓库名 */
    private void saveOneUser(String u) {
        Prefs.setRaw(this, "githubUser", u.trim());
        Prefs.setRaw(this, "githubRepo", GitHubHelper.siteRepoFor(u.trim()));
    }

'''
assert anchor in t, 'helper anchor'
t = t.replace(anchor, add + anchor, 1)

# ---------- 2. 助手主页：只填一次用户名区 ----------
anchor2 = '''        Button site = Util.btn(this, "🚀 一键发布官网到 GitHub Pages（免选文件）");'''
add2 = '''        // 0.51：用户名只填一次，之后发布官网 / 添加文件 / 建仓 / Pages / 令牌全部共用
        box.addView(Util.section(this, "① 只填一次用户名（之后所有面板自动带出）"));
        final EditText oneUser = Util.plainEdit(this, "GitHub 用户名（只填一次）");
        oneUser.setText(Prefs.raw(this, "githubUser", ""));
        box.addView(oneUser, new LinearLayout.LayoutParams(-1, -2));
        final TextView oneCard = Util.addressCard(this,
                GitHubHelper.repoUrl(oneUser.getText().toString().trim(),
                        GitHubHelper.siteRepoFor(oneUser.getText().toString().trim())));
        box.addView(oneCard);
        oneUser.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                String v = oneUser.getText().toString().trim();
                oneCard.setText(GitHubHelper.repoUrl(v, GitHubHelper.siteRepoFor(v)));
            }
            public void afterTextChanged(android.text.Editable s) {}
        });
        Button saveOne = Util.btn(this, "保存用户名（只存本机）");
        saveOne.setTextSize(14);
        saveOne.setOnClickListener(new View.OnClickListener() { public void onClick(View btn) {
            String uv = oneUser.getText().toString().trim();
            if (!GitHubHelper.validOwner(uv)) { Util.toast(MainActivity.this, "请填 GitHub 用户名"); return; }
            saveOneUser(uv);
            Util.toast(MainActivity.this, "已记住 " + uv + "，仓库名自动推导为 " + ghRepoAuto());
        }});
        box.addView(saveOne, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, GitHubHelper.oneUserNote(), 11, Util.SUB));
        box.addView(Util.section(this, "② 选一个操作"));

'''
assert anchor2 in t, 'hub anchor'
t = t.replace(anchor2, add2 + anchor2, 1)

# ---------- 3. 三个对话框：repo 自动推导 + 一次性说明 ----------
old_init = '''        repo.setText(Prefs.raw(this, "githubRepo", ""));'''
new_init = '''        repo.setText(Prefs.raw(this, "githubRepo", ""));
        // 0.51：仓库名留空就按官方用户站点规则自动推导，用户只需输入一次用户名
        if (repo.getText().toString().trim().length() == 0) {
            String ar = GitHubHelper.siteRepoFor(user.getText().toString().trim());
            if (ar.length() > 0) repo.setText(ar);
        }'''
n = t.count(old_init)
assert n >= 3, 'init count %d' % n
t = t.replace(old_init, new_init, 3)

# 每个对话框加一行「只填一次」说明（在用户名输入框之后，三处）
old_user = '''        box.addView(user, new LinearLayout.LayoutParams(-1, -2));'''
t = t.replace(old_user, old_user + '''
        box.addView(Util.tv(this, "只需填一次 GitHub 用户名；仓库名按官方规则自动推导，想换直接改下面一栏。", 11, Util.SUB));''', 3)

# 地址卡 watch：repo 为空时用推导值兜底
t = t.replace('''                addrCard.setText(GitHubHelper.repoUrl(
                        user.getText().toString(), repo.getText().toString()));''',
'''                addrCard.setText(GitHubHelper.repoUrl(
                        user.getText().toString(),
                        ghRepoFor(user.getText().toString(), repo.getText().toString())));''', 1)
t = t.replace('''                card.setText(GitHubHelper.repoUrl(user.getText().toString(), repo.getText().toString()));''',
'''                card.setText(GitHubHelper.repoUrl(user.getText().toString(),
                        ghRepoFor(user.getText().toString(), repo.getText().toString())));''', 1)
t = t.replace('''                card.setText(GitHubHelper.repoUrl(pair[0], pair[1]));''',
'''                card.setText(GitHubHelper.repoUrl(pair[0], ghRepoFor(pair[0], pair[1])));''', 1)

# go 按钮：r 为空则推导（保留「请填仓库名称」分支，推导失败才提示）
t = t.replace('''            String r = repo.getText().toString().trim();''',
'''            String r = ghRepoFor(u, repo.getText().toString());''', 1)
t = t.replace('''            String bu = user.getText().toString().trim(), br = repo.getText().toString().trim();''',
'''            String bu = user.getText().toString().trim(), br = ghRepoFor(bu, repo.getText().toString());''', 1)
t = t.replace('''            String u = user.getText().toString().trim(), r = repo.getText().toString().trim();''',
'''            String u = user.getText().toString().trim(), r = ghRepoFor(u, repo.getText().toString());''', 2)
# pagesDialog 的 pair 初始化用推导值
t = t.replace('''        final String[] pair = new String[] { user.getText().toString().trim(), repo.getText().toString().trim() };''',
'''        final String[] pair = new String[] { user.getText().toString().trim(),
                ghRepoFor(user.getText().toString().trim(), repo.getText().toString()) };''', 1)
t = t.replace('''                pair[1] = repo.getText().toString().trim();''',
'''                pair[1] = ghRepoFor(pair[0], repo.getText().toString());''', 1)

# 创建仓库对话框：全局用户名已存时，仓库名自动推导（同样只填一次用户名）
t = t.replace('''        final EditText name = Util.plainEdit(this, "仓库名称 *（仅字母数字 . - _，≤100 字符）");
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));''',
'''        final EditText name = Util.plainEdit(this, "仓库名称 *（仅字母数字 . - _，≤100 字符）");
        String gn = ghRepoAuto();
        if (gn.length() > 0) name.setText(gn);   // 0.51：用户名已记住时，仓库名自动带出
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));''', 1)

# tokenDialog：仓库名留空时用推导值
t = t.replace('''            String r = Prefs.raw(MainActivity.this, "githubRepo", "");
            if (!GitHubHelper.validOwner(u) || !GitHubHelper.validRepoName(r)) {''',
'''            String r = ghRepoFor(u, Prefs.raw(MainActivity.this, "githubRepo", ""));
            if (!GitHubHelper.validOwner(u) || !GitHubHelper.validRepoName(r)) {''', 1)

# 保存用户名时同时存推导仓库名（两个旧 setRaw 调用补一行）
t = t.replace('''            Prefs.setRaw(MainActivity.this, "githubUser", u);
            Prefs.setRaw(MainActivity.this, "githubRepo", r);''',
'''            saveOneUser(u);
            Prefs.setRaw(MainActivity.this, "githubRepo", r);
            ghAssistOwner = u; ghAssistRepo = r;''', 3)
t = t.replace('''            Prefs.setRaw(MainActivity.this, "githubUser", bu);
            Prefs.setRaw(MainActivity.this, "githubRepo", br);''',
'''            saveOneUser(bu);
            Prefs.setRaw(MainActivity.this, "githubRepo", br);''', 1)

# ---------- 4. 超时：不再干等 2~3 轮自动重试，直接落如实错误页 ----------
rep('''                                if (NavAbort.shouldDnsRetry(code, desc)
                                        && (code == -2 || code == -5 || code == -8 || code == -11)''',
'''                                // 0.51：连接超时不是解析问题，跳过这轮「清缓存再直连」的自动 reload，
                                // 不再让用户干等第二轮超时，直接落带四个出口的如实错误页。
                                if (!WvErrors.isTimeout(code, desc)
                                        && NavAbort.shouldDnsRetry(code, desc)
                                        && (code == -2 || code == -5 || code == -8 || code == -11)''', 'dns retry gate')
rep('''                                if (Prefs.autoRetry(MainActivity.this) && t.retries == 0) {''',
'''                                if (!WvErrors.isTimeout(code, desc)
                                        && Prefs.autoRetry(MainActivity.this) && t.retries == 0) {''', 'auto retry gate')
rep('''                                if (GithubGuard.isGithub(target) && !ghAltTried
                                        && GithubGuard.hasAlt(target)) {''',
'''                                // 0.51：超时时自动改试 www 只会把同一条链路再等一遍；
                                // 改为错误页上手动点「改试 www」，用户自己决定。
                                if (!WvErrors.isTimeout(code, desc)
                                        && GithubGuard.isGithub(target) && !ghAltTried
                                        && GithubGuard.hasAlt(target)) {''', 'www gate')

# ---------- 5. 超时诊断卡 ----------
rep('''            box.addView(Util.tv(this, "GitHub 没能加载完（页面没有被遮住）", 15, Util.TEXT));
            box.addView(Util.tv(this, GithubGuard.stage(code, desc), 12, 0xFFB26A00));''',
'''            final boolean tmo = GithubGuard.isTimeout(code, desc);
            if (tmo) TimeoutWatch.note();
            box.addView(Util.tv(this, tmo
                    ? "GitHub 连接超时（不是 DNS，页面没被遮住）"
                    : "GitHub 没能加载完（页面没有被遮住）", 15, Util.TEXT));
            box.addView(Util.tv(this, GithubGuard.stage(code, desc), 12, 0xFFB26A00));
            if (tmo) {
                box.addView(Util.tv(this, GithubGuard.timeoutAdvice(), 11, Util.SUB));
                box.addView(Util.tv(this, WvErrors.timeoutHonestNote(), 11, 0xFFB42318));
            }''', 'error card')

rep('''            row.addView(retry, new LinearLayout.LayoutParams(0, -2, 1f));''',
'''            row.addView(retry, new LinearLayout.LayoutParams(0, -2, 1f));
            if (tmo) {
                Button later = Util.ghost(this, "稍后再试");
                later.setTextSize(12);
                later.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    hideError();
                    Util.toast(MainActivity.this, "3 秒后重试同一地址（不切代发、不循环）");
                    webBox.postDelayed(new Runnable() { public void run() {
                        try { if (curTab < tabs.size() && tabs.get(curTab).bv != null)
                                  tabs.get(curTab).bv.load(url); }
                        catch (Throwable ignore) {}
                    }}, 3000L);
                }});
                row.addView(later, new LinearLayout.LayoutParams(0, -2, 1f));
            }''', 'later btn')

# ---------- 6. 网络面板显示超时计数 ----------
rep('''          + "0.38 连接中止保护：" + NavAbort.aborts() + " 次中止 / 拦下 "''',
'''          + "0.51 连接超时：" + TimeoutWatch.noteText() + "\\n"
          + "0.38 连接中止保护：" + NavAbort.aborts() + " 次中止 / 拦下 "''', 'network panel')

open(p, 'w', encoding='utf-8').write(t)
print('patch51_main 完成')
