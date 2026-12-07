# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, count=1):
    global t
    assert old in t, tag
    t = t.replace(old, new, count)

# ---------- ① 字段 ----------
rep('''    private volatile boolean hotMainProxy = false, hotAlwaysFast = true;
    private volatile long dnsCleanedAt = 0L;''',
'''    private volatile boolean hotMainProxy = false, hotAlwaysFast = true;
    private volatile long dnsCleanedAt = 0L;
    /** 0.43：当前页命中 Windy / 画布站快车道 → 所有子资源请求第一行短路 */
    private volatile String fastLaneHost = "";
    private volatile int fastLaneSkipped = 0;''', 'fields')

# ---------- ② shouldInterceptRequest 第一行短路 ----------
rep('''            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                try {
                    // 0.32：GitHub 轻加载（可关）。''',
'''            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                try {
                    // 0.43：Windy「打开太慢」的主因之一 —— 几百个瓦片 / 纹理请求
                    // 每个都要跑 cleanUrl / 纯净判定 / 广告规则 / DNS / HLS，
                    // 同步 JNI 回调里累积就是秒级开销。命中快车道整页直接放行，
                    // 连 URL 解析都不做。主文档 0.42 本就直连，不代发。
                    if (fastLaneHost.length() > 0) { fastLaneSkipped++; return null; }
                    // 0.32：GitHub 轻加载（可关）。''', 'intercept first line')

# ---------- ③ openUrl：设置快车道 + 立即并发预热 Windy 全域 ----------
rep('''            pendingNav = u;
            navGen++;                       // 0.37：旧页所有迟到的 reload 从此失效''',
'''            pendingNav = u;
            // 0.43：Windy 快车道 + 地址栏一输入就把 5 个子域全部并发预解析
            fastLaneHost = SiteProfile.isFastLane(u) ? Index.hostOfCompat(u) : "";
            if (fastLaneHost.length() > 0) {
                if (hotWarm) try { WarmConnect.kickFast(u); } catch (Throwable ignore) {}
            }
            navGen++;                       // 0.37：旧页所有迟到的 reload 从此失效''', 'openUrl fastlane')

# ---------- ④ onPageStarted：页面内导航也更新快车道，Windy 状态栏 ----------
rep('''                        addr.setText(url); t.url = url;
                        t.navStart = t0; t.lastProgress = 0;''',
'''                        addr.setText(url); t.url = url;
                        // 0.43：页面内导航 / 后退也要重判快车道，
                        // 离开 Windy 后必须立刻关掉，别把别的站也短路了。
                        fastLaneHost = SiteProfile.isFastLane(url) ? Index.hostOfCompat(url) : "";
                        if (fastLaneHost.length() > 0 && hotWarm)
                            try { WarmConnect.kickFast(url); } catch (Throwable ignore) {}
                        t.navStart = t0; t.lastProgress = 0;''', 'pageStarted fastlane')
rep('''                        if (Peak.active()) {
                            try { status.setVisibility(View.VISIBLE);
                                  status.setText("全天加速中 · 首包 " + Peak.avgRtt() + " ms"); }
                            catch (Throwable ignore) {}
                        }''',
'''                        if (Peak.active()) {
                            try { status.setVisibility(View.VISIBLE);
                                  status.setText(fastLaneHost.length() > 0
                                      ? "Windy 快车道 · 已并发预热 " + WarmConnect.windyTargetCount()
                                        + " 个子域 · 全页零判定直连"
                                      : "全天加速中 · 首包 " + Peak.avgRtt() + " ms"); }
                            catch (Throwable ignore) {}
                        }''', 'status windy')

# ---------- ⑤ onPageFinished：Windy / 纯净站一个脚本都不注入 ----------
rep('''                        final boolean pure = SiteProfile.pure(url, Prefs.pureAi(MainActivity.this));''',
'''                        final boolean pure = SiteProfile.pure(url, Prefs.pureAi(MainActivity.this));
                        // 0.43：Windy 这类画布站连 light 翻译 / light 懒加载都不注入。
                        // 旧版 pure 仍会注入两个 light 脚本，WebGL 主线程被抢，
                        // 这就是「Windy 太慢」的另一半。翻译是用户主动点的，
                        // 但画布站首屏优先让给网页自己，一个脚本都不塞。
                        final boolean noInject = pure || fastLaneHost.length() > 0;''', 'noInject')
rep('''                        if (hotSticky && url != null && url.startsWith("http")) {''',
'''                        if (hotSticky && !noInject && url != null && url.startsWith("http")) {''', 'sticky noinject')
rep('''                        if (hotLazy && !interactive && !wasBare && url != null && url.startsWith("http")) {''',
'''                        if (hotLazy && !interactive && !noInject && !wasBare
                                && url != null && url.startsWith("http")) {''', 'lazy noinject')
# 纯净站每次弹 toast 也省掉
rep('''                                String why = SiteProfile.why(url);
                                if (why.length() > 0) try { Util.toast(MainActivity.this, why); }
                                    catch (Throwable ignore) {}''',
'''                                // 0.43：不再每次 onPageFinished 弹一次 toast（干扰 + 耗时）''', 'pure toast')

# ---------- ⑥ 网络面板：Windy 专项状态 ----------
rep('''          + "0.43 打开速度：启动预热 " + WarmConnect.commonCount() + " 个常用域 · GitHub 关键子域 "
          + WarmConnect.extraCount("github.com") + " 个 · 无损预热 " + Peak.slowMs() + " ms\\n"''',
'''          + "0.43 打开速度：启动并发预热 " + WarmConnect.commonCount() + " 个常用域（含 Windy "
          + WarmConnect.windyCommonCount() + " 个）· GitHub 关键子域 "
          + WarmConnect.extraCount("github.com") + " 个 · 8 线程池 · 无损预热 " + Peak.slowMs() + " ms\\n"
          + "Windy 快车道：本会话短路 " + fastLaneSkipped + " 个子资源判定 · "
          + (fastLaneHost.length() > 0 ? "当前页生效中" : "当前页未命中") + "\\n"
          + SiteProfile.fastLaneNote() + "\\n"''', 'network windy')

open(p, 'w', encoding='utf-8').write(t)
print('patch43b_main 完成')
