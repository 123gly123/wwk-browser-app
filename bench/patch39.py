# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, count=1):
    global t
    assert old in t, tag
    t = t.replace(old, new, count)

# ---------- Prefs ----------
pp = '/data/workspace/app/java/com/wanweiju/browser/Prefs.java'
s = open(pp, encoding='utf-8').read()
anchor = '''    /* ---- 0.37：懒加载 / 关键子域预热（默认开，可关） ---- */'''
add = '''    /* ---- 0.39：交互站保护 + 进度看门狗（默认开） ---- */
    public static boolean interactiveGuard(Context c) { return p(c).getBoolean("interactiveGuard", true); }
    public static void setInteractiveGuard(Context c, boolean v) {
        p(c).edit().putBoolean("interactiveGuard", v).commit();
    }

'''
assert anchor in s, 'prefs anchor'
s = s.replace(anchor, add + anchor, 1)
open(pp, 'w', encoding='utf-8').write(s)

# ---------- 字段 ----------
rep('''    private volatile long navGen = 0;
    private volatile boolean hotLazy = true, hotWarm = true;''',
'''    private volatile long navGen = 0;
    private volatile boolean hotLazy = true, hotWarm = true;
    /* 0.39：进度看门狗 —— 卡在 <30% 超过 6 秒说明主文档被挂着（常是代发 socket），
       而且 WebView 压根不报 error，0.38 的 NavAbort 没机会触发。 */
    private volatile long progressSince = 0L;
    private volatile int lastProgressSeen = 0;
    private volatile boolean bareNav = false, hotInteractive = true;
    private volatile int stallRescued = 0;
    private volatile int stallHint = 0;''', 'fields')

# ---------- refreshHotPrefs ----------
rep('''            hotLazy = Prefs.lazyMedia(this);           // 0.37：屏外图片/iframe 滑到才加载
            hotWarm = Prefs.warmPreload(this);         // 0.37：关键子域预解析''',
'''            hotLazy = Prefs.lazyMedia(this);           // 0.37：屏外图片/iframe 滑到才加载
            hotWarm = Prefs.warmPreload(this);         // 0.37：关键子域预解析
            hotInteractive = Prefs.interactiveGuard(this);   // 0.39：SPA 交互站零常驻注入''', 'hot1')
rep('''            hotSticky = false; hotLazy = true; hotWarm = true;''',
'''            hotSticky = false; hotLazy = true; hotWarm = true; hotInteractive = true;''', 'hot2')

# ---------- openUrl 重置 ----------
rep('''            navGen++;                       // 0.37：旧页所有迟到的 reload 从此失效
            t.retries = 0;''',
'''            navGen++;                       // 0.37：旧页所有迟到的 reload 从此失效
            t.retries = 0;
            // 0.39：新导航重置看门狗与裸通道，每次导航都有一次救援额度
            progressSince = 0L; lastProgressSeen = 0; bareNav = false; stallRescued = 0;''', 'open reset')

# ---------- onProgressChanged ----------
rep('''                    if (curTab < tabs.size()) tabs.get(curTab).lastProgress = n;
                    if (n < 100) { status.setVisibility(View.VISIBLE); status.setText("加载 " + n + "%"); }
                    else status.setVisibility(View.GONE);''',
'''                    if (curTab < tabs.size()) tabs.get(curTab).lastProgress = n;
                    lastProgressSeen = n;
                    progressWatch(view, n);   // 0.39：卡在 10% 的兜底
                    if (n < 100) { status.setVisibility(View.VISIBLE); status.setText("加载 " + n + "%"); }
                    else status.setVisibility(View.GONE);''', 'progress cb')

# ---------- 看门狗方法（插在 ui() 之前） ----------
anchor = '''    private void ui(final Runnable r) {'''
watch = '''    /** 0.39：进度卡死看门狗。卡在低进度 >6s 且没有 error 回调时，主动切裸通道救一次。 */
    private void progressWatch(final WebView view, final int n) {
        if (!hotInteractive) { progressSince = 0L; return; }
        if (n >= Interactive.STALL_PROGRESS) { progressSince = 0L; return; }
        if (progressSince == 0L) progressSince = System.currentTimeMillis();
        final long gen = navGen;
        view.postDelayed(new Runnable() { public void run() {
            try {
                if (!liveNav(view, gen)) return;
                if (bareNav || stallRescued > 0) return;
                if (lastPageFinishedAt > progressSince) return;   // 期间其实加载完了
                if (!Interactive.stalled(System.currentTimeMillis(), progressSince, lastProgressSeen)) return;
                rescueNavigation(view, gen);
            } catch (Throwable ignore) {}
        }}, Interactive.STALL_MS + 400L);
    }

    /** 清掉代理名单误标、临时禁掉一切 App 层代发与注入，直接 load 一次。 */
    private void rescueNavigation(final WebView view, final long gen) {
        stallRescued++; stallHint++;
        final String u = curUrl();
        String h = Index.hostOfCompat(u);
        if (h.length() > 0) forceProxyHosts.remove(h);
        bareNav = true;                       // shouldInterceptRequest / 注入全部短路
        hideError(); lastPageFinishedAt = 0L;
        if (!liveNav(view, gen)) return;
        try { view.loadUrl(u); } catch (Throwable ignore) {}
        try { Util.toast(MainActivity.this,
                "卡在低进度：已清代理名单、走裸通道重载一次（不是 DNS 解析失败）"); }
        catch (Throwable ignore) {}
    }

'''
assert anchor in t, 'ui anchor'
t = t.replace(anchor, watch + anchor, 1)

# ---------- shouldInterceptRequest 开头：交互站 / 裸通道绝不代发 ----------
rep('''                try {
                    // 0.32：GitHub 轻加载（可关）。这是 0.28「安全模式一律交还 WebView」''',
'''                try {
                    // 0.39：卡在 10% 的根因 —— 主文档被自写 socket 代发挂住，
                    // 连 GitHub 不通就永远不返回，而且 WebView 不报 error。
                    // 交互站（SPA）与救援中的裸通道一律交还 WebView 直连，绝不代发。
                    if (url != null && (bareNav
                            || (hotInteractive && Interactive.isInteractive(url)))) return null;
                    // 0.32：GitHub 轻加载（可关）。这是 0.28「安全模式一律交还 WebView」''', 'intercept gate')

# ---------- onPageFinished：算 interactive ----------
rep('''                        final boolean pure = SiteProfile.pure(url, Prefs.pureAi(MainActivity.this));''',
'''                        final boolean pure = SiteProfile.pure(url, Prefs.pureAi(MainActivity.this));
                        // 0.39：B 站 / 知乎 / 微博这类 SPA 一律零常驻 Observer。
                        final boolean interactive = hotInteractive && Interactive.isInteractive(url);''', 'interactive var')

# 翻译：交互站也用 light（不常驻 Observer、不 hook history）
rep('''                            injectJs(view, WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                    GitHub.isGithub(url), pure));''',
'''                            injectJs(view, WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                    GitHub.isGithub(url), pure || interactive));''', 'translate light')

# LazyMedia：交互站完全不注入
rep('''                        if (hotLazy && url != null && url.startsWith("http")) {
                            injectJs(view, LazyMedia.js(pure));
                        }''',
'''                        if (hotLazy && !interactive && !bareNav && url != null && url.startsWith("http")) {
                            String lj = LazyMedia.js(pure, false);
                            if (lj.length() > 0) injectJs(view, lj);
                        }''', 'lazy media')

# 后续注入块：交互站用一次性安全版，裸通道全跳过
rep('''                        final String flag = url + "|" + ads + "|" + clean + "|" + boost
                                + "|" + strong + "|" + img + "|" + hq + "|" + pure;
                        if (!flag.equals(injected.get(view))) {''',
'''                        final String flag = url + "|" + ads + "|" + clean + "|" + boost
                                + "|" + strong + "|" + img + "|" + hq + "|" + pure
                                + "|" + interactive + "|" + bareNav;
                        if (!bareNav && !flag.equals(injected.get(view))) {''', 'inject gate')

rep('''                            if (strong) injectJs(view, Guard.strongHideJs());
                            if (clean) injectJs(view, Guard.adCleanJs());
                            if (boost) injectJs(view, viewportJs());
                            if (img) injectJs(view, mediaBoostJs());
                            // 0.25：只保留最高画质；WebGL / WebGPU 注入层已整段移除
                            if (hq) injectJs(view, Media.maxQualityJs());''',
'''                            if (interactive) {
                                // 0.39：SPA 只留一次性 CSS + viewport。
                                // adCleanJs / mediaBoostJs / maxQualityJs 都会常驻或反复改 DOM 属性，
                                // 与 LazyMedia 的 Observer 叠加就是「点不动」。
                                if (strong) injectJs(view, Guard.strongHideOnce());
                                if (boost) injectJs(view, viewportJs());
                            } else {
                                if (strong) injectJs(view, Guard.strongHideJs());
                                if (clean) injectJs(view, Guard.adCleanJs());
                                if (boost) injectJs(view, viewportJs());
                                if (img) injectJs(view, mediaBoostJs());
                                // 0.25：只保留最高画质；WebGL / WebGPU 注入层已整段移除
                                if (hq) injectJs(view, Media.maxQualityJs());
                            }''', 'inject branches')

# onPageFinished 结尾恢复 bareNav（救援那次加载完就恢复正常通道）
rep('''                        status.setVisibility(View.GONE);
                    } catch (Throwable e) { CrashLog.appendStatic(e); }
                }});
            }

            @Override public void onReceivedError''',
'''                        status.setVisibility(View.GONE);
                        if (bareNav) bareNav = false;   // 0.39：救援完成，恢复正常通道
                    } catch (Throwable e) { CrashLog.appendStatic(e); }
                }});
            }

            @Override public void onReceivedError''', 'bare reset')

# ---------- 设置开关 ----------
rep('''        final CheckBox lazyChk = check("网页懒加载：屏外图片 / iframe 滑到才加载（默认开，首屏请求更少）",''',
'''        final CheckBox interChk = check("交互站保护：B站 / 知乎 / 微博等 SPA 不装常驻观察者、不代发主文档（默认开）",
                Prefs.interactiveGuard(this));
        box.addView(interChk);
        box.addView(Util.tv(this, Interactive.describe(), 10, Util.SUB));
        final CheckBox lazyChk = check("网页懒加载：屏外图片 / iframe 滑到才加载（默认开，首屏请求更少）",''', 'settings chk')
rep('''                    hotLazy = lazyChk.isChecked();
                    Prefs.setLazyMedia(MainActivity.this, hotLazy);''',
'''                    hotInteractive = interChk.isChecked();
                    Prefs.setInteractiveGuard(MainActivity.this, hotInteractive);
                    hotLazy = lazyChk.isChecked();
                    Prefs.setLazyMedia(MainActivity.this, hotLazy);''', 'settings save')

# 网络面板
rep('''          + "0.38 连接中止保护：" + NavAbort.aborts() + " 次中止 / 拦下 "''',
'''          + "0.39 进度看门狗：本会话救援 " + stallHint + " 次 · "
          + (bareNav ? "当前处于裸通道" : "当前为正常通道") + "\\n"
          + Interactive.describe() + "\\n\\n"
          + "0.38 连接中止保护：" + NavAbort.aborts() + " 次中止 / 拦下 "''', 'network panel')

t = t.replace('''version 0.38 · 修 GitHub 连接中止 / 停止误标自研 DNS / 持续翻译与懒加载保留''',
              '''version 0.39 · SPA 交互站点得动 / 进度看门狗修卡 10%''')
open(p, 'w', encoding='utf-8').write(t)
print('MainActivity 0.39 接线完成')
