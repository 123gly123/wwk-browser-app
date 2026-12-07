# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, count=1):
    global t
    assert old in t, tag
    t = t.replace(old, new, count)

def repRange(startMark, endMark, new, tag):
    global t
    a = t.index(startMark); b = t.index(endMark, a)
    assert a >= 0 and b > a, tag
    t = t[:a] + new + t[b:]

# ---------- ① 字段 ----------
rep('''    private volatile long progressSince = 0L;
    private volatile int lastProgressSeen = 0;
    private volatile boolean bareNav = false, hotInteractive = true;
    private volatile int stallRescued = 0;
    private volatile int stallHint = 0;''',
'''    private volatile long progressSince = 0L;
    private volatile int lastProgressSeen = 0;
    private volatile boolean bareNav = false, hotInteractive = true;
    private volatile int stallRescued = 0;
    private volatile int stallHint = 0;
    /* 0.42：看门狗不再被重复 onPageStarted 一直重置；主文档代发全局默认关；加速全天开 */
    private volatile String watchUrl = "";
    private volatile boolean watchScheduled = false;
    private volatile long stallCooldownUntil = 0L;
    private volatile boolean hotMainProxy = false, hotAlwaysFast = true;
    private volatile long dnsCleanedAt = 0L;''', 'fields')

# ---------- ② refreshHotPrefs ----------
rep('''            hotInteractive = Prefs.interactiveGuard(this);   // 0.39：SPA 交互站零常驻注入
            TranslateBridge.setConfig(hotDir, hotStrict);''',
'''            hotInteractive = Prefs.interactiveGuard(this);   // 0.39：SPA 交互站零常驻注入
            hotMainProxy = Prefs.mainProxyEnabled(this);     // 0.42：默认 false，主文档绝不代发
            hotAlwaysFast = Prefs.alwaysFast(this);          // 0.42：默认 true，白天也加速
            TranslateBridge.setConfig(hotDir, hotStrict);''', 'hot1')
rep('''            Peak.setWindow(Prefs.peakStart(this), Prefs.peakEnd(this));''',
'''            Peak.setWindow(Prefs.peakStart(this), Prefs.peakEnd(this));
            Peak.setAlwaysFast(hotAlwaysFast);   // 0.42：不再只看 19–24 点''', 'hot2')
rep('''            hotSticky = false; hotLazy = true; hotWarm = true; hotInteractive = true;''',
'''            hotSticky = false; hotLazy = true; hotWarm = true; hotInteractive = true;
            hotMainProxy = false; hotAlwaysFast = true; Peak.setAlwaysFast(true);''', 'hot catch')

# ---------- ③ onCreate 启动清脏缓存（用户「DNS 缓存你清一清」） ----------
rep('''        refreshHotPrefs();
        // 0.35：GitHub raw 词库缓存重新导入（重启后不用再联网）''',
'''        refreshHotPrefs();
        // 0.42：用户「DNS 缓存你清一清，千万不要返回之前的」。
        // 旧版把失败域名**永久**写进 forceProxyHosts，主文档改走自写 socket 代发，
        // 连 GitHub 不通就永远不返回 → 进度卡在 10%、WebView 还不报错。
        // 启动即清 DNS 缓存与全部误标，且新逻辑永不再回写名单。
        try { Dns.clear(); forceProxyHosts.clear(); dnsCleanedAt = System.currentTimeMillis(); }
        catch (Throwable ignore) {}
        // 0.35：GitHub raw 词库缓存重新导入（重启后不用再联网）''', 'onCreate clean')

# ---------- ④ openUrl 重置看门狗 ----------
rep('''            progressSince = 0L; lastProgressSeen = 0; bareNav = false; stallRescued = 0;''',
'''            progressSince = 0L; lastProgressSeen = 0; bareNav = false; stallRescued = 0;
            watchUrl = ""; watchScheduled = false; stallCooldownUntil = 0L;''', 'openUrl reset')

# ---------- ⑤ shouldInterceptRequest：交互站一律不拦（不依赖开关） ----------
rep('''                    if (url != null && (bareNav
                            || (hotInteractive && Interactive.isInteractive(url)))) return null;''',
'''                    // 0.42：不再依赖交互站开关 —— 用户关掉保护时 0.39 的双保险会一起失效，
                    // 这正是「GitHub 又进不去了」复发的一条路。交互站主文档一律直连。
                    if (url != null && (bareNav || Interactive.isInteractive(url))) return null;''', 'intercept gate')

# ---------- ⑥ proxyViaOwnDns 全局一刀切 ----------
rep('''    private android.webkit.WebResourceResponse proxyViaOwnDns(final WebView view,
                                                              final String url, boolean main) {
        try {''',
'''    private android.webkit.WebResourceResponse proxyViaOwnDns(final WebView view,
                                                              final String url, boolean main) {
        // 0.42：「千万不要返回之前的」——主文档代发这条老路彻底掐掉。
        // 交还 WebView 直连才能拿到系统 DNS / 连接复用 / HTTP2 / 流式渲染，
        // 这本身就是最快的路；自写 socket 才是卡 10% 的元凶。
        if (!hotMainProxy) return null;
        try {''', 'proxy guard')

# ---------- ⑦ onReceivedError：不再把域名标回代理名单 ----------
rep('''                                if (NavAbort.shouldDnsRetry(code, desc)
                                        && Prefs.fastNav(MainActivity.this) && Prefs.dnsBoost(MainActivity.this)
                                        && (code == -2 || code == -5 || code == -6 || code == -8 || code == -11)
                                        && target.length() > 0) {
                                    String h = Index.hostOfCompat(target);
                                    if (h.length() > 0 && !forceProxyHosts.contains(h)) {
                                        if (!liveNav(view, genDelay)) return;   // 0.37
                                        forceProxyHosts.add(h);
                                        hideError();
                                        lastPageFinishedAt = 0L;
                                        try { view.reload(); } catch (Throwable ignore) {}
                                        Util.toast(MainActivity.this, "解析 / 连接失败，已切自研 DNS 重试 " + h);
                                        return;
                                    }
                                }''',
'''                                // 0.42：旧版这里 forceProxyHosts.add(h) + reload()，
                                // 域名被永久标进代发名单，之后每次导航都卡 10%。
                                // 现在只清缓存、走裸通道直接 load 一次，绝不回写名单、绝不 reload。
                                if (NavAbort.shouldDnsRetry(code, desc)
                                        && (code == -2 || code == -5 || code == -8 || code == -11)
                                        && target.length() > 0) {
                                    if (!liveNav(view, genDelay)) return;
                                    try { Dns.clear(); forceProxyHosts.clear(); } catch (Throwable ignore) {}
                                    bareNav = true;
                                    hideError(); lastPageFinishedAt = 0L;
                                    try { view.loadUrl(target); } catch (Throwable ignore) {}
                                    Util.toast(MainActivity.this, "解析 / 连接失败：已清 DNS 缓存，直连重试（不切代发）");
                                    return;
                                }''', 'error no add')

# ---------- ⑧ peakSlowWatch：只无损预热，不切线路不 reload ----------
repRange('''    private void peakSlowWatch(final WebView view, final Tab t, final String url) {''',
'''    private void networkDialog() {''',
'''    /**
     * 0.42 改：原来这里会 forceProxyHosts.add(host) + view.reload()，
     * 把主文档切到自写 socket 代发 → 卡在 10%。全天加速后白天也会跑到这段，
     * 所以必须改成**纯无损预热**：只补 DNS 预解析与关键子域预热，
     * 绝不改名单、绝不 reload、绝不打断 WebView 正在进行的导航。
     */
    private void peakSlowWatch(final WebView view, final Tab t, final String url) {
        if (url == null) return;
        final long gen = navGen;
        final String host = Index.hostOfCompat(url);
        if (host.length() == 0) return;
        view.postDelayed(new Runnable() {
            public void run() {
                try {
                    if (!liveNav(view, gen)) return;
                    if (curTab >= tabs.size() || tabs.get(curTab) != t) return;
                    if (t.navStart == 0 || t.peakSwitched) return;
                    if (System.currentTimeMillis() - lastPageFinishedAt < 1500) return;
                    if (t.lastProgress > Peak.slowProgressMax()) return;
                    t.peakSwitched = true;
                    // 无损加速：只预热，绝不切线路
                    try { Dns.preheat(url); } catch (Throwable ignore) {}
                    if (hotWarm) try { WarmConnect.kick(url); } catch (Throwable ignore) {}
                } catch (Throwable e) { CrashLog.appendStatic(e); }
            }
        }, Peak.slowMs());
    }

''', 'peakSlowWatch')

# ---------- ⑨ onPageStarted：不再无脑重置看门狗计时 ----------
rep('''                        // 0.39：页面内导航也会 onPageStarted，重置看门狗计时避免误判
                        progressSince = 0L; lastProgressSeen = 0;''',
'''                        // 0.42：只在**换 URL** 时重置看门狗计时。
                        // 旧版每次 onPageStarted 都清零，卡住时 WebView 重复回调同一 URL
                        // 会让计时永远归零 → 看门狗永远不触发（GitHub 又卡 10% 的第二个原因）。
                        if (!url.equals(watchUrl)) {
                            watchUrl = url;
                            progressSince = 0L; lastProgressSeen = 0;
                            watchScheduled = false;
                        }''', 'pageStarted reset')
rep('''                        try { Dns.preheat(url); } catch (Throwable ignore) {}
                        peakSlowWatch(view, t, url);          // 0.30 晚高峰慢启动抢切
                        if (Peak.active()) {
                            try { status.setVisibility(View.VISIBLE);
                                  status.setText("晚高峰优化中 · 首包 " + Peak.avgRtt() + " ms"); }
                            catch (Throwable ignore) {}
                        }''',
'''                        try { Dns.preheat(url); } catch (Throwable ignore) {}
                        // 0.42：全天加速，关键子域预解析白天也跑
                        if (hotWarm) try { WarmConnect.kick(url); } catch (Throwable ignore) {}
                        peakSlowWatch(view, t, url);          // 0.42：纯无损预热，不切线路
                        if (Peak.active()) {
                            try { status.setVisibility(View.VISIBLE);
                                  status.setText("全天加速中 · 首包 " + Peak.avgRtt() + " ms"); }
                            catch (Throwable ignore) {}
                        }''', 'pageStarted warm')

# ---------- ⑩ 看门狗 + 救援重写 ----------
repRange('''    /** 0.39：进度卡死看门狗。卡在低进度 >6s 且没有 error 回调时，主动切裸通道救一次。 */''',
'''    private void ui(final Runnable r) {''',
'''    /**
     * 0.42：进度卡死看门狗。三条复发路径全修：
     *   ① 旧版 `if (!hotInteractive) return` —— 用户关掉交互站保护，看门狗也一起失效；
     *   ② 旧版 onPageStarted 每次都清零 progressSince，重复回调让计时永远归零；
     *   ③ 旧版 `stallRescued > 0` 只允许救一次，第二次卡住就再也不管。
     * 现在：不依赖任何开关、4 秒介入、带冷却最多 3 次、每次都清 DNS 缓存与全部误标。
     */
    private void progressWatch(final WebView view, final int n) {
        if (n >= Interactive.STALL_PROGRESS) { progressSince = 0L; watchScheduled = false; return; }
        if (progressSince == 0L) progressSince = System.currentTimeMillis();
        if (watchScheduled) return;
        watchScheduled = true;
        final long gen = navGen;
        view.postDelayed(new Runnable() { public void run() {
            try {
                watchScheduled = false;
                if (!liveNav(view, gen)) return;
                if (bareNav) return;
                if (lastPageFinishedAt > progressSince) return;
                if (System.currentTimeMillis() < stallCooldownUntil) return;
                if (!Interactive.stalled(System.currentTimeMillis(), progressSince, lastProgressSeen)) return;
                rescueNavigation(view, gen);
            } catch (Throwable ignore) {}
        }}, Interactive.STALL_MS + 200L);
    }

    /** 清掉 DNS 缓存与全部代理名单误标，临时短路一切代发与注入，直接 load 一次。 */
    private void rescueNavigation(final WebView view, final long gen) {
        if (stallRescued >= 3) return;                  // 带上限，不无限 reload
        stallRescued++; stallHint++;
        stallCooldownUntil = System.currentTimeMillis() + 8000L;
        final String u = curUrl();
        try { Dns.clear(); forceProxyHosts.clear(); dnsCleanedAt = System.currentTimeMillis(); }
        catch (Throwable ignore) {}
        bareNav = true;
        progressSince = 0L; watchScheduled = false;
        hideError(); lastPageFinishedAt = 0L;
        if (!liveNav(view, gen)) return;
        try { view.loadUrl(u); } catch (Throwable ignore) {}
        try { Util.toast(MainActivity.this,
                "卡在低进度：已清 DNS 缓存与代理名单，直连重载（第 " + stallRescued + " 次 · 不切代发）"); }
        catch (Throwable ignore) {}
    }

''', 'watchdog')

# ---------- ⑪ 撤手风琴（用户「为什么要搞一个设置手风琴」） ----------
rep('''        box.addView(Util.tv(this, Accordion.note(), 10, Util.SUB));

        // 0.40：手风琴 —— 长列表折成分组，一次只展开一组。
        // 控件只是换父容器，checked / 输入都不丢，保存按钮仍读原来的局部变量。
        LinearLayout accBox = Accordion.wrap(this, box);
        ScrollView sv = new ScrollView(this); sv.addView(accBox);
        new AlertDialog.Builder(this).setTitle("设置 · 手风琴").setView(sv)''',
'''        // 0.42：用户「为什么要搞一个设置手风琴？你就不要…那个按钮」。
        // 撤掉手风琴，恢复原来的平铺长列表；也不留任何手风琴开关 / 说明按钮。
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("设置").setView(sv)''', 'accordion off')

# ---------- ⑫ 开发者面板：自定义 View + 20 个真按钮 ----------
repRange('''    /** 0.40：开发者模式里「一大堆功能」，危险项都有警告 + 二次确认 */''',
'''    private void devRun(int which) {''',
'''    /**
     * 0.42 修「开发者模式这怎么进不去啊？一显示这个就没有调试按钮」。
     * 截图实证：AlertDialog 同时 setMessage(长说明) + setItems(20 项) 时，
     * 部分 Android 主题只渲染 message + 底部按钮，**列表一个都不显示**。
     * 现在改成自定义 View：一行说明 + ScrollView 里 20 个真实 Button，
     * 不碰 setItems，按钮一定画得出来。
     */
    private void devToolsDialog() {
        if (!DevMode.enabled(this)) { Util.toast(this, "开发者模式未开启"); return; }
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        all.setPadding(p, p, p, Util.dp(this, 4));

        TextView tip = Util.tv(this, DevMode.panelNote(), 11, Util.SUB);
        tip.setPadding(0, 0, 0, Util.dp(this, 8));
        all.addView(tip);
        for (int i = 0; i < DevMode.toolCount(); i++) {
            final int which = i;
            Button b = Util.ghost(this, DevMode.label(i));
            b.setTextSize(12);
            b.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    final String danger = DevMode.TOOLS[which][2];
                    Runnable act = new Runnable() { public void run() { devRun(which); } };
                    if ("危险".equals(danger))
                        devConfirm("⚠ " + DevMode.TOOLS[which][0],
                                DevMode.TOOLS[which][1] + "\\n\\n" + DevMode.shortWarning(), act);
                    else act.run();
                }
            });
            all.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(this); sv.addView(all);
        new AlertDialog.Builder(this)
            .setTitle(DevMode.panelTitle())
            .setView(sv)
            .setNegativeButton("关闭面板", null)
            .show();
    }

''', 'devToolsDialog')

# ---------- ⑬ 面板加状态 ----------
rep('''          + "0.41 译文质量：" + TranslateQuality.note() + "\\n"''',
'''          + "0.42 加速：" + (hotAlwaysFast ? "全天" : "按时段") + " · "
          + (hotMainProxy ? "主文档代发开（实验）" : "主文档绝不代发")
          + " · DNS 缓存启动已清" + (dnsCleanedAt > 0 ? " ✓" : "") + "\\n"
          + "进度看门狗 " + Interactive.STALL_MS / 1000 + " 秒 · 本会话救援 " + stallHint + " 次\\n"
          + "0.41 译文质量：" + TranslateQuality.note() + "\\n"''', 'network panel')

open(p, 'w', encoding='utf-8').write(t)
print('patch42_main 完成')
