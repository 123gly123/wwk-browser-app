# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, count=1):
    global t
    assert old in t, tag
    t = t.replace(old, new, count)

# 字段 + liveNav
rep('''    private volatile String pendingNav = "";''',
'''    private volatile String pendingNav = "";
    /** 0.37 导航代次：每次新导航 +1，旧页迟到的 reload 一律丢弃 */
    private volatile long navGen = 0;
    private volatile boolean hotLazy = true, hotWarm = true;
    private boolean liveNav(WebView view, long gen) {
        if (navGen != gen) return false;
        try {
            return curTab < tabs.size() && tabs.get(curTab).bv != null
                && tabs.get(curTab).bv.webView() == view;
        } catch (Throwable e) { return false; }
    }''', 'field')

# refreshHotPrefs
rep('''            hotSticky = Prefs.translateSticky(this);   // 0.37：用户意愿，跨页面保持
            TranslateBridge.setConfig(hotDir, hotStrict);''',
'''            hotSticky = Prefs.translateSticky(this);   // 0.37：用户意愿，跨页面保持
            hotLazy = Prefs.lazyMedia(this);           // 0.37：屏外图片/iframe 滑到才加载
            hotWarm = Prefs.warmPreload(this);         // 0.37：关键子域预解析
            TranslateBridge.setConfig(hotDir, hotStrict);''', 'hot1')
rep('''            hotSticky = false;
            TranslateBridge.setConfig(Bilingual.EN2ZH, false);''',
'''            hotSticky = false; hotLazy = true; hotWarm = true;
            TranslateBridge.setConfig(Bilingual.EN2ZH, false);''', 'hot2')

# openUrl 预热 / navGen / 即时导航
rep('''        try { Dns.preheat(url); } catch (Throwable ignore) {}
        hideSuggest();''',
'''        try { Dns.preheat(url); } catch (Throwable ignore) {}
        // 0.37：Windy / GitHub 的关键子域一起预解析，后台并发、不阻塞导航
        if (hotWarm) try { WarmConnect.kick(url); } catch (Throwable ignore) {}
        hideSuggest();''', 'warm')
rep('''            pendingNav = u;
            t.retries = 0;''',
'''            pendingNav = u;
            navGen++;                       // 0.37：旧页所有迟到的 reload 从此失效
            t.retries = 0;''', 'navgen')
rep('''            final String target = u;
            final WebView targetWv = bv.webView();
            bv.asView().post(new Runnable() {
                public void run() {
                    try { bv.stop(); } catch (Throwable e) {}
                    // 0.33：国外站切 Chromium / Edge 桌面 UA，国内站保持移动 UA；
                    // 语言头由 LocaleKit 跟系统，在 SafeWebView.load 里带出。
                    try { applyUaFor(targetWv, target); } catch (Throwable ignore) {}
                    try { bv.load(target); } catch (Throwable e) {
                        CrashLog.appendStatic(e);
                        Util.toast(MainActivity.this, "加载失败：" + e.getMessage());
                    }
                }
            });''',
'''            final String target = u;
            final WebView targetWv = bv.webView();
            // 0.37 即时导航：旧版把 loadUrl 排队 post 到消息队列末尾，
            // 于是上一页的 onPageFinished / 迟到 reload 先跑一遍，用户看到的就是
            // 「先把上一次网页加载了，才加载下一个」。现在直接 stop + load，
            // 并用 navGen 让排队的旧回调全部作废。
            try { bv.stop(); } catch (Throwable e) {}
            // 0.33：国外站切 Chromium / Edge 桌面 UA，国内站保持移动 UA；
            // 语言头由 LocaleKit 跟系统，在 SafeWebView.load 里带出。
            try { applyUaFor(targetWv, target); } catch (Throwable ignore) {}
            try { bv.load(target); } catch (Throwable e) {
                CrashLog.appendStatic(e);
                Util.toast(MainActivity.this, "加载失败：" + e.getMessage());
            }''', 'immediate')

# 迟到 reload #1 polluted retry
rep('''                            if (polluted) {
                                final String retry = clean;
                                view.post(new Runnable() { public void run() {
                                    try { view.loadUrl(retry); } catch (Throwable ignore) {}
                                }});''',
'''                            if (polluted) {
                                final String retry = clean;
                                final long genLate = navGen;
                                view.post(new Runnable() { public void run() {
                                    if (!liveNav(view, genLate)) return;   // 0.37 旧页迟到，丢弃
                                    try { view.loadUrl(retry); } catch (Throwable ignore) {}
                                }});''', 'retry')

# 迟到 reload #2 intent real（28 空格）
rep('''                            view.post(new Runnable() { public void run() {
                                try { view.loadUrl(real); } catch (Throwable ignore) {}
                            }});''',
'''                            final long genLate = navGen;
                            view.post(new Runnable() { public void run() {
                                if (!liveNav(view, genLate)) return;   // 0.37
                                try { view.loadUrl(real); } catch (Throwable ignore) {}
                            }});''', 'intent real')

# 迟到 reload #3 intent clean（24 空格）
rep('''                        view.post(new Runnable() { public void run() {
                            try { view.loadUrl(clean); } catch (Throwable ignore) {}
                        }});''',
'''                        final long genLate2 = navGen;
                        view.post(new Runnable() { public void run() {
                            if (!liveNav(view, genLate2)) return;   // 0.37
                            try { view.loadUrl(clean); } catch (Throwable ignore) {}
                        }});''', 'intent clean')

# 迟到 reload #4 错误页自动换协议
rep('''                                if (Prefs.autoRetry(MainActivity.this) && t.retries == 0) {
                                    String alt = retryVariant(target);''',
'''                                final long genErr = navGen;   // 0.37 错误确认有延迟，期间可能已开新页
                                if (Prefs.autoRetry(MainActivity.this) && t.retries == 0) {
                                    String alt = retryVariant(target);''', 'autoRetry')
rep('''                                        try { view.loadUrl(alt); } catch (Throwable ignore) {}''',
'''                                        if (!liveNav(view, genErr)) return;   // 0.37 旧页迟到，丢弃
                                        try { view.loadUrl(alt); } catch (Throwable ignore) {}''', 'alt')

# 迟到 reload #5 晚高峰
rep('''    private void peakSlowWatch(final WebView view, final Tab t, final String url) {
        if (!hotPeak || url == null) return;''',
'''    private void peakSlowWatch(final WebView view, final Tab t, final String url) {
        if (!hotPeak || url == null) return;
        final long gen = navGen;''', 'peak head')
rep('''                    if (curTab >= tabs.size() || tabs.get(curTab) != t) return;''',
'''                    if (!liveNav(view, gen)) return;   // 0.37 新导航已开始，旧页抢切作废
                    if (curTab >= tabs.size() || tabs.get(curTab) != t) return;''', 'peak run')

# onPageFinished 懒加载注入（hotSafe early-return 之前）
rep('''                        // 0.28 安全模式：一个脚本都不注入，让 WebView 自己把网页画完''',
'''                        // 0.37 懒加载：首屏外的 img / 跨域 iframe 滑到视口附近才加载。
                        // 放在 hotSafe / pure 的 early-return 之前 —— 系统 WebView 安全模式
                        // 与纯净站都要吃到；纯净站用 light 只扫一次、不装常驻 Observer。
                        if (hotLazy && url != null && url.startsWith("http")) {
                            injectJs(view, LazyMedia.js(pure));
                        }
                        // 0.28 安全模式：一个脚本都不注入，让 WebView 自己把网页画完''', 'lazy inject')

# 设置区两个开关
rep('''        box.addView(Util.tv(this,
            "0.36 全网搜到并内置 " + EngineHub.total() + " 个免密钥公共端点；"''',
'''        final CheckBox lazyChk = check("网页懒加载：屏外图片 / iframe 滑到才加载（默认开，首屏请求更少）",
                Prefs.lazyMedia(this));
        box.addView(lazyChk);
        final CheckBox warmChk = check("关键子域预解析：Windy / GitHub 打开更快（默认开）",
                Prefs.warmPreload(this));
        box.addView(warmChk);
        box.addView(Util.tv(this,
            "0.37 导航即时化：不再把新网址排队到消息队列末尾，"
          + "上一次网页迟到的重试一律丢弃；App 自建 socket 不与 WebView 共享连接池，"
          + "这里预热的是 DNS 缓存，不假装 TCP 复用。", 10, Util.SUB));
        box.addView(Util.tv(this,
            "0.36 全网搜到并内置 " + EngineHub.total() + " 个免密钥公共端点；"''', 'settings')
rep('''                    hotPublicEngines = publicEng.isChecked();
                    Prefs.setPublicEngines(MainActivity.this, hotPublicEngines);
                    EngineHub.setEnabled(hotPublicEngines);''',
'''                    hotPublicEngines = publicEng.isChecked();
                    Prefs.setPublicEngines(MainActivity.this, hotPublicEngines);
                    EngineHub.setEnabled(hotPublicEngines);
                    hotLazy = lazyChk.isChecked();
                    Prefs.setLazyMedia(MainActivity.this, hotLazy);
                    hotWarm = warmChk.isChecked();
                    Prefs.setWarmPreload(MainActivity.this, hotWarm);''', 'settings save')

# 网络面板
rep('''          + " · 自研 DNS 缓存 " + Dns.cacheSize() + " 条\\n\\n"''',
'''          + " · 自研 DNS 缓存 " + Dns.cacheSize() + " 条\\n\\n"
          + WarmConnect.describe() + "\\n\\n"''', 'network')

# 版本文案
t = t.replace('''version 0.37 · 持续翻译：换页 / 后退 / SPA 都不丢译文''',
              '''version 0.37 · 持续翻译 / 懒加载 / 即时导航 / Windy·GitHub 提速''')
open(p, 'w', encoding='utf-8').write(t)
print('MainActivity 0.37 全部接线完成')
