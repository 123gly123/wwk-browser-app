# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, count=1):
    global t
    assert old in t, tag
    t = t.replace(old, new, count)

# ---------- ① refreshHotPrefs 载入规则 ----------
rep('''            hotMainProxy = Prefs.mainProxyEnabled(this);     // 0.42：默认 false，主文档绝不代发''',
'''            // 0.44：按站点规则从磁盘载入（用户勾选的域名，重启仍在）
            try { PerSiteRules.load(Prefs.perSiteRules(this)); } catch (Throwable ignore) {}
            hotMainProxy = Prefs.mainProxyEnabled(this);     // 0.42：默认 false，主文档绝不代发''', 'load rules')
rep('''            hotMainProxy = false; hotAlwaysFast = true; Peak.setAlwaysFast(true);''',
'''            hotMainProxy = false; hotAlwaysFast = true; Peak.setAlwaysFast(true);
            PerSiteRules.clear();''', 'catch rules')

# ---------- ② onDownloadStart：禁 APK ----------
rep('''                public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                    try { Dl.start(MainActivity.this, url, null); } catch (Throwable e) { CrashLog.appendStatic(e); }
                }''',
'''                public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                    // 0.44：只对该网页勾选了「禁止下载 APK」的域名生效。
                    // 按 URL 后缀 / MIME / Content-Disposition 三处判定，改后缀也拦得住。
                    try {
                        String from = curUrl();
                        if (PerSiteRules.blockApk(from) && PerSiteRules.isApk(url, mime, cd)) {
                            PerSiteRules.noteApk();
                            ui(new Runnable() { public void run() {
                                try { Util.toast(MainActivity.this,
                                    "已按本网页规则拦截 APK 下载（菜单 →「当前网页规则」可关）"); }
                                catch (Throwable ignore) {}
                            }});
                            return;
                        }
                    } catch (Throwable ignore) {}
                    try { Dl.start(MainActivity.this, url, null); } catch (Throwable e) { CrashLog.appendStatic(e); }
                }''', 'download gate')

# ---------- ③ onCreateWindow：native 兜底 ----------
rep('''            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, android.os.Message msg) {
                return false;   // 只拦弹窗，不拦网页导航
            }''',
'''            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, android.os.Message msg) {
                // 0.44：勾选了「禁止弹到另一个网页」的域名，连 native 新窗口也拦。
                // 页面侧 hook window.open 是主路径，这里是 WebView 层兜底；
                // 没勾的站点保持原样（return false），不重演全局禁跳转那种打不开。
                try {
                    if (PerSiteRules.blockPopup(curUrl())) {
                        PerSiteRules.notePopup();
                        ui(new Runnable() { public void run() {
                            try { Util.toast(MainActivity.this, "已按本网页规则拦截弹窗新窗口"); }
                            catch (Throwable ignore) {}
                        }});
                        if (msg != null && msg.obj != null) {
                            try { android.os.Message.obtain().sendToTarget(); } catch (Throwable ignore) {}
                        }
                        return true;
                    }
                } catch (Throwable ignore) {}
                return false;   // 只拦弹窗，不拦网页导航
            }''', 'oncreatewindow')

# ---------- ④ shouldOverrideUrlLoading：拦指向 APK 的导航 ----------
rep('''                    if (url != null && url.startsWith("javascript:")) return false;
                    if (url == null) return false;''',
'''                    if (url != null && url.startsWith("javascript:")) return false;
                    if (url == null) return false;
                    // 0.44：有些站不是走下载回调，而是直接导航到 .apk。
                    // 同样只对该网页勾选了的域名生效，别的站一律放行。
                    if (PerSiteRules.blockApk(curUrl())
                            && PerSiteRules.isApk(url, null, null)) {
                        PerSiteRules.noteApk();
                        Util.toast(MainActivity.this, "已按本网页规则拦截 APK 地址");
                        return true;
                    }''', 'nav apk')

# ---------- ⑤ onPageFinished：对勾选题名的域名注入一次性脚本 ----------
rep('''                        if (hotLazy && !interactive && !noInject && !wasBare
                                && url != null && url.startsWith("http")) {''',
'''                        // 0.44：只对勾选题名了「禁止弹到另一个网页」的域名注入一次性脚本。
                        // 无常驻 Observer；画布站 noInject 不注入，但 native 兜底仍生效。
                        if (!noInject && !wasBare && url != null
                                && PerSiteRules.blockPopup(url)) {
                            String rj = SiteRuleJs.once(true);
                            if (rj.length() > 0) injectJs(view, rj);
                        }
                        if (hotLazy && !interactive && !noInject && !wasBare
                                && url != null && url.startsWith("http")) {''', 'inject rule js')

# ---------- ⑥ 菜单加一项 ----------
rep('''                "关闭持续翻译（还原所有原文）",
                "⚙ 开发者选项（调试 / 危险）" };''',
'''                "关闭持续翻译（还原所有原文）",
                "当前网页规则（禁 APK 下载 / 禁弹跳转）",
                "⚙ 开发者选项（调试 / 危险）" };''', 'menu item')
rep('''                    case 36:
                        if (DevMode.enabled(MainActivity.this)) devToolsDialog();
                        else Util.toast(MainActivity.this, "开发者模式未开启：关于里连点版本号 8 次");
                        break;''',
'''                    case 36: perSiteRulesDialog(); break;
                    case 37:
                        if (DevMode.enabled(MainActivity.this)) devToolsDialog();
                        else Util.toast(MainActivity.this, "开发者模式未开启：关于里连点版本号 8 次");
                        break;''', 'menu case')

# ---------- ⑦ 新面板 ----------
anchor = '''    @Override protected void onActivityResult(int req, int res, Intent data) {'''
panel = '''    /**
     * 0.44：「禁止此网页下载 APK，禁止此网页弹到另一个网页」。
     * 粒度是**当前网页的域名**，不是全局开关 —— 全局禁跳转会重演 0.38 的老毛病。
     */
    private void perSiteRulesDialog() {
        String cur = curUrl();
        final String host = PerSiteRules.host(cur);
        if (host.length() == 0) { Util.toast(this, "先打开一个网页再设规则"); return; }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "当前网页规则", 16, Util.ACCENT));
        box.addView(Util.tv(this, "只对 " + host + " 生效，别的站一个都不受影响。", 12, Util.TEXT));
        box.addView(Util.tv(this,
                "· 禁 APK：拦 .apk / .xapk / .apks 下载，按后缀 + MIME + 文件名三处判定，改后缀也拦得住。\n"
              + "· 禁弹跳转：拦 window.open、新窗口、自动 target=_blank；"
              + "本标签里你主动点链接跳别的站仍放行。\n"
              + "· 菜单里手动「下载当前地址」不受此规则限制。\n"
              + "· 画布站 / Windy 不注入脚本，但弹窗的 native 兜底照样生效。", 11, Util.SUB));

        final CheckBox apk = new CheckBox(this);
        apk.setText("禁止此网页下载 APK");
        apk.setChecked(PerSiteRules.blockApk(host));
        box.addView(apk);
        final CheckBox pop = new CheckBox(this);
        pop.setText("禁止此网页弹到另一个网页");
        pop.setChecked(PerSiteRules.blockPopup(host));
        box.addView(pop);

        box.addView(Util.tv(this, PerSiteRules.note(), 10, Util.SUB));
        box.addView(Util.tv(this, SiteRuleJs.note(), 10, Util.SUB));

        new AlertDialog.Builder(this)
            .setTitle("当前网页规则 · " + host)
            .setView(new ScrollView(this) {{ addView(box); }})
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    PerSiteRules.set(host, PerSiteRules.APK, apk.isChecked());
                    PerSiteRules.set(host, PerSiteRules.POPUP, pop.isChecked());
                    Prefs.setPerSiteRules(MainActivity.this, PerSiteRules.serialize());
                    Util.toast(MainActivity.this, "已保存到 " + host + "（重启仍生效）");
                }
            })
            .setNeutralButton("清除此站规则", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    PerSiteRules.remove(host);
                    Prefs.setPerSiteRules(MainActivity.this, PerSiteRules.serialize());
                    Util.toast(MainActivity.this, "已清除 " + host + " 的规则");
                }
            })
            .setNegativeButton("取消", null).show();
    }

'''
assert anchor in t, 'panel anchor'
t = t.replace(anchor, panel + anchor, 1)

# ---------- ⑧ 网络面板显示规则状态 ----------
rep('''          + "Windy 快车道：本会话短路 " + fastLaneSkipped + " 个子资源判定 · "''',
'''          + PerSiteRules.note() + "\\n"
          + "Windy 快车道：本会话短路 " + fastLaneSkipped + " 个子资源判定 · "''', 'network note')

open(p, 'w', encoding='utf-8').write(t)
print('patch44_main 完成')
