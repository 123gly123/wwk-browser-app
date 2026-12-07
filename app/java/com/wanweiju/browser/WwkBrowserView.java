
package com.wanweiju.browser;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * WWK 自研内核的「加载层」—— 实现 BrowserView 契约。
 *
 * 0.26 关键改动（用户：「不要是 TXT，要搞 HTML JS CSS」）：
 *   默认主视图**不再是等宽 TXT 字符帧**，改成 WwkViewRenderer —— 自研的
 *   HTML / CSS / JS → Android 原生 View 树渲染（颜色、字号、间距、圆角、图片、
 *   可点链接、自动折行），全程不碰 android.webkit.WebView。
 *   TXT 帧降级为「源码 / 调试视图」，状态栏点一下才切，且**懒生成**：
 *   正常浏览根本不算它，截图里「渲染 3584 ms」那一下从此不进主路径。
 *
 * 分工：
 *   WwkBrowserKernel  → 词法 / DOM（供渲染器复用；TXT 帧只在调试时用）
 *   WwkScript         → 自研 JS 子集，脚本改过的 DOM 体现在最终 UI
 *   WwkViewRenderer   → CSS 级联 + 原生 View 渲染（真 UI）
 *   App 层 Net        → 取字节 / 并发样式表 / 视频音乐图片登记
 *
 * 诚实边界：这是 HTML/CSS 子集，不是 Chromium。B站这类 SPA 的动态卡片由 JS 异步取，
 * 静态解析拿不到，渲染器会给出原生说明卡 + 外部浏览器出口，不假装是完整站点。
 */
public class WwkBrowserView implements BrowserView {
    private static final int MAX_CSS = 4;
    private static final int CSS_TIMEOUT = 3500;
    private static final int MAX_CACHE = 64;

    private final Activity act;
    private final LinearLayout root;
    private final TextView status, body;
    private final FrameLayout stage;
    private final ScrollView renderScroll, debugScroll;
    private final LinearLayout renderHost;

    private volatile boolean cancel = false;
    private volatile long generation = 0;
    private String currentUrl = "";
    private final List<String> history = new ArrayList<String>();
    private int pos = -1;
    /** 0.26：缓存纯 Java 的 Plan（可复用），后退 / 重复访问 0 ms 不重算 */
    private final LinkedHashMap<String, WwkViewRenderer.Plan> planCache =
        new LinkedHashMap<String, WwkViewRenderer.Plan>();
    private volatile WwkViewRenderer.Plan lastPlan;
    private volatile String lastHtml = "", lastBase = "";
    private volatile Map<String, byte[]> lastCss = new HashMap<String, byte[]>();
    private boolean debug = false;
    private int width;
    /** 0.28：自研通道是否出过完整帧；没出就自动切回系统 WebView */
    private volatile boolean planDone = false;
    private volatile long watchdogGen = 0;

    public WwkBrowserView(Activity a) {
        act = a;
        int dpW = (int) (a.getResources().getDisplayMetrics().widthPixels
                / Math.max(0.5f, a.getResources().getDisplayMetrics().density));
        width = Math.max(40, Math.min(100, dpW / 7));

        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);

        status = new TextView(a);
        status.setText("WWK 自研内核 · 原生 View 渲染 · 点此看源码帧");
        status.setTextSize(10);
        status.setTextColor(Util.SUB);
        int p = Util.dp(a, 8);
        status.setPadding(p, Util.dp(a, 3), p, Util.dp(a, 3));
        status.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleDebug(); }
        });
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        stage = new FrameLayout(a);
        // 真 UI 主视图
        renderHost = new LinearLayout(a);
        renderHost.setOrientation(LinearLayout.VERTICAL);
        renderScroll = new ScrollView(a);
        renderScroll.setBackgroundColor(Color.WHITE);
        renderScroll.addView(renderHost, new ScrollView.LayoutParams(-1, -2));
        stage.addView(renderScroll, new FrameLayout.LayoutParams(-1, -1));
        // 调试 / 源码帧：默认隐藏，懒生成
        body = new TextView(a);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextSize(11);
        body.setTextColor(Util.TEXT);
        body.setTextIsSelectable(true);
        body.setPadding(p, p, p, p);
        debugScroll = new ScrollView(a);
        debugScroll.setBackgroundColor(Util.CARD);
        debugScroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        debugScroll.setVisibility(View.GONE);
        stage.addView(debugScroll, new FrameLayout.LayoutParams(-1, -1));
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    @Override public View asView() { return root; }
    @Override public android.webkit.WebView webView() { return null; }
    @Override public String id() { return Kernel.CUSTOM; }
    @Override public String note() {
        return "WWK 自研内核 · 0.26 原生 View 渲染（HTML/CSS/JS → 真 UI，不是 TXT 帧）"
             + " · 不碰系统 WebView · JS 子集可改 DOM · TXT 帧仅调试用";
    }
    @Override public String url() { return currentUrl; }

    @Override public void load(String u) {
        if (u == null || u.trim().length() == 0) return;
        String t0 = u.trim();
        final String target = Net.isUrl(t0) ? t0 : "https://" + t0;
        cancel = false;
        currentUrl = target;
        planDone = false;
        final long wg = ++watchdogGen;
        // 0.28：4 秒还没出完整帧 → 不再让用户干等占位文字，直接切系统 WebView
        root.postDelayed(new Runnable() {
            public void run() {
                if (!planDone && wg == watchdogGen && target.equals(currentUrl)) {
                    RenderHealth.fail(act, target, RenderHealth.TIMEOUT);
                    if (Prefs.autoFallback(act)) Fallback.now(act, target);
                }
            }
        }, 4000);
        if (pos < 0 || pos >= history.size() - 1 || !target.equals(history.get(pos))) {
            while (history.size() > pos + 1) history.remove(history.size() - 1);
            history.add(target); pos = history.size() - 1;
        }
        loadInternal(target);
    }

    private void loadInternal(final String target) {
        final long gen = ++generation;
        if (!debug) { debugScroll.setVisibility(View.GONE); renderScroll.setVisibility(View.VISIBLE); }

        WwkViewRenderer.Plan cached = planCache.get(target);
        if (cached != null) {
            lastTiming = Timing.cached(shortHost(target));
            lastPlan = cached;
            inflatePlan(cached);
            setStatus("WWK 自研内核 · Plan 缓存 0 ms · " + shortHost(target));
            return;
        }

        final int prof = SiteProfile.profile(target);
        setStatus("WWK 自研内核 · " + SiteProfile.profileName(target) + " · " + shortHost(target));
        // 0.28：占位只留一行小字，不再把整页导航词倒给用户
        showPartial("正在打开…");

        FastRender.submit(new Runnable() {
            public void run() {
                Timing.begin(shortHost(target));
                try {
                    byte[] raw = FastRender.bytesGet(target);
                    String base = target;
                    if (raw != null && raw.length > 0) {
                        // 字节缓存命中：不发请求，直接解析
                    } else {
                        int to = prof == SiteProfile.CANVAS ? 8000 : 15000;
                        Net.Page page = Net.fetch(target, to);
                        if (cancel || gen != generation) return;
                        raw = page.data;
                        base = (page.finalUrl != null && page.finalUrl.length() > 0) ? page.finalUrl : target;
                        FastRender.bytesPut(target, raw);
                    }
                    if (cancel || gen != generation) return;
                    final String html = Util.decode(raw);
                    final String fbase = base;
                    long p0 = System.currentTimeMillis();
                    MediaSaver.put(target, html);
                    VideoSaver.put(target, html);
                    lastHtml = html; lastBase = fbase;

                    // 0.28：不再输出「首屏」纯文本（截图里那一大坨），
                    // 直接等最终 Plan；出不来由 watchdog 切系统 WebView。
                    long r0 = System.currentTimeMillis();
                    Map<String, byte[]> css = FastRender.stylesParallel(
                            FastRender.cssUrls(html, fbase, MAX_CSS), CSS_TIMEOUT);
                    lastCss = css;
                    if (cancel || gen != generation) return;
                    WwkViewRenderer.Plan plan = WwkViewRenderer.plan(html, css, fbase);

                    // 画布站 / 取回异常：真 UI 里插一张原生说明卡，绝不退回 TXT 整页
                    if (prof == SiteProfile.CANVAS) {
                        String brief = SiteGuard.fallback(fbase, "画布站由 WWK 文本模式承接", width);
                        plan.root.kids.add(0, WwkViewRenderer.noticeCard(fbase, brief));
                    }
                    if (plan.nodes <= 2) {
                        // 0.31：SPA 静态 HTML 没节点 = 这一帧就是坏的。
                        // 记一次健康失败；开了自动切回就当场交给系统 WebView 跑 JS。
                        RenderHealth.fail(act, target, RenderHealth.EMPTY);
                        if (Prefs.autoFallback(act)) { Fallback.now(act, target); return; }
                        plan.root.kids.add(WwkViewRenderer.noticeCard(fbase,
                            "服务端返回的静态 HTML 几乎没有可渲染节点。\n"
                          + "内容多半由前端 JS 生成；点「外部浏览器打开当前页」看完整站点。"));
                    }

                    Timing.mark("parse", Math.max(0, r0 - p0));
                    Timing.mark("render", System.currentTimeMillis() - r0);
                    if (cancel || gen != generation) return;
                    lastTiming = Timing.end();
                    lastPlan = plan;
                    putCache(target, plan);
                    // 0.27：页面完成后后台预取同域链接 + 预连接，点下一条直接命中缓存
                    try { WarmConn.prefetch(html, fbase); } catch (Throwable ignore) {}
                    inflatePlan(plan);
                    setStatus("WWK 自研内核 · 原生 View " + plan.nodes + " 节点"
                            + (plan.scripts > 0 ? " · JS " + plan.scripts + " 语句" : "")
                            + " · " + shortHost(target) + "\n" + (lastTiming == null ? "" : lastTiming.line()));
                } catch (Throwable e) {
                    Timing.end();
                    if (cancel || gen != generation) return;
                    // 0.28：按版本需求调整（注释已中性化，不收录对话原文）
                    CrashLog.appendStatic(e);
                    RenderHealth.fail(act, target, RenderHealth.EXCEPTION + "：" + e.getClass().getSimpleName());
                    if (Prefs.autoFallback(act)) { Fallback.now(act, target); return; }
                    String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    // 0.25/0.26：失败也出**原生 UI 说明卡**，不弹空白错误页
                    WwkViewRenderer.Plan plan = new WwkViewRenderer.Plan();
                    plan.url = target;
                    plan.root.kids.add(WwkViewRenderer.noticeCard(target,
                            prof == SiteProfile.CANVAS
                                ? SiteGuard.fallback(target, msg, width)
                                : "这一轮没能取回页面内容，但页面已打开，不是空白页。\n原因：" + msg
                                  + "\n\n可点「外部浏览器打开当前页」，或稍后重试。"));
                    lastPlan = plan;
                    inflatePlan(plan);
                    setStatus("WWK 自研内核 · 已给出可读说明卡（" + shortHost(target) + "）");
                }
            }
        });
    }

    private void inflatePlan(final WwkViewRenderer.Plan plan) {
        planDone = true;
        root.post(new Runnable() {
            public void run() {
                try {
                    renderHost.removeAllViews();
                    View v = WwkViewRenderer.inflate(act, plan, new WwkViewRenderer.OnLink() {
                        public void open(String u) { load(u); }     // 站内链接仍走自研内核
                    });
                    renderHost.addView(v, new LinearLayout.LayoutParams(-1, -2));
                    renderScroll.scrollTo(0, 0);
                    RenderHealth.success(act);                       // 0.31 一帧真好才算好
                } catch (Throwable e) {
                    // 0.31：以前这里只记日志，用户看到的就是「渲染经常坏」还不会切
                    CrashLog.appendStatic(e);
                    RenderHealth.fail(act, currentUrl, RenderHealth.INFLATE + "：" + e.getClass().getSimpleName());
                    if (Prefs.autoFallback(act)) Fallback.now(act, currentUrl);
                }
            }
        });
    }

    /** 阶段 0/1 的轻量帧也是原生 TextView，不是等宽字符画 */
    private void showPartial(final String s) {
        root.post(new Runnable() {
            public void run() {
                try {
                    renderHost.removeAllViews();
                    TextView t = new TextView(act);
                    t.setText(s);
                    t.setTextSize(15);
                    t.setTextColor(Color.parseColor("#1b1f27"));
                    t.setPadding(Util.dp(act, 12), Util.dp(act, 10), Util.dp(act, 12), Util.dp(act, 10));
                    t.setTextIsSelectable(true);
                    renderHost.addView(t, new LinearLayout.LayoutParams(-1, -2));
                } catch (Throwable e) { CrashLog.appendStatic(e); }
            }
        });
    }

    /** 状态栏点一下：切到「源码 / TXT 帧」调试视图，懒生成，不进主路径 */
    private void toggleDebug() {
        debug = !debug;
        if (debug) {
            renderScroll.setVisibility(View.GONE);
            debugScroll.setVisibility(View.VISIBLE);
            final String h = lastHtml, b = lastBase;
            final Map<String, byte[]> c = lastCss;
            FastRender.submit(new Runnable() {
                public void run() {
                    final String frame;
                    try {
                        frame = new WwkBrowserKernel.Kernel(
                                FastRender.stripHeavy(h), c, width).frame();
                    } catch (Throwable e) { return; }
                    root.post(new Runnable() {
                        public void run() { try { body.setText(frame); } catch (Throwable ignore) {} }
                    });
                }
            });
            setStatus("WWK 自研内核 · 源码 / TXT 调试帧（点此回原生渲染）");
        } else {
            debugScroll.setVisibility(View.GONE);
            renderScroll.setVisibility(View.VISIBLE);
            setStatus("WWK 自研内核 · 原生 View 渲染 · 点此看源码帧");
        }
    }

    /** 最近一次分段计时，MainActivity 的「请求耗时」菜单读它 */
    public volatile Timing.T lastTiming;
    public Timing.T timing() { return lastTiming; }

    private void setStatus(final String s) {
        root.post(new Runnable() {
            public void run() { try { status.setText(s + (debug ? "" : "  ·  点此看源码帧")); } catch (Throwable e) {} }
        });
    }

    private String shortHost(String u) {
        String h = Index.hostOfCompat(u);
        return h.length() > 0 ? h : "本地";
    }

    private void putCache(String u, WwkViewRenderer.Plan p) {
        try {
            if (planCache.size() >= MAX_CACHE) {
                java.util.Iterator<String> it = planCache.keySet().iterator();
                if (it.hasNext()) { it.next(); it.remove(); }
            }
            planCache.put(u, p);
        } catch (Throwable e) {}
    }

    @Override public void stop() { cancel = true; generation++; }

    @Override public void reload() {
        if (currentUrl.length() == 0) return;
        try { planCache.remove(currentUrl); FastRender.bytesRemove(currentUrl); } catch (Throwable e) {}
        cancel = false;
        loadInternal(currentUrl);
    }

    @Override public boolean canGoBack() { return pos > 0; }

    @Override public void goBack() {
        if (!canGoBack()) return;
        pos--;
        String u = history.get(pos);
        currentUrl = u;
        cancel = false;
        loadInternal(u);
    }

    @Override public void destroy() {
        cancel = true;
        generation++;
        try { planCache.clear(); history.clear(); } catch (Throwable e) {}
        pos = -1;
    }
}

