
package com.wanweiju.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.text.TextWatcher;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements PreviewAny.Host {
    private EditText addr, homeSearch;
    private TextView status;
    private LinearLayout homeView, resultsView, tabStrip, bottomBar, suggestBox, topBar, rootView;
    /** 0.24 半全屏：底栏整个移出视图树（隐藏且不可点），顶栏压成细条 */
    private boolean semiFull = false;
    private int bottomIndex = -1;
    private View tabStripHost, semiExitBtn;
    private boolean suppressSuggest = false;
    private FrameLayout webBox;
    /** 0.18 全屏视频：WebChromeClient 的 custom view 挂到 decor 上，隐藏系统栏 */
    private FrameLayout fullscreenHost;
    private View fullscreenView;
    private android.webkit.WebChromeClient.CustomViewCallback fullscreenCallback;
    private int savedSystemUi;
    private View errorOverlay;
    private ScrollView resultsScroll;
    private String lastArticle = "";
    private Crawler.Job running;

    /** 每个标签持有自己的内核视图；一旦 addView 就永不 detach，靠 visibility 切换 */
    private static class Tab {
        String title = "首页", url = "", loadingUrl = "";
        BrowserView bv = null;                 // 0.26：唯一自研内核视图，只 addView 一次
        int retries = 0;          // 打不开时自动换协议 / UA 的尝试次数，最多 1 次
        long navStart = 0;        // 0.30 本次导航起点，用于 RTT 采样
        int lastProgress = 0;     // 0.30 慢启动判定
        boolean peakSwitched = false;
        Tab(String t) { title = t; }
    }
    private final List<Tab> tabs = new ArrayList<Tab>();
    private int curTab = 0;
    /** 0.18：结果页「显示全部」开关，新搜索时重置 */
    private boolean showAllResults = false;
    /** 0.37 结果页懒加载：首屏只画 20 行，滚到底再追加；新查询会 detach */
    private LazyResults lazyResults = null;
    /** 最近一次页面成功加载时刻：用于「错误回调延迟确认」，避免子资源失败误弹错误页 */
    private volatile long lastPageFinishedAt = 0L;
    /**
     * 0.13：本次导航的 URL（含页面内点链接产生的第二次导航）。
     * 旧版只用 t.loadingUrl 判断主文档，页面内导航匹配不上 → 不代理 → 交还 WebView
     * → 系统 DNS 解析 m.sogou.com.web 失败 → ERR_NAME_NOT_RESOLVED(-2)。
     */
    private volatile String pendingNav = "";
    /** 0.37 导航代次：每次新导航 +1，旧页迟到的 reload 一律丢弃 */
    private volatile long navGen = 0;
    private volatile boolean hotLazy = true, hotWarm = true;
    /* 0.39：进度看门狗 —— 卡在 <30% 超过 6 秒说明主文档被挂着（常是代发 socket），
       而且 WebView 压根不报 error，0.38 的 NavAbort 没机会触发。 */
    private volatile long progressSince = 0L;
    private volatile int lastProgressSeen = 0;
    private volatile boolean bareNav = false, hotInteractive = true;
    /* 0.48：GitHub 小白助手的一次性状态；-1 = 未激活 */
    private static final int REQ_WEB_FILE = 7730, REQ_GH_FILE = 7731;
    private volatile int ghAssistMode = -1;
    private volatile boolean ghCreatePending = false, ghCreateReadme = true;
    private volatile boolean ghAfterCreate = false;
    private volatile String ghFillName = "", ghFillContent = "";
    /* 0.49：用户名与仓库名都必填，不再猜「最新仓库」 */
    private volatile String ghAssistOwner = "", ghAssistRepo = "";
    private Runnable statusHide = null;
    /* 0.50：助手流程状态机 + Pages 操作 + 令牌直连 */
    private static final int REQ_API_FILE = 7732;
    /** 0.51：先预览再决定要不要传 */
    private static final int REQ_FILE_PREVIEW = 7733;
    /** 0.109：导出 / 导入改用独立请求码。旧版硬编码 7731 / 7732 与
     *  REQ_GH_FILE / REQ_API_FILE 撞号，词库文件选择回来会被误判成导出目标覆盖写备份。 */
    private static final int REQ_BACKUP_EXPORT = 7740, REQ_BACKUP_IMPORT = 7741;
    /** 0.120：扫码页回传 URL；不与备份 / 词库 / 预览的请求码撞号 */
    private static final int REQ_QR_SCAN = 7742;
    /** 0.121：选完文件直接进编辑，不再绕 FileActivity 列表 */
    private static final int REQ_OPEN_EDIT = 7743;
    /** 0.145：WebView 原生 <input type=file> 回调（真机 framework API 21+ 提供，
     *  编译期用同名桩类；回调不依赖任何 JS 注入，不受安全模式 / 纯净模式 / 翻译影响）。 */
    private static final int REQ_WEB_FILE_NATIVE = 7746;
    private android.webkit.ValueCallback<android.net.Uri[]> webFileCb = null;
    private boolean pendingBackupWithLogin = true;
    private byte[] pendingImportBytes = null;
    private volatile int previewTarget = -1;
    private static final int FLOW_NONE = 0, FLOW_PUBLISH = 1, FLOW_SITEFILE = 2;
    private static final int STAGE_NONE = 0, STAGE_GO_NEW = 1, STAGE_FILL = 2,
            STAGE_GO_PAGES = 3, STAGE_PAGES = 4, STAGE_DONE = 5;
    private volatile int ghFlow = FLOW_NONE, ghStage = STAGE_NONE;
    private volatile String ghPagesAction = "", ghPagesDomain = "";
    private volatile String ghSiteFile = "", ghSiteContent = "";
    private volatile boolean ghAutoCommit = true, ghWebAutoCreate = true;
    /** 0.46：GitHub 裸域失败只自动试一次 www.github.com，带预算防循环 */
    private volatile boolean ghAltTried = false;
    /** 0.51 ⑮：shouldInterceptRequest 在 IO 线程跑，这里存一份页面 URL 快照，不碰 UI */
    private volatile String sniffPage = "";
    /* 0.56：音频嗅探导入。IO 线程只去重 + post，UI 线程才建底部条 */
    private final java.util.Set<String> audioOffered =
        java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    private volatile View audioPromptBar = null;
    private volatile String audioPromptUrl = "";
    private volatile int stallRescued = 0;
    private volatile int stallHint = 0;
    /* 0.42：看门狗不再被重复 onPageStarted 一直重置；主文档代发全局默认关；加速全天开 */
    private volatile String watchUrl = "";
    private volatile boolean watchScheduled = false;
    private volatile long stallCooldownUntil = 0L;
    private volatile boolean hotMainProxy = false, hotAlwaysFast = true;
    private volatile long dnsCleanedAt = 0L;
    /** 0.43：当前页命中 Windy / 画布站快车道 → 所有子资源请求第一行短路 */
    private volatile String fastLaneHost = "";
    private volatile int fastLaneSkipped = 0;
    private boolean liveNav(WebView view, long gen) {
        if (navGen != gen) return false;
        try {
            return curTab < tabs.size() && tabs.get(curTab).bv != null
                && tabs.get(curTab).bv.webView() == view;
        } catch (Throwable e) { return false; }
    }
    /**
     * 0.17 快导航：默认让 WebView 自己走（系统 DNS + 连接复用 + HTTP/2 + 流式渲染），
     * 主文档不再由 App 代发一遍 —— 这是 Windy 这类重站「太慢」的主因。
     * 只有当某 host 真的报过 DNS/连接/握手错误，才加入此集合，
     * 下次 reload 时对该 host 强制走自研 DNS 代理兜底。
     */
    private final java.util.Set<String> forceProxyHosts =
        java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    /**
     * 0.18 热路径缓存：shouldInterceptRequest 每个资源都会跑，之前每次都读 SharedPreferences
     * （IO + 锁），Windy 这种一次几百个瓦片/纹理请求时累积很明显。
     * 改成页面创建 / 设置保存时刷一次到 volatile 字段，资源回调只读内存。
     */
    private volatile boolean hotAds, hotDns, hotFast, hotHq, hotPure;
    /** 0.28：默认安全模式 —— WebView 直连，不拦不注入不代发，最快最稳 */
    private volatile boolean hotSafe = true;
    /** 0.29 用户主动开启的网页翻译（默认关；独立于安全模式注入） */
    private volatile boolean hotWebTranslate = false;
    /** 0.30 晚高峰：热字段，资源回调只读内存 */
    private volatile boolean hotPeak = true;
    /* ---- 0.32 右上角英文提示 / GitHub 轻加载 ---- */
    private volatile boolean hotHint = true, hotGithubLite = true;
    private LinearLayout translateChip;
    private TextView translateChipText;
    private volatile String langHintUrl = "";
    private volatile boolean pageTranslated = false;
    /** × 关掉的站点，整个会话都不再弹（设置里可重置） */
    private final java.util.Set<String> hintOffHosts =
        java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    /* ---- 0.33 国外兼容 / 语言随系统 ---- */
    private volatile boolean hotFollowLang = true;
    private volatile int hotForeignMode = Foreign.AUTO;
    /* ---- 0.35 网页翻译：手动触发、双向、开源源 ---- */
    private volatile boolean hotAutoProbe = false, hotStrict = false;
    /** 0.107：打开网页默认翻成中文（英→中），不用先点「翻译网页」 */
    private volatile boolean hotAutoZh = true;
    /** 用户点「还原原文」只抑制当前这一页，换页 / 刷新恢复默认自动翻译 */
    private volatile String suppressAutoUrl = "";
    private volatile int hotDir = Bilingual.EN2ZH;
    private volatile int hotEngine = OpenTranslate.BUILTIN;
    /** 0.36 内置公共翻译引擎池，默认开 */
    private volatile boolean hotPublicEngines = true;
    /** 0.37 持续翻译：点过一次就跨页面 / SPA 一直翻，直到主动关（写 Prefs，重启也记得） */
    private volatile boolean hotSticky = false;
    /** 每个标签只允许切一次，避免反复 detach/attach 触发 native 崩溃 */
    private final java.util.HashSet<Integer> fellBack = new java.util.HashSet<Integer>();
    private volatile int hotDnsScope;
    private void refreshHotPrefs() {
        try {
            hotAds = Prefs.blockAds(this);
            hotDns = Prefs.dnsBoost(this);
            hotFast = Prefs.fastNav(this);
            hotHq = Prefs.maxQuality(this);
            hotDnsScope = Prefs.dnsScope(this);
            hotPure = Prefs.pureAi(this);
            hotSafe = Prefs.isSystem(this) || Prefs.autoFallback(this);
            hotWebTranslate = Prefs.webTranslate(this);
            // 0.138：翻译总闸 + 白名单 / 黑名单从 Prefs 灌进进程内规则表
            TranslateGate.master = hotWebTranslate;
            TranslateGate.load(Prefs.raw(this,"translateWhite",""));
            WebBlack.load(Prefs.raw(this,"webBlack",""));
            hotHint = Prefs.autoTranslateHint(this);
            hotGithubLite = Prefs.githubLite(this);
            hotFollowLang = Prefs.followSystemLang(this);
            hotForeignMode = Foreign.modeOf(Prefs.foreignUa(this));
            hotAutoProbe = Prefs.autoProbe(this);          // 0.35 默认 false：不再有自动弹窗
            hotDir = Bilingual.dirOf(Prefs.translateDir(this));
            hotStrict = Prefs.translateStrict(this);
            hotEngine = OpenTranslate.modeOf(Prefs.openTranslateMode(this));
            OpenTranslate.configure(hotEngine,
                    Prefs.openTranslateEndpoint(this), Prefs.openTranslateLexicon(this));
            hotPublicEngines = Prefs.publicEngines(this);
            EngineHub.setEnabled(hotPublicEngines);
            hotSticky = Prefs.translateSticky(this);   // 0.37：用户意愿，跨页面保持
            hotAutoZh = Prefs.autoTranslateZh(this);   // 0.107：默认 true，打开网页即翻成中文
            hotLazy = Prefs.lazyMedia(this);           // 0.37：屏外图片/iframe 滑到才加载
            hotWarm = Prefs.warmPreload(this);         // 0.37：关键子域预解析
            hotInteractive = Prefs.interactiveGuard(this);   // 0.39：SPA 交互站零常驻注入
            // 0.44：按站点规则从磁盘载入（用户勾选的域名，重启仍在）
            try { PerSiteRules.load(Prefs.perSiteRules(this)); } catch (Throwable ignore) {}
            hotMainProxy = Prefs.mainProxyEnabled(this);     // 0.42：默认 false，主文档绝不代发
            hotAlwaysFast = Prefs.alwaysFast(this);          // 0.42：默认 true，白天也加速
            TranslateBridge.setConfig(hotDir, hotStrict, Prefs.fullTranslate(MainActivity.this));
            // 0.108：权限一改立刻重注入，不用等下一页
            SitePerms.setOnChange(new Runnable() { public void run() {
                ui(new Runnable() { public void run() { reapplyInputAndPerms(); } });
            }});
            // 0.33：Net 的抓取器 / IP 直连与 WebView 主文档共用这两份静态值
            LocaleKit.setFollowSystem(hotFollowLang);
            Foreign.setMode(hotForeignMode);
            hotPeak = Prefs.peakBoost(this);
            Peak.setEnabled(hotPeak);
            Peak.setForced(Prefs.peakForced(this));
            Peak.setWindow(Prefs.peakStart(this), Prefs.peakEnd(this));
            Peak.setAlwaysFast(hotAlwaysFast);   // 0.42：不再只看 19–24 点
        } catch (Throwable e) {
            hotAds = false; hotDns = false; hotFast = true; hotHq = true; hotDnsScope = 0;
            hotPure = true; hotSafe = true; hotWebTranslate = false; hotPeak = true;
            hotHint = true; hotGithubLite = true;
            hotFollowLang = true; hotForeignMode = Foreign.AUTO;
            hotAutoProbe = false; hotStrict = false;
            hotDir = Bilingual.EN2ZH; hotEngine = OpenTranslate.BUILTIN;
            LocaleKit.setFollowSystem(true); Foreign.setMode(Foreign.AUTO);
            OpenTranslate.configure(OpenTranslate.BUILTIN, "", "");
            hotPublicEngines = true; EngineHub.setEnabled(true);
            hotSticky = false; hotAutoZh = true; hotLazy = true; hotWarm = true; hotInteractive = true;
            hotMainProxy = false; hotAlwaysFast = true; Peak.setAlwaysFast(true);
            PerSiteRules.clear();
            TranslateBridge.setConfig(Bilingual.EN2ZH, false, Prefs.fullTranslate(MainActivity.this));
        }
    }
    /** 防止 javascript: 注入再次触发 onPageFinished 造成重复注入 */
    private final java.util.WeakHashMap<WebView, String> injected = new java.util.WeakHashMap<WebView, String>();

    /** 0.12 DNS 修复代理的小资源内存缓存（URL → 字节），避免每个图标都重跑一遍网络 */
    private static final class Cached {
        byte[] data; String mime, enc; long at;
        Cached(byte[] d, String m, String e) { data = d; mime = m; enc = e; at = System.currentTimeMillis(); }
        boolean fresh() { return System.currentTimeMillis() - at < 5 * 60 * 1000L; }
    }
    private final java.util.Map<String, Cached> dnsCache =
        java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, Cached>(64, 0.75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Cached> e) { return size() > 192; }
        });

    /** 0.101：进前台即挂当前 Activity、主线程申请通知权限、补弹后台期间的完成消息 */
    @Override protected void onResume() {
        super.onResume();
        Ui.attach(this);
        NoticePerm.attach(this);
        DownloadNotice.showPending(this);
    }

    @Override protected void onPause() {
        // 0.103：「仅使用时允许」退到后台即失效，不跨会话、不落盘
        try { SitePerms.clearWhile(); } catch (Throwable ignore) {}
        Ui.detach(this);
        super.onPause();
    }

    @Override protected void onCreate(Bundle b) {
        try { requestWindowFeature(android.view.Window.FEATURE_NO_TITLE); } catch (Throwable ignore) {}
        super.onCreate(b);
        ProConfig.sync(this);          // 0.92：把 Pro 开关灌进内存态，供 Dns / FastRender 等静态层读
        ProConfig.markSynced();
        PlusConfig.sync(this);         // 0.95：Plus 档同样灌进内存态，下载引擎静态层直接读
        // 0.118：上次被划掉后台 / 进程被回收的自研任务，自动改成「已暂停」并写进记录
        try { DownloadBook.autoPauseStale(this); } catch (Throwable ignore) {}
        // 0.119：系统下载器是独立进程，不误标暂停，回查它的真实状态补进度 / 补完成记录
        try { SysDownload.sync(this); } catch (Throwable ignore) {}
        // 0.69：恢复开发者面板里设过的 DNS 调试值（普通用户永远是默认值）
        try {
            Dns.setTtlMs(Prefs.dnsTtlMs(this));
            Dns.setPreferredUp(Prefs.dnsPreferredUp(this));
        } catch (Throwable ignore) {}
        Theme.apply(this);      // 0.48：深色/浅色/跟随系统，必须在任何 UI 构建之前
        Prefs.migrate(this);    // 0.16：升级旧 6 源 / 旧检索模式，纯本地一次性
        // 0.28：上次崩过 → 这次启动直接默认系统 WebView，不再赌自研通道
        try {
            if (Prefs.consumeCrashed(this)) {
                Prefs.setKernel(this, Kernel.SYSTEM);
                try { Util.toast(this, "上次自研内核异常，已自动切回系统 WebView"); } catch (Throwable ignore) {}
            }
        } catch (Throwable ignore) {}
        refreshHotPrefs();
        // 0.42：按版本需求调整（注释已中性化，不收录对话原文）
        // 旧版把失败域名**永久**写进 forceProxyHosts，主文档改走自写 socket 代发，
        // 连 GitHub 不通就永远不返回 → 进度卡在 10%、WebView 还不报错。
        // 启动即清 DNS 缓存与全部误标，且新逻辑永不再回写名单。
        try { Dns.clear(); forceProxyHosts.clear(); dnsCleanedAt = System.currentTimeMillis(); }
        catch (Throwable ignore) {}
        // 0.35：GitHub raw 词库缓存重新导入（重启后不用再联网）
        try {
            Bilingual.clearUser();
            String cached = Prefs.openTranslateLexiconCache(this);
            if (cached.length() > 0) Bilingual.importTxt(cached);
        } catch (Throwable ignore) {}
        // 0.30：Lexicon 首次类加载实测 266ms（8623 条解析 + 3 个 Map）。
        // 0.29 把它放在 onCreate 主线程，直接拖慢冷启动 / 首个页面。挪到后台。
        Thread lex = new Thread(new Runnable() {
            public void run() {
                // 0.36：先灌内置 ECDICT 5.3 万条，再灌用户词库（用户可覆盖）
                try { Ecdict.load(MainActivity.this);
                      WebCorpus.load(MainActivity.this); } catch (Throwable ignore) {}
                try { Lexicon.importTxt(Prefs.userDict(MainActivity.this)); }
                catch (Throwable ignore) {}
                // 0.36：后台探测内置公共翻译引擎，真能连的才进池，不阻塞冷启动
                try { EngineHub.kick(); } catch (Throwable ignore) {}
            }
        }, "wwj-lexicon-init");
        lex.setDaemon(true); lex.start();
        // 0.43：启动时后台把 GitHub / docs / raw / assets 等常用域的 DNS 暖起来，
        // 第一次打开不用等页面里逐个资源现查。纯后台线程，不拖冷启动。
        if (hotWarm) try { WarmConnect.kickCommon(); } catch (Throwable ignore) {}
        try { Dns.setSelfPrimary(Prefs.selfDns(this)); } catch (Throwable ignore) {}      // 0.18：热路径配置缓存
        buildUi();
        tabs.add(new Tab("首页"));
        renderTabs();
        showHome();
        ensureAutoIndex();      // 纯后台，界面上不出现任何说明，也不打开任何页面
        handleExternalIntent(getIntent());
    }

    @Override protected void onNewIntent(android.content.Intent it) {
        super.onNewIntent(it);
        setIntent(it);
        handleExternalIntent(it);
    }

    /** 被系统 / 别的 App 选为浏览器打开链接时，直接落到网页视图 */
    private void handleExternalIntent(android.content.Intent it) {
        try {
            if (it == null || !android.content.Intent.ACTION_VIEW.equals(it.getAction())) return;
            android.net.Uri data = it.getData();
            if (data == null) return;
            String u = data.toString();
            if (u == null || u.length() == 0) return;
            if (!Net.isUrl(u)) return;
            addr.setText(u);
            openUrl(u);
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /* ================================ 骨架 ================================ */
    private void buildUi() {
        rootView = new LinearLayout(this);
        LinearLayout root = rootView;
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);
        int p = Util.dp(this, 8);

        topBar = new LinearLayout(this);
        LinearLayout top = topBar;
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setBackgroundColor(Util.CARD);
        top.setPadding(Util.dp(this, 10), Util.dp(this, 8), Util.dp(this, 10), Util.dp(this, 8));
        top.setGravity(Gravity.CENTER_VERTICAL);
        // 0.50：地址栏永远是明文 URI，不是密码（仓库地址同理，见助手表单）
        addr = Util.plainEdit(this, "输入网址或关键词");
        addr.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        addr.setTextSize(13);
        top.addView(addr, new LinearLayout.LayoutParams(0, Util.dp(this, 40), 1));
        addr.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int a, KeyEvent e) { submit(addr); return true; }
        });
        addr.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { updateSuggest(s.toString()); }
            public void afterTextChanged(android.text.Editable s) {}
        });
        Button go = Util.btn(this, "搜索");
        go.setTextSize(13);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { submit(addr); } });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Util.dp(this, 64), Util.dp(this, 40));
        gl.leftMargin = Util.dp(this, 6);
        top.addView(go, gl);
        Button menu = Util.ghost(this, "⚙");
        menu.setTextSize(15);
        menu.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { settingsDialog(); } });
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(Util.dp(this, 40), Util.dp(this, 40));
        ml.leftMargin = Util.dp(this, 6);
        top.addView(menu, ml);
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));
        // 0.49：顶栏与内容之间一条细分隔线，层次更清楚
        View hair = new View(this); hair.setBackgroundColor(Util.LINE);
        root.addView(hair, new LinearLayout.LayoutParams(-1, Math.max(1, Util.dp(this, 1))));

        // 0.12 本地输入联想：数据全部来自本地静态表，零网络请求
        suggestBox = new LinearLayout(this);
        suggestBox.setOrientation(LinearLayout.VERTICAL);
        suggestBox.setBackgroundColor(Util.CARD);
        suggestBox.setPadding(Util.dp(this, 12), Util.dp(this, 2), Util.dp(this, 12), Util.dp(this, 4));
        suggestBox.setVisibility(View.GONE);
        root.addView(suggestBox, new LinearLayout.LayoutParams(-1, -2));

        HorizontalScrollView ts = new HorizontalScrollView(this);
        ts.setBackgroundColor(Util.CARD);
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setPadding(Util.dp(this, 6), Util.dp(this, 3), Util.dp(this, 6), Util.dp(this, 3));
        ts.addView(tabStrip);
        tabStripHost = ts;
        root.addView(ts, new LinearLayout.LayoutParams(-1, -2));

        status = Util.tv(this, "", 10, Util.SUB);
        status.setPadding(Util.dp(this, 12), Util.dp(this, 2), Util.dp(this, 12), Util.dp(this, 2));
        status.setVisibility(View.GONE);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        homeView = buildHome();
        resultsView = new LinearLayout(this);
        resultsView.setOrientation(LinearLayout.VERTICAL);
        resultsView.setPadding(Util.dp(this, 10), Util.dp(this, 10), Util.dp(this, 10), Util.dp(this, 10));
        resultsScroll = new ScrollView(this);
        resultsScroll.addView(resultsView, new LinearLayout.LayoutParams(-1, -2));
        // 0.37：滚到底自动追加下一批结果行（兼容 API16，不用 setOnScrollChangeListener）
        try {
            resultsScroll.getViewTreeObserver().addOnScrollChangedListener(
                new android.view.ViewTreeObserver.OnScrollChangedListener() {
                    public void onScrollChanged() {
                        try {
                            if (lazyResults != null)
                                lazyResults.maybeMore(resultsScroll.getScrollY(),
                                        resultsScroll.getHeight(), resultsView.getHeight());
                        } catch (Throwable ignore) {}
                    }
                });
        } catch (Throwable ignore) {}
        // FrameLayout：每个标签的内核视图只 addView 一次，之后只切 visibility。
        // 不再对正在渲染的 WebView 做 detach/attach —— 这是点结果页卡退的主因之一。
        webBox = new FrameLayout(this);

        // 0.32 右上角「检测到英文 → 译中文」胶囊。放在 webBox 里，
        // 半全屏 / 底栏隐藏时仍可见；每次新建 WebView 后 ensureChipOnTop() 置顶。
        translateChip = new LinearLayout(this);
        translateChip.setOrientation(LinearLayout.HORIZONTAL);
        translateChip.setBackgroundDrawable(Util.box(0xFFEAF0FF, Util.ACCENT, Util.dp(this, 16)));
        translateChip.setPadding(Util.dp(this, 10), Util.dp(this, 4), Util.dp(this, 2), Util.dp(this, 4));
        translateChip.setGravity(Gravity.CENTER_VERTICAL);
        translateChipText = Util.tv(this, LocaleKit.t("hint.translate"), 11, Util.ACCENT);
        translateChipText.setPadding(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        translateChipText.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { onChipTranslate(); }
        });
        translateChip.addView(translateChipText, new LinearLayout.LayoutParams(-2, -2));
        Button chipX = Util.ghost(this, "×");
        chipX.setTextSize(13);
        chipX.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dismissTranslateChip(); }
        });
        translateChip.addView(chipX, new LinearLayout.LayoutParams(Util.dp(this, 28), Util.dp(this, 28)));
        FrameLayout.LayoutParams chipLp = new FrameLayout.LayoutParams(-2, -2);
        chipLp.gravity = Gravity.TOP | Gravity.END;
        chipLp.topMargin = Util.dp(this, 6);
        chipLp.rightMargin = Util.dp(this, 8);
        webBox.addView(translateChip, chipLp);
        translateChip.setVisibility(View.GONE);

        FrameLayout stage = new FrameLayout(this);
        stage.addView(homeView, new FrameLayout.LayoutParams(-1, -1));
        stage.addView(resultsScroll, new FrameLayout.LayoutParams(-1, -1));
        stage.addView(webBox, new FrameLayout.LayoutParams(-1, -1));
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setBackgroundColor(Util.CARD);
        bottomBar.setPadding(0, Util.dp(this, 3), 0, Util.dp(this, 3));
        bottomBar.addView(mini("⌂", "首页", new View.OnClickListener() {
            public void onClick(View v) { showHome(); }
        }));
        bottomBar.addView(mini("＋", "新标签", new View.OnClickListener() {
            public void onClick(View v) { newTab(); }
        }));
        bottomBar.addView(mini("↓", "下载", new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(MainActivity.this, FileActivity.class)); }
        }));
        bottomBar.addView(mini("▤", "文件", new View.OnClickListener() {
            public void onClick(View v) {
                // 0.121：底栏「文件」直接看列表，不再先弹一次选择器；点卡片即进编辑
                startActivity(new Intent(MainActivity.this, FileActivity.class));
            }
        }));
        bottomBar.addView(mini("♫", "音乐", new View.OnClickListener() {
            public void onClick(View v) { MusicActivity.open(MainActivity.this, curUrl()); }
        }));
        bottomBar.addView(mini("≡", "菜单", new View.OnClickListener() {
            public void onClick(View v) { menuDialog(); }
        }));
        root.addView(bottomBar, new LinearLayout.LayoutParams(-1, -2));
        bottomIndex = root.indexOfChild(bottomBar);

        setContentView(root);
        // 0.60：正常 App 该有的首次启动协议确认；只弹一次，之后随时可看全文
        root.post(new Runnable() { public void run() { legalConsentIfNeeded(); } });
    }

    private View mini(String glyph, String label, View.OnClickListener c) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        TextView g = Util.tv(this, glyph, 16, Util.ACCENT);
        g.setGravity(Gravity.CENTER);
        v.addView(g, new LinearLayout.LayoutParams(-1, Util.dp(this, 20)));
        TextView t = Util.tv(this, label, 10, Util.SUB);
        t.setGravity(Gravity.CENTER);
        v.addView(t);
        v.setOnClickListener(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, Util.dp(this, 38), 1));
        return v;
    }

    /* ================================ 首页 ================================ */
    private LinearLayout buildHome() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Util.dp(this, 16), Util.dp(this, 26), Util.dp(this, 16), Util.dp(this, 16));

        TextView logo = Util.tv(this, "万维局", 28, Util.TEXT);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        logo.setGravity(Gravity.CENTER);
        box.addView(logo, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout search = new LinearLayout(this);
        search.setOrientation(LinearLayout.HORIZONTAL);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setBackgroundDrawable(Util.box(Util.CARD, Util.ACCENT, Util.dp(this, 14)));
        search.setPadding(Util.dp(this, 10), Util.dp(this, 4), Util.dp(this, 4), Util.dp(this, 4));
        homeSearch = new EditText(this);
        homeSearch.setHint("输入关键词或网址");
        homeSearch.setTextSize(15);
        homeSearch.setSingleLine(true);
        homeSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        homeSearch.setBackgroundColor(0x00000000);
        homeSearch.setPadding(Util.dp(this, 4), 0, 0, 0);
        search.addView(homeSearch, new LinearLayout.LayoutParams(0, Util.dp(this, 42), 1));
        homeSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int a, KeyEvent e) { submit(homeSearch); return true; }
        });
        Button sb = Util.btn(this, "搜索");
        sb.setTextSize(13);
        sb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { submit(homeSearch); } });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Util.dp(this, 62), Util.dp(this, 36));
        sl.leftMargin = Util.dp(this, 6);
        search.addView(sb, sl);
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, -2);
        searchLp.topMargin = Util.dp(this, 26);
        box.addView(search, searchLp);
        search.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { focus(homeSearch); }
        });

        // 只有功能入口：没有置顶卡片、没有广告、没有热点信息流
        TextView h = Util.tv(this, "快捷入口", 12, Util.SUB);
        h.setPadding(0, Util.dp(this, 22), 0, Util.dp(this, 8));
        box.addView(h);
        String[][] quick = {
            { "+", "新标签" }, { "签", "书签" }, { "史", "历史" }, { "↓", "下载" },
            { "档", "文件" }, { "抓", "抓取" }, { "设", "设置" }, { "关", "关于" }
        };
        View.OnClickListener[] acts = {
            new View.OnClickListener() { public void onClick(View v) { newTab(); } },
            new View.OnClickListener() { public void onClick(View v) { listDialog(true); } },
            new View.OnClickListener() { public void onClick(View v) { listDialog(false); } },
            new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(MainActivity.this, FileActivity.class)); } },
            new View.OnClickListener() { public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, FileActivity.class));
            } },
            new View.OnClickListener() { public void onClick(View v) { indexDialog(); } },
            new View.OnClickListener() { public void onClick(View v) { settingsDialog(); } },
            new View.OnClickListener() { public void onClick(View v) { aboutDialog(); } }
        };
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 4; c++) {
                int i = r * 4 + c;
                row.addView(quickCell(quick[i][0], quick[i][1], acts[i]),
                        new LinearLayout.LayoutParams(0, -2, 1));
            }
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        LinearLayout wrap = new LinearLayout(this);
        wrap.addView(sv, new LinearLayout.LayoutParams(-1, -1));
        return wrap;
    }

    private View quickCell(String glyph, String label, View.OnClickListener c) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 8));
        TextView g = new TextView(this);
        g.setText(glyph);
        g.setTextSize(17);
        g.setTextColor(Util.ACCENT);
        g.setGravity(Gravity.CENTER);
        g.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 10)));
        v.addView(g, new LinearLayout.LayoutParams(Util.dp(this, 38), Util.dp(this, 38)));
        TextView t = Util.tv(this, label, 10, Util.SUB);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Util.dp(this, 4), 0, 0);
        v.addView(t);
        v.setOnClickListener(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.leftMargin = lp.rightMargin = Util.dp(this, 3);
        v.setLayoutParams(lp);
        return v;
    }

    private void focus(EditText e) {
        e.requestFocus();
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
    }

    /* ============================ 视图切换 ============================ */
    private void showHome() {
        exitSemiFull();
        homeView.setVisibility(View.VISIBLE);
        resultsScroll.setVisibility(View.GONE);
        webBox.setVisibility(View.GONE);
        status.setVisibility(View.GONE);
        renderTabs();
    }

    /** 只切 visibility：内核视图从创建到销毁都挂在 webBox 里，绝不重新 addView */
    private void showWeb() {
        enterSemiFull();
        try {
            homeView.setVisibility(View.GONE);
            resultsScroll.setVisibility(View.GONE);
            webBox.setVisibility(View.VISIBLE);
            Tab ct = tabs.get(curTab);
            ensureTabView(curTab, ct.url);          // 确保当前标签的目标通道已建好
            hideError();
            // 0.26：每个标签一个自研内核视图，只切 visibility，绝不 detach
            for (int i = 0; i < tabs.size(); i++) {
                setVis(tabs.get(i).bv, i == curTab);
            }
            renderTabs();
            try { ensureChipOnTop(); } catch (Throwable ignore) {}
        } catch (Throwable e) {
            CrashLog.appendStatic(e);
            Util.toast(this, "切换视图失败：" + e.getMessage());
        }
    }
    private void showResults() {
        exitSemiFull();
        homeView.setVisibility(View.GONE);
        webBox.setVisibility(View.GONE);
        resultsScroll.setVisibility(View.VISIBLE);
        renderTabs();
    }

    /* ==================== 0.24 半全屏 ====================
     * 用户：「上面和下面挡的太大了」「再打开网页的时候下面是完全隐藏的，
     * 不然太挡视角」「就算隐藏了也无法点击」。
     * 关键不是 setVisibility(GONE) —— 旧版 INVISIBLE 仍占位、仍能被点到。
     * 这里直接把 bottomBar 从视图树里 removeView，控件根本不在 hierarchy 中，
     * 那块区域归网页内容，天然点不到；再补 setEnabled(false) / setClickable(false) 双保险。
     * 顶栏只压成一条细地址条（半全屏，不是全屏），并留一个「显示底栏」出口。
     */
    private void enterSemiFull() {
        if (semiFull || !Prefs.semiFullscreen(this)) return;
        semiFull = true;
        try {
            if (bottomBar != null) {
                if (bottomBar.getParent() != null) {
                    bottomIndex = rootView.indexOfChild(bottomBar);
                    rootView.removeView(bottomBar);   // ← 完全隐藏且不可点
                }
                bottomBar.setEnabled(false);
                bottomBar.setClickable(false);
            }
            if (tabStripHost != null) tabStripHost.setVisibility(View.GONE);
            // 0.26：半全屏时把 ⚙ 收起，别把「显示底栏」出口挤出屏幕（截图里最右那个空框）
            try {
                if (topBar != null && topBar.getChildCount() > 2)
                    topBar.getChildAt(2).setVisibility(View.GONE);
            } catch (Throwable ignore) {}
            if (topBar != null) {
                int p2 = Util.dp(this, 4);
                topBar.setPadding(p2, Util.dp(this, 2), p2, Util.dp(this, 2));
            }
            if (addr != null) {
                addr.setTextSize(12);
                android.view.ViewGroup.LayoutParams lp = addr.getLayoutParams();
                if (lp != null) { lp.height = Util.dp(this, 28); addr.requestLayout(); }
            }
            // 顶部保留一个「显示底栏」出口：底栏全隐藏时仍能回来
            if (semiExitBtn == null) {
                Button ex = Util.ghost(this, "▢");
                ex.setTextSize(13);
                ex.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { exitSemiFull(); }
                });
                semiExitBtn = ex;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Util.dp(this, 30), Util.dp(this, 28));
                lp.leftMargin = Util.dp(this, 4);
                topBar.addView(ex, lp);
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    private void exitSemiFull() {
        if (!semiFull) return;
        semiFull = false;
        try {
            if (bottomBar != null) {
                bottomBar.setEnabled(true);
                bottomBar.setClickable(true);
                if (bottomBar.getParent() == null && rootView != null) {
                    rootView.addView(bottomBar, bottomIndex >= 0 ? bottomIndex : rootView.getChildCount());
                }
            }
            if (tabStripHost != null) tabStripHost.setVisibility(View.VISIBLE);
            if (topBar != null) {
                int p2 = Util.dp(this, 8);
                topBar.setPadding(p2, Util.dp(this, 6), p2, Util.dp(this, 6));
            }
            if (addr != null) {
                addr.setTextSize(14);
                android.view.ViewGroup.LayoutParams lp = addr.getLayoutParams();
                if (lp != null) { lp.height = Util.dp(this, 36); addr.requestLayout(); }
            }
            if (semiExitBtn != null && semiExitBtn.getParent() != null) {
                ((android.view.ViewGroup) semiExitBtn.getParent()).removeView(semiExitBtn);
            }
            semiExitBtn = null;
            try {
                if (topBar != null && topBar.getChildCount() > 2)
                    topBar.getChildAt(2).setVisibility(View.VISIBLE);
            } catch (Throwable ignore) {}
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /**
     * 兜底：半全屏期间，即使有别处误把底栏加回来，也再移走。
     * 0.47：**绝不在触摸派发期间改视图树** —— 旧版每次 DOWN 都 removeView，
     * 会让 Android 重算 touch target、丢掉本次 DOWN→UP 序列，
     * 这是「点击某些按钮没反应」的 native 层根因之一。
     * 现在只在 UP / CANCEL 之后 post 一个 Runnable，等本次点击完整派发完再处理。
     */
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        int act = ev.getActionMasked();
        if (semiFull && (act == android.view.MotionEvent.ACTION_UP
                || act == android.view.MotionEvent.ACTION_CANCEL)
                && bottomBar != null && bottomBar.getParent() != null) {
            rootView.post(new Runnable() { public void run() {
                try { if (semiFull && bottomBar != null && bottomBar.getParent() != null)
                          rootView.removeView(bottomBar); } catch (Throwable ignore) {}
            }});
        }
        return super.dispatchTouchEvent(ev);
    }

    /* ==================== 0.24 保存视频 / 请求耗时 / 外部浏览器 ==================== */
    private String curUrl() {
        try { return tabs.get(curTab).url; } catch (Throwable e) { return addr.getText().toString().trim(); }
    }

    /** 0.25：视频 / 音乐 / 图片 三类保存，共用同一个抽取结果，按分类列出 */
    /** 0.51 ⑮：老抽取器 + 新嗅探结果合并去重，点「保存视频」不再永远是空的 */
    private List<MediaSaver.M> allMediaOf(String u, int kind) {
        List<MediaSaver.M> all = new ArrayList<MediaSaver.M>(MediaSaver.get(u, kind));
        java.util.Set<String> seen = new java.util.LinkedHashSet<String>();
        for (MediaSaver.M m : all) seen.add(m.url);
        for (MediaSniff.Hit h : MediaSniff.get(u)) {
            if (!h.direct || !seen.add(h.url)) continue;
            int k = h.kind == MediaSniff.VIDEO ? MediaSaver.VIDEO
                  : h.kind == MediaSniff.AUDIO ? MediaSaver.AUDIO
                  : h.kind == MediaSniff.IMAGE ? MediaSaver.IMAGE : -1;
            if (k < 0 || (kind >= 0 && k != kind)) continue;
            all.add(new MediaSaver.M(h.url, k));
        }
        return all;
    }

    private void saveMediaDialog(final int kind) {
        final String u = curUrl();
        final List<MediaSaver.M> all = allMediaOf(u, kind);
        if (all.isEmpty()) {
            // 0.25：地址栏本身就是媒体直链时，直接给一个可保存项
            String low = u.toLowerCase(java.util.Locale.US);
            boolean direct = kind == MediaSaver.AUDIO
                    ? (low.contains(".mp3") || low.contains(".m4a") || low.contains(".flac"))
                    : kind == MediaSaver.IMAGE
                    ? (low.contains(".jpg") || low.contains(".png") || low.contains(".webp"))
                    : (low.contains(".mp4") || low.contains(".m3u8"));
            if (!direct) {
                Util.toast(this, "这个页面没抓到" + MediaSaver.label(kind)
                        + "地址（纯 JS 渲染页通常拿不到）");
                return;
            }
            all.add(new MediaSaver.M(u, kind));
        }
        CharSequence[] names = new CharSequence[all.size()];
        for (int i = 0; i < all.size(); i++) {
            names[i] = "[" + MediaSaver.label(all.get(i).kind) + "] " + all.get(i).name;
        }
        new AlertDialog.Builder(this).setTitle("保存" + MediaSaver.label(kind) + " · " + all.size() + " 个")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w < 0 || w >= all.size()) return;
                    MediaSaver.M m = all.get(w);
                    Dl.start(MainActivity.this, m.url, MediaSaver.fileName(m));
                    Util.toast(MainActivity.this, "已用 App 自研引擎下载（可改文件名与后缀）");
                }
            }).setNegativeButton("取消", null).show();
    }

    private void saveAllMediaDialog() {
        final String u = curUrl();
        final List<MediaSaver.M> all = allMediaOf(u, -1);
        if (all.isEmpty()) { Util.toast(this, "这个页面没抓到媒体地址"); return; }
        CharSequence[] names = new CharSequence[all.size()];
        for (int i = 0; i < all.size(); i++)
            names[i] = "[" + MediaSaver.label(all.get(i).kind) + "] " + all.get(i).name;
        new AlertDialog.Builder(this).setTitle("保存媒体 · " + all.size() + " 个（视频 / 音乐 / 图片）")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w < 0 || w >= all.size()) return;
                    MediaSaver.M m = all.get(w);
                    Dl.start(MainActivity.this, m.url, MediaSaver.fileName(m));
                    Util.toast(MainActivity.this, "已用 App 自研引擎下载");
                }
            }).setNegativeButton("取消", null).show();
    }

    private void timingDialog() {
        String s = "这一页还没有分段耗时记录。\n\n0.24 把一次加载拆成：DNS / 连接 / TLS / 首字节 / 下载 / 解析 / 渲染，"
                 + "只显示真实发生的段，不编造数字。打开任意网页后状态栏会直接列出各段 ms。";
        try {
            BrowserView bv = tabs.get(curTab).bv;
            if (bv instanceof WwkBrowserView) {
                Timing.T tm = ((WwkBrowserView) bv).timing();
                if (tm != null) s = "当前页：" + curUrl() + "\n\n" + tm.line()
                        + "\n\n站点画像：" + SiteProfile.profileName(curUrl())
                        + "\n策略：" + SiteProfile.strategy(curUrl());
            } else {
                s = "当前页：" + curUrl() + "\n\n这一页由自研内核渲染，"
                  + "状态栏直接列出 DNS / 首字节 / 下载 / 解析 / 渲染各段耗时。";
            }
        } catch (Throwable e) {}
        new AlertDialog.Builder(this).setTitle("请求耗时（分段）").setMessage(s)
            .setPositiveButton("关闭", null).show();
    }

    /** 0.24：不用系统 WebView 承接，交给系统里别的浏览器 App */
    private void openExternal() {
        String u = curUrl();
        if (!u.startsWith("http")) { Util.toast(this, "当前没有可打开的网址"); return; }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)));
        } catch (Throwable e) { Util.toast(this, "没找到能打开的浏览器：" + e.getMessage()); }
    }

    /** 0.46：GitHub 失败只贴一张底部卡，不全屏遮盖，页面仍可见可滑。 */
    private void showGithubError(final String url, final int code, final String desc) {
        try {
            hideError();
            final LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(0xF2FFFFFF);
            // 0.47：卡片自身不消费触摸，空白区域穿透到下层网页；
            // 子按钮仍各自可点。旧版整块覆盖曾让底部按钮点不到。
            box.setClickable(false);
            int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
            final boolean tmo = GithubGuard.isTimeout(code, desc);
            if (tmo) { TimeoutWatch.note(); OpLog.add("GitHub 连接超时 " + WvErrors.reason(code, desc).split("\n")[0]); }
            box.addView(Util.tv(this, tmo
                    ? "GitHub 连接超时（不是 DNS，页面没被遮住）"
                    : "GitHub 没能加载完（页面没有被遮住）", 15, Util.TEXT));
            box.addView(Util.tv(this, GithubGuard.stage(code, desc), 12, Util.WARN));
            if (tmo) {
                box.addView(Util.tv(this, GithubGuard.timeoutAdvice(), 11, Util.SUB));
                box.addView(Util.tv(this, WvErrors.timeoutHonestNote(), 11, Util.ERR));
            }
            final TextView diag = Util.tv(this, "正在读取自研 DNS 与系统解析结果…", 11, Util.SUB);
            box.addView(diag);
            // 系统解析最多 1.2s，放后台算，绝不卡 UI 线程
            new Thread(new Runnable() { public void run() {
                String tmp;
                try { tmp = GithubGuard.diagnose(url, code, desc); }
                catch (Throwable e) { tmp = GithubGuard.stage(code, desc) + "\n" + Dns.note(); }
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
try { MicroLog.pageOpenIfNew(url); } catch (Throwable ignore) {}
                          { MicroLog.pageOpenIfNew(url); tabs.get(curTab).bv.load(url); } }
                catch (Throwable ignore) {}
            }});
            row.addView(retry, new LinearLayout.LayoutParams(0, -2, 1f));
            if (tmo) {
                Button later = Util.ghost(this, "稍后再试");
                later.setTextSize(12);
                later.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    hideError();
                    Util.toast(MainActivity.this, "3 秒后重试同一地址（不切代发、不循环）");
                    webBox.postDelayed(new Runnable() { public void run() {
                        try { if (curTab < tabs.size() && tabs.get(curTab).bv != null)
        try { MicroLog.pageOpenIfNew(url); } catch (Throwable ignore) {}
                          { MicroLog.pageOpenIfNew(url); tabs.get(curTab).bv.load(url); } }
                        catch (Throwable ignore) {}
                    }}, 3000L);
                }});
                row.addView(later, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            if (GithubGuard.hasAlt(url)) {
                Button alt = Util.ghost(this, "改试 www");
                alt.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    hideError();
                    String a = GithubGuard.altUrl(url);
                    try { if (a != null && curTab < tabs.size() && tabs.get(curTab).bv != null)
                              { MicroLog.pageOpenIfNew(a); tabs.get(curTab).bv.load(a); } }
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

    private void hideError() {
        try { if (errorOverlay != null) { webBox.removeView(errorOverlay); errorOverlay = null; } }
        catch (Throwable e) {}
    }

    /* ============================ 本地联想 / 网址大全 ============================ */
    private void hideSuggest() {
        if (suggestBox != null) suggestBox.setVisibility(View.GONE);
    }

    private void updateSuggest(String s) {
        if (suggestBox == null || suppressSuggest) return;
        try {
            suggestBox.removeAllViews();
            String q = s == null ? "" : s.trim();
            // 像网址 / 域名时不打扰
            if (q.length() < 1 || Net.isUrl(q) || q.matches("(?i).*\\.[a-z]{2,}.*")) {
                hideSuggest(); return;
            }
            List<String> ss = OwnSearch.suggest(q, 6);
            if (ss.isEmpty()) { hideSuggest(); return; }
            for (final String x : ss) {
                TextView t = Util.tv(this, "⌕  " + x, 13, Util.TEXT);
                t.setPadding(0, Util.dp(this, 7), 0, Util.dp(this, 7));
                t.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        suppressSuggest = true;
                        addr.setText(x);
                        hideSuggest();
                        doSearch(x);
                        suppressSuggest = false;
                    }
                });
                suggestBox.addView(t);
            }
            TextView more = Util.tv(this, "更多网址 · " + OwnSearch.catalogAll().length + " 个站点 →", 12, Util.ACCENT);
            more.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 6));
            more.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { hideSuggest(); catalogDialog(); }
            });
            suggestBox.addView(more);
            suggestBox.setVisibility(View.VISIBLE);
        } catch (Throwable e) { hideSuggest(); }
    }

    /** 网址大全：本地静态清单，分类直达；也能一键把它们全部加入自建索引 */
    private void catalogDialog() {
        final android.app.AlertDialog[] holder = new android.app.AlertDialog[1];
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "网址大全 · " + OwnSearch.catalogAll().length + " 个站点", 16, Util.TEXT));
        TextView tip = Util.tv(this, "本地静态清单，不联网、不是搜索接口。点条目直接打开；"
                + "也可以把全部首页加入自研索引，让搜索覆盖更广。", 11, Util.SUB);
        tip.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 10));
        box.addView(tip);

        for (String g : OwnSearch.catalogGroups()) {
            TextView gt = Util.tv(this, g, 13, Util.ACCENT);
            gt.setTypeface(Typeface.DEFAULT_BOLD);
            gt.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 4));
            box.addView(gt);
            for (final String[] r : OwnSearch.catalogOf(g)) {
                Button b = Util.ghost(this, r[1] + "   " + r[2]);
                b.setTextSize(11);
                b.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        try { if (holder[0] != null) holder[0].dismiss(); } catch (Throwable ignore) {}
                        openUrl(r[2]);
                    }
                });
                box.addView(b, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        Button addAll = Util.btn(this, "把全部网址加入本地自研索引");
        addAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                List<String> urls = new ArrayList<String>();
                for (String[] r : OwnSearch.catalogAll()) if (!urls.contains(r[2])) urls.add(r[2]);
                try { if (holder[0] != null) holder[0].dismiss(); } catch (Throwable ignore) {}
                indexUrls(urls);
            }
        });
        box.addView(addAll, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        holder[0] = new android.app.AlertDialog.Builder(this)
            .setTitle("网址大全").setView(sv)
            .setNegativeButton("关闭", null).show();
    }

    /* ============================ 搜索 / 直达 ============================ */
    private void submit(EditText from) {
        hideSuggest();
        final String s = from.getText().toString().trim();
        // 0.138：地址栏直接输入也过黑名单，不给绕过去
        try {
            String q = s.startsWith("http") ? s : Net.normalize(s);
            final String blk = WebBlack.match(q);
            if (blk != null) {
                WebView w = curTab < tabs.size() && tabs.get(curTab).bv != null
                        ? tabs.get(curTab).bv.webView() : null;
                if (w != null) w.loadDataWithBaseURL(null,
                        WebBlack.blockedPage(q, blk), "text/html", "UTF-8", null);
                Util.toast(this, "🚫 已拦截：" + blk + "（去黑名单删这条可放行）");
                return;
            }
        } catch (Throwable ignore) {}
        if (s.length() == 0) { focus(from); return; }
        // 0.31：地址栏输入「飞常准 / Keep / 携程 / 滴滴」等应用名或别名 →
        // 直达网页版，不再被 wordToUrl 拼成 https://www.携程.com 或丢去搜索。
        // 只认完全等于名字/别名，含空格或点的查询仍走正常检索。
        String appUrl = AppHub.normalize(s);
        if (!appUrl.equals(s)) { openUrl(appUrl); return; }
        // 1) 完整网址 / 裸域名（WWW.Windy.com）直接打开
        String u = Net.normalize(s);
        if (u != null) { openUrl(u); return; }
        // 2) 单个英文词（Windy）按浏览器地址栏习惯直达站点，不再误弹别的页面
        if (Prefs.wordDirect(this)) {
            String guess = Net.wordToUrl(s);
            if (guess != null) { openUrl(guess); return; }
        }
        // 3) 其余走混合检索（本地自建索引 + 全网）
        doSearch(s);
    }

    /** 混合检索：本地 BM25 + 全网素材，全部在子线程；UI 回调整体兜底，绝不闪退 */
    private void doSearch(final String q) {
        final int mode = Prefs.searchMode(this);
        try {
            status.setVisibility(View.VISIBLE);
            status.setText(mode == 1 ? "检索本地自研索引…"
                    : mode == 2 ? "并行取回多个第三方源…"
                    : mode == 3 ? WebSearch.allSources().length + " 源并行检索 + 长尾后台补齐…"
                    : "自研引擎：抓站内页 → 建索引 → BM25 排序…");
            showResults();
            resultsView.removeAllViews();
            if (lazyResults != null) { lazyResults.detach(); lazyResults = null; }
            addResult(resultHeader(q, mode));
            TextView loading = Util.tv(this, "正在检索…", 13, Util.SUB);
            loading.setPadding(0, Util.dp(this, 16), 0, 0);
            addResult(loading);
        } catch (Throwable e) {
            Util.toast(this, "界面切换失败：" + e.getMessage());
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                final SearchHub.Out out;
                try { out = SearchHub.query(MainActivity.this, q, mode); }
                catch (Throwable e) {
                    runOnUiThread(new Runnable() { public void run() { safeFail(q, e); } });
                    return;
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        try {
                            status.setVisibility(View.GONE);
                            showAllResults = false;
                            renderResults(q, out);
                            if (out.items.isEmpty() && mode != 2) topUpIndex();
                        } catch (Throwable e) { safeFail(q, e); }
                    }
                });
            }
        }, "wwj-search").start();
    }

    private void safeFail(String q, Throwable e) {
        try {
            status.setVisibility(View.GONE);
            resultsView.removeAllViews();
            if (lazyResults != null) { lazyResults.detach(); lazyResults = null; }
            addResult(resultHeader(q, Prefs.searchMode(this)));
            TextView t = Util.tv(this,
                    "检索没能完成：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())
                    + "\n\n可以直接在上方输入完整网址打开，或换一个关键词。", 13, Util.TEXT);
            t.setPadding(0, Util.dp(this, 14), 0, 0);
            addResult(t);
        } catch (Throwable ignore) {}
    }

    private View resultHeader(String q, int mode) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(Util.tv(this, "「" + q + "」", 14, Util.TEXT),
                new LinearLayout.LayoutParams(0, -2, 1));
        Button back = Util.ghost(this, "首页");
        back.setTextSize(11);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showHome(); } });
        h.addView(back, new LinearLayout.LayoutParams(Util.dp(this, 56), Util.dp(this, 30)));
        return h;
    }

    /** 0.37：普通 View 立即按顺序画；绑定了懒渲染器就走它，没绑定就回落原行为 */
    private void addResult(View v) {
        if (lazyResults != null) lazyResults.addView(v);
        else { try { resultsView.addView(v); } catch (Throwable ignore) {} }
    }
    private void addResult(View v, LinearLayout.LayoutParams lp) {
        try { v.setLayoutParams(lp); } catch (Throwable ignore) {}
        addResult(v);
    }
    /** 0.37：结果行进有序懒序列，首屏只画 20 条 */
    private void addRow(SearchHub.Item x) {
        if (lazyResults != null) lazyResults.add(x);
        else { try { resultsView.addView(resultRow(x)); } catch (Throwable ignore) {} }
    }

    private void renderResults(String q, SearchHub.Out out) {
        resultsView.removeAllViews();
        // 0.37：解绑上一批，再建一个新的有序懒渲染器（标题立即画、结果行滑到才画）
        if (lazyResults != null) lazyResults.detach();
        final TextView lazyHint = Util.tv(this, "向下滚动会自动加载更多结果", 10, Util.SUB);
        lazyHint.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 8));
        lazyResults = new LazyResults(resultsView,
            new LazyResults.RowMaker() {
                public View make(SearchHub.Item item) { return resultRow(item); }
            },
            new LazyResults.TextViewHolder() {
                public void update(int shown, int total) {
                    try {
                        lazyHint.setText(shown < total
                            ? "已渲染 " + shown + " / " + total + " 条 · 向下滚动自动加载更多"
                            : "已全部渲染 " + total + " 条");
                    } catch (Throwable ignore) {}
                }
                public View view() { return lazyHint; }
            });
        addResult(resultHeader(q, Prefs.searchMode(this)));

        TextView n = Util.tv(this,
                out.mode + " · " + (out.items.size() + out.officials.size()) + " 条"
                + " · 自建索引 " + out.localDocs + " 篇"
                + (out.crawledSites > 0 ? " · 本轮抓到 " + out.crawledSites + " 个站 / 入库 " + out.indexed + " 条" : "")
                + (out.thirdTried > 0 ? " · 第三方 " + out.thirdOk + "/" + out.thirdTried
                        + " 源 / " + out.thirdHits + " 条" : "")
                + (out.foreignEnabled ? " · 国外引擎 " + out.foreignGroups + "/2 组 / "
                        + out.foreignHits + " 条" : "")
                + (out.cached ? " · 缓存命中" : "")
                + " · " + out.ms + " ms", 11, Util.SUB);
        n.setPadding(0, Util.dp(this, 4), 0, 0);
        addResult(n);

        if (out.note.length() > 0) {
            TextView note = Util.tv(this, out.note, 12, Util.WARN);
            note.setPadding(0, Util.dp(this, 8), 0, 0);
            addResult(note);
        }
        // 0.34：两组国外引擎本轮到底用没用、出了几条，摊开写，不假装成功
        if (out.foreignEnabled || out.foreignNote.length() > 0) {
            TextView fl = Util.tv(this,
                (out.foreignEnabled ? "✓ 本轮已并入 Chrome·Google / Edge·Bing 两组（" + out.foreignHits + " 条）"
                                    : "○ 本轮未启用国外引擎")
              + (out.foreignNote.length() > 0 ? "\n" + out.foreignNote.replace("\n", " · ") : ""),
                10, Util.SUB);
            fl.setPadding(0, Util.dp(this, 6), 0, 0);
            addResult(fl);
        }

        // 0.22：用户改了主意 —— 「最关键的是把抓取到的网页综合说一下」。
        // 之前按「别汇总」删掉的卡片按新指令加回来，但严格限定：
        // 只摘录科普 / 解释类网页的原文句子、标 [序号] 与出处、不改写不拼接；
        // 音乐 / MV / 歌曲 / 影视 / 娱乐一律不进；科普条目不足就如实说不做综合。
        digestCard(q, out);

        // ① 官网卡：搜「QQ」先看到「QQ 官网」，而不是直接跳过去
        if (!out.officials.isEmpty()) {
            sectionTitle("官方网站 · 本地权威表");
            for (SearchHub.Item x : out.officials) addResult(officialCard(x));
        }
        // 0.31 ② 应用直达：搜「航班动态」「打车」「健身」也能直接看到对应服务，
        // 不再被拆成单字召回一堆无关条目（用户说的「查询变好」）。
        appCards(q);

        // 0.18：以前每区硬编码 12/8/8/12 条，最多只显示 44 条 —— 用户搜「浏览器」
        // 觉得比百度必应少一大截，这个硬上限是主因之一。现在按设置里的条数动态分配。
        final int capTotal = Prefs.resultCap(this);
        final boolean allMode = showAllResults;
        // 0.22：按版本需求调整（注释已中性化，不收录对话原文）
        // 顶部先给文章 / 问答 / 网页，科普内容自然排在前面。
        int[][] order = {
            { OwnSearch.ARTICLE, Math.max(8, capTotal * 30 / 100) },
            { OwnSearch.QA,     Math.max(6, capTotal * 18 / 100) },
            { OwnSearch.WEB,    Math.max(8, capTotal * 34 / 100) },
            { OwnSearch.OFFICIAL, 6 },
            { OwnSearch.VIDEO,  Math.max(6, capTotal * 18 / 100) }
        };
        if (allMode) {
            sectionTitle("全部结果 · " + out.items.size() + " 条（按分数）");
            for (int i = 0; i < out.items.size() && i < 600; i++)
                addRow(out.items.get(i));
            Button fold = Util.ghost(this, "收起为分区视图");
            fold.setTextSize(12);
            fold.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showAllResults = false; renderResults(q, out); }
            });
            addResult(fold, new LinearLayout.LayoutParams(-1, -2));
        }
        int shown = 0;
        for (int si = 0; !allMode && si < order.length; si++) {
            final int kind = order[si][0], cap = order[si][1];
            List<SearchHub.Item> group = new ArrayList<SearchHub.Item>();
            for (SearchHub.Item x : out.items) if (x.kind == kind && group.size() < cap) group.add(x);
            if (group.isEmpty()) continue;
            sectionTitle(OwnSearch.kindName(kind) + " · " + group.size() + " 条");
            for (SearchHub.Item x : group) { addRow(x); shown++; }
        }
        if (!allMode && shown == 0 && out.officials.isEmpty()) {
            TextView e = Util.tv(this, "暂时没有结果", 14, Util.TEXT);
            e.setPadding(0, Util.dp(this, 16), 0, Util.dp(this, 8));
            addResult(e);
        }

        if (!allMode && out.items.size() > shown) {
            Button all = Util.ghost(this, "显示全部 " + out.items.size() + " 条（不分区，按分数）");
            all.setTextSize(12);
            all.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showAllResults = true; renderResults(q, out); }
            });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
            alp.topMargin = Util.dp(this, 8);
            addResult(all, alp);
        }

        // ---------- 0.21：条目更全的三个入口 ----------
        // ① 按站点浏览：本轮结果覆盖了哪些站、各有几条。用户说「有的条目就没有」，
        //    很多时候是分区 cap 把长尾站的结果压在后面；这里按域名直接摊开。
        if (!out.items.isEmpty()) {
            final java.util.LinkedHashMap<String, Integer> byHost =
                new java.util.LinkedHashMap<String, Integer>();
            for (SearchHub.Item x : out.items) {
                String h = Index.hostOfCompat(x.url);
                if (h.length() == 0) continue;
                Integer cnt = byHost.get(h);
                byHost.put(h, cnt == null ? 1 : cnt + 1);
            }
            sectionTitle("按站点浏览 · " + byHost.size() + " 个来源站点");
            LinearLayout hostRow = new LinearLayout(this);
            hostRow.setOrientation(LinearLayout.VERTICAL);
            int hn = 0;
            for (java.util.Map.Entry<String, Integer> e : byHost.entrySet()) {
                if (hn++ >= 16) break;
                final String host = e.getKey();
                Button hb = Util.ghost(this, host + " · " + e.getValue() + " 条");
                hb.setTextSize(11);
                hb.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { showHostDialog(q, host, out); }
                });
                LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
                hp.topMargin = Util.dp(this, 3);
                hostRow.addView(hb, hp);
            }
            addResult(hostRow);
        }

        // ② 继续找更多长尾条目：把后台攒的结果立刻并进来重渲染
        Button moreLong = Util.ghost(this, "继续找更多长尾条目"
                + (WebSearch.lateCount(q) > 0 ? "（已攒 " + WebSearch.lateCount(q) + " 条）" : ""));
        moreLong.setTextSize(12);
        moreLong.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { findMore(q); }
        });
        LinearLayout.LayoutParams mlp2 = new LinearLayout.LayoutParams(-1, -2);
        mlp2.topMargin = Util.dp(this, 8);
        addResult(moreLong, mlp2);

        // ③ 没有想要的？——诚实的兜底：单 APK 没有云端千亿级索引，
        //    但可以把同一个词交给作者点的那家，用户主动点才发，不偷偷调。
        sectionTitle("没有想要的条目？换一家直接搜（作者点才发，不后台偷偷调）");
        LinearLayout eng = new LinearLayout(this);
        eng.setOrientation(LinearLayout.VERTICAL);
        String[][] engines = {
            { "百度", "https://www.baidu.com/s?wd=" },
            { "必应", "https://cn.bing.com/search?q=" },
            { "搜狗", "https://www.sogou.com/web?query=" },
            { "360", "https://www.so.com/s?q=" },
            { "神马", "https://m.sm.cn/s?q=" },
            { "夸克", "https://quark.sm.cn/s?q=" },
            { "头条", "https://so.toutiao.com/search?keyword=" },
            { "知乎", "https://www.zhihu.com/search?type=content&q=" },
            { "B站", "https://search.bilibili.com/all?keyword=" },
            { "CSDN", "https://so.csdn.net/so/search?q=" },
            { "Chrome·Google", "https://www.google.com/search?q=" },
            { "Edge·Bing", "https://www.bing.com/search?q=" }
        };
        for (int i = 0; i < engines.length; i += 2) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = 0; j < 2 && i + j < engines.length; j++) {
                final String u = engines[i + j][1] + android.net.Uri.encode(q);
                Button eb = Util.ghost(this, engines[i + j][0] + "打开");
                eb.setTextSize(11);
                eb.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { openUrl(u); }
                });
                line.addView(eb, new LinearLayout.LayoutParams(0, -2, 1));
            }
            eng.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        addResult(eng);
        TextView honest = Util.tv(this,
                "说明：单 APK 存不下全网索引，覆盖 = 抓过的检索页 + 本地索引。"
              + "172 个源里部分是 JS 渲染站，抓取器读不到正文，会如实算作不可用；"
              + "上面这些按钮打开的是各站自己的结果页，一定能看到它们有什么。", 10, Util.SUB);
        honest.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 10));
        addResult(honest);

        // 0.13：自研结果不够时，给一条明确标注「非自研」的全网直达出口。
        // 默认不出现；用户在设置里主动打开才有，不偷偷把词送出去。
        if (Prefs.webFallback(this)) {
            Button web = Util.btn(this, "全网直达（非自研 · 交给作者指定的引擎）");
            web.setTextSize(12);
            web.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { webFallback(q); }
            });
            addResult(web, new LinearLayout.LayoutParams(-1, -2));
            TextView wnote = Util.tv(this,
                    "Chrome / Edge / QQ 浏览器的搜索覆盖来自云端索引（Google / Bing / 搜狗 / 元宝），"
                  + "客户端本身不存索引。这个按钮只在作者主动开启时出现，查询词会发给作者填的服务。", 10, Util.SUB);
            wnote.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
            addResult(wnote);
        }

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        Button more = Util.ghost(this, "扩充索引");
        more.setTextSize(12);
        more.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { indexDialog(); } });
        acts.addView(more, new LinearLayout.LayoutParams(0, Util.dp(this, 34), 1));
        Button cat = Util.ghost(this, "网址大全 " + OwnSearch.catalogAll().length + " 站");
        cat.setTextSize(12);
        cat.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { catalogDialog(); } });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, Util.dp(this, 34), 1);
        clp.leftMargin = Util.dp(this, 6);
        acts.addView(cat, clp);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = Util.dp(this, 10);
        addResult(acts, alp);

        Button disc = Util.ghost(this, "开放 URL 清单扩索引（只借 URL，内容自己抓自己建索引）");
        disc.setTextSize(11);
        disc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { expandByDiscovery(q); }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = Util.dp(this, 6);
        addResult(disc, dlp);

        // 0.14：把本轮用到的第三方源摊开给用户看，再给「从第三方抓更多第三方」的按钮
        if (out.thirdTried > 0) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < out.sourceNames.size() && i < 16; i++) {
                if (names.length() > 0) names.append("、");
                names.append(out.sourceNames.get(i));
            }
            TextView sl = Util.tv(this,
                    "本轮第三方源（" + out.thirdTried + "）：" + names, 10, Util.SUB);
            sl.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 2));
            addResult(sl);
            Button more3 = Util.ghost(this, "从这些第三方结果里再发现更多第三方站点 → 入本地索引");
            more3.setTextSize(11);
            more3.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { expandByThird(out); }
            });
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
            mlp.topMargin = Util.dp(this, 4);
            addResult(more3, mlp);
        }
        // 0.37：挂上首屏（20 行）+ 底部提示；其余行等 ScrollView 滚到底再追加
        if (lazyResults != null) lazyResults.mount();
    }

    /** 0.21：按站点浏览 —— 把这个域名下的本轮条目全列出来，点标题直接打开 */
    private void showHostDialog(String q, String host, final SearchHub.Out out) {
        final List<SearchHub.Item> list = new ArrayList<SearchHub.Item>();
        for (SearchHub.Item x : out.items)
            if (host.equals(Index.hostOfCompat(x.url))) list.add(x);
        if (list.isEmpty()) { Util.toast(this, "这个站本轮没有条目"); return; }
        CharSequence[] names = new CharSequence[list.size()];
        for (int i = 0; i < list.size(); i++) {
            String tt = list.get(i).title;
            names[i] = tt.length() > 46 ? tt.substring(0, 46) + "…" : tt;
        }
        new AlertDialog.Builder(this)
            .setTitle(host + " · " + list.size() + " 条")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (which >= 0 && which < list.size()) openUrl(list.get(which).url);
                }
            })
            .setNegativeButton("关闭", null).show();
    }

    /** 0.21：继续找更多 —— 后台全量长尾跑完写 LATE，清缓存重搜一次把它并进来 */
    private void findMore(final String q) {
        final List<String> bg = new ArrayList<String>();
        for (String s : WebSearch.LONGTAIL_SOURCES) bg.add(s);
        Util.toast(this, "正在跑 " + bg.size() + " 个长尾源，稍等约 3 秒…");
        new Thread(new Runnable() {
            public void run() {
                Peak.yield(1200);   // 0.30 晚高峰：页面加载时后台补源让路
                WebSearch.background(q, bg);
                try { Thread.sleep(3400); } catch (InterruptedException ignore) {}
                runOnUiThread(new Runnable() {
                    public void run() {
                        SearchCache.clear();
                        doSearch(q);
                    }
                });
            }
        }, "wwj-findmore").start();
    }

    /**
     * 「从第三方抓取更多的第三方」：拿本轮结果链接当种子，自己抓这些页面、
     * 自己抽外链、按域名去重配额，得到更多第三方站点，再交给 Crawler 写进本机索引。
     */
    private void expandByThird(final SearchHub.Out out) {
        final List<String> seeds = new ArrayList<String>();
        for (int i = 0; i < out.items.size() && seeds.size() < 18; i++) {
            String u = out.items.get(i).url;
            if (u != null && u.startsWith("http")) seeds.add(u);
        }
        if (seeds.isEmpty()) { Util.toast(this, "本轮没有可作为种子的结果"); return; }
        Util.toast(this, "正在从 " + seeds.size() + " 个第三方页面里发现更多站点…");
        new Thread(new Runnable() {
            public void run() {
                Peak.yield(2500);   // 0.30 二级发现让路
                final List<String> more = Federate.expand(seeds, 18, 24);
                final int hosts = Federate.hostCount(more);
                runOnUiThread(new Runnable() { public void run() {
                    Util.toast(MainActivity.this, "二级发现：" + hosts + " 个新域名 / "
                            + more.size() + " 个网址，正在抓回并写入本机自研索引");
                }});
                if (more.isEmpty()) return;
                Crawler.Job job = new Crawler.Job();
                for (String u : more) job.seeds.add(u);
                job.maxPages = Math.min(60, more.size());
                job.maxDepth = 0;
                job.perHost = 3;
                job.discover = false;
                Peak.yield(3000);   // 0.30 自动建索引让路
                Crawler.run(MainActivity.this, job, new Crawler.Callback() {
                    public void onProgress(String msg, int done, int total) {}
                    public void onDone(final int pages, final int indexed) {
                        runOnUiThread(new Runnable() { public void run() {
                            Util.toast(MainActivity.this,
                                    "二级发现入库完成：抓 " + pages + " 页 / 新增索引 " + indexed + " 条");
                        }});
                    }
                });
            }
        }, "wwj-fed-expand").start();
    }

    private void sectionTitle(String s) {
        TextView t = Util.tv(this, s, 12, Util.ACCENT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        int p = Util.dp(this, 4);
        t.setPadding(p, Util.dp(this, 12), p, p);
        addResult(t);
    }

    // 0.16：按版本需求调整（注释已中性化，不收录对话原文）

    // 0.17：维基专属卡与失败卡整体移除。

    /* ==================== 0.31 常用应用直达 ==================== */
    private void appCards(final String q) {
        final AppHub.App[] apps;
        try { apps = AppHub.forQuery(q, 3); } catch (Throwable e) { return; }
        if (apps.length == 0) return;
        sectionTitle("应用直达 · " + AppHub.size() + " 款网页版（不代查账号数据）");
        for (AppHub.App a : apps) addResult(appCard(a));
    }

    private View appCard(final AppHub.App a) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundDrawable(Util.box(0xFFE8F6EE, 0xFF2E9E63, Util.dp(this, 10)));
        int p = Util.dp(this, 12); c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Util.dp(this, 8); c.setLayoutParams(lp);

        LinearLayout first = new LinearLayout(this);
        first.setOrientation(LinearLayout.HORIZONTAL);
        first.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Util.tv(this, a.name, 16, 0xFF1D6E48);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        first.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        first.addView(Util.tv(this, a.cat, 10, 0xFF1D6E48));
        c.addView(first);
        TextView u = Util.tv(this, a.web, 10, Util.SUB);
        u.setPadding(0, Util.dp(this, 5), 0, 0); c.addView(u);
        TextView note = Util.tv(this,
            "航班动态、订单、运动记录、打车下单等账号数据由各服务自己提供，浏览器不代查、不代登录。", 10, Util.SUB);
        note.setPadding(0, Util.dp(this, 5), 0, 0); c.addView(note);

        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        Button web = Util.btn(this, "打开网页版");
        web.setTextSize(12);
        web.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openUrl(a.web); } });
        row.addView(web, new LinearLayout.LayoutParams(0, Util.dp(this, 32), 1));
        final boolean has = AppHub.installed(this, a);
        if (has) {
            Button ap = Util.ghost(this, "打开 App");
            ap.setTextSize(12);
            ap.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (!AppHub.openApp(MainActivity.this, a)) {
                    Util.toast(MainActivity.this, "唤起失败，已打开网页版"); openUrl(a.web);
                }
            }});
            LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, Util.dp(this, 32), 1);
            p2.leftMargin = Util.dp(this, 6); row.addView(ap, p2);
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = Util.dp(this, 8); c.addView(row, rlp);
        return c;
    }

    /** 菜单里的 16 款应用清单，点网页版 / 打开已安装的 App */
    private void appHubDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "常用应用 · " + AppHub.size() + " 款", 16, Util.ACCENT));
        box.addView(Util.tv(this,
            "只做网页版直达与已安装 App 唤起；实时航班 / 订单 / 行程 / 运动记录 / 打车下单"
          + "需要各服务自己的账号登录，浏览器不代查、不抓用户数据。", 11, Util.SUB));
        for (final AppHub.App a : AppHub.ALL) {
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 6));
            TextView n = Util.tv(this, a.name + "  ·  " + a.cat, 13, Util.TEXT);
            row.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
            Button w = Util.ghost(this, "网页版");
            w.setTextSize(11);
            w.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openUrl(a.web); } });
            row.addView(w);
            if (AppHub.installed(this, a)) {
                Button ap = Util.ghost(this, "App");
                ap.setTextSize(11);
                ap.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    if (!AppHub.openApp(MainActivity.this, a)) Util.toast(MainActivity.this, "唤起失败，请用网页版");
                }});
                row.addView(ap);
            }
            box.addView(row);
        }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("应用直达").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    /* ==================== 0.33 国外兼容 / 语言随系统 ==================== */
    /**
     * 按目标站套 UA。SYSTEM 模式完全不覆盖（用系统 WebView 自带 UA）。
     * 旧的「全站桌面 UA」开关仍优先于 AUTO，避免升级后老用户设置突然失效。
     */
    private void applyUaFor(WebView v, String url) {
        if (v == null) return;
        try {
            int mode = Foreign.mode();
            if (mode == Foreign.SYSTEM) return;
            String ua = (mode == Foreign.AUTO && Prefs.desktopUA(this))
                    ? Net.UA_DESKTOP : Foreign.ua(url, mode);
            if (ua.length() > 0) v.getSettings().setUserAgentString(ua);
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /**
     * 国外兼容面板：语言随系统、UA 模式、把当前页交给系统里装好的真 Chromium / Edge。
     * 不自动跳走，用户点哪个才开哪个；检测不到就如实说没有。
     */
    private void foreignDialog(final String url) {
        final String target = (url == null || url.length() == 0) ? curUrl() : url;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, LocaleKit.t("foreign.title"), 16, Util.ACCENT));
        TextView st = Util.tv(this,
                LocaleKit.t("foreign.status") + " " + LocaleKit.tag() + "\n"
              + LocaleKit.t("foreign.accept") + " " + LocaleKit.acceptLanguage(Prefs.followSystemLang(this))
              + "\n" + Foreign.status(target, Foreign.mode(), Prefs.followSystemLang(this)),
                12, Util.TEXT);
        st.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        box.addView(st);
        box.addView(Util.tv(this, LocaleKit.t("foreign.note"), 10, Util.SUB));

        box.addView(Util.tv(this, LocaleKit.t("foreign.lang") + " / " + LocaleKit.t("foreign.langNote"), 11, Util.SUB));
        final CheckBox langChk = check(LocaleKit.t("foreign.lang"), Prefs.followSystemLang(this));
        box.addView(langChk);

        box.addView(Util.tv(this, LocaleKit.t("foreign.ua"), 12, Util.SUB));
        final RadioGroup uaGroup = new RadioGroup(this);
        uaGroup.setOrientation(RadioGroup.VERTICAL);
        String[] labels = {
            LocaleKit.t("foreign.auto"), LocaleKit.t("foreign.chromium"),
            LocaleKit.t("foreign.edge"), LocaleKit.t("foreign.system"),
            LocaleKit.t("foreign.mobile")
        };
        int[] modes = { Foreign.AUTO, Foreign.CHROMIUM, Foreign.EDGE, Foreign.SYSTEM, Foreign.MOBILE };
        for (int i = 0; i < labels.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(labels[i]); r.setId(9300 + modes[i]); r.setTextSize(12);
            uaGroup.addView(r);
        }
        uaGroup.check(9300 + Foreign.mode());
        box.addView(uaGroup);

        box.addView(Util.tv(this, LocaleKit.t("foreign.installed") + "（点一下用真浏览器打开当前页）", 12, Util.SUB));
        final java.util.List<String[]> apps = Foreign.installed(this);
        if (apps.isEmpty()) {
            box.addView(Util.tv(this, LocaleKit.t("foreign.none"), 11, Util.WARN));
        } else {
            for (final String[] b : apps) {
                Button ob = Util.ghost(this, LocaleKit.t("foreign.open") + " · " + b[0]);
                ob.setTextSize(12);
                ob.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
                    if (target.length() == 0 || !target.startsWith("http")) {
                        try { Util.toast(MainActivity.this, "当前没有可打开的网址"); } catch (Throwable ignore) {}
                        return;
                    }
                    if (!Foreign.open(MainActivity.this, target, b[1])) {
                        try { Util.toast(MainActivity.this, b[0] + " 唤起失败，请用系统默认浏览器"); }
                        catch (Throwable ignore) {}
                    }
                }});
                box.addView(ob, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        Button sys = Util.ghost(this, "系统默认浏览器打开当前页");
        sys.setTextSize(12);
        sys.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
            openExternal();
        }});
        box.addView(sys, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this,
            "如实说：不是内嵌 Chromium 内核；国外站能否打开还取决于网络本身，"
          + "App 只能给兼容的 UA / 把页面交给已安装的真浏览器。", 10, Util.SUB));

        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle(LocaleKit.t("foreign.title")).setView(sv)
            .setPositiveButton(LocaleKit.t("common.ok"), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    boolean fl = langChk.isChecked();
                    Prefs.setFollowSystemLang(MainActivity.this, fl);
                    hotFollowLang = fl;
                    LocaleKit.setFollowSystem(fl);
                    // 9300+mode 直接反解，避免 modeKey 再绕一层
                    int[] all = { Foreign.AUTO, Foreign.CHROMIUM, Foreign.EDGE, Foreign.SYSTEM, Foreign.MOBILE };
                    int m = Foreign.AUTO;
                    for (int x : all) if (uaGroup.getCheckedRadioButtonId() == 9300 + x) m = x;
                    Prefs.setForeignUa(MainActivity.this, Foreign.modeKey(m));
                    hotForeignMode = m;
                    Foreign.setMode(m);
                    try { applyUaFor(currentWebView(), target); } catch (Throwable ignore) {}
                    try { Util.toast(MainActivity.this,
                            "已保存 · " + LocaleKit.t("foreign.ua") + " " + Foreign.uaName(m)
                          + " · " + LocaleKit.t("foreign.lang") + (fl ? "开" : "关")); }
                    catch (Throwable ignore) {}
                }
            })
            .setNegativeButton(LocaleKit.t("common.cancel"), null).show();
    }

    /* ==================== 0.34 国外搜索引擎 ==================== */
    /**
     * 按版本需求调整（注释已中性化，不收录对话原文）
     * Chrome 默认引擎 = Google，Edge 默认 = Bing。三态：自动 / 总是开 / 关。
     * 面板如实显示系统语言、两家可达性、本轮会不会启用；不编「已连上」。
     */
    private void foreignSearchDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "国外搜索引擎 · Chrome / Edge", 16, Util.ACCENT));

        final int curMode = Prefs.foreignSearchMode(this);
        final boolean[] grp = SourceProbe.availableForeign();
        final boolean zh = LocaleKit.isZh();
        TextView st = Util.tv(this,
                ForeignSearch.note(curMode, zh, grp[0], grp[1], "") , 12, Util.TEXT);
        st.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 8));
        box.addView(st);
        box.addView(Util.tv(this,
            "Chrome 默认搜索引擎 = Google；Edge 默认 = Microsoft Bing。\n"
          + "「自动」只在国外场景启用：系统非中文 / 英文查询 / 命中国外站点词 / "
          + "当前页是国外站 / 后台探测到两家可连。国内中文查询一个都不加，不占并发。\n"
          + "抓回的仍是公开结果页 HTML，由 App 自己解析、去重、打分、标来源；"
          + "不调搜索 API、不接对方排序、不内嵌 Chrome / Edge 内核。", 11, Util.SUB));

        box.addView(Util.tv(this, "启用方式", 12, Util.SUB));
        final RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.VERTICAL);
        RadioButton a = new RadioButton(this); a.setText("自动（国外场景才用，推荐）"); a.setId(9400); a.setTextSize(12);
        RadioButton b = new RadioButton(this); b.setText("总是开（每轮都并进 Google / Bing）"); b.setId(9401); b.setTextSize(12);
        RadioButton c = new RadioButton(this); c.setText("关（回到纯国内 172 源）"); c.setId(9402); c.setTextSize(12);
        g.addView(a); g.addView(b); g.addView(c);
        g.check(9400 + curMode);
        box.addView(g);

        Button re = Util.ghost(this, "立即重测 Google / Bing 可达性（后台跑，不阻塞搜索）");
        re.setTextSize(12);
        re.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            SourceProbe.force();
            try { Util.toast(MainActivity.this, "已触发后台重测，稍后再进来看结果"); }
            catch (Throwable ignore) {}
        }});
        box.addView(re, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this,
            "如实说：Google 在国内常被网络层挡住，不是 DNS / UA 能救的；"
          + "不可达时那组失败即跳过，国内源照常出结果，结果页会写明「0 条」。"
          + "系统非中文只是意图信号，不等于人在国外。", 10, Util.WARN));

        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("国外搜索引擎").setView(sv)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    int m = g.getCheckedRadioButtonId() - 9400;
                    if (m < 0 || m > 2) m = ForeignSearch.AUTO;
                    Prefs.setForeignSearchKey(MainActivity.this, ForeignSearch.modeKey(m));
                    try { Util.toast(MainActivity.this,
                            "已保存 · 国外搜索引擎 " + ForeignSearch.modeName(m)); }
                    catch (Throwable ignore) {}
                }
            })
            .setNegativeButton("取消", null).show();
    }

    /** 0.32：GitHub 轻加载状态，如实显示跳过数，不编造加速百分比 */
    private void githubDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "GitHub 轻加载", 15, Util.ACCENT));
        box.addView(Util.tv(this, GitHub.note(), 12, Util.TEXT));
        box.addView(Util.tv(this,
            "只拦 avatars.githubusercontent.com 这类头像域与追踪路径，回 1×1 透明 GIF；"
          + "\nraw.githubusercontent.com、user-images、camo、gist、githubassets（CSS/JS）全部放行，"
          + "所以 README 里的图和代码一个不少。"
          + "\n翻译也改成右上角提示式：默认不往 GitHub 注入整页脚本，这是提速最明显的一处。"
          + "\n\n如实说：改不了跨境链路。github.com 主文档本身慢时，只能靠 0.30 的"
          + "域名预热与首包慢时自研线路抢切，不能凭空变快。", 11, Util.SUB));
        Button open = Util.ghost(this, "打开 GitHub");
        open.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            openUrl("https://github.com/");
        }});
        box.addView(open);
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("GitHub 轻加载").setView(sv)
                .setPositiveButton("好", null).show();
    }

    /** 0.31：渲染状态 + 一键恢复 WWK（不偷偷切回内核） */
    private void renderDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "渲染状态 / WWK 自研内核", 15, Util.ACCENT));
        box.addView(Util.tv(this, RenderHealth.describe(this), 12, Util.TEXT));
        long w = RenderHealth.when(this);
        box.addView(Util.tv(this, "上次记录时间：" + (w > 0 ? new java.text.SimpleDateFormat(
                "MM-dd HH:mm", java.util.Locale.CHINA).format(new java.util.Date(w)) : "无")
          + "\n文件 HTML 预览：" + (RenderHealth.wwkPreview(this) ? "WWK 真 UI" : "已停用（稳定文本）")
          + "\n当前主内核：" + (Kernel.CUSTOM.equals(Prefs.kernel(this)) ? "WWK 自研" : "系统 WebView（默认）"),
          11, Util.SUB));
        Button r = Util.ghost(this, "清除失败记录 / 恢复 WWK 预览");
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            RenderHealth.reset(MainActivity.this);
            refreshHotPrefs();
            Util.toast(MainActivity.this, "已恢复；要继续用 WWK 请到设置里手动切换内核");
        }});
        box.addView(r);
        Button q = Util.ghost(this, "打开夸克网页版（排查分享链接）");
        q.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            openUrl(AppHub.QUARK_WEB);
        }});
        box.addView(q);
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("渲染状态").setView(sv)
                .setPositiveButton("好", null).show();
    }

    /** 官网卡：蓝底、带「打开官网」按钮，点卡片本身不跳转也不误触 */
    private View officialCard(final SearchHub.Item x) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundDrawable(Util.box(0xFFEAF0FF, Util.ACCENT, Util.dp(this, 10)));
        int p = Util.dp(this, 12);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Util.dp(this, 8);
        c.setLayoutParams(lp);

        LinearLayout first = new LinearLayout(this);
        first.setOrientation(LinearLayout.HORIZONTAL);
        first.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Util.tv(this, x.title, 16, Util.ACCENT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        first.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        first.addView(Util.tv(this, "官方", 10, Util.ACCENT));
        c.addView(first);

        TextView s = Util.tv(this, x.snippet == null ? "" : x.snippet, 12, 0xFF3B4A66);
        s.setPadding(0, Util.dp(this, 5), 0, 0);
        c.addView(s);
        TextView u = Util.tv(this, x.url, 10, Util.SUB);
        u.setPadding(0, Util.dp(this, 5), 0, 0);
        c.addView(u);

        Button open = Util.btn(this, "打开官网");
        open.setTextSize(12);
        open.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openUrl(x.url); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, Util.dp(this, 32));
        blp.topMargin = Util.dp(this, 8);
        c.addView(open, blp);
        return c;
    }

    private View resultRow(final SearchHub.Item x) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 12)));
        int p = Util.dp(this, 12);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Util.dp(this, 9);
        c.setLayoutParams(lp);

        LinearLayout first = new LinearLayout(this);
        first.setOrientation(LinearLayout.HORIZONTAL);
        TextView t = Util.tv(this, x.title, 14, Util.TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        first.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = Util.tv(this, OwnSearch.kindName(x.kind), 10, Util.ACCENT);
        badge.setPadding(Util.dp(this, 6), 0, 0, 0);
        first.addView(badge);
        c.addView(first);

        if (x.snippet != null && x.snippet.length() > 0) {
            TextView s = Util.tv(this, x.snippet, 12, Util.SUB);
            s.setPadding(0, Util.dp(this, 4), 0, 0);
            c.addView(s);
        }
        TextView u = Util.tv(this, x.url, 10, Util.ACCENT);
        u.setPadding(0, Util.dp(this, 4), 0, 0);
        c.addView(u);
        String from = (x.source == null || x.source.length() == 0)
                ? (x.third ? "第三方源" : "本地自建索引") : x.source;
        String chain = x.third
                ? "第三方页 → 自研解析 / 去重 / 打分" 
                : "自研抓取 → 自建索引 → BM25 排序";
        TextView src = Util.tv(this,
                (x.third ? "第三方 · " : "自研 · ") + "来源：" + from + " · " + chain, 10, Util.SUB);
        src.setPadding(0, Util.dp(this, 3), 0, 0);
        c.addView(src);
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openUrl(x.url); }
        });
        return c;
    }

    /** 明确非自研的出口：把词交给用户填的服务 / 系统浏览器 */
    private void webFallback(String q) {
        try {
            String tpl = Prefs.webFallbackTpl(this);
            if (tpl == null || tpl.trim().length() == 0) { Util.toast(this, "先在设置里填搜索模板"); return; }
            String u = tpl.replace("{q}", java.net.URLEncoder.encode(q, "UTF-8"));
            if (!Net.isUrl(u)) u = "https://" + u;
            openUrl(u);
            Util.toast(this, "已交给作者指定的引擎（非自研）");
        } catch (Throwable e) { Util.toast(this, "打开失败：" + e.getMessage()); }
    }

    /**
     * 开放 URL 清单 → 自己解析 → 交给 Crawler 自己抓 → 自己写 SQLite 倒排索引。
     * 只借「哪些 URL 存在」这份清单，不借排序、不借内容。
     */
    private void expandByDiscovery(final String q) {
        Util.toast(this, "正在从开放 URL 清单发现更多网址…");
        new Thread(new Runnable() {
            public void run() {
                Peak.yield(2500);   // 0.30 开放清单让路
                final Discover.Out d = Discover.query(q, Prefs.discoverSources(MainActivity.this));
                runOnUiThread(new Runnable() { public void run() {
                    Util.toast(MainActivity.this, d.note);
                }});
                if (d.urls.isEmpty()) return;
                Crawler.Job job = new Crawler.Job();
                for (String u : d.urls) job.seeds.add(u);
                job.maxPages = Math.min(40, d.urls.size());
                job.maxDepth = 0;
                job.perHost = 4;
                job.discover = false;
                Crawler.run(MainActivity.this, job, new Crawler.Callback() {
                    public void onProgress(String msg, int done, int total) {}
                    public void onDone(final int pages, final int indexed) {
                        runOnUiThread(new Runnable() { public void run() {
                            Util.toast(MainActivity.this,
                                    "开放清单入库完成：抓 " + pages + " 页 / 写入本机自研索引 " + indexed + " 条");
                        }});
                    }
                });
            }
        }, "wwj-discover").start();
    }

    /** 后台把一批网址抓进本地索引，不阻塞 UI */
    private void indexUrls(final List<String> urls) {
        if (urls == null || urls.isEmpty()) { Util.toast(this, "没有可入库的结果"); return; }
        Util.toast(this, "正在后台入库 " + urls.size() + " 个网页");
        new Thread(new Runnable() {
            public void run() {
                Peak.yield(2500);   // 0.30 批量建索引让路
                int n = 0;
                for (String u : urls) {
                    try { Index.put(MainActivity.this, Crawler.fromUrl(u)); n++; }
                    catch (Throwable e) {}
                }
                final int done = n;
                runOnUiThread(new Runnable() { public void run() {
                    Util.toast(MainActivity.this, "已入库 " + done + " 篇 · " + stats());
                }});
            }
        }, "wwj-index-results").start();
    }

    /* ============================ 打开网页 ============================ */
    /** URL 净化：索引页解析出来的链接可能带控制字符 / 空白 / 畸形 scheme */
    private String safeUrl(String raw) {
        if (raw == null) return null;
        String u = raw.trim().replaceAll("[\\r\\n\\t\\u0000-\\u001F]", "");
        // 0.58：带长签名参数的分享链接常超 4096，放宽到 8192；
        // 之前超长直接判「格式不对」，和长域名一起表现为「URL 不合法」
        if (u.length() == 0 || u.length() > 8192) return null;
        String low = u.toLowerCase(java.util.Locale.US);
        if (low.startsWith("javascript:") || low.startsWith("data:text/html")) return null;
        // 0.14：地址栏直接粘贴夸克 / UC 分享链接也能打开真实网页
        if (IntentUrl.isAppScheme(u)) {
            String real = IntentUrl.resolve(u);
            if (real != null) u = real;
        }
        if (!Net.isUrl(u)) u = "https://" + u;
        // 0.13 剥掉 m.sogou.com.web / xxx.lan 这类 DNS 搜索域污染
        String cleaned = Dns.cleanUrl(u);
        return cleaned == null ? u : cleaned;
    }

    private void openUrl(String url) { openUrl(url, false); }

    /**
     * 0.23：所有导航都过这里，先做一次很窄的「域名少字符」体检。
     * 截图里 https://m.sogou.co 少了末尾 m，.co 是合法 TLD 所以正则放行，
     * 搜狗才返回「URL不合法」。这里只提示、不静默改写：补全 / 原样 / 取消三选一。
     */
    private void openUrl(String url, boolean skipFix) {
        // 0.79：每次新导航**先清 DNS 缓存**，不等卡在低进度才清。
        // 旧 IP / 负缓存 / 上次被污染的解析是「卡 10%」的主因之一；
        // 清完立刻并发预热，用新鲜解析起跑，而不是等 4 秒看门狗来救。
        try { Dns.clear(); dnsCleanedAt = System.currentTimeMillis(); } catch (Throwable ignore) {}
        // 0.30：地址栏 / 结果页点开 / 外部分享进来的所有导航统一从这里走。
        // 在 WebView.loadUrl 之前就后台预热域名，晚高峰失败时 IP 已在缓存。
        try { Dns.preheat(url); } catch (Throwable ignore) {}
        // 0.37：Windy / GitHub 的关键子域一起预解析，后台并发、不阻塞导航
        if (hotWarm) try { WarmConnect.kick(url); } catch (Throwable ignore) {}
        hideSuggest();
        try {
            final String u = safeUrl(url);
            if (u == null) { Util.toast(this, "这个链接格式不对，已忽略"); return; }
            if (!skipFix) {
                final UrlFix.Fix fx = UrlFix.check(u);
                if (fx.suspicious) {
                    new AlertDialog.Builder(this)
                        .setTitle("网址可能少了字符")
                        .setMessage(fx.reason + "\n\n补全后：" + fx.corrected
                                + "\n\n这次请求能连上、页面也回来了，不是 DNS 或网络问题。")
                        .setPositiveButton("打开补全后的 " + fx.correctedHost,
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    addr.setText(fx.corrected);
                                    openUrl(fx.corrected, true);
                                }
                            })
                        .setNegativeButton("仍按原样打开",
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) { openUrl(u, true); }
                            })
                        .setNeutralButton("取消", null)
                        .show();
                    return;
                }
            }
            // 0.34：AUTO 判定「当前页是国外站」要用，只存当前 URL，不存查询词
            try { ForeignSearch.setCurrentUrl(u); } catch (Throwable ignore) {}
            Tab t = tabs.get(curTab);
            // 0.26：所有站点统一走同一个自研内核
            t.url = u;
            final BrowserView bv = ensureTabView(curTab, u);
            if (bv == null) { Util.toast(this, "渲染内核没起来，已回到首页"); showHome(); return; }
            showWeb();                       // 只切 visibility，不 detach 内核视图
            addr.setText(u);
            t.loadingUrl = u;
            pendingNav = u;
            sniffPage = u;
            // 0.43：Windy 快车道 + 地址栏一输入就把 5 个子域全部并发预解析
            fastLaneHost = SiteProfile.isFastLane(u) ? Index.hostOfCompat(u) : "";
            if (fastLaneHost.length() > 0) {
                if (hotWarm) try { WarmConnect.kickFast(u); } catch (Throwable ignore) {}
            }
            navGen++;                       // 0.37：旧页所有迟到的 reload 从此失效
            t.retries = 0;
            // 0.39：新导航重置看门狗与裸通道，每次导航都有一次救援额度
            progressSince = 0L; lastProgressSeen = 0; bareNav = false; stallRescued = 0;
            ghAltTried = false;
            watchUrl = ""; watchScheduled = false; stallCooldownUntil = 0L;
            lastPageFinishedAt = 0L;      // 新导航开始，之前的「加载成功」记录作废
            t.title = shortTitle(u);
            renderTabs();
            try { Prefs.addHistory(this, t.title, u); } catch (Throwable e) {}
            // post 到消息队列：避开 onPageFinished / stopLoading 与本次导航的竞态
            final String target = u;
            final WebView targetWv = bv.webView();
            // 0.37 修的是「先把上一次网页加载了，才加载下一个」（旧版 post 排队）；
            // 0.38 根因修复：0.37 在这里调了 bv.stop() → stopLoading()，
            // 紧接着 loadUrl() —— Chromium 的 stop 信号会串到新导航上，
            // 连接刚发起就被取消 → net::ERR_CONNECTION_ABORTED，卡在 10%。
            // WebView.loadUrl() 本身已会取消上一次导航，**根本不需要手动 stop**。
            // 0.36 能开是因为 stop 在 post() 里跑、那时上一页导航已结束；
            // 0.37 挪到调用栈直接跑就撞上了。保留「不 post 排队」的即时导航，
            // 保留 navGen/liveNav 7 处守卫（旧回调重试照样丢弃），只删 stop。
            NavAbort.reset();                     // 每次真新导航重置中止重试预算
            // 0.33：国外站切 Chromium / Edge 桌面 UA，国内站保持移动 UA；
            // 语言头由 LocaleKit 跟系统，在 SafeWebView.load 里带出。
            try { applyUaFor(targetWv, target); } catch (Throwable ignore) {}
            // 0.77：用户主动「打开一个网页」的唯一权威记录点，微秒时间戳 + URL
            try { MicroLog.pageOpen(target); } catch (Throwable ignore) {}
            try { bv.load(target); } catch (Throwable e) {
                CrashLog.appendStatic(e);
                Util.toast(MainActivity.this, "加载失败：" + e.getMessage());
            }
        } catch (Throwable e) {
            CrashLog.appendStatic(e);
            Util.toast(this, "打开失败：" + e.getMessage());
        }
    }

    private String shortTitle(String u) {
        String h = Index.hostOfCompat(u);
        if (h.length() > 0) return h.length() > 16 ? h.substring(0, 16) : h;
        return u.length() > 16 ? u.substring(0, 16) : u;
    }

    /** 0.26：唯一自研内核；每个标签只 addView 一次，之后靠 visibility 切换 */
    private BrowserView ensureTabView(int idx) { return ensureTabView(idx, null); }
    private BrowserView ensureTabView(int idx, String ignoredUrl) {
        try {
            Tab t = tabs.get(idx);
            if (t.bv == null) {
                BrowserView bv = Kernel.createBrowser(this, Prefs.kernel(this));
                View v = bv.asView();
                if (v == null) return null;
                v.setVisibility(View.GONE);
                webBox.addView(v, new FrameLayout.LayoutParams(-1, -1));   // 唯一一次 addView
                if (bv.webView() != null) configureWeb(bv.webView());        // 自定义内核可选
                t.bv = bv;
            }
            return t.bv;
        } catch (Throwable e) {
            CrashLog.appendStatic(e);
            return null;
        }
    }

    /**
     * 0.28：按版本需求调整（注释已中性化，不收录对话原文）
     * 只切一次：移出旧视图 → 换成 SafeWebView → 重新加载同一 URL → 持久化安全模式。
     */
    public void fallbackToSystem(final String url) {
        if (url == null || url.length() == 0) return;
        try {
            synchronized (fellBack) {
                if (fellBack.contains(curTab)) return;
                fellBack.add(curTab);
            }
            Prefs.setKernel(this, Kernel.SYSTEM);
            hotSafe = true;
            final Tab t = tabs.get(curTab);
            final BrowserView old = t.bv;
            if (old != null) {
                try {
                    View ov = old.asView();
                    if (ov != null) webBox.removeView(ov);
                } catch (Throwable ignore) {}
                try { old.destroy(); } catch (Throwable ignore) {}
            }
            final BrowserView nv = new SafeWebView(this);
            View v = nv.asView();
            v.setVisibility(View.GONE);
            webBox.addView(v, new FrameLayout.LayoutParams(-1, -1));
            if (nv.webView() != null) configureWeb(nv.webView());
            t.bv = nv; t.url = url; t.loadingUrl = url; t.retries = 0;
            try { ensureChipOnTop(); } catch (Throwable ignore) {}
            showWeb();
            v.post(new Runnable() {
                public void run() { try { MicroLog.pageOpenIfNew(url); nv.load(url); } catch (Throwable ignore) {} }
            });
            try { addr.setText(url); } catch (Throwable ignore) {}
            try { Util.toast(MainActivity.this, "自研内核异常，已自动切回系统 WebView"); }
            catch (Throwable ignore) {}
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    private void setVis(BrowserView b, boolean show) {
        if (b == null || b.asView() == null) return;
        try { b.asView().setVisibility(show ? View.VISIBLE : View.GONE); }
        catch (Throwable ignore) {}
    }

    private void noteKernel(String s) {
        try { status.setVisibility(View.VISIBLE); status.setText(s);
              status.postDelayed(new Runnable() { public void run() {
                  try { status.setVisibility(View.GONE); } catch (Throwable e) {}
              }}, 2600); } catch (Throwable e) {}
    }

    /** 所有 WebView 回调统一走这里：切回 UI 线程 + 吞掉一切异常，绝不让异常冒到 WebView 线程 */
    /**
     * 0.42：进度卡死看门狗。三条复发路径全修：
     *   ① 旧版 `if (!hotInteractive) return` —— 用户关掉交互站保护，看门狗也一起失效；
     *   ② 旧版 onPageStarted 每次都清零 progressSince，重复回调让计时永远归零；
     *   ③ 旧版 `stallRescued > 0` 只允许救一次，第二次卡住就再也不管。
     * 现在：不依赖任何开关、4 秒介入、带冷却最多 3 次、每次都清 DNS 缓存与全部误标。
     */
    private void progressWatch(final WebView view, final int n) {
        if (n >= Interactive.SMART_STALL_PROGRESS) { progressSince = 0L; watchScheduled = false; return; }
        if (progressSince == 0L) progressSince = System.currentTimeMillis();
        if (watchScheduled) return;
        watchScheduled = true;
        final long gen = navGen;
        final int atProgress = n;          // 0.79：记下这次调度时的进度，用来判「有没有在涨」
        view.postDelayed(new Runnable() { public void run() {
            try {
                watchScheduled = false;
                if (!liveNav(view, gen)) return;
                // 0.79：进度在涨就说明连接在走，别打断；把计时往后挪，不重装页面
                if (lastProgressSeen > atProgress) {
                    progressSince = System.currentTimeMillis();
                    return;
                }
                // 0.42：bareNav 不再直接放行 —— 救援后又卡住也要能再救，
                // 靠 8 秒冷却 + 最多 3 次控制，不无限 reload。
                if (lastPageFinishedAt > progressSince) return;
                if (System.currentTimeMillis() < stallCooldownUntil) return;
                if (!Interactive.smartStalled(System.currentTimeMillis(), progressSince, lastProgressSeen)) return;
                rescueNavigation(view, gen);
            } catch (Throwable ignore) {}
        }}, Interactive.SMART_CONNECT_MS + 120L);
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
        // 仍卡住时 onPageFinished 不会来，裸通道必须由定时器自己复位，
        // 否则第二次卡 10% 就再也没人管了。
        final long at = System.currentTimeMillis();
        view.postDelayed(new Runnable() { public void run() {
            try {
                if (bareNav && System.currentTimeMillis() - at >= 6000L) bareNav = false;
            } catch (Throwable ignore) {}
        }}, 6500L);
        hideError(); lastPageFinishedAt = 0L;
        if (!liveNav(view, gen)) return;
        try { view.loadUrl(u); } catch (Throwable ignore) {}
        try { Util.toast(MainActivity.this,
                "低进度停滞：已清 DNS 缓存与代理名单，直连重载（第 " + stallRescued + " 次 · 不切代发）"); }
        catch (Throwable ignore) {}
    }

    private void ui(final Runnable r) {
        try {
            runOnUiThread(new Runnable() { public void run() {
                try { r.run(); } catch (Throwable e) { CrashLog.appendStatic(e); }
            }});
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }
    private void trySet(Runnable r) { try { r.run(); } catch (Throwable e) { CrashLog.appendStatic(e); } }

    private void configureWeb(final WebView v) {
        final WebSettings s = v.getSettings();
        // 逐条设置：某个 ROM 缺某个 setter 也不影响其余配置
        trySet(new Runnable() { public void run() { s.setJavaScriptEnabled(true); }});
        trySet(new Runnable() { public void run() { s.setDomStorageEnabled(true); }});
        trySet(new Runnable() { public void run() { s.setDatabaseEnabled(true); }});
        trySet(new Runnable() { public void run() { s.setAllowFileAccess(true); }});
        trySet(new Runnable() { public void run() { s.setAllowContentAccess(true); }});
        trySet(new Runnable() { public void run() { s.setAllowFileAccessFromFileURLs(true); }});
        trySet(new Runnable() { public void run() { s.setAllowUniversalAccessFromFileURLs(true); }});
        trySet(new Runnable() { public void run() { s.setLoadsImagesAutomatically(true); }});
        trySet(new Runnable() { public void run() { s.setBlockNetworkLoads(false); }});
        trySet(new Runnable() { public void run() { s.setDefaultTextEncodingName("utf-8"); }});
        trySet(new Runnable() { public void run() { s.setSupportZoom(true); }});
        trySet(new Runnable() { public void run() { s.setBuiltInZoomControls(true); }});
        trySet(new Runnable() { public void run() { s.setDisplayZoomControls(false); }});
        trySet(new Runnable() { public void run() { s.setLoadWithOverviewMode(true); }});
        trySet(new Runnable() { public void run() { s.setUseWideViewPort(true); }});
        trySet(new Runnable() { public void run() { s.setJavaScriptCanOpenWindowsAutomatically(false); }});
        trySet(new Runnable() { public void run() { s.setSupportMultipleWindows(false); }});
        trySet(new Runnable() { public void run() { s.setCacheMode(WebSettings.LOAD_DEFAULT); }});
        trySet(new Runnable() { public void run() { s.setDefaultFontSize(Prefs.renderBoost(MainActivity.this) ? 16 : 14); }});
        trySet(new Runnable() { public void run() { s.setMinimumFontSize(10); }});
        trySet(new Runnable() { public void run() {
            // 0.33：先给一个默认（AUTO 下即移动 UA），openUrl 会按目标站覆盖成
            // Chromium / Edge。SYSTEM 模式完全不覆盖，留系统 WebView 自带 UA。
            String ua = Foreign.ua("", Foreign.mode());
            if (ua.length() > 0) s.setUserAgentString(ua);
        }});
        trySet(new Runnable() { public void run() { setMixedContent(s); }});
        trySet(new Runnable() { public void run() {
            s.setLayoutAlgorithm(WebSettings.LayoutAlgorithm.NORMAL);
        }});
        // SINGLE_COLUMN 已被 Android 废弃，在部分 WebView 上会让页面空白/错版；
        // 改回 NORMAL，移动端适配交给 viewportJs 注入的 meta viewport。
        // 不再 setLayerType(LAYER_TYPE_HARDWARE)：WebView 自己管绘制层，
        // 强制硬件层 + detach/attach 是 native 崩溃的经典组合。

        try {
            v.setWebChromeClient(new WebChromeClient() {
            /* 0.145：网页 <input type=file> 的**原生**回调。
             * 从 0.48 起一直没实现：编译用的 android.jar 没有 onShowFileChooser，
             * WebChromeClient 父类默认实现直接返回 false，于是所有网页的
             * 「choose your files」点了都不弹选择器。0.48 用注入桥绕，
             * 可 0.120 删助手后桥要 ghAssistMode 激活、0.144 又把它放在
             * hotSafe 的 early return 之后，默认安全模式下永远注入不了。
             * 这版直接补真回调：任何网页、任何内核模式都能弹系统文件选择器。
             * 不加 @Override（编译期父类没有该方法），但方法描述符与
             * framework 完全一致，运行时由真机 WebView 正常回调。 */
            public boolean onShowFileChooser(WebView view,
                    android.webkit.ValueCallback<android.net.Uri[]> cb,
                    android.webkit.WebChromeClient$FileChooserParams params) {
                try {
                    if (webFileCb != null) { try { webFileCb.onReceiveValue(null); } catch (Throwable ignore) {} }
                    webFileCb = cb;
                    if (SitePerms.get(MainActivity.this, SitePerms.host(curUrl()),
                            SitePerms.FILE) == SitePerms.OFF) {
                        Util.toast(MainActivity.this,
                            "此站「📎 选择本机文件（网页上传）」已关，去「🔐 当前网站权限」开");
                        if (webFileCb != null) { try { webFileCb.onReceiveValue(null); } catch (Throwable ignore) {} }
                        webFileCb = null;
                        return true;
                    }
                    android.content.Intent it = new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT);
                    it.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                    it.setType("*/*");
                    // 编译 android.jar 没有 EXTRA_ALLOW_MULTIPLE 常量，用官方字符串值，不改运行期语义
                    it.putExtra("android.intent.extra.ALLOW_MULTIPLE", true);
                    try {
                        String[] acc = params == null ? null : params.getAcceptTypes();
                        if (acc != null && acc.length > 0 && acc[0] != null && acc[0].length() > 0
                                && !"*/*".equals(acc[0])) it.setType(acc[0]);
                    } catch (Throwable ignore) {}
                    startActivityForResult(android.content.Intent.createChooser(it, "选择要上传的文件"),
                            REQ_WEB_FILE_NATIVE);
                    return true;
                } catch (Throwable e) {
                    if (cb != null) try { cb.onReceiveValue(null); } catch (Throwable ignore) {}
                    webFileCb = null;
                    try { Util.toast(MainActivity.this, "打不开文件选择器："
                        + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())); }
                    catch (Throwable ignore) {}
                    return true;
                }
            }
            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, android.os.Message msg) {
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
                // 0.108：站点权限「弹窗 / 新窗口」关了，native 侧第二道兜底
                try {
                    if (SitePerms.get(MainActivity.this, SitePerms.host(curUrl()),
                            SitePerms.POPUP) == SitePerms.OFF) {
                        ui(new Runnable() { public void run() {
                            try {
                                Util.toast(MainActivity.this,
                                    "此站「弹窗 / 新窗口」已关，去「🔐 当前网站权限」可开");
                                SitePerms.ask(MainActivity.this, curUrl(),
                                    new String[] { SitePerms.POPUP },
                                    new SitePerms.Decide() {
                                        public void onAllow(java.util.List<String> a) {}
                                    });
                            } catch (Throwable ignore) {}
                        }});
                        if (msg != null && msg.obj != null) {
                            try { android.os.Message.obtain().sendToTarget(); } catch (Throwable ignore) {}
                        }
                        return true;
                    }
                } catch (Throwable ignore) {}
                return false;   // 只拦弹窗，不拦网页导航
            }
            @Override public void onReceivedTitle(final WebView view, final String title) {
                ui(new Runnable() { public void run() {
                    if (title == null || title.length() == 0 || curTab >= tabs.size()) return;
                    Tab t = tabs.get(curTab);
                    if (t.bv != null && t.bv.webView() == view) {
                        t.title = title.length() > 14 ? title.substring(0, 14) : title;
                        renderTabs();
                    }
                }});
            }
            @Override public void onProgressChanged(final WebView view, final int n) {
                ui(new Runnable() { public void run() {
                    if (curTab >= tabs.size() || tabs.get(curTab).bv == null
                            || tabs.get(curTab).bv.webView() != view) return;
                    if (curTab < tabs.size()) tabs.get(curTab).lastProgress = n;
                    lastProgressSeen = n;
                    progressWatch(view, n);   // 0.39：卡在 10% 的兜底
                    if (n < 100) {
                        status.setVisibility(View.VISIBLE); status.setText("加载 " + n + "%");
                        // 0.49：子资源卡住时别让这行字一直挂屏幕上，4 秒后自动收起
                        if (statusHide != null) status.removeCallbacks(statusHide);
                        statusHide = new Runnable() { public void run() {
                            try { status.setVisibility(View.GONE); } catch (Throwable ignore) {}
                        }};
                        status.postDelayed(statusHide, 4000L);
                    } else {
                        if (statusHide != null) status.removeCallbacks(statusHide);
                        status.setVisibility(View.GONE);
                    }
                }});
            }
            /** 页面清理脚本用 console 上报本次移除数量，这里累加到设置页的计数 */
            private void count(String message) {
                try {
                    if (message != null && message.startsWith("__WWJ_ADS:")) {
                        int v = Integer.parseInt(message.substring(10).trim());
                        if (v > 0) Guard.removedAds.addAndGet(v);
                    }
                } catch (Throwable e) {}
            }
            @Override public void onConsoleMessage(String message, int lineNumber, String sourceID) {
                count(message);
            }
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage cm) {
                try {
                    if (cm == null) return true;
                    String msg = cm.message();
                    count(msg);
                } catch (Throwable e) {}
                return true;
            }

            /** 0.18：接管网页请求的视频全屏，铺满整屏、隐藏状态栏与底栏 */
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                showFullscreen(view, cb);
            }
            @Override public void onShowCustomView(View view, int requestedOrientation, CustomViewCallback cb) {
                showFullscreen(view, cb);
            }
            @Override public void onHideCustomView() { hideFullscreen(); }

            /**
             * 0.103：网站发起权限申请。旧版完全没覆盖 → 系统默认一律 deny()，
             * 用户连「申请了什么」都看不见。现在逐项弹窗，只 grant 用户允许的那些资源。
             * 不加 @Override：沙盒 framework 是旧 API，没有 onPermissionRequest；
             * 真机父类有该方法，按签名照样回调（编译期用 _t64/stubcls 的桩）。
             */
            public void onPermissionRequest(final android.webkit.PermissionRequest req) {
                try {
                    if (req == null) return;
                    final String[] res = req.getResources();
                    SitePerms.ask(MainActivity.this, curUrl(), SitePerms.idsOf(res),
                        new SitePerms.Decide() {
                            public void onAllow(final java.util.List<String> allow) {
                                ui(new Runnable() { public void run() {
                                    try {
                                        String[] g = SitePerms.resourcesOf(allow, res);
                                        if (g.length > 0) req.grant(g); else req.deny();
                                    } catch (Throwable e) { try { req.deny(); } catch (Throwable ignore) {} }
                                }});
                            }
                        });
                } catch (Throwable e) { try { req.deny(); } catch (Throwable ignore) {} }
            }

            /** 0.103：网页定位申请同样走三态；WHILE 时 retain=false，不跨会话记住 */
            @Override public void onGeolocationPermissionsShowPrompt(
                    final String origin, final android.webkit.GeolocationPermissions.Callback cb) {
                try {
                    SitePerms.ask(MainActivity.this, origin, new String[] { SitePerms.GEO },
                        new SitePerms.Decide() {
                            public void onAllow(final java.util.List<String> allow) {
                                ui(new Runnable() { public void run() {
                                    try {
                                        boolean ok = allow.contains(SitePerms.GEO);
                                        boolean retain = ok && SitePerms.get(MainActivity.this,
                                                SitePerms.host(origin), SitePerms.GEO) == SitePerms.ON;
                                        cb.invoke(origin, ok, retain);
                                    } catch (Throwable e) {
                                        try { cb.invoke(origin, false, false); } catch (Throwable ignore) {}
                                    }
                                }});
                            }
                        });
                } catch (Throwable e) {
                    try { cb.invoke(origin, false, false); } catch (Throwable ignore) {}
                }
            }
        });
        } catch (Throwable e) { CrashLog.appendStatic(e); }

        // 0.40：翻译桥加 Sink。同步 translate() 只跑离线（毫秒级），
        // 未覆盖的句子 queueMiss() 只入队，AsyncTranslate 后台补翻后
        // 通过这里 evaluateJavascript 回灌 window.__wwjApply()。
        // 用 ui() 切回主线程，injectJs 内部已有 post + 兼容兜底。
        try { v.addJavascriptInterface(new TranslateBridge(new TranslateBridge.OnLang() {
                    public void onEnglish(final String host, final String title, final String url) {
                        onEnglishDetected(host, title, url);
                    }
                }, new TranslateBridge.Sink() {
                    public void eval(final String js) {
                        ui(new Runnable() { public void run() {
                            try { injectJs(v, js); } catch (Throwable ignore) {}
                        }});
                    }
                }), "WWJTranslate"); }
        catch (Throwable e) { CrashLog.appendStatic(e); }
        // 0.48：网页 <input type=file> 的 App 原生接管（只在助手模式注入 JS）
        // 0.96：官网内嵌版直接把 base64 交给 App 写盘，绕开 Blob/data 下载失败
        try { v.addJavascriptInterface(new DlBridge(MainActivity.this), "WWJDl"); }
        catch (Throwable e) { CrashLog.appendStatic(e); }

        try { v.addJavascriptInterface(new FileBridge(new FileBridge.OnPick() {
                    public void pick() {
                        ui(new Runnable() { public void run() {
                            try {
                                String h = SitePerms.host(curUrl());
                                if (SitePerms.get(MainActivity.this, h, SitePerms.FILE) == SitePerms.OFF) {
                                    Util.toast(MainActivity.this,
                                        "此站「📎 选择本机文件（网页上传）」已关，去「🔐 当前网站权限」开；"
                                      + "0.144 起网页上传桥已默认接管，开了就能弹选择器");
                                    return;
                                }
                                pickFile(REQ_WEB_FILE);
                            } catch (Throwable ignore) {}
                        }});
                    }
                }), "WWJFile"); } catch (Throwable ignore) {}
        // 0.108：站点权限代理桥（24 项） + 密码框粘贴完成回调
        try { v.addJavascriptInterface(new PermBridge(this, new PermBridge.Url() {
                    public String current() { return curUrl(); }
                }), "WWJPerm"); } catch (Throwable ignore) {}
        try { v.addJavascriptInterface(new Object() {
                    @JavascriptInterface public void done(int ok, String why) {
                        ui(new Runnable() { public void run() {
                            try { Util.toast(MainActivity.this,
                                    ok == 1 ? "已填入密码框（内容未保存 / 未记录）"
                                            : "没找到可填的密码框，可先在网页里点一下输入框"); }
                            catch (Throwable ignore) {}
                        }});
                    }
                }, "WWJInput"); } catch (Throwable ignore) {}
        // 0.51 ⑮：媒体嗅探桥。只把「当前页真实出现的地址」回传，native 侧去重、不自动下载。
        try { v.addJavascriptInterface(new Object() {
                    @JavascriptInterface public void onFound(final String json) {
                        ui(new Runnable() { public void run() {
                            try { MediaSniff.mergeFound(sniffPage, json); } catch (Throwable ignore) {}
                        }});
                    }
                    @JavascriptInterface public void onHtml(final String html) {
                        ui(new Runnable() { public void run() {
                            try { MediaSniff.mergeHtml(sniffPage, html); } catch (Throwable ignore) {}
                        }});
                    }
                    @JavascriptInterface public void onOpaque(final String u) {
                        ui(new Runnable() { public void run() {
                            try { OpLog.add("媒体无直链 " + u.substring(0, Math.min(60, u.length()))); }
                            catch (Throwable ignore) {}
                        }});
                    }
                }, "WWJMedia"); } catch (Throwable ignore) {}
        try { ensureChipOnTop(); } catch (Throwable ignore) {}
        try {
            v.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                try {
                    if (url != null && url.startsWith("javascript:")) return false;
                    if (url == null) return false;
                    // 0.138：网址黑名单 —— 命中就不加载，给写明规则的拦截页
                    final String blk = WebBlack.match(url);
                    if (blk != null) {
                        final String page = WebBlack.blockedPage(url, blk);
                        ui(new Runnable() { public void run() {
                            try {
                                WebView w = curTab < tabs.size() && tabs.get(curTab).bv != null
                                        ? tabs.get(curTab).bv.webView() : null;
                                if (w != null) w.loadDataWithBaseURL(null, page, "text/html", "UTF-8", null);
                                Util.toast(MainActivity.this, "🚫 已拦截：" + blk);
                            } catch (Throwable ignore) {}
                        }});
                        return true;
                    }
                    // 0.44：有些站不是走下载回调，而是直接导航到 .apk。
                    // 同样只对该网页勾选了的域名生效，别的站一律放行。
                    if (PerSiteRules.blockApk(curUrl())
                            && PerSiteRules.isApk(url, null, null)) {
                        PerSiteRules.noteApk();
                        Util.toast(MainActivity.this, "已按本网页规则拦截 APK 地址");
                        return true;
                    }

                    // 0.14 截图修复：intent:// / android-app:// 这类不是网页，
                    // 交还 WebView 必然 ERROR_UNSUPPORTED_SCHEME(-10)。
                    // 按 QQ 浏览器 / Chrome 的做法：先解出 fallback 真实网址直接打开。
                    if (IntentUrl.isAppScheme(url)) {
                        final String real = IntentUrl.resolve(url);
                        if (real != null && (real.startsWith("http://") || real.startsWith("https://"))) {
                            pendingNav = real;
                            if (curTab < tabs.size()) {
                                Tab t = tabs.get(curTab);
                                t.url = real; t.loadingUrl = real; t.retries = 0;
                            }
                            final long genLate = navGen;
                            view.post(new Runnable() { public void run() {
                                if (!liveNav(view, genLate)) return;   // 0.37
try { MicroLog.pageOpenIfNew(real); } catch (Throwable ignore) {}
                                try { view.loadUrl(real); } catch (Throwable ignore) {}
                            }});
                            try { addr.setText(real); } catch (Throwable ignore) {}
                            try { status.setVisibility(View.VISIBLE);
                                  status.setText("已解析分享链接 → " + real);
                                  status.postDelayed(new Runnable() { public void run() {
                                      try { status.setVisibility(View.GONE); } catch (Throwable e) {}
                                  }}, 2200); } catch (Throwable ignore) {}
                            return true;
                        }
                        // 解不出网页：交给系统里能处理它的 App（夸克 / UC / 微信…）
                        final boolean blocked = Prefs.blockJump(MainActivity.this);
                        final String schemeDesc = IntentUrl.describe(url);
                        final String raw = url;
                        ui(new Runnable() { public void run() {
                            if (blocked) { Util.toast(MainActivity.this, "已拦截唤起外部 App：" + schemeDesc); return; }
                            // 0.31：夸克分享链接解不出网页时，旧版只甩一句 toast，
                            // 用户看到的就是「夸克经常打不开」。给三个明确出口。
                            try {
                                Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(raw));
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(i);
                                return;
                            } catch (Throwable ignore) {}
                            new AlertDialog.Builder(MainActivity.this)
                                .setTitle(schemeDesc + " 没能打开")
                                .setMessage("这不是普通网页地址，系统里也没有能处理它的应用。\n"
                                    + "可以直接打开夸克网页版，或复制原链接去别的 App 粘贴。")
                                .setPositiveButton("打开夸克网页版", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) { openUrl(AppHub.QUARK_WEB); }
                                })
                                .setNeutralButton("打开夸克网盘", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) { openUrl(AppHub.QUARK_DISK); }
                                })
                                .setNegativeButton("复制原链接", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        try {
                                            android.content.ClipboardManager cm =
                                                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                            cm.setText(raw);
                                            Util.toast(MainActivity.this, "已复制");
                                        } catch (Throwable e) { Util.toast(MainActivity.this, "复制失败"); }
                                    }
                                }).show();
                        }});
                        return true;
                    }

                    // 0.13 关键修复：页面内点搜索 / 表单提交会产生带 DNS 搜索域的
                    // 「第二次导航」（m.sogou.com.web/searchList.jsp）。这里直接纠正，
                    // 不让它落到 WebView 自己的解析器里报 -2。
                    final String clean = Dns.cleanUrl(url);
                    if (clean != null && !clean.equals(url)) {
                        pendingNav = clean;
                        if (curTab < tabs.size()) {
                            Tab t = tabs.get(curTab);
                            t.url = clean; t.loadingUrl = clean; t.retries = 0;
                        }
                        final long genLate2 = navGen;
                        view.post(new Runnable() { public void run() {
                            if (!liveNav(view, genLate2)) return;   // 0.37
                try { MicroLog.pageOpenIfNew(clean); } catch (Throwable ignore) {}
            try { view.loadUrl(clean); } catch (Throwable ignore) {}
                        }});
                        try { addr.setText(clean); } catch (Throwable ignore) {}
                        try { status.setVisibility(View.VISIBLE); status.setText("已纠正 DNS 搜索域 → " + clean);
                              status.postDelayed(new Runnable() { public void run() {
                                  try { status.setVisibility(View.GONE); } catch (Throwable e) {}
                              }}, 1800); } catch (Throwable ignore) {}
                        return true;
                    }
                    pendingNav = url;                 // 页面内导航也要记，主文档判断才准
                    try { Dns.preheat(url); } catch (Throwable ignore) {}  // 0.30 提前解析，不等失败
        // 0.32：GitHub 内容域一起预热，点 README 里的 raw / 图片不再现解析
        try {
            if (GitHub.isGithub(url))
                for (String h : GitHub.preheatHosts()) Dns.preheat(h);
        } catch (Throwable ignore) {}
                    if (curTab < tabs.size()) {
                        Tab t = tabs.get(curTab);
                        t.url = url; t.loadingUrl = url;
                    }
                } catch (Throwable e) { CrashLog.appendStatic(e); }
                return false;
            }

            /**
             * 0.56：API21+ 的重载。框架会优先调它，所以这里先识别 audio 类请求，
             * 再**显式委托回下面那个老重载** —— 否则 0.28~0.43 的所有短路逻辑
             * （纯净站 / 快车道 / GitHub 轻加载 / 广告 / 导航保护）在 API21+ 会整段不执行。
             * 不加 @Override：本机精简 android.jar 没有 WebResourceRequest，
             * 真机上框架 WebViewClient 有同签名方法，运行时按动态分派照样命中。
             */
            public android.webkit.WebResourceResponse shouldInterceptRequest(
                    WebView view, android.webkit.WebResourceRequest req) {
                String u = "";
                try {
                    u = req.getUrl().toString();
                    // 响应 MIME 在拦截时拿不到；用 Accept: audio/* + 后缀双判定，如实不冒充 Content-Type
                    boolean audioAccept = false;
                    try {
                        java.util.Map<String, String> hs = req.getRequestHeaders();
                        if (hs != null) for (java.util.Map.Entry<String, String> e : hs.entrySet())
                            if (e.getKey() != null && e.getKey().equalsIgnoreCase("Accept")
                                && e.getValue() != null
                                && e.getValue().toLowerCase(java.util.Locale.US).contains("audio"))
                                audioAccept = true;
                    } catch (Throwable ignore) {}
                    if (u.length() > 0 && (audioAccept || MusicFiles.isMediaUrl(u))
                            && !req.isForMainFrame())
                        offerAudio(u, sniffPage);
                } catch (Throwable ignore) {}
                return shouldInterceptRequest(view, u);
            }

            /**
             * 运行在 WebView 的 IO 线程：任何异常抛出去都可能直接杀进程。
             * 整段包死，出错一律返回 null（= 照常放行该资源）。
             */
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                try {
                    // 0.51 ⑮：资源嗅探放在所有短路之前，但只记录 URL、绝不返回非 null。
                    // 主文档仍 WebView 直连、不代发、不改响应；纯净站 / 快车道也能嗅到请求。
                    try { MediaSniff.seen(sniffPage, url, ""); } catch (Throwable ignore) {}
                    // 0.56：音频请求底部弹导入条。只记录 + post，绝不返回非 null、不代发
                    try {
                        if (url != null && url.startsWith("http") && MusicFiles.isMediaUrl(url))
                            offerAudio(url, sniffPage);
                    } catch (Throwable ignore) {}
                    // 0.43：Windy「打开太慢」的主因之一 —— 几百个瓦片 / 纹理请求
                    // 每个都要跑 cleanUrl / 纯净判定 / 广告规则 / DNS / HLS，
                    // 同步 JNI 回调里累积就是秒级开销。命中快车道整页直接放行，
                    // 连 URL 解析都不做。主文档 0.42 本就直连，不代发。
                    if (fastLaneHost.length() > 0) { fastLaneSkipped++; return null; }
                    // 0.32：GitHub 轻加载（可关）。这是 0.28「安全模式一律交还 WebView」
                    // 的第二条极窄例外，只拦明确头像域与追踪路径，回 1×1 透明 GIF；
                    // raw / user-images / camo / gist / githubassets（CSS/JS）全部放行。
                    if (hotGithubLite && url != null && GitHub.isAvatarOrTracking(url)) {
                        GitHub.skipped.incrementAndGet();
                        return GitHub.transparentGif();
                    }
                    // 0.39：卡在 10% 的根因 —— 主文档被自写 socket 代发挂住，
                    // 连 GitHub 不通就永远不返回，而且 WebView 不报 error。
                    // 交互站（SPA）与救援中的裸通道一律交还 WebView 直连，绝不代发。
                    // 0.42：不再依赖交互站开关 —— 用户关掉保护时 0.39 的双保险会一起失效，
                    // 这正是「GitHub 又进不去了」复发的一条路。交互站主文档一律直连。
                    if (url != null && (bareNav || Interactive.isInteractive(url))) return null;
                    if (hotSafe) {
                        // 0.30 回归修复：0.28 为了「不添乱」把整段短路，连 0.17
                        // 「失败过才切自研 DNS」的兜底一并关掉 —— 晚高峰系统 DNS
                        // 一抖，只能干等 WebView 超时，表现就是「打不开 / 太慢」。
                        // 这里只留一条极窄例外：该 host 已标为失败/慢 + 当前是主文档
                        // → 走自研 DNS 直连 IP。其余资源一律 return null，
                        // 完整保留 0.28 的直连 / HTTP2 / 流式渲染快路径。
                        try {
                            String sh = Index.hostOfCompat(url);
                            if (sh.length() > 0 && forceProxyHosts.contains(sh)) {
                                String cu = "", ou = "";
                                try { cu = view.getUrl(); } catch (Throwable ignore) {}
                                try { ou = view.getOriginalUrl(); } catch (Throwable ignore) {}
                                Tab st = curTab < tabs.size() ? tabs.get(curTab) : null;
                                boolean isMain = url.equals(pendingNav)
                                    || (st != null && (url.equals(st.loadingUrl) || url.equals(st.url)))
                                    || (cu != null && url.equals(cu)) || (ou != null && url.equals(ou));
                                if (isMain) {
                                    android.webkit.WebResourceResponse r = proxyViaOwnDns(view, url, true);
                                    if (r != null) return r;
                                }
                            }
                        } catch (Throwable e) { CrashLog.appendStatic(e); }
                        return null;
                    }
                    if (url == null) return null;
                    final String low0 = url.toLowerCase(java.util.Locale.US);
                    if (!low0.startsWith("http")) return null;

                    // 0.18：纯净站点（豆包 / Windy）的所有资源一步短路。
                    // 连广告正则、DNS 探测、HLS 判定都不跑 —— 这些重站每帧几百个
                    // 瓦片/接口请求，少一次判定就少一次主线程/IO 开销。
                    if (SiteProfile.pure(url, hotPure)) return null;

                    // 0.18 补：AI 站点的 /api/、SSE、WebSocket、流式回答一律交还 WebView。
                    // 这些请求被拦一次或重发一次，前端就报「服务器繁忙 / 请稍后再试」。
                    if (SiteProfile.isApiRequest(low0)) return null;

                    // 0.18：视频/音频/图片/纹理/wasm 一律直接放行，
                    // 既不进广告规则（正则很重），也不进 DNS 代发（避免重缓冲）。
                    // 唯一例外：HLS 主列表要拦下来选最高码率那一档。
                    // 0.18 补：只对「像主列表」的 URL 动手，且结果缓存，
                    // 否则每个分片列表都被无谓多请求一次，视频反而更卡。
                    boolean masterHls = hotHq && Media.mayBeMaster(low0);
                    if (Media.isMediaUrl(low0) && !masterHls) return null;
                    if (masterHls) {
                        if (Media.hlsCached(url)) {
                            String cached = Media.hlsGet(url);
                            if (cached != null) return new android.webkit.WebResourceResponse(
                                "application/vnd.apple.mpegurl", "UTF-8",
                                new java.io.ByteArrayInputStream(cached.getBytes("UTF-8")));
                            return null;
                        }
                        try {
                            String body = Util.decode(Net.fetch(url, 5000).data);
                            String best = Media.highestVariant(body);
                            if (best != null) {
                                Media.hlsPut(url, best);
                                return new android.webkit.WebResourceResponse(
                                    "application/vnd.apple.mpegurl", "UTF-8",
                                    new java.io.ByteArrayInputStream(best.getBytes("UTF-8")));
                            }
                            Media.hlsPut(url, null);   // 不是 master：记下来，别再 fetch
                        } catch (Throwable ignore) {}
                        return null;   // 不是 master 或解析失败：原样放行
                    }

                    // 0.13：先剥 DNS 搜索域污染。m.sogou.com.web → m.sogou.com
                    final String clean = Dns.cleanUrl(url);
                    final boolean polluted = clean != null && !clean.equals(url);
                    final String target = polluted ? clean : url;

                    // 主文档判断：把「页面内第二次导航」也纳入（pendingNav 由
                    // shouldOverrideUrlLoading 记录），不再只靠 t.loadingUrl 字符串比对。
                    boolean main = false;
                    String cur = "";
                    try { cur = view.getUrl(); } catch (Throwable e) {}
                    try {
                        String orig = view.getOriginalUrl();
                        Tab t = curTab < tabs.size() ? tabs.get(curTab) : null;
                        String loading = t == null ? "" : t.loadingUrl;
                        main = url.equals(cur) || target.equals(cur)
                            || (orig != null && orig.length() > 0 && (url.equals(orig) || target.equals(orig)))
                            || (loading != null && loading.length() > 0 && (url.equals(loading) || target.equals(loading)))
                            || (pendingNav.length() > 0 && (url.equals(pendingNav) || target.equals(pendingNav)));
                    } catch (Throwable e) {}

                    // ---- 广告拦截：主文档绝不拦 ----
                    if (!main && hotAds) {
                        String low = low0;
                        int q = low.indexOf('?'); if (q > 0) low = low.substring(0, q);
                        // 0.18 热路径：静态资源（css/js/字体/wasm/json）与同站图片不跑广告正则。
                        // Windy 一次几百个瓦片/纹理请求，逐条跑规则是肉眼可见的慢。
                        boolean staticAsset = low.endsWith(".css") || low.endsWith(".js")
                            || low.endsWith(".mjs") || low.endsWith(".json") || low.endsWith(".wasm")
                            || low.endsWith(".woff") || low.endsWith(".woff2") || low.endsWith(".ttf")
                            || low.endsWith(".otf") || low.endsWith(".map")
                            || low.endsWith(".svg") || low.endsWith(".ico");
                        if (staticAsset) return null;
                        boolean media = low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
                            || low.endsWith(".gif") || low.endsWith(".webp") || low.endsWith(".svg")
                            || low.endsWith(".ico") || low.endsWith(".bmp") || low.endsWith(".avif")
                            || low.endsWith(".mp4") || low.endsWith(".m3u8") || low.endsWith(".webm")
                            || low.endsWith(".mp3") || low.endsWith(".woff") || low.endsWith(".woff2")
                            || low.endsWith(".ttf") || low.endsWith(".css");
                        if (!media && Guard.isAd(target, Index.hostOfCompat(cur), false)) {
                            Guard.blockedAds.incrementAndGet();
                            return Guard.empty();
                        }
                    }

                    // ---- 0.13 自研 DNS 代理 ----
                    // 放宽条件：主文档 / URL 被污染 / 系统 DNS 解析失败但 DoH 有 IP
                    // 三种情况一律接管。旧版只在「字符串匹配上 loadingUrl」时接管，
                    // 页面内导航漏掉 → 交还 WebView → ERR_NAME_NOT_RESOLVED(-2)。
                    if (hotDns) {
                        int scope = hotDnsScope;
                        final String host = Index.hostOfCompat(target);
                        final boolean forced = host.length() > 0 && forceProxyHosts.contains(host);
                        boolean doProxy;
                        if (hotFast) {
                            // 0.17：正常导航一律交还 WebView —— 零额外 DoH、零代发，
                            // 直接享受系统 DNS / 连接复用 / HTTP2 / 流式渲染。
                            // 只有两种例外：URL 已被 DNS 搜索域污染、或该域名上次真失败过。
                            doProxy = scope != 2 && (polluted || forced
                                    || (forced && scope == 1 && isSmallAsset(low0)));
                        } else {
                            // 旧行为（设置里可切回）：主文档全程代发 + 每页一次 DoH 探测
                            boolean dnsBad = false;
                            try {
                                if (host.length() > 0) {
                                    Dns.Answer a = Dns.lookup(host);
                                    dnsBad = !a.system && !a.ips.isEmpty();
                                }
                            } catch (Throwable ignore) {}
                            doProxy = scope != 2 && (main || polluted || dnsBad
                                    || (scope == 1 && isSmallAsset(low0)));
                        }
                        if (doProxy) {
                            android.webkit.WebResourceResponse r = proxyViaOwnDns(view, target, main || polluted);
                            if (r != null) return r;
                            // 代理失败且 URL 被污染：不能交还 WebView（必然 -2），
                            // 改为 post 一次干净 URL 的重新导航。
                            if (polluted) {
                                final String retry = clean;
                                final long genLate = navGen;
                                view.post(new Runnable() { public void run() {
                                    if (!liveNav(view, genLate)) return;   // 0.37 旧页迟到，丢弃
try { MicroLog.pageOpenIfNew(retry); } catch (Throwable ignore) {}
                                    try { view.loadUrl(retry); } catch (Throwable ignore) {}
                                }});
                                return Guard.empty();
                            }
                        }
                    }
                } catch (Throwable e) { CrashLog.appendStatic(e); }
                return null;
            }

            @Override public void onPageStarted(final WebView view, final String url, android.graphics.Bitmap favicon) {
                final long t0 = System.currentTimeMillis();
                // 0.77：重定向 / 页内跳转到新 URL 另记一条；同一 URL 的重复回调不重复记
                try { MicroLog.pageOpenIfNew(url); } catch (Throwable ignore) {}
                // 0.103：导航到别的站，上一站的「仅使用时允许」立刻失效
                try { SitePerms.setForeground(url); } catch (Throwable ignore) {}
                ui(new Runnable() { public void run() {
                    if (curTab >= tabs.size() || url == null) return;
                    Tab t = tabs.get(curTab);
                    if (t.bv != null && t.bv.webView() == view) {
                        addr.setText(url); t.url = url;
                        // 0.43：页面内导航 / 后退也要重判快车道，
                        // 离开 Windy 后必须立刻关掉，别把别的站也短路了。
                        fastLaneHost = SiteProfile.isFastLane(url) ? Index.hostOfCompat(url) : "";
                        if (fastLaneHost.length() > 0 && hotWarm)
                            try { WarmConnect.kickFast(url); } catch (Throwable ignore) {}
                        t.navStart = t0; t.lastProgress = 0;
                        // 0.42：只在**换 URL** 时重置看门狗计时。
                        // 旧版每次 onPageStarted 都清零，卡住时 WebView 重复回调同一 URL
                        // 会让计时永远归零 → 看门狗永远不触发（GitHub 又卡 10% 的第二个原因）。
                        if (!url.equals(watchUrl)) {
                            watchUrl = url;
                            progressSince = 0L; lastProgressSeen = 0;
                            watchScheduled = false;
                        }
                        // 0.32：换新页先把胶囊收起，避免上一页的提示盖在新页上
                        try { translateChip.setVisibility(View.GONE); } catch (Throwable ignore) {}
                        // 0.37：只清「本页有没有译文」的 UI 标记，
                        // **绝不动 hotSticky** —— 旧版在这里把状态清掉，
                        // 导致换一个页面 onPageFinished 就不再重注入，译文全丢。
                        pageTranslated = false; langHintUrl = "";
                        // 0.107：新导航恢复默认自动翻译（用户上一页的「还原原文」不带到新页）
                        suppressAutoUrl = "";
                        Peak.setLoading(true);
                        try { Dns.preheat(url); } catch (Throwable ignore) {}
                        // 0.42：全天加速，关键子域预解析白天也跑
                        if (hotWarm) try { WarmConnect.kick(url); } catch (Throwable ignore) {}
                        peakSlowWatch(view, t, url);          // 0.42：纯无损预热，不切线路
                        if (Peak.active()) {
                            try { status.setVisibility(View.VISIBLE);
                                  status.setText(fastLaneHost.length() > 0
                                      ? "Windy 快车道 · 已并发预热 " + WarmConnect.windyTargetCount()
                                        + " 个子域 · 全页零判定直连"
                                      : "全天加速中 · 首包 " + Peak.avgRtt() + " ms"); }
                            catch (Throwable ignore) {}
                        }
                    }
                }});
            }

            @Override public void onPageFinished(final WebView view, final String url) {
                // 0.77：补「完成于 N μs / 耗时 N μs」，失败页没有 onPageFinished 就保持「加载中」
                try { MicroLog.pageFinish(url, view.getTitle()); } catch (Throwable ignore) {}
                ui(new Runnable() { public void run() {
                    try {
                        if (curTab >= tabs.size()) return;
                        Tab t = tabs.get(curTab);
                        if (t.bv == null || t.bv.webView() != view) return;
                        // 0.39：救援完成立刻复位裸通道并留一份快照给本次注入判断。
                        // 不能放到方法结尾 —— hotSafe / pure 两个 early return 会跳过它，
                        // bareNav 就永远 true，之后每页都不翻译不懒加载。
                        final boolean wasBare = bareNav;
                        if (bareNav) bareNav = false;
                        final boolean ads = Prefs.blockAds(MainActivity.this);
                        final boolean clean = Prefs.textAdClean(MainActivity.this);
                        final boolean boost = Prefs.renderBoost(MainActivity.this);
                        final boolean strong = Prefs.strongAd(MainActivity.this);
                        final boolean img = Prefs.imgBoost(MainActivity.this);
                        final boolean hq = Prefs.maxQuality(MainActivity.this);
                        // 页面真的加载完了：无论之前有没有弹过错误层，一律撤掉。
                        // 旧版缺这一句，子资源一报错就把错误覆盖层永久盖在正常页面上，
                        // 表现就是「明明打开了，却一直显示网页打不开」。
                        lastPageFinishedAt = System.currentTimeMillis();
                        if (t.navStart > 0) { Peak.noteRtt(lastPageFinishedAt - t.navStart); t.navStart = 0; }
                        Peak.setLoading(false);
                        hideError();
                        final boolean pure = SiteProfile.pure(url, Prefs.pureAi(MainActivity.this));
                        // 0.43：Windy 这类画布站连 light 翻译 / light 懒加载都不注入。
                        // 旧版 pure 仍会注入两个 light 脚本，WebGL 主线程被抢，
                        // 这就是「Windy 太慢」的另一半。翻译是用户主动点的，
                        // 但画布站首屏优先让给网页自己，一个脚本都不塞。
                        // 0.132：file:// 本地 HTML / canvas 游戏页显式不注入。
                        // 旧版只靠下面 url.startsWith("http") 隐式挡，一旦以后放宽门槛
                        // 就会把游戏 HUD 的中文翻成半吊子句子（0.49 404 页同款坑）。
                        final boolean noInject = pure || fastLaneHost.length() > 0
                                || GameDetect.noTranslate(url);
                        // 0.39：B 站 / 知乎 / 微博这类 SPA 一律零常驻 Observer。
                        final boolean interactive = hotInteractive && Interactive.isInteractive(url);
                        // 0.51 ⑮：一次性媒体嗅探。不装 Observer、不改 DOM、不拦事件，
                        // 纯净站 / 快车道不注入（但 native 的请求记录那条路仍然生效）。
                        if (!noInject && !wasBare && url != null && url.startsWith("http"))
                            injectJs(view, MediaSniff.scanJs());
                        // 0.37 持续翻译：用户点过一次「翻译网页」后，hotSticky 一直为真，
                        // 每一页 onPageFinished 都重新注入 —— 换页、后退、地址栏再搜都不丢。
                        // SPA 的 pushState 不触发本回调，由注入脚本自己 hook history 补翻。
                        // 纯净站（AI / 画布 / 夸克）用 light 模式：只翻一次 + 一次延迟补，
                        // 不常驻 Observer、不 hook history，不重演「服务器繁忙」那种卡顿。
                        // 0.49：404 页不翻译。截图里「查找代码，项目，和人们 GitHub:」
                        // 就是硬翻 404 页出来的半吊子句子，看着像 UI 坏了。
                        final boolean notFound = GitHubHelper.is404Title(
                                view.getTitle() == null ? "" : view.getTitle());
                        // 0.109：自动翻译优先于 sticky / mustTranslate 两条老路。
                        // 真因：覆盖安装会留下旧 shared_prefs 里的 translateSticky=true
                        // （用户以前点过一次「翻译网页」），于是每页都进 sticky 分支、
                        // 用旧 hotDir；方向若被设成中→英，英文页被 mostlyChinese 挡掉，
                        // 就是「默认翻译成中文」开着却一行不翻。
                        // 0.138：唯一总闸 —— master 关 / 命中翻译白名单 → 一行 JS 都不注入
                        final boolean gateOk = TranslateGate.allow(url);
                        final boolean autoZhNow = gateOk && hotAutoZh && !noInject && !notFound
                                && !pageTranslated && url != null && url.startsWith("http")
                                && !url.equals(suppressAutoUrl);
                        if (gateOk && !autoZhNow && hotSticky && !noInject && url != null && url.startsWith("http")) {
                            TranslateBridge.setConfig(hotDir, hotStrict, Prefs.fullTranslate(MainActivity.this));
                            // 0.43：登录 / 设备验证 / 2FA / 改密页也用 light，
                            // 不装常驻 Observer，保证「至少还可以打开 GitHub」。
                            // 0.49：404 页不注入翻译（硬翻错误页会出半吊子句子）。
                            if (!notFound) {
                                injectJs(view, WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                        GitHub.isGithub(url),
                                        pure || interactive || GitHub.isFormPage(url), Prefs.fullTranslate(MainActivity.this)));
                                pageTranslated = true;
                            }
                        } else if (!autoZhNow && GitHub.mustTranslate(url) && !noInject && !notFound
                                && !pageTranslated && url != null && url.startsWith("http")) {
                            // 0.50：pages.github.com / docs.github.com 打开就整页翻，
                            // 不用先点「翻译网页」；404 页与纯净站仍不翻。
                            TranslateBridge.setConfig(hotDir, hotStrict, Prefs.fullTranslate(MainActivity.this));
                            injectJs(view, WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                    true, false, Prefs.fullTranslate(MainActivity.this)));
                            pageTranslated = true;
                        } else if (autoZhNow) {
                            // 0.107 默认翻译成中文；0.109 修两处真因：
                            //  (a) 旧 sticky 抢先执行，方向不是 EN2ZH → 上面把 autoZhNow 提前；
                            //  (b) 旧代码把 interactive 也算进 form，GitHub 首页被判成「表单页」
                            //      而走 LIGHT：只翻一次 + 1400ms 补一次、不装 Observer。
                            //      GitHub 首页的 trending 列表是 SPA 异步插入的，补扫完再插的
                            //      节点永远不翻，看起来就是「整页没翻译」。现在 LIGHT 只留给
                            //      pure（AI / 画布站），GitHub 按 GH=800ms debounce 常驻跟随。
                            //      formSafe 只在真登录 / 2FA / 改密页开，首页照常全量。
                            boolean form = pure || GitHub.isFormPage(url);
                            boolean light = pure;
                            TranslateBridge.setConfig(Bilingual.EN2ZH, hotStrict,
                                    Prefs.fullTranslate(MainActivity.this));
                            final String jsAuto = WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                    GitHub.isGithub(url), light,
                                    Prefs.fullTranslate(MainActivity.this), form);
                            injectJs(view, jsAuto);
                            pageTranslated = true;
                            // 0.110：真自愈。0.97 起注入脚本里少一个 }，整段 IIFE 解析失败，
                            // evaluateJavascript 静默什么都不做 —— 之前几轮改注入优先级全在
                            // 下游白修。现在页面侧首轮 batch 会回报 diag；2.5s 内没回报就
                            // 撤掉旧状态重注入一次（少数 ROM 上桥与 evaluateJavascript 时序
                            // 错开也能救回来），并把结果写进翻译自检。
                            final WebView wv = view;
                            final String wurl = url;
                            final String wjs = jsAuto;
                            try { wv.postDelayed(new Runnable() { public void run() {
                                try {
                                    if (curTab >= tabs.size()) return;
                                    Tab tb = tabs.get(curTab);
                                    if (tb == null || tb.bv == null
                                            || tb.bv.webView() != wv) return;
                                    if (!wurl.equals(curUrl()) && !wurl.equals(tb.url)) return;
                                    if (TranslateBridge.diagFresh(9000L)) return;
                                    injectJs(wv, WebTranslate.offJs());
                                    injectJs(wv, wjs);
                                } catch (Throwable ignore) {}
                            }}, 2500L); } catch (Throwable ignore) {}
                        } else if (hotAutoProbe && hotHint && !pure && !pageTranslated
                                && url != null && url.startsWith("http")) {
                            // 0.35 默认 hotAutoProbe=false：不再有自动弹窗，
                            // 翻译只在设置 / 菜单里主动点「翻译网页」才注入。
                            maybeProbeEnglish(view, url);
                        }
                        // 0.108：站点权限代理 + 密码框「安全键盘」解锁。
                        // 必须放在下面 hotSafe 的 return 之前（autoFallback 默认 true）。
                        // 权限三态是实时查 Java 桥的；改了设置由 reapplyInputAndPerms() 重注入。
                        if (!noInject && !notFound && url != null && url.startsWith("http")) {
                            try { applySiteSettings(view, url); } catch (Throwable ignore) {}
                            try {
                                injectJs(view, SitePermJs.js());
                                String ph = SitePerms.host(url);
                                boolean pk = SitePerms.get(MainActivity.this, ph, SitePerms.PASTE) != SitePerms.OFF;
                                boolean ik = SitePerms.get(MainActivity.this, ph, SitePerms.IME) != SitePerms.OFF;
                                injectJs(view, (pk || ik) ? InputFree.js(pk, ik) : InputFree.restoreJs());
                            } catch (Throwable ignore) {}
                        }
                        // 0.37 懒加载：首屏外的 img / 跨域 iframe 滑到视口附近才加载。
                        // 放在 hotSafe / pure 的 early-return 之前 —— 系统 WebView 安全模式
                        // 与纯净站都要吃到；纯净站用 light 只扫一次、不装常驻 Observer。
                        // 0.44：只对勾选题名了「禁止弹到另一个网页」的域名注入一次性脚本。
                        // 无常驻 Observer；画布站 noInject 不注入，但 native 兜底仍生效。
                        if (!noInject && !wasBare && url != null
                                && PerSiteRules.blockPopup(url)) {
                            String rj = SiteRuleJs.once(true);
                            if (rj.length() > 0) injectJs(view, rj);
                        }
                        if (hotLazy && !interactive && !noInject && !wasBare
                                && url != null && url.startsWith("http")) {
                            String lj = LazyMedia.js(pure, false);
                            if (lj.length() > 0) injectJs(view, lj);
                        }
                        // 0.28 安全模式：一个脚本都不注入，让 WebView 自己把网页画完
                        if (hotSafe) {
                            if (url != null && url.startsWith("http")) {
                                t.url = url;
                                try { Prefs.addHistory(MainActivity.this, shortTitle(url), url); }
                                catch (Throwable ignore) {}
                            }
                            status.setVisibility(View.GONE);
                            return;
                        }
                        final String flag = url + "|" + ads + "|" + clean + "|" + boost
                                + "|" + strong + "|" + img + "|" + hq + "|" + pure
                                + "|" + interactive + "|" + wasBare;
                        if (!wasBare && !flag.equals(injected.get(view))) {
                            injected.put(view, flag);
                            // 0.18：豆包 / Windy 这类重 SPA 与 WebGL 站点，一个脚本都不注入。
                            // 常驻 MutationObserver + 多个注入脚本会抢主线程、干扰流式 XHR，
                            // 前端就显示「服务器繁忙」。纯净模式只做「不添乱」。
                            if (pure) {
                                // 0.43：不再每次 onPageFinished 弹一次 toast（干扰 + 耗时）
                                if (url != null && url.startsWith("http")) {
                                    t.url = url;
                                    try { Prefs.addHistory(MainActivity.this, shortTitle(url), url); }
                                    catch (Throwable ignore) {}
                                }
                                status.setVisibility(View.GONE);
                                return;
                            }
                            // 不再用 loadUrl("javascript:")：它在 onPageFinished 里会与
                            // 下一次导航竞态，是「点结果页就卡退」的主因之一。
                            // 强力拦截默认开：只给明确广告容器加 display:none，
                            // 不删任何节点、不读页面文字，正文绝不会被误删。
                            if (interactive) {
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
                            }
                            if (url != null && url.startsWith("http")) {
                                t.url = url;
                                try { Prefs.addHistory(MainActivity.this, shortTitle(url), url); }
                                catch (Throwable e) {}
                            }
                        }
                        status.setVisibility(View.GONE);
                        maybeInjectGhAssist(view, url);   // 0.48：GitHub 助手注入点
                    } catch (Throwable e) { CrashLog.appendStatic(e); }
                }});
            }

            @Override public void onReceivedError(final WebView view, final int code, final String desc, final String failingUrl) {
                ui(new Runnable() { public void run() {
                    try {
                        if (curTab >= tabs.size() || tabs.get(curTab).bv == null
                                || tabs.get(curTab).bv.webView() != view) return;
                        final Tab t = tabs.get(curTab);
                        String cur = "";
                        try { cur = view.getUrl(); } catch (Throwable e) {}
                        if (cur == null) cur = "";
                        final String f = failingUrl == null ? "" : failingUrl;

                        // ① 只认主文档。旧版把「cur 为空 / about:blank」也当成主文档兜底，
                        //    结果图片、iframe、统计脚本一失败就弹错误页盖住正常页面。
                        boolean main = f.length() == 0
                                || f.equals(t.loadingUrl)
                                || (cur.length() > 0 && f.equals(cur));
                        if (!main) return;

                        // ② 延迟确认：若这 1.4 秒内页面真的加载完成（onPageFinished 已置
                        //    时间戳并撤掉错误层），就不再弹。这一层把「部分打不开都显示
                        //    网页打不开」的误报彻底过滤掉。
                        final String target = f.length() > 0 ? f
                                : (cur.length() > 0 ? cur : t.loadingUrl);
                        final long genDelay = navGen;   // 0.37：建回调时就固定代次
                        view.postDelayed(new Runnable() { public void run() {
                            try {
                                if (System.currentTimeMillis() - lastPageFinishedAt < 1400) return;
                                if (!liveNav(view, genDelay)) return;   // 0.37 旧页迟到，整个错误兜底丢弃
                                if (curTab >= tabs.size() || tabs.get(curTab) != t) return;
                                // 0.38 截图修复：net::ERR_CONNECTION_ABORTED 不是 DNS 失败。
                                // 它常被映射成 -6(ERROR_CONNECT)，旧版见 -6 就把域名永久
                                // 标进 forceProxyHosts 并 reload → 主文档走自写 socket 代发
                                // → 再 abort → 死循环（GitHub 卡在 10% 就是这个）。
                                // 这里先清误标、切断 DNS 代理分支，只做一次「不掐断」的直接重试。
                                if (WvErrors.isAborted(code, desc)) {
                                    String ah = Index.hostOfCompat(target);
                                    if (ah.length() > 0) forceProxyHosts.remove(ah);
                                    if (NavAbort.allowRetry(code, desc)) {
                                        hideError();
                                        lastPageFinishedAt = 0L;
                                        t.retries = 0;
                                        if (!liveNav(view, genDelay)) return;
                                        // 不带 stop、不 reload、不换 UA：直接 load 一次
                            try { MicroLog.pageOpenIfNew(target); } catch (Throwable ignore) {}
            try { view.loadUrl(target); } catch (Throwable ignore) {}
                                        try { Util.toast(MainActivity.this,
                                                "连接被中止（不是 DNS），已不掐断直接重试一次"); }
                                        catch (Throwable ignore) {}
                                        return;
                                    }
                                    // 预算用完：落错误页，reason() 会明写「不是 DNS 解析失败」
                                }
                                // 0.17：快导航下第一次失败，先只对这个域名切自研 DNS 代理重试。
                                // 正常页面完全不代发，所以这一步只在真出问题时发生。
                                // 0.38：aborted 已被上面拦掉，不会把域名误标进代理名单。
                                // 0.42：旧版这里 forceProxyHosts.add(h) + reload()，
                                // 域名被永久标进代发名单，之后每次导航都卡 10%。
                                // 现在只清缓存、走裸通道直接 load 一次，绝不回写名单、绝不 reload。
                                // 0.51：连接超时不是解析问题，跳过这轮「清缓存再直连」的自动 reload，
                                // 不再让用户干等第二轮超时，直接落带四个出口的如实错误页。
                                if (!WvErrors.isTimeout(code, desc)
                                        && NavAbort.shouldDnsRetry(code, desc)
                                        && (code == -2 || code == -5 || code == -8 || code == -11)
                                        && target.length() > 0) {
                                    if (!liveNav(view, genDelay)) return;
                                    try { Dns.clear(); forceProxyHosts.clear(); } catch (Throwable ignore) {}
                                    bareNav = true;
                                    hideError(); lastPageFinishedAt = 0L;
                        try { MicroLog.pageOpenIfNew(target); } catch (Throwable ignore) {}
            try { view.loadUrl(target); } catch (Throwable ignore) {}
                                    Util.toast(MainActivity.this, "解析 / 连接失败：已清 DNS 缓存，直连重试（不切代发）");
                                    return;
                                }
                                // 0.11：Windy 这类海外站常见证书 / 协议 / UA 差异，
                                // 自动换一次协议并切桌面 UA 再试，不成功才显示带原因的错误页。
                                if (!WvErrors.isTimeout(code, desc)
                                        && Prefs.autoRetry(MainActivity.this) && t.retries == 0) {
                                    String alt = retryVariant(target);
                                    if (alt != null && !alt.equals(target)) {
                                        t.retries = 1;
                                        hideError();
                                        lastPageFinishedAt = 0L;
                                        try {
                                            WebSettings ws = view.getSettings();
                                            String rua = Foreign.ua(target, Foreign.mode());
                                            if (rua.length() > 0) ws.setUserAgentString(rua);
                                        } catch (Throwable ignore) {}
                                        if (!liveNav(view, genDelay)) return;   // 0.37 旧页迟到，丢弃
                            try { MicroLog.pageOpenIfNew(alt); } catch (Throwable ignore) {}
            try { view.loadUrl(alt); } catch (Throwable ignore) {}
                                        Util.toast(MainActivity.this, "打不开，已自动换协议 / 桌面模式重试");
                                        return;
                                    }
                                }
                                // 0.46：GitHub 裸域失败只自动试一次真实 www 域名。
                                // 不编造镜像、不 reload、不带 stop、不写代发名单；
                                // 用 ghAltTried 卡死预算，绝不重演 abort 循环。
                                // 0.51：超时时自动改试 www 只会把同一条链路再等一遍；
                                // 改为错误页上手动点「改试 www」，用户自己决定。
                                if (!WvErrors.isTimeout(code, desc)
                                        && GithubGuard.isGithub(target) && !ghAltTried
                                        && GithubGuard.hasAlt(target)) {
                                    ghAltTried = true;
                                    final String alt = GithubGuard.altUrl(target);
                                    if (!liveNav(view, genDelay)) return;
                                    hideError(); lastPageFinishedAt = 0L;
                        try { MicroLog.pageOpenIfNew(alt); } catch (Throwable ignore) {}
            try { view.loadUrl(alt); } catch (Throwable ignore) {}
                                    try { Util.toast(MainActivity.this,
                                            "主域连不上：已改试 www.github.com 一次（真实域名）"); }
                                    catch (Throwable ignore) {}
                                    return;
                                }
                                Peak.setLoading(false);
                                showError(target, code, desc);
                            } catch (Throwable e) { CrashLog.appendStatic(e); }
                        }}, 1400);
                    } catch (Throwable e) { CrashLog.appendStatic(e); }
                }});
            }

            @Override public void onReceivedSslError(WebView view, final android.webkit.SslErrorHandler handler, android.net.http.SslError err) {
                try { handler.proceed(); } catch (Throwable e) {}
                ui(new Runnable() { public void run() {
                    Util.toast(MainActivity.this, "站点证书异常，已按作者的设置继续加载");
                }});
            }
        });
        } catch (Throwable e) { CrashLog.appendStatic(e); }

        try {
            v.setDownloadListener(new DownloadListener() {
                public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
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
                    // 0.108：站点权限「网页发起的下载」关了，native 侧第二道兜底
                    try {
                        String dh = SitePerms.host(curUrl());
                        if (SitePerms.get(MainActivity.this, dh, SitePerms.DOWNLOAD) == SitePerms.OFF) {
                            ui(new Runnable() { public void run() {
                                try { Util.toast(MainActivity.this,
                                        "此站「网页下载」已关，去「🔐 当前网站权限」可开"); }
                                catch (Throwable ignore) {}
                            }});
                            return;
                        }
                    } catch (Throwable ignore) {}
                    // 0.96：blob: / data: 不是 http 地址，直接交给 Dl.start 会被拼成
                    //       https://blob:… 而必然失败 —— 这正是「官网下载失败」的真因。
                    try {
                        String low = url == null ? "" : url.toLowerCase(java.util.Locale.US);
                        if (low.startsWith("data:")) {
                            DataUrlSave.go(MainActivity.this, url, null); return;
                        }
                        if (low.startsWith("blob:")) {
                            // WebView 的 blob 只有页面 JS 能取回。官网已优先走 WWJDl 桥直存；
                            // 第三方页面仍用 blob 时给明确出路，不再假装发起了一个会失败的下载。
                            Util.toast(MainActivity.this,
                                "当前页用 blob 触发下载（本 App 不会把它当网址下）："
                              + "请点页面里的「用 data 链接另存」，或到系统浏览器打开本页。");
                            return;
                        }
                        Dl.start(MainActivity.this, url, null);
                    } catch (Throwable e) { CrashLog.appendStatic(e); }
                }
            });
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /** 只有这些小资源才在「范围=主文档+小资源」模式下代发；视频音频绝不代理 */
    private boolean isSmallAsset(String low) {
        int q = low.indexOf('?'); if (q > 0) low = low.substring(0, q);
        return low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
            || low.endsWith(".gif") || low.endsWith(".webp") || low.endsWith(".svg")
            || low.endsWith(".ico") || low.endsWith(".bmp") || low.endsWith(".avif")
            || low.endsWith(".css") || low.endsWith(".js") || low.endsWith(".json")
            || low.endsWith(".woff") || low.endsWith(".woff2") || low.endsWith(".ttf");
    }

    /**
     * 用自研 DNS 层代发一次 GET，把字节交给 WebView。
     * - 主文档必然是 GET，不会被误当成表单提交
     * - Cookie 从 CookieManager 带出，响应 Set-Cookie 回灌，登录态不丢
     * - 小资源做 5 分钟内存缓存，避免每个图标重跑网络
     * - 跟随重定向后把最终地址写回地址栏
     * - 任何异常都返回 null 交还 WebView，绝不在这个 IO 线程抛出
     */
    private android.webkit.WebResourceResponse proxyViaOwnDns(final WebView view,
                                                              final String url, boolean main) {
        // 0.42：按版本需求调整（注释已中性化，不收录对话原文）
        // 交还 WebView 直连才能拿到系统 DNS / 连接复用 / HTTP2 / 流式渲染，
        // 这本身就是最快的路；自写 socket 才是卡 10% 的元凶。
        if (!hotMainProxy) return null;
        try {
            if (!main) {
                Cached c = dnsCache.get(url);
                if (c != null && c.fresh())
                    return new android.webkit.WebResourceResponse(c.mime, c.enc,
                            new java.io.ByteArrayInputStream(c.data));
            }
            java.util.Map<String, String> h = new java.util.HashMap<String, String>();
            try {
                String ck = android.webkit.CookieManager.getInstance().getCookie(url);
                if (ck != null && ck.length() > 0) h.put("Cookie", ck);
            } catch (Throwable ignore) {}

            Net.Raw r = Net.fetchRaw(url, Peak.fetchTimeout(6500), h,
                    main ? 4L * 1024 * 1024 : 1024L * 1024);

            java.util.List<String> sc = r.headers.get("set-cookie");
            if (sc != null && !sc.isEmpty()) {
                try {
                    android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
                    for (String s : sc) cm.setCookie(url, s);
                } catch (Throwable ignore) {}
            }
            String mime = r.contentType == null ? "" : r.contentType;
            int semi = mime.indexOf(';'); if (semi > 0) mime = mime.substring(0, semi);
            mime = mime.trim();
            if (mime.length() == 0) mime = guessMime(url);
            String enc = (r.charset == null || r.charset.length() == 0) ? "utf-8" : r.charset;
            if (!main) dnsCache.put(url, new Cached(r.data, mime, enc));
            if (r.finalUrl != null && !r.finalUrl.equals(url)) {
                final String fu = r.finalUrl;
                view.post(new Runnable() { public void run() {
                    try {
                        addr.setText(fu);
                        if (curTab < tabs.size()) tabs.get(curTab).url = fu;
                    } catch (Throwable ignore) {}
                }});
            }
            return new android.webkit.WebResourceResponse(mime, enc,
                    new java.io.ByteArrayInputStream(r.data));
        } catch (Throwable e) {
            // 代理失败就老实交还 WebView，绝不把异常抛到 IO 线程
            try { Dns.forget(Index.hostOfCompat(url)); } catch (Throwable ignore) {}
            return null;
        }
    }

    /** 自写扩展名 → MIME，不依赖老 android.jar 里没有的方法 */
    private String guessMime(String u) {
        String low = u.toLowerCase(java.util.Locale.US);
        int q = low.indexOf('?'); if (q > 0) low = low.substring(0, q);
        int h = low.indexOf('#'); if (h > 0) low = low.substring(0, h);
        if (low.endsWith(".html") || low.endsWith(".htm") || low.endsWith(".shtml")) return "text/html";
        if (low.endsWith(".js") || low.endsWith(".mjs")) return "application/javascript";
        if (low.endsWith(".css")) return "text/css";
        if (low.endsWith(".json") || low.endsWith(".map")) return "application/json";
        if (low.endsWith(".xml") || low.endsWith(".rss") || low.endsWith(".atom")) return "application/xml";
        if (low.endsWith(".txt") || low.endsWith(".text")) return "text/plain";
        if (low.endsWith(".png")) return "image/png";
        if (low.endsWith(".jpg") || low.endsWith(".jpeg")) return "image/jpeg";
        if (low.endsWith(".gif")) return "image/gif";
        if (low.endsWith(".webp")) return "image/webp";
        if (low.endsWith(".svg")) return "image/svg+xml";
        if (low.endsWith(".ico")) return "image/x-icon";
        if (low.endsWith(".bmp")) return "image/bmp";
        if (low.endsWith(".woff")) return "font/woff";
        if (low.endsWith(".woff2")) return "font/woff2";
        if (low.endsWith(".ttf")) return "font/ttf";
        if (low.endsWith(".pdf")) return "application/pdf";
        return "text/html";   // 主文档兜底
    }

    /* ==================== 0.30 晚高峰慢启动抢切 ==================== */
    /**
     * 只做一次、只在真慢的时候：高峰期 1100ms（常规 1800ms）还没进度，
     * 且自研 DNS 已经预热到 IP，就把该域名标为「走自研直连」并 reload 一次。
     *
     * 不重演 0.17 的「全量主文档代发」：正常页面完全不碰，只有这一个 host
     * 的这一次主文档改走 App 自研 HTTP 栈（Host + SNI 原域名、证书 SAN 照验），
     * 图片/JS/API/视频仍由 WebView 直连，HTTP/2 与流式渲染不丢。
     * 已切过的 host 直接跳过，绝不循环 reload。
     */
    /**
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

    private void networkDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "网络 / 晚高峰状态", 15, Util.ACCENT));
        box.addView(Util.tv(this, Peak.describe(), 12, Util.TEXT));
        box.addView(Util.tv(this,
            "平均首包 " + Peak.avgRtt() + " ms（最近 " + Peak.samples() + " 次）\n"
          + "DNS 缓存 " + (Peak.dnsTtl() / 60000) + " 分钟 · 页面缓存 " + (Peak.pageCacheTtl() / 60000) + " 分钟\n"
          + "App 层超时 " + Peak.fetchTimeout(6500) + " ms · 慢启动阈值 " + Peak.slowMs() + " ms\n"
          + "后台任务" + (Peak.shouldYield() ? "正在让路" : "正常运行")
          + " · 自研 DNS 缓存 " + Dns.cacheSize() + " 条\n\n"
          + WarmConnect.describe() + "\n\n"
          + "0.43 打开速度：启动并发预热 " + WarmConnect.commonCount() + " 个常用域（含 Windy "
          + WarmConnect.windyCommonCount() + " 个）· GitHub 关键子域 "
          + WarmConnect.extraCount("github.com") + " 个 · 8 线程池 · 无损预热 " + Peak.slowMs() + " ms\n"
          + PerSiteRules.note() + "\n"
          + "0.47 点击安全：\n" + ClickSafe.diagnose(curUrl(), PerSiteRules.count(), hotSticky) + "\n"
          + ClickSafe.note() + "\n\n"
          + "0.46 自研 DNS：" + Dns.note() + "\n"
          + Dns.poolStats() + "\n"
          + GithubGuard.note() + "\n"
          + "Windy 快车道：本会话短路 " + fastLaneSkipped + " 个子资源判定 · "
          + (fastLaneHost.length() > 0 ? "当前页生效中" : "当前页未命中") + "\n"
          + SiteProfile.fastLaneNote() + "\n"
          + "表单 / 验证页翻译用轻量模式（不装常驻 Observer），登录页打得开\n"
          + TranslateBridge.coverageNote() + "\n"
          + "0.42 加速：" + (hotAlwaysFast ? "全天" : "按时段") + " · "
          + (hotMainProxy ? "主文档代发开（实验）" : "主文档绝不代发")
          + " · DNS 缓存启动已清" + (dnsCleanedAt > 0 ? " ✓" : "") + "\n"
          + "进度看门狗 " + Interactive.STALL_MS / 1000 + " 秒 · 本会话救援 " + stallHint + " 次\n"
          + "0.41 译文质量：" + TranslateQuality.note() + "\n"
          + DomainTerms.note() + "\n\n"
          + "0.40 翻译：" + AsyncTranslate.describe() + "\n\n"
          + "0.39 进度看门狗：本会话救援 " + stallHint + " 次 · "
          + (bareNav ? "当前处于裸通道" : "当前为正常通道") + "\n"
          + Interactive.describe() + "\n\n"
          + "0.51 媒体嗅探：" + MediaSniff.describe(curUrl()) + "\n"
          + "下载前确认：" + (DownloadGate.enabled(this) ? "开（可先预览任意格式）" : "关") + "\n"
          + "0.51 连接超时：" + TimeoutWatch.noteText() + "\n"
          + "0.38 连接中止保护：" + NavAbort.aborts() + " 次中止 / 拦下 "
          + NavAbort.dnsSkipped() + " 次 DNS 误标\n"
          + NavAbort.note() + "\n\n"
          + "说明：Android 不允许给系统 WebView 注入 per-app DNS。正常网页一直由 WebView 直连"
          + "（保留 HTTP/2、连接复用、边下边渲染）；只有解析失败或首包真的慢时，"
          + "才对那一个域名的主文档改走自研 DoH + IP 直连。", 11, Util.SUB));
        Button r = Util.ghost(this, "重置 RTT 采样");
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Peak.clearRtt(); Util.toast(MainActivity.this, "已重置");
        }});
        box.addView(r);
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("网络状态").setView(sv)
                .setPositiveButton("好", null).show();
    }

    /** 安全注入：优先 evaluateJavascript，降级才用 loadUrl；全部 post + try/catch */
    private void injectJs(final WebView v, String js) {
        final String script = js.startsWith("javascript:") ? js.substring("javascript:".length()) : js;
        try {
            v.post(new Runnable() { public void run() {
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 19) {
                        java.lang.reflect.Method m = v.getClass().getMethod(
                            "evaluateJavascript", String.class, android.webkit.ValueCallback.class);
                        m.invoke(v, script, null);
                    } else {
                        v.loadUrl("javascript:" + script);
                    }
                } catch (Throwable e) {
                    try { v.loadUrl("javascript:" + script); } catch (Throwable e2) {}
                }
            }});
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /** 给没有 viewport 的桌面页补一个，移动端不至于缩成一小条 */
    private String viewportJs() {
        return "javascript:(function(){try{var m=document.querySelector('meta[name=viewport]');"
            + "if(!m){m=document.createElement('meta');m.name='viewport';"
            + "m.content='width=device-width,initial-scale=1,maximum-scale=3';document.head.appendChild(m);}"
            + "document.body.style.overflowX='hidden';"
            + "var imgs=document.images;for(var i=0;i<imgs.length;i++){imgs[i].style.maxWidth='100%';imgs[i].style.height='auto';}"
            + "}catch(e){}})()";
    }

    /**
     * 把 WebView 错误码翻成人话。
     * 0.14 修正：上一版这张表几乎全错位了 —— -10 实际是
     * ERROR_UNSUPPORTED_SCHEME（不支持的协议），作者却写成「请求太频繁被限流」；
     * 限流其实是 -15。截图里 intent:// 报 -10 才把这个错暴露出来。
     * 现在按 Android WebViewClient 官方常量逐个对齐。
     */
    private String errorReason(int code, String desc) {
        return WvErrors.reason(code, desc);
    }

    /** 换协议再试一次：https↔http。Windy 等海外站常见握手 / 端口差异 */
    private String retryVariant(String u) {
        if (u == null) return null;
        String s = u.trim();
        if (s.startsWith("https://")) return "http://" + s.substring(8);
        if (s.startsWith("http://")) return "https://" + s.substring(7);
        return null;
    }

    /** 错误页只叠一层覆盖 View，绝不 removeAllViews 动内核视图 */
    /** 从地址里抽出搜索词；没有就返回空串，替代按钮会直接打开搜索首页 */
    private String queryFromUrl(String u) {
        try {
            if (u == null) return "";
            int q = u.indexOf('?');
            if (q < 0) return "";
            for (String p : u.substring(q + 1).split("&")) {
                int eq = p.indexOf('=');
                if (eq < 0) continue;
                String k = p.substring(0, eq).toLowerCase(java.util.Locale.US);
                if (k.equals("q") || k.equals("wd") || k.equals("query") || k.equals("word")
                    || k.equals("text") || k.equals("p")) {
                    String v = java.net.URLDecoder.decode(p.substring(eq + 1), "UTF-8").trim();
                    if (v.length() > 0 && v.length() < 80)
                        return java.net.URLEncoder.encode(v, "UTF-8");
                }
            }
        } catch (Throwable ignore) {}
        return "";
    }

    private void showError(final String url, final int code, final String desc) {
        // 0.46：「黑灯瞎火」的字面根因 —— 旧版用 MATCH_PARENT + 不透明背景的
        // 整块 View 盖住 WebView，GitHub 一失败页面一点都看不见。
        // 改为贴底轻量诊断卡，页面内容仍可见可滑。
        if (GithubGuard.isGithub(url)) { showGithubError(url, code, desc); return; }
        try {
            hideError();
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(Util.BG);
            int p = Util.dp(this, 20);
            box.setPadding(p, p, p, p);
            TextView h = Util.tv(this, "这个地址没能加载完", 18, Util.TEXT);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            box.addView(h);
            TextView why = Util.tv(this, errorReason(code, desc), 14, Util.WARN);
            why.setPadding(0, Util.dp(this, 10), 0, 0);
            box.addView(why);
            if (WvErrors.isAborted(code, desc)) {
                TextView ab = Util.tv(this, NavAbort.note(), 11, Util.OK);
                ab.setPadding(0, Util.dp(this, 8), 0, 0);
                box.addView(ab);
            }
            TextView d = Util.tv(this, url == null ? "" : url, 12, Util.SUB);
            d.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 14));
            d.setTextIsSelectable(true);
            box.addView(d);
            Button retry = Util.btn(this, "重试（不掐断连接）");
            retry.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
                hideError();
                // 0.38：不用 reload()，也不用 stop()；直接 load 一次，避免重演 abort 循环
                String ru = url == null ? "" : url;
                String rh = Index.hostOfCompat(ru);
                if (rh.length() > 0) forceProxyHosts.remove(rh);   // 清掉可能的误标
                NavAbort.reset();
                try { if (curTab < tabs.size() && tabs.get(curTab).bv != null)
                          try { MicroLog.pageOpenIfNew(ru); } catch (Throwable ignore) {}
{ MicroLog.pageOpenIfNew(ru); tabs.get(curTab).bv.load(ru); } }
                catch (Throwable e) {}
            }});
            box.addView(retry, new LinearLayout.LayoutParams(-1, -2));
            Button keep = Util.ghost(this, "仍要显示页面（撤掉这层提示）");
            keep.setTextSize(12);
            keep.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { hideError(); } });
            box.addView(keep, new LinearLayout.LayoutParams(-1, -2));
            Button external = Util.ghost(this, "用系统浏览器打开");
            external.setTextSize(12);
            external.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
                try {
                    if (url == null || url.length() == 0) return;
                    Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Throwable e) { Util.toast(MainActivity.this, "没有能打开这个网址的应用"); }
            }});
            box.addView(external, new LinearLayout.LayoutParams(-1, -2));

            // 0.33：国外站打不开时，直接给「用装好的 Chromium / Edge 打开」出口。
            // 不自动跳走，用户点才跳；没装就走上面的系统默认浏览器。
            if (Foreign.isForeign(url)) {
                Button fb = Util.ghost(this, LocaleKit.t("foreign.external"));
                fb.setTextSize(12);
                fb.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
                    foreignDialog(url);
                }});
                box.addView(fb, new LinearLayout.LayoutParams(-1, -2));
            }

            // 0.19：按版本需求调整（注释已中性化，不收录对话原文）
            // 不拦用户主动输的网址（保持「任何网页都能打开」），只在这里明说
            // 这是国内网络可达性问题，并给两个能用的替代入口。
            if (SiteProfile.isOftenBlocked(url)) {
                TextView hint = Util.tv(this,
                        "这个域名在国内网络经常连不上，不是 DNS 解析能救的。"
                      + "可以直接改用国内可达的搜索：", 12, Util.WARN);
                hint.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 6));
                box.addView(hint);
                final String word = queryFromUrl(url);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                String[] names = { "用百度搜", "用必应搜" };
                String[] tpls = { "https://www.baidu.com/s?wd=", "https://cn.bing.com/search?q=" };
                for (int i = 0; i < names.length; i++) {
                    final String target = word.length() > 0 ? tpls[i] + word : tpls[i];
                    Button b = Util.ghost(this, names[i]);
                    b.setTextSize(12);
                    b.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View x) { openUrl(target); }
                    });
                    row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
                }
                box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }

            TextView tip = Util.tv(this,
                    "常见原因：站点要登录态 / 特定 Cookie、强制 JS 跳转、海外站点被网络挡、"
                  + "或它只给桌面浏览器投内容。上面「用系统浏览器打开」最稳。", 11, Util.SUB);
            tip.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 8));
            box.addView(tip);
            Button home = Util.ghost(this, "回首页");
            home.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { showHome(); } });
            box.addView(home, new LinearLayout.LayoutParams(-1, -2));
            errorOverlay = box;
            webBox.addView(box, new FrameLayout.LayoutParams(-1, -1));
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /* ============================ 多标签 ============================ */
    private void renderTabs() {
        tabStrip.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            final int idx = i;
            Tab t = tabs.get(i);
            TextView b = Util.tv(this, (i == curTab ? "● " : "○ ") + t.title, 10,
                    i == curTab ? Util.ACCENT : Util.SUB);
            b.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 7)));
            b.setPadding(Util.dp(this, 8), Util.dp(this, 4), Util.dp(this, 8), Util.dp(this, 4));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { switchTab(idx); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Util.dp(this, 26));
            lp.rightMargin = Util.dp(this, 5);
            tabStrip.addView(b, lp);
        }
        Button add = Util.ghost(this, "+");
        add.setTextSize(12);
        add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { newTab(); } });
        tabStrip.addView(add, new LinearLayout.LayoutParams(Util.dp(this, 30), Util.dp(this, 26)));
    }
    private void newTab() {
        tabs.add(new Tab("新标签"));
        curTab = tabs.size() - 1;
        showHome();
    }
    private void switchTab(int i) {
        if (i < 0 || i >= tabs.size()) return;
        curTab = i;
        Tab t = tabs.get(i);
        if (t.url != null && t.url.length() > 0) {
            showWeb();                       // 各自独立的 WebView，原页面原样保留
            addr.setText(t.url);
        } else showHome();
        renderTabs();
    }

    /* ============================ 静默索引 ============================ */
    private void ensureAutoIndex() {
        boolean done = getSharedPreferences("wwj_auto", MODE_PRIVATE).getBoolean("done", false);
        if (done && Index.count(this) > 0) return;
        Crawler.Job job = new Crawler.Job();
        for (String s : Crawler.SEEDS) job.seeds.add(s);
        job.maxPages = 24; job.maxDepth = 1; job.perHost = 2;
        job.discover = false;      // 首次只静默抓首页；sitemap 发现留给用户主动扩充
        crawlSilent(job, true);
    }
    private boolean topUpIndex() {
        if (running != null && !running.cancel) return true;
        Crawler.Job job = new Crawler.Job();
        for (String s : Crawler.SEEDS) job.seeds.add(s);
        job.maxPages = 12; job.maxDepth = 1; job.perHost = 1;
        job.discover = false;
        crawlSilent(job, false);
        return true;
    }
    private void crawlSilent(final Crawler.Job job, final boolean first) {
        if (running != null && !running.cancel) return;
        running = job;
        new Thread(new Runnable() {
            public void run() {
                Crawler.run(MainActivity.this, job, new Crawler.Callback() {
                    public void onProgress(String msg, int done, int total) {}
                    public void onDone(final int pages, final int indexed) {
                        runOnUiThread(new Runnable() { public void run() {
                            running = null;
                            if (indexed > 0) getSharedPreferences("wwj_auto", MODE_PRIVATE)
                                    .edit().putBoolean("done", true).commit();
                        }});
                    }
                });
            }
        }).start();
    }

    /** 0.116 首项；0.118 暂停 / 继续；0.119 系统后端显示取消、并回查真实状态。 */
    private void downloadCenterDialog() {
        // 系统下载器是独立进程，划掉后台期间它仍在跑：打开记录先对一次真实账
        try { SysDownload.sync(this); } catch (Throwable ignore) {}
        final String txt = DownloadCenter.text(this);
        final List<DownloadBook.Task> open = DownloadCenter.openTasks(this);
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        box.setPadding(p, p, p, p);

        TextView cur = Util.tv(this, "【当前正在下载】\n" + DownloadCenter.currentText(this), 12, Util.TEXT);
        cur.setTextIsSelectable(true);
        box.addView(cur);
        box.addView(Util.tv(this, "\n当前后端：" + DownloadBackend.label(DownloadBackend.mode(this)), 11, Util.SUB));
        Button pickBackend = Util.ghost(this, "⚙ 切换下载后端（系统 / 自动 / 自研）");
        pickBackend.setTextSize(11);
        pickBackend.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final String[] ms = { DownloadBackend.SYSTEM, DownloadBackend.AUTO, DownloadBackend.SELF };
            CharSequence[] items = new CharSequence[ms.length];
            int cur2 = 0;
            for (int i = 0; i < ms.length; i++) {
                items[i] = DownloadBackend.label(ms[i]);
                if (ms[i].equals(DownloadBackend.mode(MainActivity.this))) cur2 = i;
            }
            new AlertDialog.Builder(MainActivity.this).setTitle("下载后端（下次下载生效）")
                .setSingleChoiceItems(items, cur2, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        DownloadBackend.setMode(MainActivity.this, ms[which]);
                        d.dismiss();
                        if (holder[0] != null) holder[0].dismiss();
                        Util.toast(MainActivity.this, "下载后端已设为：" + DownloadBackend.label(ms[which]));
                        downloadCenterDialog();
                    }})
                .setNegativeButton("取消", null).show();
        }});
        box.addView(pickBackend);
        box.addView(Util.tv(this, "\n【未完成任务 · 可暂停 / 可继续】", 12, Util.TEXT));
        if (open.isEmpty())
            box.addView(Util.tv(this, "（没有未完成 / 已暂停的任务）", 11, Util.SUB));

        for (final DownloadBook.Task t : open) {
            TextView row = Util.tv(this, DownloadBook.taskLine(t), 11, Util.SUB);
            row.setTextIsSelectable(true);
            row.setPadding(0, Util.dp(this, 6), 0, 0);
            box.addView(row);
            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            if (!DownloadBook.DONE.equals(t.state)) {
                if (DownloadBook.isSys(t)) {
                    // 0.119：系统 DownloadManager 没有 pause/resume，只有 remove，如实给「取消」
                    Button b = Util.ghost(this, "⏹ 取消下载（系统无暂停接口）"); b.setTextSize(11);
                    b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                        boolean removed = SysDownload.cancel(MainActivity.this, t);
                        if (holder[0] != null) holder[0].dismiss();
                        Util.toast(MainActivity.this, removed
                                ? "已取消系统下载任务（会删任务与部分文件，不能续传）"
                                : "已标记取消；系统下载服务不可用，任务可能仍在系统下载列表里");
                        downloadCenterDialog();
                    }});
                    btns.addView(b);
                } else if (DownloadBook.RUNNING.equals(t.state)) {
                    Button b = Util.ghost(this, "⏸ 暂停"); b.setTextSize(11);
                    b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                        DownloadBook.pause(MainActivity.this, t.id,
                                "手动暂停于 " + Util.size(t.done) + "；点「继续」接着下", t.done);
                        if (holder[0] != null) holder[0].dismiss();
                        Util.toast(MainActivity.this, "已发暂停信号，下载会在下一块收住并写进记录");
                        downloadCenterDialog();
                    }});
                    btns.addView(b);
                } else {
                    Button b = Util.ghost(this, "▶ 继续"); b.setTextSize(11);
                    b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                        if (holder[0] != null) holder[0].dismiss();
                        AppDownload.resume(MainActivity.this, t.id);
                    }});
                    btns.addView(b);
                }
                Button rm = Util.ghost(this, "移除记录"); rm.setTextSize(11);
                rm.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    DownloadBook.remove(MainActivity.this, t.id);
                    if (holder[0] != null) holder[0].dismiss();
                    Util.toast(MainActivity.this, "记录已移除（已下文件仍留在磁盘）");
                    downloadCenterDialog();
                }});
                btns.addView(rm);
            }
            box.addView(btns);
        }

        TextView hist = Util.tv(this, "\n【往日下载 · 最近 " + DownloadCenter.MAX_RECENT + " 条】\n"
                + DownloadCenter.historyText(this), 12, Util.TEXT);
        hist.setTextIsSelectable(true);
        box.addView(hist);
        box.addView(Util.tv(this, "\n系统下载器：独立进程，划掉 App 后台也继续，系统自己出通知；"
                + "但没有暂停 / 续传接口，只能取消。App 自研：划掉后台线程会停，任务留成「已暂停」，"
                + "点继续从已下字节接着下（不会真在后台传）。", 10, Util.SUB));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("⬇ 当前下载 / 往日下载").setView(sv)
                .setPositiveButton("关闭", null)
                .setNeutralButton("复制全部", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                    getSystemService(CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("万维局下载", txt));
                            Util.toast(MainActivity.this, "已复制下载清单");
                        } catch (Throwable e) { Util.toast(MainActivity.this, "复制失败：" + e.getMessage()); }
                    }});
        b.setNegativeButton("清空往日记录", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                Store.clearRecs(MainActivity.this);
                Util.toast(MainActivity.this, "往日完成记录已清空；未完成任务仍保留在任务簿");
            }});
        holder[0] = b.create();
        holder[0].show();
    }

    /* ============================ 设置 ============================ */
    private void settingsDialog() {
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "设置", 18, Util.TEXT));
        // 0.92：Pro 总开关放在**普通设置**里（公共区）。没开 Pro 就只有这一行开关，
        // 开了才在下面长出来「Pro 版设置」入口 —— 没开的人点总开关就能开，不会死锁。
        box.addView(Util.section(this, "⚡ Pro 版"));
        final CheckBox proBox = check("开启 Pro 版（开启后出现「Pro 版设置」）", ProConfig.enabled(this));
        box.addView(proBox);
        box.addView(Util.tv(this, ProConfig.label()
              + " · 网页分级缓存 / DNS 20 分钟 / HTTP·3 / 多连接分段 / 差分包 / 下载域名预解析 / 停滞看门狗，共 "
              + ProConfig.KEYS.length + " 项，全部要开 Pro 才生效。", 10, Util.SUB));
        box.addView(Util.tv(this, "✨ Plus 档（Pro 之内更高一档）：冷启动预热 / 防休眠 / 带宽保底 / 检查点 / 自适应段数等 "
              + PlusConfig.KEYS.length + " 项；总开关在「Pro 版设置」页顶部，开 Pro 后才进得去。", 10, Util.SUB));
        box.addView(Util.tv(this, "本版目标：" + PlusConfig.planText(PlusConfig.REF_SIZE)
              + "。达标判定如实给，不保证突破服务端限速。", 10, Util.SUB));
        final LinearLayout proEntry = new LinearLayout(this);
        proEntry.setOrientation(LinearLayout.VERTICAL);
        box.addView(proEntry);
        final Runnable refreshPro = new Runnable() { public void run() {
            proEntry.removeAllViews();
            if (!proBox.isChecked()) return;            // 未开启：入口**不渲染**，不是置灰
            Button ps = Util.ghost(MainActivity.this, "⚙ Pro 版设置  ▸");
            ps.setTextSize(12);
            ps.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                ProConfig.setEnabled(MainActivity.this, true);   // 先落盘，保证守门放行
                startActivity(new Intent(MainActivity.this, ProSettingsActivity.class));
            }});
            proEntry.addView(ps);
            for (ProConfig.Item it : ProConfig.warnings()) {
                TextView w = Util.tv(MainActivity.this, "⚠ " + it.warn, 10, Util.SUB);
                proEntry.addView(w);
            }
        }};
        proBox.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton v, boolean on) {
                ProConfig.setEnabled(MainActivity.this, on);     // 即时生效，不等保存
                refreshPro.run();
            }});
        refreshPro.run();
        // 0.115：复制出的下载地址按用户选的时长在本机保管；签名直链的服务端过期另算
        box.addView(Util.section(this, "🔗 下载地址"));
        final TextView lkState = Util.tv(this, LinkKeep.statusText(this,
                System.currentTimeMillis()), 10, Util.SUB);
        box.addView(lkState);
        final Button lkHours = Util.ghost(this,
                "🔗 复制地址保管时长：" + LinkKeep.hoursLabel(LinkKeep.hours(this)) + "  ▸");
        lkHours.setTextSize(12);
        lkHours.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final int[] hs = LinkKeep.OPTIONS_HOURS;
            CharSequence[] items = new CharSequence[hs.length];
            int cur = 0;
            for (int i = 0; i < hs.length; i++) {
                items[i] = LinkKeep.hoursLabel(hs[i]);
                if (hs[i] == LinkKeep.hours(MainActivity.this)) cur = i;
            }
            new AlertDialog.Builder(MainActivity.this).setTitle("复制下载地址保管时长")
                .setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        LinkKeep.setHours(MainActivity.this, hs[which]);
                        lkHours.setText("🔗 复制地址保管时长："
                                + LinkKeep.hoursLabel(hs[which]) + "  ▸");
                        lkState.setText(LinkKeep.statusText(MainActivity.this,
                                System.currentTimeMillis()));
                        d.dismiss();
                        Util.toast(MainActivity.this, "以后复制的地址在本机保管 "
                                + LinkKeep.hoursLabel(hs[which]));
                    }})
                .setNegativeButton("取消", null).show();
        }});
        box.addView(lkHours);
        Button lkCopy = Util.ghost(this, "📋 再次复制上次下载地址");
        lkCopy.setTextSize(12);
        lkCopy.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = LinkKeep.cached(MainActivity.this, System.currentTimeMillis());
            if (u.length() == 0) {
                Util.toast(MainActivity.this, "保管已过期或还没复制过；带签名直链请回原页重新点下载");
                return;
            }
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("万维局", u));
                Util.toast(MainActivity.this, "已再次复制 · "
                        + LinkKeep.statusText(MainActivity.this, System.currentTimeMillis()));
            } catch (Throwable e) { Util.toast(MainActivity.this, "复制失败：" + e.getMessage()); }
        }});
        box.addView(lkCopy);
        box.addView(Util.tv(this, "如实：release-assets.githubusercontent.com 这类带 se / ske / jwt.exp "
              + "的地址由服务端签名到期，App 改不了签名、续不了期；上面选的是本机保管时长，"
              + "实际可用截止取两者较早的一个。过期请回原页重新点下载。", 10, Util.SUB));
        // 0.116：共享带宽里「多吃一点，但不把别人卡死」——只约束本机连接
        box.addView(Util.section(this, "⚖ 公平带宽（共享网络）"));
        final TextView fsState = Util.tv(this,
                FairShare.global().summary(FairShare.pct(this)), 10, Util.SUB);
        box.addView(fsState);
        final Button fsPick = Util.ghost(this,
                "⚖ 额外占用上限：" + FairShare.label(FairShare.pct(this)) + "  ▸");
        fsPick.setTextSize(12);
        fsPick.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final int[] ps = FairShare.OPTIONS;
            CharSequence[] items = new CharSequence[ps.length];
            int cur = 0;
            for (int i = 0; i < ps.length; i++) {
                items[i] = FairShare.label(ps[i]);
                if (ps[i] == FairShare.pct(MainActivity.this)) cur = i;
            }
            new AlertDialog.Builder(MainActivity.this).setTitle("共享带宽 · 额外占用上限")
                .setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        FairShare.setPct(MainActivity.this, ps[which]);
                        FairShare.setRuntimePct(ps[which]);
                        fsPick.setText("⚖ 额外占用上限：" + FairShare.label(ps[which]) + "  ▸");
                        fsState.setText(FairShare.global().summary(ps[which]));
                        d.dismiss();
                        Util.toast(MainActivity.this, ps[which] == 0
                                ? "已关：不额外抢占，也不让路"
                                : "已设为本机最多额外占用 " + ps[which] + "%；排队超标会自动让路");
                    }})
                .setNegativeButton("取消", null).show();
        }});
        box.addView(fsPick);
        box.addView(Util.tv(this, "以实测吞吐为基线，空闲时最多多吃作者选的比例；排队时延超过 100 ms "
              + "（RFC 6817 的目标）就自动减速率让路，丢包再折半，用令牌桶平滑读取不突发。"
              + "这个 30~40% 是给本机设的上浮上限，不是真的测到别的设备慢了这么多："
              + "——App 看不到别的设备；不改内核拥塞控制、不改路由器 QoS、不探测或限速别人。", 11, Util.SUB));
        // 0.48：按版本需求调整（注释已中性化，不收录对话原文）
        box.addView(Util.section(this, "外观"));
        Button th = Util.ghost(this, "外观：" + Theme.label(this) + "  ▸");
        th.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { themeDialog(); } });
        box.addView(th);
        box.addView(Util.tv(this, Theme.note(), 11, Util.SUB));
        box.addView(Util.section(this, "帮助"));
        Button bot = Util.ghost(this, "🤖 机器客服（问任何问题都给操作指引）  ▸");
        bot.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { botDialog(); }});
        box.addView(bot);
        box.addView(Util.tv(this, BotGuide.note(), 11, Util.SUB));
        Button lg = Util.ghost(this, "📄 隐私政策 · 用户协议 · 无障碍专项说明  ▸");
        lg.setTextSize(13);
        lg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { legalDialog(); }});
        box.addView(lg, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.section(this, "播放倍速 · 音乐 / 视频 / 朗读共用"));
        final CheckBox noLim = check("解除播放倍速限制（默认 0.3 ~ 2.0；解除后最小 0.01、无硬上限）",
                "1".equals(Prefs.raw(MainActivity.this, "libRateNoLimit", "0")));
        box.addView(noLim);
        box.addView(Util.tv(this, "音乐仓库、MP4 网页播放、图书馆朗读的「⏩ 倍速」都改的是同一项，任一处修改三处生效。", 10, Util.SUB));
        box.addView(Util.section(this, "浏览 / 广告"));
        final CheckBox ad = check("拦截第三方广告资源（本地规则，不联网）", Prefs.blockAds(this));
        final CheckBox clean = check("额外清除页面内广告容器（默认关；不看正文文字，不会误删文章）", Prefs.textAdClean(this));
        final CheckBox jump = check("拦截唤起第三方 App 的跳转", Prefs.blockJump(this));
        // 0.127：把作用域写进 label + 说明，别让用户再以为「开了保护就不能自己保存」
        final CheckBox protect = check("禁止第三方修改文件（不影响本 App 自己改名 / 编辑 / 另存副本）",
                Prefs.protectFiles(this));
        box.addView(Util.tv(this, ExportGuard.boundary(), 10, Util.SUB));
        final CheckBox boost = check("优化渲染（补 viewport / 图片自适应）", Prefs.renderBoost(this));
        final CheckBox desk = check("桌面模式 UA", Prefs.desktopUA(this));
        final CheckBox word = check("单个英文词直达站点（默认关：QQ 进结果页而不是直接跳站）", Prefs.wordDirect(this));
        final CheckBox disc = check("抓取时自动发现 sitemap / RSS 链接", Prefs.discover(this));
        // 0.119：用户实测自研太慢，把后端选择权交回去；默认系统下载器
        final Button ownDl = Util.ghost(this,
                "⬇ 下载后端：" + DownloadBackend.label(DownloadBackend.mode(this)) + "  ▸");
        ownDl.setTextSize(12);
        ownDl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final String[] ms = { DownloadBackend.SYSTEM, DownloadBackend.AUTO, DownloadBackend.SELF };
            CharSequence[] items = new CharSequence[ms.length];
            int cur = 0;
            for (int i = 0; i < ms.length; i++) {
                items[i] = DownloadBackend.label(ms[i]);
                if (ms[i].equals(DownloadBackend.mode(MainActivity.this))) cur = i;
            }
            new AlertDialog.Builder(MainActivity.this).setTitle("下载后端（下次下载生效）")
                .setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        DownloadBackend.setMode(MainActivity.this, ms[which]);
                        ownDl.setText("⬇ 下载后端：" + DownloadBackend.label(ms[which]) + "  ▸");
                        d.dismiss();
                        Util.toast(MainActivity.this, "下载后端已设为：" + DownloadBackend.label(ms[which]));
                    }})
                .setNegativeButton("取消", null).show();
        }});
        final CheckBox bigdl = check("大文件自动多连接加速（≥16 MiB 才启用，流式写盘不占内存，可断点续传）", Prefs.bigDlAccel(this));
        final CheckBox cdl = check("下载前先确认 / 可先预览（任意格式；关掉则点一下直接下）", DownloadGate.enabled(this));
        final CheckBox imgb = check("图片加速（缓存 + 懒加载 + 占位，绝不拦图片）", Prefs.imgBoost(this));
        final CheckBox videob = check("视频优先系统播放器 / 全屏，并预取元信息", Prefs.videoBoost(this));
        final CheckBox hq = check("最高画质：HLS 选最高码率档，不按窗口降质（不能把低清源变 4K）", Prefs.maxQuality(this));
        final CheckBox fs = check("全屏视频（接管网页全屏按钮，隐藏状态栏与底栏）", Prefs.fullscreenVideo(this));
        final CheckBox pure = check("纯净模式：豆包 / Windy 等重站跳过注入、放行流式接口（防「服务器繁忙」、提速）", Prefs.pureAi(this));
        final CheckBox autoOv = check("智能启用能连上的海外源（后台探测，通了才用；连不上不占并发）", Prefs.autoOverseas(this));
        Button fs34 = Util.ghost(this, "国外搜索引擎：Chrome·Google / Edge·Bing（设置 / 状态）");
        fs34.setTextSize(12);
        fs34.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            foreignSearchDialog();
        }});
        box.addView(fs34, new LinearLayout.LayoutParams(-1, -2));
        final CheckBox moreS = check("扩展检索：112 个长尾源（轮转取样 + 后台全量，补齐冷门条目）", Prefs.moreSources(this));
        final CheckBox retry = check("网页打不开自动换协议 / 桌面 UA 再试一次", Prefs.autoRetry(this));
        final CheckBox dns = check("自研 DNS 主路径：4 路 DoH 赛跑优先 + 系统兜底（证书仍校验）", Prefs.dnsBoost(this));
        final CheckBox selfdns = check("默认用自研 DNS（关掉才让系统解析优先；含预热 / 复用 / IP 优选）", Prefs.selfDns(this));
        final CheckBox fast = check("快导航：正常网页由 WebView 直连，失败才切自研 DNS（默认开，Windy 等明显更快）", Prefs.fastNav(this));
        final CheckBox strong = check("强力隐藏网页广告（只隐藏、不删正文；默认开）", Prefs.strongAd(this));
        final CheckBox semi = check("半全屏：打开网页时底栏完全隐藏且不可点、顶栏压成细条", Prefs.semiFullscreen(this));
        box.addView(ad); box.addView(clean); box.addView(jump); box.addView(protect);
        box.addView(boost); box.addView(desk); box.addView(word); box.addView(disc);
        box.addView(ownDl, new LinearLayout.LayoutParams(-1, -2));
        box.addView(bigdl);
        // 0.129：APK 默认不摊开字节码；调试开关默认关，开了也不吐 dex / .so / arsc
        final CheckBox apkHex = check("🔧 APK 允许以 HEX 查看原始字节（调试用，默认关；仍不吐 dex / .so）",
                Prefs.apkHexDebug(this));
        box.addView(apkHex);
        box.addView(Util.tv(this, ApkGuard.boundary(), 10, Util.SUB));
        // 0.127：表面放系统「下载」，后台走万维局自研加速
        final CheckBox pubSelf = check("自研下载完成后，同步一份到系统「下载」（传输仍走万维局加速）",
                Prefs.selfDlPublish(this));
        box.addView(pubSelf);
        box.addView(Util.tv(this, "只在后端为「App 自研 / 自动里的自研分支」时生效：传输、分段、"
              + "暂停续传、速度 ETA 全由万维局自研引擎跑，完成后把成品副本发布到手机 Download 目录，"
              + "文件管理器 / 安装器看得见。如实：系统下载器的任务列表里不会有这条，"
              + "那条记录只能由 DownloadManager 自己 enqueue；App 做不到让系统记录跑自研引擎。", 10, Util.SUB));
        box.addView(Util.tv(this, "0.119：默认交回系统下载器 —— 它是独立进程，有后台保活与厂商 CDN 调度，"
              + "划掉 App 后台也会继续、系统自己出完成通知，慢链路 / 时效签名直链上通常更快。"
              + "如实边界：系统下载器没有公开暂停 / 续传接口，只有取消；想要大文件多连接分段、"
              + "精确暂停续传与速度 ETA，就切回「App 自研」。系统下载服务被 ROM 精简时会自动回退自研，"
              + "不静默丢任务。「自动」档零探测，只看 URL 特征。", 10, Util.SUB));
        box.addView(cdl); box.addView(imgb); box.addView(videob); box.addView(retry);
        box.addView(hq); box.addView(fs);
        box.addView(Util.tv(this, "0.25 起未添加 WebGL / WebGPU 支持；0.26 唯一自研内核 · HTML/CSS/JS → 原生 View 真 UI（不再 TXT、不创建系统 WebView）", 10, Util.SUB));
        box.addView(dns); box.addView(selfdns); box.addView(strong);
        TextView tip = Util.tv(this,
                "主文档永不拦广告；同站资源只按强广告特征拦，正常配图/CSS 一律放行。\n"
              + "已拦广告资源 " + Guard.blockedAds.get() + " 条 · 页面内已清除容器 "
              + Guard.removedAds.get() + " 个 · " + Dns.stats(),
                11, Util.SUB);
        tip.setPadding(Util.dp(this, 6), 0, 0, Util.dp(this, 6));
        box.addView(tip);

        box.addView(Util.tv(this, "DNS 修复范围", 12, Util.TEXT));
        final RadioGroup dg = new RadioGroup(this);
        dg.setOrientation(RadioGroup.VERTICAL);
        String[] dnsNames = {
            "仅主文档（推荐：DNS 挂了也能开页，POST / 视频零影响）",
            "主文档 + 小资源（图片/CSS/JS 也走自己的 DNS）",
            "关闭（完全交还系统 WebView）"
        };
        int did = 4000;
        for (int i = 0; i < dnsNames.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(dnsNames[i]); rb.setId(did++); rb.setTag(i);
            rb.setTextSize(12);
            if (i == Prefs.dnsScope(this)) rb.setChecked(true);
            dg.addView(rb);
        }
        box.addView(dg);

        // ---------- 0.13 覆盖扩容（明确标出自研 / 非自研边界） ----------
        box.addView(Util.tv(this, "覆盖扩容", 13, Util.TEXT));
        TextView cov = Util.tv(this,
                "一个 APK 做不到 Chrome / Edge / QQ 浏览器的搜索覆盖：它们的搜索框背后是"
              + " Google / Bing / 搜狗 / 元宝的云端千亿级索引，浏览器客户端本身不存索引。\n"
              + "默认混合模式 = 自研索引（" + OwnSearch.SITES.length + " 个内容站 + "
              + OwnSearch.catalogAll().length + " 网址 + BM25）+ " + WebSearch.DEFAULT_SOURCES.length + " 个第三方源。"
              + "切到「纯自研 / 仅本地」即回到零第三方，绝不发送查询词。", 11, Util.SUB);
        cov.setPadding(Util.dp(this, 6), 0, 0, Util.dp(this, 8));
        box.addView(cov);

        box.addView(Util.tv(this, "结果页一次显示条数（默认 300；越大越全，列表越长）", 12, Util.TEXT));
        final RadioGroup capG = new RadioGroup(this);
        capG.setOrientation(RadioGroup.HORIZONTAL);
        final int[] capVals = { 60, 120, 300, 600 };
        int curCap = Prefs.resultCap(this);
        for (int i = 0; i < capVals.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(capVals[i] + " 条");
            rb.setTag(Integer.valueOf(capVals[i]));
            rb.setTextSize(12);
            if (capVals[i] == curCap) rb.setChecked(true);
            capG.addView(rb);
        }
        box.addView(capG);

        Button clr = Util.ghost(this, "清除搜索缓存（强制下一轮真搜一次）");
        clr.setTextSize(12);
        clr.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                SearchCache.clear();
                Util.toast(MainActivity.this, "已清除，下次搜索会重新抓取");
            }
        });
        box.addView(clr, new LinearLayout.LayoutParams(-1, -2));
        TextView cnote = Util.tv(this,
                "同词 45 秒内复用已真实搜到的结果（毫秒级）；改了源 / 扩了索引后点上面清缓存。"
              + "缓存里只有原始条目，不生成任何汇总。", 10, Util.SUB);
        cnote.setPadding(Util.dp(this, 6), 0, 0, Util.dp(this, 8));
        box.addView(cnote);

        final CheckBox fb = check("全网直达（非自研 · 默认关，结果页出现一个按钮）", Prefs.webFallback(this));
        box.addView(fb);
        box.addView(Util.tv(this, "全网直达模板（{q} 为查询词；填谁就把词交给谁）", 12, Util.SUB));
        final EditText fbEdit = Util.edit(this, "https://www.google.com/search?q={q}");
        fbEdit.setText(Prefs.webFallbackTpl(this));
        box.addView(fbEdit, new LinearLayout.LayoutParams(-1, -2));

        box.addView(Util.tv(this, "开放 URL 清单源（每行一个 {q} 模板；留空用内置 Common Crawl / Wayback）", 12, Util.SUB));
        final EditText dcEdit = Util.edit(this, "留空用内置开放清单");
        dcEdit.setText(Prefs.discoverSourcesText(this));
        dcEdit.setSingleLine(false); dcEdit.setMinLines(2); dcEdit.setMaxLines(5);
        box.addView(dcEdit, new LinearLayout.LayoutParams(-1, -2));
        TextView dnote = Util.tv(this,
                "只借「哪些网页存在」这份 URL 清单，不借排序、不借摘要、不借内容；"
              + "页面自己抓、正文自己抽、倒排索引自己写、BM25 自己算。", 10, Util.SUB);
        dnote.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 10));
        box.addView(dnote);

        Button def = Util.ghost(this, "设为系统默认浏览器");
        def.setTextSize(12);
        def.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openDefaultBrowserSettings(); }
        });
        box.addView(def, new LinearLayout.LayoutParams(-1, -2));
        Button cat = Util.ghost(this, "网址大全 · " + OwnSearch.catalogAll().length + " 个站点");
        cat.setTextSize(12);
        cat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { catalogDialog(); }
        });
        box.addView(cat, new LinearLayout.LayoutParams(-1, -2));

        // ---------- 检索模式 ----------
        box.addView(Util.tv(this, "检索模式（默认混合：自研 + 多第三方）", 13, Util.TEXT));
        final RadioGroup mg = new RadioGroup(this);
        mg.setOrientation(RadioGroup.VERTICAL);
        String[] modeNames = {
            "混合（推荐）：自研索引 + " + WebSearch.allSources().length + " 个第三方源（含长尾），覆盖最广",
            "纯自研：抓站内页 → 自建索引 → BM25（零第三方）",
            "仅本地自研索引（完全离线，不抓）",
            "仅第三方聚合（明确非自研）"
        };
        // UI 顺序 → 实际 mode 值
        final int[] modeValue = { 3, 0, 1, 2 };
        int mid = 3000;
        for (int i = 0; i < modeNames.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(modeNames[i]);
            rb.setId(mid++);
            rb.setTag(Integer.valueOf(modeValue[i]));
            rb.setTextSize(12);
            if (modeValue[i] == Prefs.searchMode(this)) rb.setChecked(true);
            mg.addView(rb);
        }
        box.addView(mg);
        TextView mnote = Util.tv(this,
                "混合模式把查询词并行发给作者在下面列出的第三方站点（默认 16 个），"
              + "取回的 HTML 由自己解析、去重、过滤广告、打分，不接受对方排序；"
              + "同时本机自研索引照常跑，第三方全挂也不会白屏。纯自研 / 仅本地模式"
              + "不发任何查询词。结果只是一条条带来源的网页，不做任何汇总或答案生成。", 11, Util.SUB);
        mnote.setPadding(Util.dp(this, 6), 0, 0, Util.dp(this, 8));
        box.addView(mnote);

        box.addView(Util.tv(this, "每轮最多抓几个内容站（1~" + OwnSearch.SITES.length
                + "，按文章/视频/问答/百科轮转取样）", 12, Util.SUB));
        final EditText sitesEdit = Util.edit(this, "8");
        sitesEdit.setText(String.valueOf(Prefs.ownCrawlSites(this)));
        box.addView(sitesEdit, new LinearLayout.LayoutParams(-1, -2));

        box.addView(Util.tv(this, "第三方源（混合 / 仅第三方模式使用；每行一个 {q} 模板，默认 " 
                + WebSearch.DEFAULT_SOURCES.length + " 个）", 12, Util.SUB));
        final EditText srcEdit = new EditText(this);
        srcEdit.setHint("https://your.index/search?q={q}");
        srcEdit.setTextSize(12);
        srcEdit.setTextColor(Util.TEXT);
        srcEdit.setSingleLine(false);
        srcEdit.setMinLines(3);
        srcEdit.setMaxLines(7);
        srcEdit.setGravity(Gravity.TOP);
        srcEdit.setBackgroundColor(Util.CARD);
        srcEdit.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 8)));
        srcEdit.setPadding(Util.dp(this, 8), Util.dp(this, 8), Util.dp(this, 8), Util.dp(this, 8));
        srcEdit.setText(Prefs.webSourcesText(this));
        box.addView(srcEdit, new LinearLayout.LayoutParams(-1, -2));
        Button resetSrc = Util.ghost(this, "恢复内置全部源（" + WebSearch.allSources().length + " 个）");
        resetSrc.setTextSize(12);
        resetSrc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.resetWebSources(MainActivity.this);
                srcEdit.setText(Prefs.webSourcesText(MainActivity.this));
                Util.toast(MainActivity.this, "已恢复内置全部源");
            }
        });
        box.addView(resetSrc, new LinearLayout.LayoutParams(-1, -2));
        Button addOverseas = Util.ghost(this, "追加海外源（Google / DDG 等，国内多不可达，默认不启用）");
        addOverseas.setTextSize(12);
        addOverseas.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                StringBuilder b = new StringBuilder(srcEdit.getText().toString().trim());
                java.util.Set<String> have = new java.util.HashSet<String>();
                for (String line : b.toString().split("\\n")) have.add(line.trim());
                int n = 0;
                for (String s : WebSearch.OVERSEAS_SOURCES) {
                    if (have.add(s)) { if (b.length() > 0) b.append('\n'); b.append(s); n++; }
                }
                srcEdit.setText(b.toString());
                Util.toast(MainActivity.this, "已追加 " + n + " 个海外源，点保存生效");
            }
        });
        box.addView(addOverseas, new LinearLayout.LayoutParams(-1, -2));
        Button reprobe = Util.ghost(this, "立即重测海外源（后台跑，不阻塞搜索）");
        reprobe.setTextSize(12);
        reprobe.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                SourceProbe.force();
                Util.toast(MainActivity.this, "已开始后台探测，结果约 4 秒后生效");
            }
        });
        box.addView(reprobe, new LinearLayout.LayoutParams(-1, -2));
        TextView probeInfo = Util.tv(this,
                "智能海外源：已探测 " + SourceProbe.available().size() + "/" + SourceProbe.total()
              + " 个可连" + (SourceProbe.lastAt() > 0
                    ? "（" + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA)
                        .format(new java.util.Date(SourceProbe.lastAt())) + "）"
                    : "（尚未探测，首次搜索时自动跑）")
              + "。只有能连上的才进并发，连不上绝不拖慢。", 10, Util.SUB);
        probeInfo.setPadding(Util.dp(this, 6), Util.dp(this, 4), 0, Util.dp(this, 6));
        box.addView(probeInfo);
        TextView srcNote = Util.tv(this,
                "0.19：默认表全是国内能连的百度 / 必应 / 搜狗 / 360 / 神马 / 夸克 / 头条 / 百科 / 问答 / 社区。"
              + "旧版把 Google、Yandex、Startpage 等排进默认，国内连不上还占并发名额，"
              + "已自动重置；想用海外源请手动追加。", 10, Util.SUB);
        srcNote.setPadding(Util.dp(this, 6), Util.dp(this, 4), 0, Util.dp(this, 8));
        box.addView(srcNote);

        box.addView(Util.tv(this, "主渲染（0.28 默认系统 WebView，真网页；自研 WWK 可选）", 12, Util.TEXT));
        final RadioGroup kg = new RadioGroup(this);
        kg.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton rbSys = new RadioButton(this);
        rbSys.setText("系统 WebView（默认）"); rbSys.setId(9001);
        final RadioButton rbWwk = new RadioButton(this);
        rbWwk.setText("自研 WWK"); rbWwk.setId(9002);
        kg.addView(rbSys); kg.addView(rbWwk);
        kg.check(Prefs.isSystem(this) ? 9001 : 9002);
        box.addView(kg);
        final CheckBox af = check("自研通道崩溃 / 卡死 4 秒自动切回系统 WebView（默认开）", Prefs.autoFallback(this));
        box.addView(af);
        final RadioGroup rg = new RadioGroup(this);
        rg.setOrientation(RadioGroup.VERTICAL);
        String cur = Prefs.kernel(this);
        int rid = 2000;
        for (String id : Kernel.ids()) {
            RadioButton rb = new RadioButton(this);
            rb.setText(Kernel.label(id));
            rb.setTag(id);
            rb.setId(rid++);
            rb.setTextSize(13);
            if (id.equals(cur)) rb.setChecked(true);
            rg.addView(rb);
        }
        box.addView(rg);
        box.addView(Util.tv(this, "自研内核类名（留空 = 内置 WWK；填类名可换作者自己的实现）", 12, Util.SUB));
        final EditText kcls = new EditText(this);
        kcls.setHint("留空用 WWK；或填 com.xxx.MyBrowserView");
        kcls.setTextSize(12);
        kcls.setTextColor(Util.TEXT);
        kcls.setSingleLine(true);
        kcls.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 8)));
        int kp = Util.dp(this, 8);
        kcls.setPadding(kp, kp, kp, kp);
        kcls.setText(Prefs.customKernelClass(this));
        box.addView(kcls, new LinearLayout.LayoutParams(-1, -2));
        TextView knote = Util.tv(this,
                "内置 WWK 内核：HTML词法→DOM→自研 JS 子集引擎→CSS级联→布局折行→TXT帧；网络与搜索由 App 层负责。"
              + "换自己的内核：实现 BrowserView 或写 View 子类带 loadUrl/goBack/canGoBack/getUrl，"
              + "有 public 构造(Activity) 即可。加载失败自动回落系统 WebView 并记日志。", 11, Util.SUB);
        knote.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 10));
        box.addView(knote);

        // ---- 0.35 网页翻译（手动触发，不再有弹窗） ----
        box.addView(Util.tv(this, "网页翻译 · 双向 / 手动 / 开源源", 12, Util.TEXT));
        box.addView(Util.tv(this, "0.41：默认直接替换原文；按站点类型挑技术义项；"
              + "词典 dump / 逐词拼接一律保留原文。" + TranslateQuality.note(), 10, Util.SUB));
        box.addView(Util.tv(this, "0.43 覆盖率：" + UiCoverage.note()
              + "\n未收录长句保留原文，不硬翻；" + TranslateBridge.coverageNote(), 10, Util.SUB));
        Button tp = Util.ghost(this, "翻译网页（英 → 中 / 中 → 英 / 还原原文）  ·  当前："
                + (Prefs.webTranslate(this) ? "已开启·持续·全量" : "未开启（点这里翻当前页）"));
        tp.setTextSize(12);
        tp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            translatePageDialog();
        }});
        box.addView(tp, new LinearLayout.LayoutParams(-1, -2));
        final RadioGroup dirG = new RadioGroup(this);
        dirG.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton de = new RadioButton(this); de.setText("英 → 中"); de.setId(9600 + Bilingual.EN2ZH); de.setTextSize(12);
        RadioButton dz = new RadioButton(this); dz.setText("中 → 英"); dz.setId(9600 + Bilingual.ZH2EN); dz.setTextSize(12);
        dirG.addView(de); dirG.addView(dz);
        dirG.check(9600 + hotDir);
        box.addView(dirG);
        final CheckBox strict = check("严格模式：连含密码字样的界面标签也不翻（默认关）", Prefs.translateStrict(this));
        box.addView(strict);
        final CheckBox autoProbe = check("自动弹「译中文」提示（默认关 · 用户要求不再有弹窗）", Prefs.autoProbe(this));
        box.addView(autoProbe);
        final CheckBox publicEng = check("内置公共翻译引擎（MyMemory / LibreTranslate 等，默认开；关掉零联网）",
                Prefs.publicEngines(this));
        box.addView(publicEng);
        final CheckBox stickyChk = check(
                "持续翻译（点过一次就一直翻：换页 / 后退 / SPA 切页都不丢；关掉才停）",
                Prefs.translateSticky(this));
        box.addView(stickyChk);
        box.addView(Util.tv(this,
            "0.37：旧版换页时把翻译状态清零，所以每开一个页面都得重新点。"
          + "现在 App 每页加载完自动重注入，脚本自己接管 history.pushState / popstate，"
          + "GitHub / B站 / Vue 这类单页应用切页也自动补翻；纯净站走轻量模式不常驻 Observer。",
            10, Util.SUB));
        final CheckBox interChk = check("交互站保护：B站 / 知乎 / 微博等 SPA 不装常驻观察者、不代发主文档（默认开）",
                Prefs.interactiveGuard(this));
        box.addView(interChk);
        box.addView(Util.tv(this, Interactive.describe(), 10, Util.SUB));
        final CheckBox lazyChk = check("网页懒加载：屏外图片 / iframe 滑到才加载（默认开，首屏请求更少）",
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
            "0.36 全网搜到并内置 " + EngineHub.total() + " 个免密钥公共端点；"
          + "ECDICT 开源词库 " + Ecdict.size() + " 条已内置。沙箱无法实测可达性，"
          + "App 后台探测通了才用，全不可达自动回退离线。", 10, Util.SUB));
        Button eng = Util.ghost(this, "翻译引擎 / 去 GitHub 找开源源");
        eng.setTextSize(12);
        eng.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            openTranslateDialog();
        }});
        box.addView(eng, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, OpenTranslate.note(), 10, Util.SUB));

        // ---- 0.33 国外兼容 / 语言随系统 ----
        box.addView(Util.tv(this, LocaleKit.t("foreign.title"), 12, Util.SUB));
        final CheckBox langChk = check(LocaleKit.t("foreign.lang") + "：" + LocaleKit.t("foreign.langNote"),
                Prefs.followSystemLang(this));
        box.addView(langChk);
        box.addView(Util.tv(this,
                Foreign.status(curUrl(), Foreign.mode(), Prefs.followSystemLang(this))
              + "\n" + LocaleKit.t("foreign.note"), 11, Util.SUB));
        Button fmore = Util.ghost(this, LocaleKit.t("foreign.title") + " · " + LocaleKit.t("common.settings"));
        fmore.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            foreignDialog(curUrl());
        }});
        box.addView(fmore);

        // ---- 0.32 英文提示 / GitHub 轻加载 ----
        box.addView(Util.tv(this, "右上角英文提示 / GitHub 轻加载", 12, Util.TEXT));
        final CheckBox hint = check("检测到英文页时右上角弹「译中文」（可关；代码/名字/密码不翻）",
                Prefs.autoTranslateHint(this));
        box.addView(hint);
        final CheckBox gh = check("GitHub 轻加载：跳过头像/追踪请求（README 图、raw、gist 不拦）",
                Prefs.githubLite(this));
        box.addView(gh);
        box.addView(Util.tv(this, GitHub.note(), 11, Util.SUB));
        Button resetHint = Util.ghost(this, "重置已忽略的站点（× 关过的会重新提示）");
        resetHint.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            hintOffHosts.clear();
            try { Util.toast(MainActivity.this, "已重置 " + hintOffHosts.size() + " 个站点"); }
            catch (Throwable ignore) {}
        }});
        box.addView(resetHint);

        // ---- 0.31 渲染健康 ----
        box.addView(Util.tv(this, "渲染 / 自研 WWK", 12, Util.TEXT));
        box.addView(Util.tv(this, RenderHealth.describe(this), 11, Util.SUB));
        Button rh = Util.ghost(this, "渲染状态 / 恢复 WWK 预览 / 夸克入口");
        rh.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { renderDialog(); } });
        box.addView(rh);

        // ---- 0.30 晚高峰 ----
        box.addView(Util.tv(this, "晚高峰自适应（默认开）", 12, Util.TEXT));
        final CheckBox pk = check("自动识别 19:00–24:00 / 首包 RTT 偏高，优化打开速度", Prefs.peakBoost(this));
        box.addView(pk);
        final CheckBox pkf = check("现在就强制按晚高峰优化（调试用）", Prefs.peakForced(this));
        box.addView(pkf);
        LinearLayout win = new LinearLayout(this); win.setOrientation(LinearLayout.HORIZONTAL);
        final EditText ps = new EditText(this); ps.setText(String.valueOf(Prefs.peakStart(this)));
        ps.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); ps.setTextSize(12);
        ps.setTextColor(Util.TEXT); ps.setSingleLine(true);
        final EditText pe = new EditText(this); pe.setText(String.valueOf(Prefs.peakEnd(this)));
        pe.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); pe.setTextSize(12);
        pe.setTextColor(Util.TEXT); pe.setSingleLine(true);
        win.addView(ps, new LinearLayout.LayoutParams(0, -2, 1));
        win.addView(Util.tv(this, " 点 → ", 12, Util.SUB));
        win.addView(pe, new LinearLayout.LayoutParams(0, -2, 1));
        win.addView(Util.tv(this, " 点", 12, Util.SUB));
        box.addView(win);
        box.addView(Util.tv(this, Peak.describe(), 11, Util.SUB));
        Button net = Util.ghost(this, "查看网络 / 晚高峰状态");
        net.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { networkDialog(); } });
        box.addView(net);

        box.addView(Util.tv(this, "整句翻译服务（{q} 整段原文 / {to} / {ctx} 网页上下文；留空用内置离线引擎）", 12, Util.SUB));
        final EditText ep = Util.edit(this, "模板，如 https://your.api/t?q={q}&to={to}");
        ep.setText(Prefs.translateEndpoint(this));
        box.addView(ep, new LinearLayout.LayoutParams(-1, -2));
        TextView en = Util.tv(this, "0.29 起不再逐词拼接。内置 " + Lexicon.size() + "+ 词条整句规则引擎离线可用；"
              + "填自己的服务可拿到按上下文智能的连贯译文。菜单「翻译设置」里可开关网页翻译、导入词库。", 11, Util.SUB);
        en.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 10));
        box.addView(en);

        box.addView(Util.tv(this, "作者的作品网址（只在「关于」里展示，首页不放卡片）", 12, Util.TEXT));
        final EditText my = Util.edit(this, "https://…");
        my.setText(Prefs.myWork(this));
        box.addView(my, new LinearLayout.LayoutParams(-1, -2));

        box.addView(Util.tv(this, stats(), 12, Util.ACCENT));
        Button idx = Util.ghost(this, "扩充索引 / 添加网址");
        idx.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { indexDialog(); } });
        box.addView(idx, new LinearLayout.LayoutParams(-1, -2));
        // 1.00：数据导出 / 导入（整份备份还原）
        box.addView(Util.tv(this, "数据备份 · 本机 " + Backup.localCount(this) + " 份设置"
                + " · " + Backup.localLoginCount(this) + " 条站点登录可导出", 12, Util.ACCENT));
        Button bkOut = Util.ghost(this, "📤 导出数据（设置 + 可勾选各网站登录）");
        bkOut.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            backupExportDialog();
        }});
        box.addView(bkOut, new LinearLayout.LayoutParams(-1, -2));
        Button bkIn = Util.ghost(this, "📥 导入数据（从备份还原）");
        bkIn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            new AlertDialog.Builder(MainActivity.this)
                .setTitle("导入会覆盖同名设置")
                .setMessage(Backup.excludedNote() + "\n\n导入前会自动留一份回滚副本，校验不过或中途失败会原样还原，不会留半份。"
                        + "\n按文件内容识别，.txt 与旧版 .wwjbackup 都能导，不看后缀。"
                        + "\n若备份含登录数据，会再问作者一次要不要一起还原。")
                .setPositiveButton("选备份文件", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            Intent i = new Intent("android.intent.action.OPEN_DOCUMENT");
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.setType("*/*");
                            startActivityForResult(i, REQ_BACKUP_IMPORT);
                        } catch (Throwable e) { Util.toast(MainActivity.this, "打不开文件选择器：" + e); }
                    }
                }).setNegativeButton("取消", null).show();
        }});
        box.addView(bkIn, new LinearLayout.LayoutParams(-1, -2));
        // 0.42：按版本需求调整（注释已中性化，不收录对话原文）
        // 撤掉折叠，恢复原来的平铺长列表；也不留任何折叠开关或说明按钮。
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("设置").setView(sv)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    ProConfig.setEnabled(MainActivity.this, proBox.isChecked());
                    Prefs.setBlockAds(MainActivity.this, ad.isChecked());
                    Prefs.setTextAdClean(MainActivity.this, clean.isChecked());
                    Prefs.setBlockJump(MainActivity.this, jump.isChecked());
                    Prefs.setProtectFiles(MainActivity.this, protect.isChecked());
                    Prefs.setSelfDlPublish(MainActivity.this, pubSelf.isChecked());
                    Prefs.setApkHexDebug(MainActivity.this, apkHex.isChecked());
                    Prefs.setRenderBoost(MainActivity.this, boost.isChecked());
                    Prefs.setDesktopUA(MainActivity.this, desk.isChecked());
                    Prefs.setWordDirect(MainActivity.this, word.isChecked());
                    Prefs.setDiscover(MainActivity.this, disc.isChecked());
                    Prefs.setBigDlAccel(MainActivity.this, bigdl.isChecked());
                    Prefs.setRaw(MainActivity.this, DownloadGate.PREF, cdl.isChecked() ? "1" : "0");
                    Prefs.setRaw(MainActivity.this, "libRateNoLimit", noLim.isChecked() ? "1" : "0");
                    Prefs.setImgBoost(MainActivity.this, imgb.isChecked());
                    Prefs.setVideoBoost(MainActivity.this, videob.isChecked());
                    Prefs.setMaxQuality(MainActivity.this, hq.isChecked());
                    Prefs.setFullscreenVideo(MainActivity.this, fs.isChecked());
                    Prefs.setPureAi(MainActivity.this, pure.isChecked());
                    Prefs.setAutoOverseas(MainActivity.this, autoOv.isChecked());
                    Prefs.setMoreSources(MainActivity.this, moreS.isChecked());
                    Prefs.setSemiFullscreen(MainActivity.this, semi.isChecked());
                    if (!hq.isChecked()) Media.hlsClear();
                    for (int i = 0; i < capG.getChildCount(); i++) {
                        View cv = capG.getChildAt(i);
                        if (cv instanceof RadioButton && ((RadioButton) cv).isChecked())
                            Prefs.setResultCap(MainActivity.this, (Integer) cv.getTag());
                    }
                    refreshHotPrefs();
                    Prefs.setAutoRetry(MainActivity.this, retry.isChecked());
                    Prefs.setDnsBoost(MainActivity.this, dns.isChecked());
                    Prefs.setSelfDns(MainActivity.this, selfdns.isChecked());
                    Prefs.setKernel(MainActivity.this, kg.getCheckedRadioButtonId() == 9002
                            ? Kernel.CUSTOM : Kernel.SYSTEM);
                    Prefs.setAutoFallback(MainActivity.this, af.isChecked());
                    Prefs.setFollowSystemLang(MainActivity.this, langChk.isChecked());
                    hotFollowLang = langChk.isChecked();
                    LocaleKit.setFollowSystem(hotFollowLang);   // 抓取器 / IP 直连也跟着切
                    int dir35 = dirG.getCheckedRadioButtonId() - 9600;
                    if (dir35 != Bilingual.EN2ZH && dir35 != Bilingual.ZH2EN) dir35 = Bilingual.EN2ZH;
                    hotDir = dir35;
                    Prefs.setTranslateDir(MainActivity.this, Bilingual.dirKey(dir35));
                    hotStrict = strict.isChecked();
                    Prefs.setTranslateStrict(MainActivity.this, hotStrict);
                    hotAutoProbe = autoProbe.isChecked();
                    Prefs.setAutoProbe(MainActivity.this, hotAutoProbe);
                    hotPublicEngines = publicEng.isChecked();
                    Prefs.setPublicEngines(MainActivity.this, hotPublicEngines);
                    EngineHub.setEnabled(hotPublicEngines);
                    hotInteractive = interChk.isChecked();
                    Prefs.setInteractiveGuard(MainActivity.this, hotInteractive);
                    hotLazy = lazyChk.isChecked();
                    Prefs.setLazyMedia(MainActivity.this, hotLazy);
                    hotWarm = warmChk.isChecked();
                    Prefs.setWarmPreload(MainActivity.this, hotWarm);
                    // 0.37：设置里也能直接开 / 关持续翻译；关的时候顺手撤掉现有译文
                    boolean wantSticky = stickyChk.isChecked();
                    if (wantSticky != hotSticky) {
                        if (wantSticky) manualTranslate(hotDir);
                        else restoreOriginal();
                    }
                    hotSticky = wantSticky;
                    Prefs.setTranslateSticky(MainActivity.this, wantSticky);
                    TranslateBridge.setConfig(hotDir, hotStrict, Prefs.fullTranslate(MainActivity.this));
                    Prefs.setAutoTranslateHint(MainActivity.this, hint.isChecked());
                    Prefs.setGithubLite(MainActivity.this, gh.isChecked());
                    hotHint = hint.isChecked(); hotGithubLite = gh.isChecked();
                    Prefs.setPeakBoost(MainActivity.this, pk.isChecked());
                    Prefs.setPeakForced(MainActivity.this, pkf.isChecked());
                    int s = 19, e = 24;
                    try { s = Integer.parseInt(ps.getText().toString().trim()); } catch (Throwable ignore) {}
                    try { e = Integer.parseInt(pe.getText().toString().trim()); } catch (Throwable ignore) {}
                    if (s < 0 || s > 23) s = 19;
                    if (e < 1 || e > 24) e = 24;
                    Prefs.setPeakWindow(MainActivity.this, s, e);
                    Peak.setEnabled(pk.isChecked()); Peak.setForced(pkf.isChecked()); Peak.setWindow(s, e);
                    hotPeak = pk.isChecked();
                    Dns.setSelfPrimary(selfdns.isChecked());
                    Prefs.setFastNav(MainActivity.this, fast.isChecked());
                    if (!fast.isChecked()) forceProxyHosts.clear();
                    Prefs.setStrongAd(MainActivity.this, strong.isChecked());
                    Prefs.setWebFallback(MainActivity.this, fb.isChecked());
                    if (fbEdit.getText().toString().trim().length() > 0)
                        Prefs.setWebFallbackTpl(MainActivity.this, fbEdit.getText().toString().trim());
                    Prefs.setDiscoverSources(MainActivity.this, dcEdit.getText().toString());
                    View dsel = dg.findViewById(dg.getCheckedRadioButtonId());
                    if (dsel != null && dsel.getTag() != null)
                        Prefs.setDnsScope(MainActivity.this, (Integer) dsel.getTag());
                    try { Prefs.setOwnCrawlSites(MainActivity.this,
                            Integer.parseInt(sitesEdit.getText().toString().trim())); }
                    catch (Exception ignore) {}
                    if (protect.isChecked()) Prefs.makeFilesReadOnly(MainActivity.this);
                    View chosen = rg.findViewById(rg.getCheckedRadioButtonId());
                    if (chosen != null && chosen.getTag() != null)
                        Prefs.setKernel(MainActivity.this, chosen.getTag().toString());
                    View msel = mg.findViewById(mg.getCheckedRadioButtonId());
                    if (msel != null && msel.getTag() != null)
                        Prefs.setSearchMode(MainActivity.this, (Integer) msel.getTag());
                    List<String> srcs = new ArrayList<String>();
                    for (String line : srcEdit.getText().toString().split("\\n")) {
                        String x = line.trim();
                        if (x.length() > 0) srcs.add(x);
                    }
                    Prefs.setWebSources(MainActivity.this, srcs);
                    Prefs.setTranslateEndpoint(MainActivity.this, ep.getText().toString().trim());
                    if (my.getText().toString().trim().length() > 0)
                        Prefs.setMyWork(MainActivity.this, my.getText().toString().trim());
                    Prefs.setCustomKernelClass(MainActivity.this, kcls.getText().toString().trim());
                    // 让新设置立刻作用到已有的系统 WebView；自研内核不碰 WebView 专属配置
                    for (Tab t : tabs)
                        if (t.bv != null && t.bv.webView() != null) applyQuickSettings(t.bv.webView());
                    Util.toast(MainActivity.this, "已保存 · " + Kernel.note(MainActivity.this, Prefs.kernel(MainActivity.this)));
                }
            }).setNegativeButton("取消", null).show();
    }

    /** 打开系统「默认应用」页面，让用户把万维局浏览器设为默认浏览器 */
    private void openDefaultBrowserSettings() {
        try {
            Intent i = new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            Util.toast(this, "在「浏览器」里选万维局浏览器即可");
            return;
        } catch (Throwable e) {}
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(android.net.Uri.parse("package:" + getPackageName()));
            startActivity(i);
            Util.toast(this, "点「默认打开」→ 设为默认浏览器");
            return;
        } catch (Throwable e) {}
        try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
        catch (Throwable e) { Util.toast(this, "请在系统设置 → 应用 → 默认应用里选择"); }
    }

    /** 全屏视频：挂到 decor、沉浸式隐藏系统栏；网页退出时原样恢复 */
    private void showFullscreen(View view, android.webkit.WebChromeClient.CustomViewCallback cb) {
        // 0.108：站点权限「全屏」关了就拒绝，并弹申请框（默认开，不回归）
        try {
            if (SitePerms.get(this, SitePerms.host(curUrl()), SitePerms.FULLSCREEN) == SitePerms.OFF) {
                if (cb != null) try { cb.onCustomViewHidden(); } catch (Throwable ignore) {}
                Util.toast(this, "此站「全屏」已关，去「🔐 当前网站权限」可开");
                return;
            }
        } catch (Throwable ignore) {}
        if (!Prefs.fullscreenVideo(this) || view == null || fullscreenView != null) {
            if (cb != null) try { cb.onCustomViewHidden(); } catch (Throwable ignore) {}
            return;
        }
        try {
            fullscreenView = view;
            fullscreenCallback = cb;
            FrameLayout decor = (FrameLayout) getWindow().getDecorView();
            savedSystemUi = decor.getSystemUiVisibility();
            fullscreenHost = new FrameLayout(this);
            fullscreenHost.setBackgroundColor(0xFF000000);
            fullscreenHost.addView(view, new FrameLayout.LayoutParams(-1, -1));
            decor.addView(fullscreenHost, new FrameLayout.LayoutParams(-1, -1));
            // 0x1000 = SYSTEM_UI_FLAG_IMMERSIVE_STICKY（老 android.jar 没有常量，用数值）
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | 0x1000
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            if (topBar != null) topBar.setVisibility(View.GONE);
            if (bottomBar != null) bottomBar.setVisibility(View.GONE);
        } catch (Throwable e) { hideFullscreen(); }
    }

    private void hideFullscreen() {
        try {
            if (fullscreenHost != null) {
                FrameLayout decor = (FrameLayout) getWindow().getDecorView();
                decor.removeView(fullscreenHost);
                fullscreenHost.removeAllViews();
            }
            if (topBar != null) topBar.setVisibility(View.VISIBLE);
            if (bottomBar != null) bottomBar.setVisibility(View.VISIBLE);
            try { ((FrameLayout) getWindow().getDecorView()).setSystemUiVisibility(savedSystemUi); }
            catch (Throwable ignore) {}
            if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
        } catch (Throwable e) { CrashLog.appendStatic(e); }
        finally { fullscreenHost = null; fullscreenView = null; fullscreenCallback = null; }
    }

    private void applyQuickSettings(WebView v) {
        refreshHotPrefs();
        WebSettings s = v.getSettings();
        try {
            applyUaFor(v, curUrl());
            s.setDefaultFontSize(Prefs.renderBoost(this) ? 16 : 14);
            setMixedContent(s);
            // ---- 0.11 媒体加速 ----
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            try { s.setRenderPriority(WebSettings.RenderPriority.HIGH); } catch (Throwable e) {}
            s.setLoadsImagesAutomatically(true);
            try { s.setBlockNetworkImage(false); } catch (Throwable e) {}  // 图片永不以「拦网络图」方式拖慢
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
            try { s.setJavaScriptCanOpenWindowsAutomatically(false); } catch (Throwable e) {}
            // 0.48：网页深色是可选开关；设备不支持 setForceDark 就只改 App 界面
            try {
                if (Prefs.rawBool(MainActivity.this, "themeWebDark", false))
                    Theme.applyWeb(s, Theme.isDark());
            } catch (Throwable ignore) {}
            // 视频：允许自动预载元信息，交给系统播放器 / 全屏处理
            setMediaGesture(s);
            // 0.47：不再在 WebView 创建时无条件注入隐藏脚本。
            // 那时页面还是 about:blank，且绕过了交互站判定；
            // 统一交给 onPageFinished 的受控分支（interactive → 一次性安全版）。
            if (Prefs.imgBoost(this)) injectJs(v, mediaBoostJs());
        } catch (Throwable e) {}
    }

    /** 0.108：按站点把 STORAGE / AUTOPLAY / COOKIE 应用到 WebSettings。
     *  默认状态就是浏览器原有行为，关掉才真的收紧；CookieManager 是 API21 反射。 */
    private void applySiteSettings(WebView v, String url) {
        try {
            final WebSettings s = v.getSettings();
            final String h = SitePerms.host(url);
            final boolean storage = SitePerms.get(this, h, SitePerms.STORAGE) != SitePerms.OFF;
            final boolean auto = SitePerms.get(this, h, SitePerms.AUTOPLAY) != SitePerms.OFF;
            final boolean cookie = SitePerms.get(this, h, SitePerms.COOKIE) != SitePerms.OFF;
            trySet(new Runnable() { public void run() { s.setDomStorageEnabled(storage); }});
            try {
                java.lang.reflect.Method m = s.getClass().getMethod(
                        "setMediaPlaybackRequiresUserGesture", boolean.class);
                m.invoke(s, Boolean.valueOf(!auto && !Prefs.videoBoost(MainActivity.this)));
            } catch (Throwable ignore) {}
            try {
                Object cm = android.webkit.CookieManager.class.getMethod("getInstance").invoke(null);
                java.lang.reflect.Method m2 = android.webkit.CookieManager.class.getMethod(
                        "setAcceptThirdPartyCookies", WebView.class, boolean.class);
                m2.invoke(cm, v, Boolean.valueOf(cookie));
            } catch (Throwable ignore) {}
        } catch (Throwable ignore) {}
    }

    /** 权限设置改完后立刻重注入：先 restore 清掉旧闭包，再按新状态装一遍 */
    private void reapplyInputAndPerms() {
        try {
            WebView v = currentWebView();
            if (v == null) return;
            String u = curUrl();
            applySiteSettings(v, u);
            String h = SitePerms.host(u);
            boolean pk = SitePerms.get(this, h, SitePerms.PASTE) != SitePerms.OFF;
            boolean ik = SitePerms.get(this, h, SitePerms.IME) != SitePerms.OFF;
            injectJs(v, InputFree.restoreJs());
            injectJs(v, (pk || ik) ? InputFree.js(pk, ik) : InputFree.restoreJs());
        } catch (Throwable ignore) {}
    }

    /** 0.108：输入法与安全键盘设置。px 字号 + 可滚容器，沿用 0.106 对话框经验 */
    private void inputFreeDialog() {
        final String u = curUrl();
        final String h = SitePerms.host(u);
        if (h.length() == 0) { Util.toast(this, "先打开一个网页再设"); return; }
        SitePerms.setForeground(u);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(dlgTv("⌨️ 输入法与安全键盘 · " + h, 15, Util.ACCENT));
        box.addView(dlgTv(
            "网站常用「自绘安全键盘 + readonly + onpaste 拦截」挡住粘贴，"
          + "WebView 检测到 type=password 也会让 ROM 切到安全键盘。这里按站点逐项解除。", 11, Util.SUB));

        final Button pb = dlgBtn("", null);
        final Button ib = dlgBtn("", null);
        final Runnable refresh = new Runnable() { public void run() {
            pb.setText("允许密码框粘贴：" + SitePerms.stateText(
                    SitePerms.get(MainActivity.this, h, SitePerms.PASTE)));
            ib.setText("用默认输入法接管：" + SitePerms.stateText(
                    SitePerms.get(MainActivity.this, h, SitePerms.IME)));
        }};
        refresh.run();
        pb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            int n = SitePerms.next(SitePerms.get(MainActivity.this, h, SitePerms.PASTE));
            SitePerms.set(MainActivity.this, h, SitePerms.PASTE, n);
            reapplyInputAndPerms(); refresh.run();
        }});
        ib.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            int n = SitePerms.next(SitePerms.get(MainActivity.this, h, SitePerms.IME));
            SitePerms.set(MainActivity.this, h, SitePerms.IME, n);
            reapplyInputAndPerms(); refresh.run();
        }});
        box.addView(pb, new LinearLayout.LayoutParams(-1, -2));
        box.addView(ib, new LinearLayout.LayoutParams(-1, -2));
        box.addView(dlgBtn("📋 立即粘贴到密码框（读一次剪贴板）", new View.OnClickListener() {
            public void onClick(View v) { pasteIntoPassword(); }
        }), new LinearLayout.LayoutParams(-1, -2));
        box.addView(dlgBtn("⚙ 打开系统输入法设置（自己选默认输入法）", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent("android.settings.INPUT_METHOD_SETTINGS")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable e) { Util.toast(MainActivity.this, "这台设备没有输入法设置页"); }
            }
        }), new LinearLayout.LayoutParams(-1, -2));
        box.addView(dlgBtn("🔐 当前网站全部 " + SitePerms.IDS.length + " 项权限", new View.OnClickListener() {
            public void onClick(View v) { SitePerms.settingsDialog(MainActivity.this, u); }
        }), new LinearLayout.LayoutParams(-1, -2));
        box.addView(dlgTv(
            "如实边界：Android 不允许第三方 App 静默替换系统默认输入法，上面那颗按钮只打开系统设置让作者自己选；"
          + "「接管」指把密码框临时改成 text + 圆点遮蔽，让 IME 不再判为密码框，弹出作者当前选的默认输入法。"
          + "不读、不存、不上传密码；剪贴板只在点「粘贴」时读一次，不落盘、不进日志、不进备份。"
          + "临时改 type 可能让少数站的表单校验 / 密码管理器不认，可一键关；"
          + "canvas 自绘输入框（没有 input 元素）代理够不着。", 11, Util.SUB));
        new AlertDialog.Builder(this).setTitle("输入法与安全键盘").setView(dlgScroll(box))
                .setPositiveButton("关闭", null).show();
    }

    /** 0.108：一键把剪贴板填进密码框 —— 不依赖网站的 paste 事件 */
    private void pasteIntoPassword() {
        try {
            final String h = SitePerms.host(curUrl());
            if (SitePerms.get(this, h, SitePerms.PASTE) == SitePerms.OFF) {
                Util.toast(this, "此站「允许密码框粘贴」已关，去「⌨️ 输入法与安全键盘」可开");
                return;
            }
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null || cm.getPrimaryClip() == null) { Util.toast(this, "剪贴板是空的"); return; }
            android.content.ClipData.Item it = cm.getPrimaryClip().getItemAt(0);
            CharSequence cs = it == null ? null : it.getText();
            final String text = cs == null ? "" : cs.toString();
            if (text.length() == 0) { Util.toast(this, "剪贴板是空的"); return; }
            WebView v = currentWebView();
            if (v == null) { Util.toast(this, "当前页不支持"); return; }
            boolean ik = SitePerms.get(this, h, SitePerms.IME) != SitePerms.OFF;
            injectJs(v, InputFree.restoreJs());
            injectJs(v, InputFree.js(true, ik));
            injectJs(v, InputFree.pasteJs(text));
            // 不写 OpLog、不写备份、不打印内容：剪贴板文本只在这一行里活到注入为止
            Util.toast(this, "已填入密码框 · 内容未保存 / 未记录");
        } catch (Throwable e) { try { Util.toast(this, "粘贴失败"); } catch (Throwable ignore) {} }
    }

    /** API17+ 才有，反射调用，老 android.jar 也能编译 */
    private void setMediaGesture(WebSettings s) {
        try {
            java.lang.reflect.Method m = s.getClass().getMethod(
                    "setMediaPlaybackRequiresUserGesture", boolean.class);
            m.invoke(s, Boolean.valueOf(!Prefs.videoBoost(this)));
        } catch (Throwable e) {}
    }

    /** 图片懒加载 + 占位 + 解码提示；不删图、不拦图，只让首屏更快 */
    private String mediaBoostJs() {
        return "javascript:(function(){try{"
            + "if(window.__wwjMedia)return;window.__wwjMedia=1;"
            + "var imgs=document.images||[];"
            + "for(var i=0;i<imgs.length;i++){var im=imgs[i];"
            + "  if(!im.getAttribute('loading'))im.setAttribute('loading','lazy');"
            + "  if(!im.getAttribute('decoding'))im.setAttribute('decoding','async');"
            + "  if(!im.style.minHeight)im.style.minHeight='24px';"
            + "  if(!im.style.background)im.style.background='#f0f2f5';"
            + "}"
            + "var vids=document.getElementsByTagName('video');"
            + "for(var j=0;j<vids.length;j++){var v=vids[j];"
            + "  if(!v.getAttribute('preload'))v.setAttribute('preload','metadata');"
            + "  if(!v.controls)v.controls=true;"
            + "}"
            + "}catch(e){}})()";
    }

    /** API21+ 才有；用反射，编译用的老 android.jar 也能过 */
    private void setMixedContent(WebSettings s) {
        if (Build.VERSION.SDK_INT < 21) return;
        try {
            java.lang.reflect.Method m = s.getClass().getMethod("setMixedContentMode", int.class);
            m.invoke(s, 0);   // MIXED_CONTENT_ALWAYS_ALLOW
        } catch (Throwable e) {}
    }

    private CheckBox check(String label, boolean v) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextSize(13);
        c.setTextColor(Util.TEXT);
        c.setChecked(v);
        return c;
    }
    private LinearLayout padBox() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14);
        b.setPadding(p, p, p, p);
        return b;
    }
    private String stats() {
        return "本地索引 " + Index.count(this) + " 篇 · " + Index.termCount(this) + " 个词条";
    }

    /* ============================ 抓取 / 添加网址 ============================ */
    private void indexDialog() {
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "扩充索引", 17, Util.TEXT));
        box.addView(Util.tv(this, stats(), 13, Util.ACCENT));
        TextView hs = Util.tv(this, hostList(), 11, Util.SUB);
        hs.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 10));
        box.addView(hs);
        box.addView(Util.tv(this,
                "自己抓普通网页 / sitemap / RSS / 作者给的清单，不请求任何搜索引擎结果页。\n"
              + "想覆盖哪个站，就把它的网址或站点清单加进来。", 11, Util.SUB));

        final EditText seeds = Util.edit(this, "网址，每行一个（留空用内置站点库）");
        seeds.setSingleLine(false); seeds.setMinLines(2); seeds.setMaxLines(4);
        seeds.setGravity(Gravity.TOP);
        box.addView(seeds, new LinearLayout.LayoutParams(-1, -2));
        final EditText source = Util.edit(this, "清单源 URL：抓其中所有链接当种子");
        box.addView(source, new LinearLayout.LayoutParams(-1, -2));
        final EditText limit = Util.edit(this, "最多抓取页数");
        limit.setText("60");
        box.addView(limit, new LinearLayout.LayoutParams(-1, -2));

        Button b = Util.btn(this, "抓取入库");
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Crawler.Job job = new Crawler.Job();
            String custom = seeds.getText().toString().trim();
            if (custom.length() > 0) {
                for (String s : custom.split("\\n")) if (s.trim().length() > 0) job.seeds.add(s.trim());
            } else for (String s : Crawler.SEEDS) job.seeds.add(s);
            String src = source.getText().toString().trim();
            if (src.length() > 0) job.sources.add(src);
            try { job.maxPages = Math.max(1, Math.min(400, Integer.parseInt(limit.getText().toString().trim()))); }
            catch (Exception e) { job.maxPages = 60; }
            job.maxDepth = 1; job.perHost = 6;
            job.discover = Prefs.discover(MainActivity.this) && src.length() == 0;
            startCrawl(job);
        }});
        box.addView(b, new LinearLayout.LayoutParams(-1, -2));

        Button add = Util.ghost(this, "把网址保存为常用站点");
        add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String s = seeds.getText().toString().trim();
            if (s.length() == 0) { Util.toast(MainActivity.this, "先填网址"); return; }
            int n = 0;
            for (String x : s.split("\\n")) if (x.trim().length() > 0) {
                Prefs.addSource(MainActivity.this, "站点", x.trim()); n++;
            }
            Util.toast(MainActivity.this, "已保存 " + n + " 个站点，之后抓取会自动带上");
        }});
        box.addView(add, new LinearLayout.LayoutParams(-1, -2));
        Button addList = Util.ghost(this, "把清单源保存");
        addList.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String s = source.getText().toString().trim();
            if (s.length() == 0) { Util.toast(MainActivity.this, "先填清单源"); return; }
            Prefs.addSource(MainActivity.this, "清单源", s);
            Util.toast(MainActivity.this, "已保存清单源");
        }});
        box.addView(addList, new LinearLayout.LayoutParams(-1, -2));
        Button cl = Util.ghost(this, "清空索引并重建");
        cl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Index.clear(MainActivity.this);
            Util.toast(MainActivity.this, "已清空，正在后台重建");
            topUpIndex();
        }});
        box.addView(cl, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("索引 / 抓取").setView(sv)
                .setPositiveButton("关闭", null).show();
    }
    private String hostList() {
        List<String> l = Index.hosts(this);
        if (l.isEmpty()) return "（暂无站点）";
        StringBuilder s = new StringBuilder("覆盖站点：");
        for (String x : l) s.append("\n  ").append(x);
        return s.toString();
    }
    private void startCrawl(final Crawler.Job job) {
        if (running != null && !running.cancel) { Util.toast(this, "已有抓取任务在跑，稍等"); return; }
        running = job;
        Util.toast(this, "开始抓取入库");
        new Thread(new Runnable() { public void run() {
            Peak.yield(3000);   // 0.30 扩充索引让路
            Crawler.run(MainActivity.this, job, new Crawler.Callback() {
                public void onProgress(final String msg, int done, int total) {
                    runOnUiThread(new Runnable() { public void run() {
                        status.setVisibility(View.VISIBLE); status.setText(msg);
                    }});
                }
                public void onDone(final int pages, final int indexed) {
                    runOnUiThread(new Runnable() { public void run() {
                        running = null;
                        status.setVisibility(View.GONE);
                        Util.toast(MainActivity.this, "抓取 " + pages + " 页，入库 " + indexed + " 篇 · " + stats());
                    }});
                }
            });
        }}).start();
    }

    /* ==================== 0.32 右上角英文提示 ==================== */
    /** WebView 是后 addView 的，胶囊必须每次置顶，否则被盖住 */
    private void ensureChipOnTop() {
        try { if (translateChip != null) translateChip.bringToFront(); } catch (Throwable ignore) {}
    }
    private WebView currentWebView() {
        try {
            if (curTab < tabs.size() && tabs.get(curTab).bv != null)
                return tabs.get(curTab).bv.webView();
        } catch (Throwable ignore) {}
        return null;
    }
    /** 语言探测回调：运行在 JavaBridge 线程，这里统一切回 UI */
    private void onEnglishDetected(final String host, final String title, final String url) {
        ui(new Runnable() { public void run() {
            try {
                // 0.35：「不再有弹窗」——自动探测默认关，回调即使迟到也不显示胶囊
                if (!Prefs.autoProbe(MainActivity.this)) return;
                if (!hotHint || !Prefs.autoTranslateHint(MainActivity.this)) return;
                if (pageTranslated || host == null || host.length() == 0) return;
                if (hintOffHosts.contains(host.toLowerCase(java.util.Locale.US))) return;
                WebView w = currentWebView();
                if (w == null) return;                 // 只有系统 WebView 通道能注入
                String cur = "";
                try { cur = w.getUrl(); } catch (Throwable ignore) {}
                String nav = curTab < tabs.size() ? tabs.get(curTab).loadingUrl : "";
                // 串页防护：探测回调迟到时不许把上一页的胶囊弹到新页
                if (cur.length() > 0 && !cur.toLowerCase(java.util.Locale.US)
                        .contains(host.toLowerCase(java.util.Locale.US))) return;
                if (url != null && url.length() > 0 && nav.length() > 0
                        && !url.equals(cur) && !url.equals(nav)
                        && !cur.toLowerCase(java.util.Locale.US)
                            .contains(host.toLowerCase(java.util.Locale.US))) return;
                langHintUrl = url == null ? "" : url;
                translateChipText.setText(LocaleKit.t("hint.translate"));
                translateChip.setVisibility(View.VISIBLE);
                ensureChipOnTop();
            } catch (Throwable e) { CrashLog.appendStatic(e); }
        }});
    }

    /**
     * 0.32 唯一注入系统 WebView 的脚本：一次性语言探测。
     * 延迟 500ms 是给 Vue/React SPA 渲染时间 —— 否则会拿
     * 「Please enable JavaScript」占位句误判成英文页（小飞机网盘就是这种）。
     * LangDetect 里也把这类占位文本整段排除，双保险。
     */
    private void maybeProbeEnglish(final WebView view, final String url) {
        if (view == null || !Prefs.autoTranslateHint(this) || !Prefs.autoProbe(this)) return;
        view.postDelayed(new Runnable() { public void run() {
            try {
                if (!hotHint || pageTranslated) return;
                if (curTab >= tabs.size() || tabs.get(curTab).bv == null
                        || tabs.get(curTab).bv.webView() != view) return;
                injectJs(view, LangDetect.probeJs());
            } catch (Throwable e) { CrashLog.appendStatic(e); }
        }}, 500);
    }

    /** 点胶囊：才真正注入翻译；再点还原。代码/名字/密码由两层过滤挡住 */
    private void onChipTranslate() {
        WebView w = currentWebView();
        if (w == null) { try { Util.toast(this, "当前页不支持网页翻译"); } catch (Throwable ignore) {} return; }
        if (!hotSticky) {
            manualTranslate(hotDir);
            try { translateChipText.setText(LocaleKit.t("hint.translated")); } catch (Throwable ignore) {}
        } else {
            manualRestore();
            try { translateChipText.setText(LocaleKit.t("hint.translate")); } catch (Throwable ignore) {}
        }
    }

    /** × 关掉：0.37 只收起胶囊、记住这个站点不再弹提示；
     *  **不撤译文、不关持续翻译** —— 用户要的是「一直翻译」，× 不该把它关掉。 */
    private void dismissTranslateChip() {
        try {
            String h = "";
            try {
                WebView w = currentWebView();
                if (w != null && w.getUrl() != null) h = Index.hostOfCompat(w.getUrl());
            } catch (Throwable ignore) {}
            if (h.length() == 0) h = Index.hostOfCompat(curUrl());
            if (h.length() > 0) hintOffHosts.add(h.toLowerCase(java.util.Locale.US));
            langHintUrl = "";
            translateChip.setVisibility(View.GONE);
            Util.toast(this, LocaleKit.t("hint.off"));
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /** 菜单快速开 / 关右上角提示 */
    private void toggleTranslateHint() {
        boolean on = !Prefs.autoTranslateHint(this);
        Prefs.setAutoTranslateHint(this, on);
        hotHint = on;
        if (!on) { try { translateChip.setVisibility(View.GONE); } catch (Throwable ignore) {} }
        try { Util.toast(this, on ? "英文页提示已开（代码/名字/密码不翻）" : "英文页提示已关，一个脚本都不注入"); }
        catch (Throwable ignore) {}
    }

    /* ==================== 0.29 网页翻译 ==================== */
    /* ==================== 0.35 手动翻译（不再有弹窗） ==================== */
    /**
     * 按版本需求调整（注释已中性化，不收录对话原文）
     * 所以：不自动探测、不弹右上角胶囊；设置 / 菜单里点一下，选方向，直接翻译当前页。
     */
    /* ==================== 0.106：对话框不再被大字体撑爆 ====================
       真因（截图）：旧对话框直接 setView(box)，没有 ScrollView；系统开了「超大字体」后
       Util.tv 的 sp 会被整体放大，几段长说明叠起来超过对话框可视高度，下面被直接裁掉
       —— 复选框只剩半行、按钮看不见，而且因为容器不可滚，往下滑也滑不动。
       这版：① 外层包 ScrollView；② 所有文字按 px（dp 换算）固定，不吃系统字体缩放；
       ③ 长说明收进「ⓘ 详细说明」独立可滚弹窗；④ 按钮缩到 38dp，底部「关闭」始终固定。 */
    private TextView dlgTv(String s, int sp, int color) {
        TextView v = Util.tv(this, s, sp, color);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, sp));
        return v;
    }
    private CheckBox dlgCheck(String label, boolean on) {
        CheckBox c = check(label, on);
        c.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        return c;
    }
    private Button dlgBtn(String s, View.OnClickListener l) {
        Button b = Util.ghost(this, s);
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        b.setMinHeight(0); b.setMinimumHeight(Util.dp(this, 38));
        b.setPadding(Util.dp(this, 8), Util.dp(this, 3), Util.dp(this, 8), Util.dp(this, 3));
        b.setOnClickListener(l);
        return b;
    }
    /** 可滚容器：这是「往下滑不了」的根治点 */
    private ScrollView dlgScroll(LinearLayout box) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(true);
        box.setPadding(Util.dp(this, 14), Util.dp(this, 8), Util.dp(this, 14), Util.dp(this, 14));
        sv.addView(box);
        return sv;
    }

    /** 0.110：把「到底有没有词库 / 脚本跑没跑 / 本页翻了多少」摊开给用户看 */
    private void translateSelfCheck() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(dlgTv("🔍 翻译自检", 15, Util.ACCENT));
        box.addView(dlgTv("词库（真实条数）", 12, Util.TEXT));
        box.addView(dlgTv(TranslateBridge.dictNote(), 11, Util.SUB));
        box.addView(dlgTv("页面回报", 12, Util.TEXT));
        box.addView(dlgTv(TranslateBridge.diagNote(), 11, Util.SUB));
        box.addView(dlgTv("脚本语法：32 种参数组合已逐份 node --check 通过（发版卡口）", 11, Util.SUB));
        box.addView(dlgTv(TranslateBridge.coverageNote(), 11, Util.SUB));
        box.addView(dlgTv("如实说：离线规则引擎不是神经机器翻译；整句表没收录的句子"
                + "保留原文并交后台补翻，不编造译文。", 10, Util.SUB));
        box.addView(dlgBtn("🔄 立即重翻本页", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    WebView w = currentWebView();
                    if (w == null) { Util.toast(MainActivity.this, "当前没有网页"); return; }
                    TranslateBridge.setConfig(Bilingual.EN2ZH, hotStrict,
                            Prefs.fullTranslate(MainActivity.this));
                    injectJs(w, WebTranslate.offJs());
                    boolean fm = GitHub.isFormPage(curUrl());
                    injectJs(w, WebTranslate.js(Prefs.translateMode(MainActivity.this),
                            GitHub.isGithub(curUrl()), false,
                            Prefs.fullTranslate(MainActivity.this), fm));
                    Util.toast(MainActivity.this, "已重新注入翻译");
                } catch (Throwable e) { Util.toast(MainActivity.this, "重翻失败"); }
            }
        }));
        new AlertDialog.Builder(this).setTitle("翻译自检").setView(dlgScroll(box))
            .setPositiveButton("关闭", null).show();
    }

    private void translatePageDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(dlgTv("翻译网页（当前页）", 15, Util.ACCENT));
        box.addView(dlgTv("当前：" + Bilingual.dirName(hotDir) + " · " + OpenTranslate.modeName(hotEngine),
                11, Util.TEXT));
        box.addView(dlgTv(TranslateBridge.dictNote(), 11, Util.SUB));
        box.addView(dlgTv(TranslateBridge.diagNote(), 11, Util.SUB));
        box.addView(dlgTv(TranslateBridge.sessionCoveredPct()
                + "% 本会话命中 · 自动翻译" + (hotAutoZh ? "已开" : "已关")
                + " · " + (hotSticky ? "持续翻译已开" : "持续翻译未开"), 11, Util.SUB));
        box.addView(dlgTv("本会话覆盖 " + TranslateBridge.coverageNote().split("\n")[0]
                + "（0/0 = 还没点下面的翻译按钮）", 11, Util.ACCENT));

        final CheckBox fullDlg = dlgCheck("全量翻译（什么都翻，默认开）", Prefs.fullTranslate(this));
        box.addView(fullDlg);
        final CheckBox autoDlg = dlgCheck("默认自动翻译成中文（打开网页就翻，默认开）",
                Prefs.autoTranslateZh(this));
        box.addView(autoDlg);
        autoDlg.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton v, boolean on) {
                hotAutoZh = on;
                Prefs.setAutoTranslateZh(MainActivity.this, on);
                try { Util.toast(MainActivity.this, on
                        ? "已开：打开网页自动翻成中文（本页点「英 → 中」立即翻）"
                        : "已关：回到点「翻译网页」才翻"); }
                catch (Throwable ignore) {}
            }
        });
        fullDlg.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton v, boolean on) {
                Prefs.setFullTranslate(MainActivity.this, on);
                TranslateBridge.setFull(on);
                try { Util.toast(MainActivity.this, on
                        ? "全量翻译已开 · 点下面「英 → 中」立即按全量重翻"
                        : "已切回常规翻译 · 点下面「英 → 中」重翻"); }
                catch (Throwable ignore) {}
            }
        });

        box.addView(dlgBtn("英 → 中（翻译当前页）", new View.OnClickListener() {
            public void onClick(View v) { manualTranslate(Bilingual.EN2ZH); }
        }), new LinearLayout.LayoutParams(-1, -2));
        box.addView(dlgBtn("中 → 英（翻译当前页，中文页也行）", new View.OnClickListener() {
            public void onClick(View v) { manualTranslate(Bilingual.ZH2EN); }
        }), new LinearLayout.LayoutParams(-1, -2));
        box.addView(dlgBtn("还原原文（撤销翻译）", new View.OnClickListener() {
            public void onClick(View v) { manualRestore(); }
        }), new LinearLayout.LayoutParams(-1, -2));
        box.addView(dlgBtn("翻译引擎 / 词库来源", new View.OnClickListener() {
            public void onClick(View v) { openTranslateDialog(); }
        }), new LinearLayout.LayoutParams(-1, -2));
        box.addView(dlgBtn("ⓘ 详细说明（可滚动）", new View.OnClickListener() {
            public void onClick(View v) { translateDetailDialog(); }
        }), new LinearLayout.LayoutParams(-1, -2));

        new AlertDialog.Builder(this).setTitle("翻译网页").setView(dlgScroll(box))
                .setPositiveButton("关闭", null).show();
    }

    /** 长说明单独一页，同样可滚 + px 字号，主对话框不再被撑爆 */
    private void translateDetailDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(dlgTv("翻译说明 / 数据来源", 15, Util.ACCENT));
        box.addView(dlgTv(OpenTranslate.note(), 11, Util.SUB));
        box.addView(dlgTv("UI 短句表 " + Bilingual.uiSize() + " 条 / 中文词表 " + Bilingual.zhWordSize()
                + " 条 / " + UiCoverage.note(), 11, Util.SUB));
        box.addView(dlgTv(FullCoverage.note(), 11, Util.SUB));
        box.addView(dlgTv(TranslateBridge.coverageNote(), 11, Util.ACCENT));
        box.addView(dlgTv(Ecdict.note(), 11, Util.SUB));
        box.addView(dlgTv(WebCorpus.note(), 11, Util.SUB));
        box.addView(dlgTv(
                (hotSticky ? "✓ 持续翻译已开：换页 / 后退 / SPA 切页都自动保持译文"
                           : "持续翻译未开：只翻当前这一次")
              + "\n0.37 修的是换页时译文消失；点一次翻译会一直保持，直到主动还原原文。", 11, Util.TEXT));
        box.addView(dlgTv("代码、@名字、令牌密钥、文件名一律不翻。", 11, Util.SUB));
        box.addView(dlgTv(
                "0.41 默认直接替换原文，不再留灰色双语条；设置里可切回双语。"
              + "按站点类型挑技术义项（GitHub 是代码站），词典多义项 / 词性标注 / 中文页一律不翻；"
              + "宁可保留原文也不插垃圾译文。点「还原原文」可撤掉。", 11, Util.SUB));
        box.addView(dlgTv("0.106：本页所有文字按 dp 固定，不随系统「超大字体」放大；"
                + "外层是可滚容器，下面不会再被裁掉。", 11, Util.SUB));
        new AlertDialog.Builder(this).setTitle("翻译说明").setView(dlgScroll(box))
                .setPositiveButton("关闭", null).show();
    }

    private void manualTranslate(int dir) {
        WebView w = currentWebView();
        if (w == null) { try { Util.toast(this, "当前页不支持网页翻译"); } catch (Throwable ignore) {} return; }
        hotDir = dir;
        Prefs.setTranslateDir(this, Bilingual.dirKey(dir));
        // 0.109：用户主动选中→英就是明确不要「默认翻成中文」，关掉自动，
        // 否则下一页 autoZhNow 又把它拉回 EN2ZH，两个方向互相打架。
        if (dir != Bilingual.EN2ZH && hotAutoZh) {
            hotAutoZh = false; Prefs.setAutoTranslateZh(this, false);
        }
        hotSticky = true;                        // 0.37：一直翻译，直到主动点「还原原文」
        Prefs.setTranslateSticky(this, true);
        TranslateBridge.setConfig(dir, hotStrict, Prefs.fullTranslate(MainActivity.this));
        // 先撤掉上一次译文，再按新方向重注入，避免中英译文叠在一起
        try { injectJs(w, WebTranslate.offJs()); } catch (Throwable ignore) {}
        injectJs(w, WebTranslate.js(Prefs.translateMode(this), GitHub.isGithub(curUrl()),
                GitHub.isFormPage(curUrl()) || Interactive.isInteractive(curUrl()), Prefs.fullTranslate(MainActivity.this)));
        pageTranslated = true;
        try { Util.toast(this, "已翻译 · " + Bilingual.dirName(dir) + " · " + EngineHub.total()
                    + " 个内置公共引擎 + " + Ecdict.size() + " 条离线词 · 全量翻译（"
                    + (Prefs.fullTranslate(MainActivity.this) ? "开" : "关") + "）"); }
        catch (Throwable ignore) {}
    }

    private void manualRestore() {
        restoreOriginal();
        pageTranslated = false;
        try { Util.toast(this, "已还原原文 · 持续翻译已关"); } catch (Throwable ignore) {}
    }

    /**
     * 「翻译引擎去 GitHub 找」：三态 + 自己拉 GitHub raw 词库 / 打开源服务端点。
     * 如实写没有 GitHub 代码搜索、不预填假仓库。
     */
    private void openTranslateDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 14); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "翻译引擎 · 内置公共引擎池 / 开源源", 16, Util.ACCENT));
        box.addView(Util.tv(this, EngineHub.guide(), 11, Util.SUB));
        TextView engStat = Util.tv(this, EngineHub.status(), 10, Util.SUB);
        engStat.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 6));
        box.addView(engStat);
        final CheckBox publicChk = check("使用全网搜到并内置的公共翻译引擎（默认开；关掉=零联网）",
                Prefs.publicEngines(this));
        box.addView(publicChk);
        Button retest = Util.ghost(this, "立即重测所有公共引擎（后台跑，不阻塞翻译）");
        retest.setTextSize(12);
        retest.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            EngineHub.force();
            try { Util.toast(MainActivity.this, "已触发后台重测，稍后再进来看结果"); }
            catch (Throwable ignore) {}
        }});
        box.addView(retest, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this,
            TranslateBridge.coverageNote() + "\n"
          + UiCoverage.note() + "\n\n"
          + AsyncTranslate.describe() + "\n"
          + DomainTerms.note() + "\n" + TranslateQuality.note() + "\n\n"
          + "本页覆盖：" + TranslateBridge.total() + " 条中 "
                    + (TranslateBridge.total() - TranslateBridge.uncovered()) + " 条有译文 / "
                    + TranslateBridge.uncovered() + " 条未覆盖 · " + TranslateBridge.note(), 10, Util.SUB));
        box.addView(Util.tv(this, OpenTranslate.guide(), 10, Util.SUB));

        final RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.VERTICAL);
        String[] labels = {
            "内置公共引擎池 + 离线双向（默认，引擎不可达自动回退）",
            "GitHub 开源翻译服务（自填端点）",
            "GitHub raw 开源词库（自填 TXT）"
        };
        int[] modes = { OpenTranslate.BUILTIN, OpenTranslate.ENDPOINT, OpenTranslate.LEXICON };
        for (int i = 0; i < labels.length; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(labels[i]); r.setId(9500 + modes[i]); r.setTextSize(12);
            g.addView(r);
        }
        g.check(9500 + hotEngine);
        box.addView(g);

        box.addView(Util.tv(this, "开源服务端点（模板 {q} {from} {to} {ctx}）", 12, Util.SUB));
        final EditText ep = Util.edit(this, OpenTranslate.DEFAULT_ENDPOINT);
        ep.setText(Prefs.openTranslateEndpoint(this));
        box.addView(ep, new LinearLayout.LayoutParams(-1, -2));

        box.addView(Util.tv(this, "GitHub raw 词库 TXT 地址（每行 中文=English）", 12, Util.SUB));
        final EditText lx = Util.edit(this, OpenTranslate.DEFAULT_LEXICON);
        lx.setText(Prefs.openTranslateLexicon(this));
        box.addView(lx, new LinearLayout.LayoutParams(-1, -2));

        Button pull = Util.ghost(this, "从 GitHub raw 拉取词库并导入（后台，失败如实提示）");
        pull.setTextSize(12);
        final TextView stat = Util.tv(this, "当前已导入开源词 " + Bilingual.userSize() + " 条", 11, Util.SUB);
        pull.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final String url = lx.getText().toString().trim();
            if (!url.startsWith("https://")) {
                try { Util.toast(MainActivity.this, "请填完整的 https:// raw 地址"); } catch (Throwable ignore) {}
                return;
            }
            new Thread(new Runnable() { public void run() {
                int n = 0; String txt = "";
                try {
                    txt = Net.getText(url);
                    if (txt != null && txt.length() >= 8) {
                        Bilingual.clearUser(); n = Bilingual.importTxt(txt);
                    }
                } catch (Throwable ignore) {}
                final int cnt = n; final String cache = txt;
                ui(new Runnable() { public void run() {
                    if (cnt > 0) {
                        Prefs.setOpenTranslateLexiconCache(MainActivity.this, cache);
                        try { stat.setText("已导入开源词 " + Bilingual.userSize() + " 条（重启仍生效）"); }
                        catch (Throwable ignore) {}
                    }
                    try { Util.toast(MainActivity.this, cnt > 0
                            ? "已从 GitHub raw 导入 " + cnt + " 条词"
                            : "没拉到词库（地址或网络不通），已回退内置引擎"); }
                    catch (Throwable ignore) {}
                }});
            }}, "wwj-gh-lexicon").start();
        }});
        box.addView(pull, new LinearLayout.LayoutParams(-1, -2));
        box.addView(stat);
        box.addView(Util.tv(this,
            "如实说：App 不会替作者去 GitHub 搜代码，也没内置某个具体仓库；"
          + "填了作者找到的端点 / raw 地址才生效，失败一律回退内置并标注。", 10, Util.WARN));

        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("翻译引擎").setView(sv)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    int m = OpenTranslate.BUILTIN;
                    for (int x : new int[] { OpenTranslate.BUILTIN, OpenTranslate.ENDPOINT, OpenTranslate.LEXICON })
                        if (g.getCheckedRadioButtonId() == 9500 + x) m = x;
                    String e = ep.getText().toString().trim();
                    String l = lx.getText().toString().trim();
                    Prefs.setOpenTranslateMode(MainActivity.this, OpenTranslate.modeKey(m));
                    Prefs.setOpenTranslateEndpoint(MainActivity.this, e);
                    Prefs.setOpenTranslateLexicon(MainActivity.this, l);
                    hotPublicEngines = publicChk.isChecked();
                    Prefs.setPublicEngines(MainActivity.this, hotPublicEngines);
                    EngineHub.setEnabled(hotPublicEngines);
                    hotEngine = m;
                    OpenTranslate.configure(m, e, l);
                    try { Util.toast(MainActivity.this, "已保存 · " + OpenTranslate.modeName(m)); }
                    catch (Throwable ignore) {}
                }
            })
            .setNegativeButton("取消", null).show();
    }

    private void toggleWebTranslate() {
        boolean on = !Prefs.webTranslate(this);
        Prefs.setWebTranslate(this, on);
        hotWebTranslate = on;
        // 0.107：菜单这颗开关就是「网页翻译」总闸，与默认自动翻译同步，
        // 免得关了它下一页又被自动翻回来（用户会以为开关失灵）。
        hotAutoZh = on;
        Prefs.setAutoTranslateZh(this, on);
        // 0.138 真因修复：旧版关总闸**没清 translateSticky**，onPageFinished 里
        // `!autoZhNow && hotSticky` 分支每页重新注入 → 用户「一直点关闭却还翻」。
        // 现在关一次把三个开关 + 内存标记一起清，并撤掉已注入的译文。
        hotSticky = on;
        Prefs.setTranslateSticky(this, on);
        pageTranslated = on;
        TranslateGate.master = on;
        if (!on) {
            try { restoreOriginal(); } catch (Throwable ignore) {}
            Util.toast(this, "网页翻译已关 · 全部页面保留原文（白名单也生效）");
            return;
        }
        if (on) {
            TranslateBridge.setConfig(hotDir, hotStrict, Prefs.fullTranslate(MainActivity.this));
            try {
                if (curTab < tabs.size() && tabs.get(curTab).bv != null
                        && tabs.get(curTab).bv.webView() != null) {
                    WebView v = tabs.get(curTab).bv.webView();
                    boolean fm = GitHub.isFormPage(curUrl());
            injectJs(v, WebTranslate.js(Prefs.translateMode(this),
                            GitHub.isGithub(curUrl()), fm,
                            Prefs.fullTranslate(MainActivity.this), fm));
                }
            } catch (Throwable e) { CrashLog.appendStatic(e); }
            pageTranslated = true;
            hotSticky = true;
            Prefs.setTranslateSticky(this, true);   // 0.37：开 = 一直翻译
            Util.toast(this, "网页翻译已开 · 持续翻译 · " + Bilingual.dirName(hotDir)
                    + " · 全量翻译" + (Prefs.fullTranslate(this) ? "（什么都翻）" : "（常规）"));
        } else {
            restoreOriginal();
            Util.toast(this, "网页翻译已关");
        }
    }

    private void restoreOriginal() {
        // 0.37：还原 = 关掉持续翻译意愿，写进 Prefs，之后换页也不再自动翻
        hotSticky = false;
        // 0.107：只抑制当前这一页，别让自动翻译立刻把刚还原的原文又翻回去；
        // 换页 / 刷新在 onPageStarted 清掉，默认自动翻译仍在。
        try { suppressAutoUrl = curUrl(); } catch (Throwable ignore) { suppressAutoUrl = ""; }
        try { Prefs.setTranslateSticky(this, false); } catch (Throwable ignore) {}
        // 0.138：显示原文 = 明确不想再自动翻，顺手关掉默认自动，换页不再被拉回
        try { Prefs.setAutoTranslateZh(this, false); hotAutoZh = false; } catch (Throwable ignore) {}
        try {
            for (int i = 0; i < tabs.size(); i++) {
                Tab tb = tabs.get(i);
                if (tb != null && tb.bv != null && tb.bv.webView() != null)
                    injectJs(tb.bv.webView(), WebTranslate.offJs());
            }
        } catch (Throwable ignore) {}
        pageTranslated = false;
    }

    private void translateSettingsDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Util.dp(this, 14);
        box.setPadding(pad, pad, pad, pad);

        box.addView(Util.tv(this, "网页翻译 · 双向 / 上下文 / 词库", 15, Util.ACCENT));
        box.addView(Util.tv(this,
            "0.35：双向 UI 短句表 " + Bilingual.uiSize() + " 条整句优先命中，登录页 / 表单 / 按钮"
          + "不再「有的没翻译」；中文词表 " + Bilingual.zhWordSize() + " 条支持中 → 英。"
          + "\n0.107 起打开网页默认自动翻成中文（英→中），不弹语言探测胶囊；"
          + "点「还原原文」只抑制当前页，换页恢复默认。", 11, Util.SUB));
        Button tp2 = Util.ghost(this, "翻译当前页（英 → 中 / 中 → 英 / 还原）");
        tp2.setTextSize(12);
        tp2.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            translatePageDialog();
        }});
        box.addView(tp2, new LinearLayout.LayoutParams(-1, -2));
        Button selfChk = Util.ghost(this, "🔍 翻译自检（词库条数 / 本页翻了多少 / 立即重翻）");
        selfChk.setTextSize(12);
        selfChk.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            translateSelfCheck();
        }});
        box.addView(selfChk, new LinearLayout.LayoutParams(-1, -2));
        Button eng2 = Util.ghost(this, "翻译引擎 / 去 GitHub 找开源源");
        eng2.setTextSize(12);
        eng2.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            openTranslateDialog();
        }});
        box.addView(eng2, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this,
            "内置 " + Lexicon.size() + "+ 条词条（含 GitHub 术语 " + Lexicon.GIT.size()
          + " 条、整块短语 " + Lexicon.PHRASES.size() + " 条、用户词 " + Lexicon.userSize() + " 条）。"
          + "\n整句模板 + 短语整块 + 按域名/路径选义，代码、命令、URL、标识符一律不翻。"
          + "\n如实说：离线规则引擎不是神经机器翻译，也不是大模型；要做到按上下文真正智能，"
          + "在下面填作者自己的整句服务（{q} 整段原文、{to}、{ctx} 网页上下文）。", 11, Util.SUB));

        final CheckBox wt = check("开启网页翻译（AI / 画布重站不注入）", Prefs.webTranslate(this));
        box.addView(wt);
        final CheckBox autoZh = check("默认自动翻译成中文（打开网页就翻，默认开）",
                Prefs.autoTranslateZh(this));
        box.addView(autoZh);
        // 0.97：全量翻译开关，默认开；关掉回到「短标签 / 代码块 / 输入框不翻」的常规模式
        final CheckBox fullBox = check("全量翻译（所有文本 + 标题/提示/按钮属性都翻，默认开）",
                Prefs.fullTranslate(this));
        box.addView(fullBox);
        // 0.109：ROM 安全键盘由 EditorInfo 决定，DOM 改 type 压不住；这里给用户一个明确开关
        final CheckBox plainIme = check("⌨️ 密码框强制用默认输入法（关掉 ROM 安全键盘，默认开）",
                Prefs.forcePlainIme(this));
        box.addView(plainIme);
        box.addView(Util.tv(this, "小米等 ROM 的「安全键盘」是系统输入法按 EditorInfo 弹的；"
                + "开启后在 WebView 建立输入连接时把密码变体改成普通文本，"
                + "页面里仍用圆点遮蔽，密码不读、不存、不上传。", 10, Util.SUB));
        box.addView(Util.tv(this, FullCoverage.note(), 10, Util.SUB));
        final RadioGroup mode = new RadioGroup(this);
        mode.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton bi = new RadioButton(this); bi.setText("双语（推荐）"); bi.setId(9101);
        RadioButton rp = new RadioButton(this); rp.setText("直接替换"); rp.setId(9102);
        mode.addView(bi); mode.addView(rp);
        mode.check("replace".equals(Prefs.translateMode(this)) ? 9102 : 9101);
        box.addView(mode);

        box.addView(Util.tv(this, "整句翻译服务模板（留空 = 内置离线引擎；填了才走服务）", 12, Util.SUB));
        final EditText ep2 = Util.edit(this, "https://your.api/t?q={q}&to={to}&ctx={ctx}");
        ep2.setText(Prefs.translateEndpoint(this));
        box.addView(ep2, new LinearLayout.LayoutParams(-1, -2));

        box.addView(Util.tv(this, "导入词库（每行 en=zh，可粘贴；导入项优先级最高）", 12, Util.SUB));
        final EditText dict = new EditText(this);
        dict.setHint("pull request=合并请求\nmyterm=作者的术语");
        dict.setTextSize(12); dict.setTextColor(Util.TEXT); dict.setMinLines(3);
        dict.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 8)));
        box.addView(dict, new LinearLayout.LayoutParams(-1, -2));
        Button imp = Util.ghost(this, "导入粘贴的词条");
        final TextView stat = Util.tv(this, "当前用户词条 " + Lexicon.userSize() + " 条", 11, Util.SUB);
        imp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            int n = Lexicon.importTxt(dict.getText().toString());
            if (n > 0) {
                String all = Prefs.userDict(MainActivity.this);
                Prefs.setUserDict(MainActivity.this,
                        (all.length() > 0 ? all + "\n" : "") + dict.getText().toString().trim());
            }
            stat.setText("当前用户词条 " + Lexicon.userSize() + " 条");
            Util.toast(MainActivity.this, n > 0 ? "已导入 " + n + " 条" : "没解析到词条（格式：en=zh）");
        }});
        box.addView(imp); box.addView(stat);
        Button impFile = Util.ghost(this, "从 TXT 文件导入词库");
        impFile.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(i, "选择 en=zh 词库 TXT"), 7729);
            } catch (Throwable e) { Util.toast(MainActivity.this, "打不开文件选择器"); }
        }});
        box.addView(impFile);
        Button clr = Util.ghost(this, "清空用户词库");
        clr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Lexicon.clearUser(); Prefs.setUserDict(MainActivity.this, "");
            stat.setText("当前用户词条 0 条"); Util.toast(MainActivity.this, "已清空");
        }});
        box.addView(clr);

        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("翻译设置").setView(sv)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    Prefs.setWebTranslate(MainActivity.this, wt.isChecked());
                    Prefs.setAutoTranslateZh(MainActivity.this, autoZh.isChecked());
                    hotAutoZh = autoZh.isChecked();
                    Prefs.setFullTranslate(MainActivity.this, fullBox.isChecked());
                    TranslateBridge.setFull(fullBox.isChecked());
                    Prefs.setForcePlainIme(MainActivity.this, plainIme.isChecked());
                    hotWebTranslate = wt.isChecked();
                    Prefs.setTranslateMode(MainActivity.this,
                            mode.getCheckedRadioButtonId() == 9102 ? "replace" : "bilingual");
                    Prefs.setTranslateEndpoint(MainActivity.this, ep2.getText().toString().trim());
                    if (!hotWebTranslate && !hotAutoZh) restoreOriginal();
                    else if (curTab < tabs.size() && tabs.get(curTab).bv != null
                            && tabs.get(curTab).bv.webView() != null) {
                        boolean fm = GitHub.isFormPage(curUrl());
                        injectJs(tabs.get(curTab).bv.webView(),
                                WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                        GitHub.isGithub(curUrl()), fm,
                                        Prefs.fullTranslate(MainActivity.this), fm));
                    }
                    Util.toast(MainActivity.this, "翻译设置已保存");
                }
            }).setNegativeButton("取消", null).show();
    }

    /**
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
              + "本标签里作者主动点链接跳别的站仍放行。\n"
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

    // 编译 SDK 较旧，不写 @Override / 不调 super；真机上签名一致由系统回调。
    public void onRequestPermissionsResult(int req, String[] perms, int[] grants) {
        NoticePerm.onResult(this, req, grants);
    }

    /** 0.109：导出前先问「要不要顺带带上各网站登录」。默认开，但红字写清风险 */
    private void backupExportDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(dlgTv("📤 导出数据 · 设置 + 登录", 15, Util.ACCENT));
        box.addView(dlgTv("本机 " + Backup.localCount(this) + " 份设置 · "
                + Backup.localLoginCount(this) + " 条站点登录会话可导出。", 12, Util.TEXT));
        box.addView(dlgTv("📄 导出成普通 UTF-8 文本（.txt），不是自造格式："
                + "文件管理器能直接打开、能预览、能转发；导入只认文件内容，不看后缀。", 11, Util.SUB));
        final CheckBox withLogin = dlgCheck("🔑 顺带导出各网站登录（Cookie 会话）",
                Prefs.backupWithLogin(this));
        box.addView(withLogin);
        box.addView(dlgTv("⚠ " + Backup.loginWarning(), 11, 0xFFC62828));
        box.addView(dlgTv(Backup.excludedNote(), 11, Util.SUB));
        new AlertDialog.Builder(this).setTitle("导出数据").setView(dlgScroll(box))
            .setPositiveButton("选保存位置", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    pendingBackupWithLogin = withLogin.isChecked();
                    try { Prefs.setBackupWithLogin(MainActivity.this, pendingBackupWithLogin); }
                    catch (Throwable ignore) {}
                    try {
                        Intent i = new Intent("android.intent.action.CREATE_DOCUMENT");
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        // 0.109：不再用自造的 .wwjbackup 后缀。备份体本来就是 UTF-8 纯文本，
                        // 直接叫 .txt —— 文件管理器 / 编辑器能打开、能预览、能转发。
                        // 导入按头部 WWJBACKUP/ 识别内容，不看后缀，旧 .wwjbackup 照样能导。
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_TITLE,
                                "万维局浏览器_备份_" + backupStamp()
                                + (pendingBackupWithLogin ? "_含登录" : "") + ".txt");
                        startActivityForResult(i, REQ_BACKUP_EXPORT);
                    } catch (Throwable e) { Util.toast(MainActivity.this, "打不开保存位置：" + e); }
                }
            }).setNegativeButton("取消", null).show();
    }

    /** 0.109：备份里含登录会话时二次确认，可只还原设置 */
    private void backupImportConfirm(byte[] b, int n) {
        String hosts = Backup.loginHosts(b);
        if (hosts.length() > 180) hosts = hosts.substring(0, 180) + "…";
        String msg = "这份备份含 " + n + " 条登录会话，涉及站点：\n" + hosts
                + "\n\n" + Backup.loginWarning()
                + "\n\n整份还原 = 设置 + 登录一起回写；只还原设置 = 登录段跳过，备份文件本身不改动。";
        new AlertDialog.Builder(this).setTitle("备份含登录数据").setMessage(msg)
            .setPositiveButton("整份还原（含登录）", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { finishImport(pendingImportBytes, true); }
            })
            .setNeutralButton("只还原设置", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { finishImport(pendingImportBytes, false); }
            })
            .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { pendingImportBytes = null; }
            }).show();
    }

    private void finishImport(byte[] b, boolean withLogin) {
        if (b == null) { Util.toast(this, "备份内容没读到，重新选一次"); return; }
        try {
            String report = Backup.importBytes(this, b, withLogin);
            pendingImportBytes = null;
            DownloadNotice.message(this, "数据已还原", report);
            new AlertDialog.Builder(this).setTitle("导入完成").setMessage(report)
                .setPositiveButton("好", null).show();
        } catch (Throwable e) {
            Util.toast(this, "导入失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    private static String backupStamp() {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Shanghai"));
        return f.format(new java.util.Date());
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        // 0.145：把系统选择器结果交还 WebView。取消 / 失败也必须 onReceiveValue(null)，
        // 否则 WebView 里的 file input 会一直卡在「等待文件」，之后再也点不动。
        if (req == REQ_WEB_FILE_NATIVE) {
            android.net.Uri[] out = null;
            try {
                if (res == RESULT_OK && data != null) {
                    android.content.ClipData cd = data.getClipData();
                    if (cd != null && cd.getItemCount() > 0) {
                        int n = cd.getItemCount(); out = new android.net.Uri[n];
                        for (int i = 0; i < n; i++) out[i] = cd.getItemAt(i).getUri();
                    } else if (data.getData() != null) {
                        out = new android.net.Uri[]{ data.getData() };
                    }
                }
            } catch (Throwable e) { out = null; }
            if (webFileCb != null) {
                try { webFileCb.onReceiveValue(out); }
                catch (Throwable e) { try { webFileCb.onReceiveValue(null); } catch (Throwable ignore) {} }
                webFileCb = null;
            }
            return;
        }
        // 0.120：扫码页回传的是 extra，不是 content:// —— 必须放在下面那行 return 之前
        if (req == REQ_QR_SCAN && res == RESULT_OK && data != null) {
            String u = data.getStringExtra(QrScanActivity.EXTRA_URL);
            if (u != null && u.length() > 0) { openUrl(u); Util.toast(this, "扫码 → 打开网页"); }
            return;
        }
        // 0.121：菜单「打开文件」选完直接进编辑（以前要先进 FileActivity 列表再点卡片）
        if (req == REQ_OPEN_EDIT && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                java.io.File f = Store.copyFrom(this, data.getData(), "open_" + System.currentTimeMillis());
                openInEditor(f.getAbsolutePath());
                Util.toast(this, "已打开文件，可直接编辑保存：" + f.getName());
            } catch (Throwable e) { Util.toast(this, "打开失败：" + e.getMessage()); }
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == REQ_BACKUP_EXPORT) {
            try {
                int n = Backup.exportTo(this, data.getData(), pendingBackupWithLogin);
                int lc = pendingBackupWithLogin ? Backup.localLoginCount(this) : 0;
                String msg = "已导出 " + n + " 份设置"
                        + (pendingBackupWithLogin ? " + " + lc + " 条各网站登录会话" : "（未含登录）")
                        + " 到作者选的位置。\n" + Backup.excludedNote();
                Util.toast(this, "已导出 " + n + " 份设置" + (lc > 0 ? " + " + lc + " 条登录" : ""));
                DownloadNotice.message(this, "数据已导出", msg);
            } catch (Throwable e) {
                Util.toast(this, "导出失败：" + e.getMessage());
            }
            return;
        }
        if (req == REQ_BACKUP_IMPORT) {
            try {
                byte[] b = Backup.readBackupBytes(this, data.getData());
                int lc = Backup.loginCountOf(b);
                if (lc > 0) {
                    pendingImportBytes = b;
                    backupImportConfirm(b, lc);
                } else {
                    finishImport(b, true);
                }
            } catch (Throwable e) {
                Util.toast(this, "导入失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            }
            return;
        }
        if (req == REQ_API_FILE) {
            byte[] bs = readPicked(data.getData());
            if (bs == null) { Util.toast(this, "文件读取失败或超过 2 MiB"); return; }
            deliverPicked(2, data.getData(), bs, fileNameOf(data.getData()));
            return;
        }
        if (req == REQ_FILE_PREVIEW) {
            showFilePreview(data.getData(), fileNameOf(data.getData()), previewTarget);
            return;
        }
        if (req == REQ_WEB_FILE || req == REQ_GH_FILE) {
            long lim = req == REQ_WEB_FILE ? GitHubUpload.WEB_MAX_BYTES : 2L * 1024 * 1024;
            byte[] bs = readPickedLarge(data.getData(), lim);
            if (bs == null) {
                Util.toast(this, "文件读取失败或超过 " + (lim / 1048576) + " MiB（网页端单文件上限）");
                return;
            }
            deliverPicked(req == REQ_GH_FILE ? 1 : 0, data.getData(), bs,
                    fileNameOf(data.getData()));
            return;
        }
        if (req != 7729) return;
        java.io.InputStream in = null;
        try {
            in = getContentResolver().openInputStream(data.getData());
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String txt = Util.decode(bo.toByteArray());
            int k = Lexicon.importTxt(txt);
            if (k > 0) {
                String all = Prefs.userDict(this);
                Prefs.setUserDict(this, (all.length() > 0 ? all + "\n" : "") + txt);
                Util.toast(this, "已从文件导入 " + k + " 条词条");
            } else Util.toast(this, "文件里没解析到 en=zh 词条");
        } catch (Throwable e) {
            Util.toast(this, "词库读取失败");
        } finally { try { if (in != null) in.close(); } catch (Throwable ignore) {} }
    }

    /* ============ 0.56：网页音频 → 底部导入条 → 音乐仓库 ============ */
    /** IO 线程调用：去重后只 post 一次，绝不在回调里建 View */
    private void offerAudio(final String url, final String page) {
        if (url == null || url.length() == 0 || !url.startsWith("http")) return;
        if (!audioOffered.add(url)) return;
        if (audioOffered.size() > 200) {
            synchronized (audioOffered) { audioOffered.clear(); audioOffered.add(url); }
        }
        runOnUiThread(new Runnable() {
            public void run() { showAudioPrompt(url, page); }
        });
    }

    private void hideAudioPrompt() {
        try {
            if (audioPromptBar != null && audioPromptBar.getParent() != null)
                ((LinearLayout) audioPromptBar.getParent()).removeView(audioPromptBar);
        } catch (Throwable ignore) {}
        audioPromptBar = null;
        audioPromptUrl = "";
    }

    /** 底部弹「发现音频 xxx.mp3 → 导入到〔仓库 ▾〕」，仓库可现选 */
    private void showAudioPrompt(final String url, final String page) {
        hideAudioPrompt();
        audioPromptUrl = url;
        final MusicRepo db = MusicFiles.load(this);
        final String[] names = new String[Math.max(1, db.repos.size())];
        final long[] ids = new long[Math.max(1, db.repos.size())];
        if (db.repos.isEmpty()) { names[0] = "（先建一个仓库）"; ids[0] = -1; }
        else for (int i = 0; i < db.repos.size(); i++) {
            names[i] = db.repos.get(i).name; ids[i] = db.repos.get(i).id;
        }

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xFF1B2433);
        int p = Util.dp(this, 8);
        bar.setPadding(p, p, p, p);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Util.tv(this, "🎵 发现音频 " + MusicFiles.titleFromUrl(url), 12, 0xFFFFFFFF);
        t.setSingleLine(true);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));

        final android.widget.Spinner sp = new android.widget.Spinner(this);
        sp.setAdapter(new android.widget.ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, names));
        try { sp.setSelection(0); } catch (Throwable ignore) {}
        bar.addView(sp, new LinearLayout.LayoutParams(Util.dp(this, 110), -2));

        bar.addView(promptBtn("导入", new View.OnClickListener() {
            public void onClick(View v) {
                int pos = sp.getSelectedItemPosition();
                if (pos < 0 || pos >= ids.length || ids[pos] < 0) {
                    Util.toast(MainActivity.this, "先去音乐仓库建一个仓库");
                    MusicActivity.open(MainActivity.this, curUrl());
                    hideAudioPrompt();
                    return;
                }
                final long repoId = ids[pos];
                hideAudioPrompt();
                Util.toast(MainActivity.this, "正在带 Referer / Cookie 取回音频…");
                MusicImport.asyncImport(getApplicationContext(), url, page, repoId,
                    new MusicImport.Callback() {
                        public void done(final boolean ok, final String msg) {
                            runOnUiThread(new Runnable() {
                                public void run() { Util.toast(MainActivity.this, msg); }
                            });
                        }
                    });
            }
        }));
        bar.addView(promptBtn("忽略", new View.OnClickListener() {
            public void onClick(View v) { hideAudioPrompt(); }
        }));

        int at = -1;
        try { at = rootView.indexOfChild(bottomBar); } catch (Throwable ignore) {}
        if (at >= 0) rootView.addView(bar, at, new LinearLayout.LayoutParams(-1, -2));
        else rootView.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        audioPromptBar = bar;
    }

    private Button promptBtn(String s, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(11);
        b.setTextColor(0xFFFFFFFF); b.setBackgroundColor(0x00000000);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(Util.dp(this, 34));
        b.setPadding(Util.dp(this, 8), 0, Util.dp(this, 8), 0);
        b.setOnClickListener(c);
        return b;
    }

    /* ==================== 0.51 ⑮：嗅探本页媒体（视频 / 音频） ==================== */
    /** 点菜单时先重新扫一次，800ms 后弹列表；JS 回传是异步的，不立刻读旧缓存 */
    private void mediaSniffDialog() {
        try {
            WebView wv = curWebView();
            if (wv != null) injectJs(wv, MediaSniff.scanJs());
        } catch (Throwable ignore) {}
        ui(new Runnable() { public void run() {
            webBox.postDelayed(new Runnable() { public void run() { showMediaList(); } }, 800L);
        }});
        Util.toast(this, "正在重新嗅探本页的媒体地址…");
    }

    private void showMediaList() {
        final String u = curUrl();
        final List<MediaSniff.Hit> all = MediaSniff.get(u);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "本页媒体 · " + all.size() + " 个", 17, Util.TEXT));
        box.addView(Util.tv(this, MediaSniff.describe(u), 12, Util.SUB));
        box.addView(Util.tv(this, "只记录当前页真实出现 / 真实发出的地址，不猜、不破解、不自动下载。", 11, Util.SUB));
        // 0.58：B 站这类分片站要给机制说明，不能只甩一句「没抓到」
        TextView site = Util.tv(this, MediaDiag.siteNote(u), 11, Util.ACCENT);
        site.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 6));
        box.addView(site);
        if (all.isEmpty()) {
            box.addView(Util.tv(this, MediaDiag.whyEmpty(u), 13, Util.TEXT));
        }
        for (int i = 0; i < all.size(); i++) {
            final MediaSniff.Hit h = all.get(i);
            String extra = h.direct
                    ? (MediaDiag.signed(h.url) ? " · 时效签名直链，过期会 403" : " · 由 App 自研引擎下载")
                    : " · " + h.reason;
            String title = "[" + MediaSniff.label(h.kind) + "] " + h.name
                         + "\n来源：" + h.source + extra;
            Button b = Util.ghost(this, title);
            b.setTextSize(12);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { mediaHitDialog(h, u); }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView note = Util.tv(this, MediaSniff.note() + "\n" + MediaDiag.honestNote(), 10, Util.SUB);
        note.setPadding(0, Util.dp(this, 10), 0, 0);
        box.addView(note);
        Button again = Util.ghost(this, "🔄 重新嗅探（点了播放之后用）");
        again.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { mediaSniffDialog(); }});
        box.addView(again, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("🎬 嗅探本页媒体").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    private void mediaHitDialog(final MediaSniff.Hit h, final String page) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, MediaSniff.label(h.kind) + " · " + h.name, 16, Util.TEXT));
        TextView addr = Util.tv(this, h.url, 11, Util.SUB);
        addr.setTextIsSelectable(true);
        box.addView(addr);
        box.addView(Util.tv(this, h.direct
                ? "由 App 自研引擎下载（带 UA / Referer / Cookie）。若站点校验登录，仍可能返回 403。"
                : "不能直接下载：" + h.reason, 12, h.direct ? Util.SUB : Util.ERR));
        if (h.direct) {
            Button dl = Util.btn(this, "⬇️ 下载到手机 Download");
            dl.setTextSize(14);
            dl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Dl.start(MainActivity.this, h.url, MediaSaver.fileName(
                        new MediaSaver.M(h.url, h.kind == MediaSniff.AUDIO ? MediaSaver.AUDIO
                                : h.kind == MediaSniff.IMAGE ? MediaSaver.IMAGE : MediaSaver.VIDEO)));
                OpLog.add("下载媒体 " + h.name);
                Util.toast(MainActivity.this, "已用 App 自研引擎下载，App 内有进度");
            }});
            box.addView(dl, new LinearLayout.LayoutParams(-1, -2));
            Button ref = Util.ghost(this, "⬇️ 带当前页 Referer / Cookie 下载（更易过校验）");
            ref.setTextSize(13);
            ref.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Dl.start(MainActivity.this, h.url, MediaSaver.fileName(
                        new MediaSaver.M(h.url, h.kind == MediaSniff.AUDIO ? MediaSaver.AUDIO
                                : h.kind == MediaSniff.IMAGE ? MediaSaver.IMAGE : MediaSaver.VIDEO)), page);
                OpLog.add("带 Referer 下载媒体 " + h.name);
                Util.toast(MainActivity.this, "已带当前页来源信息，用 App 自研引擎下载");
            }});
            box.addView(ref, new LinearLayout.LayoutParams(-1, -2));
        }
        Button cp = Util.ghost(this, "复制地址（自己用别的工具打开）");
        cp.setTextSize(13);
        cp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                cm.setText(h.url);
                Util.toast(MainActivity.this, "已复制地址");
            } catch (Throwable e) { Util.toast(MainActivity.this, "复制失败，可长按上面地址选择复制"); }
        }});
        box.addView(cp, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle(h.direct ? "下载这个媒体" : "这个地址不能直接下载")
                .setView(sv).setNegativeButton("关闭", null).show();
    }

    /* ============================ 菜单 / 关于 ============================ */
    /** 0.138：一个对话框管两张表 —— 翻译白名单 / 网址黑名单。固定 px + ScrollView。 */
    private void ruleListDialog(final boolean white) {
        final java.util.ArrayList<String> rules = white
                ? new java.util.ArrayList<String>(TranslateGate.list())
                : new java.util.ArrayList<String>(WebBlack.list());
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pd = Util.dp(this, 12); box.setPadding(pd, pd, pd, pd);
        sv.addView(box);
        final EditText in = new EditText(this);
        in.setHint(white ? "填网址 / 域名 / .com / cn / prefix:xxx"
                         : "填网址 / 域名 / 后缀 com cn / 前缀 xxx*");
        in.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        in.setSingleLine(true);
        box.addView(in);
        final TextView listTv = new TextView(this);
        listTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        listTv.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 8));
        box.addView(listTv);
        final Runnable refresh = new Runnable() { public void run() {
            rules.clear(); rules.addAll(white ? TranslateGate.list() : WebBlack.list());
            StringBuilder b = new StringBuilder();
            b.append("当前 ").append(rules.size()).append(" 条：\n");
            for (int i = 0; i < rules.size(); i++)
                b.append("  ").append(i + 1).append(". ").append(rules.get(i)).append('\n');
            if (rules.isEmpty()) b.append("  （空）\n");
            listTv.setText(b.toString());
        }};
        refresh.run();
        Button add = new Button(this); add.setText("➕ 添加"); add.setAllCaps(false);
        add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String x = in.getText().toString().trim();
            if (x.length() == 0) { Util.toast(MainActivity.this, "先填一条规则"); return; }
            if (white) { TranslateGate.add(x); Prefs.setRaw(MainActivity.this, "translateWhite", TranslateGate.serialize()); }
            else { WebBlack.add(x); Prefs.setRaw(MainActivity.this, "webBlack", WebBlack.serialize()); }
            in.setText(""); refresh.run();
            Util.toast(MainActivity.this, "已添加：" + (white ? TranslateGate.normalize(x) : WebBlack.normalize(x)));
        }});
        box.addView(add);
        Button del = new Button(this); del.setText("➖ 按序号删除"); del.setAllCaps(false);
        del.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String x = in.getText().toString().trim();
            int idx;
            try { idx = Integer.parseInt(x); } catch (Exception e) {
                Util.toast(MainActivity.this, "在输入框填要删的序号（如 1）"); return; }
            if (idx < 1 || idx > rules.size()) { Util.toast(MainActivity.this, "序号不在范围里"); return; }
            String r = rules.get(idx - 1);
            if (white) { TranslateGate.remove(r); Prefs.setRaw(MainActivity.this, "translateWhite", TranslateGate.serialize()); }
            else { WebBlack.remove(r); Prefs.setRaw(MainActivity.this, "webBlack", WebBlack.serialize()); }
            in.setText(""); refresh.run(); Util.toast(MainActivity.this, "已删：" + r);
        }});
        box.addView(del);
        TextView note = new TextView(this);
        note.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        note.setText((white ? "【翻译白名单】" + TranslateGate.note()
                            : "【网址黑名单】" + WebBlack.note())
                + "\n· 后缀写 com 会把所有 .com 一起" + (white ? "不翻" : "拦") + "，范围很广，按需删；"
                + "\n· 规则只存本机 Prefs，不上传、不进备份；"
                + (white ? "\n· 总闸关掉后本来就全不翻，白名单是给「开着翻译但某几个站要原文」用的。"
                         : "\n· 默认 .xxx 可删；删了就不再拦成人顶级域。"));
        box.addView(note);
        new AlertDialog.Builder(this)
                .setTitle(white ? "🈲 翻译白名单" : "🚫 网址黑名单")
                .setView(sv).setPositiveButton("关闭", null).show();
    }

    private void menuDialog() {
        // 0.69：未开启开发者模式时，菜单里**整项隐藏**「开发者选项」。
        // 用 label + action id 分派，不再写死 case 数字 —— 顺带根治 0.48 起反复出现的索引错位。
        final java.util.ArrayList<String> labels = new java.util.ArrayList<String>();
        final java.util.ArrayList<Integer> acts = new java.util.ArrayList<Integer>();
        String[] rawItems = {  "首页", "新标签", "书签", "历史", "阅读正文", "当前页入库", "下载当前地址",
                "扩充索引 / 添加网址", "下载文件", "打开文件（可直接编辑）", "翻译", "词典", "设置", "关于",
                "更新日志（每版改了什么 + 时间）", "保存视频", "保存音乐", "保存图片", "保存媒体（全部）",
                "请求耗时（分段）", "外部浏览器打开当前页（不用系统 WebView）",
                "打开 Windy（保证出帧）", "显示 / 隐藏底栏",
                "网页翻译 开 / 关（GitHub 英文整句）", "翻译设置（词库 / 模式 / 服务）",
                "显示原文（撤销网页翻译）", "网络状态 / 晚高峰优化",
                "应用直达（" + AppHub.size() + " 款）", "渲染状态 / 夸克入口",
                "右上角英文提示 开 / 关", "GitHub 轻加载状态",
                LocaleKit.t("foreign.title") + "（语言随系统）",
                "国外搜索引擎（Chrome·Google / Edge·Bing）",
                "翻译网页（英↔中 · 手动 · 无弹窗）",
                "翻译引擎池（全网内置 / 重测）",
                "关闭持续翻译（还原所有原文）",
                "当前网页规则（禁 APK 下载 / 禁弹跳转）",
                "外观（浅色 / 深色 / 跟随系统）", "📖 HTML 小白教程（零基础写网页）",
                "⚙ 开发者选项（调试 / 危险）", "🎬 嗅探本页媒体（视频 / 音频 / MP4 下载）",
                "🎵 音乐仓库（歌单 / 播放器 / 导入音频）",
                "📦 HTML 仓库（导入 HTML 即可运行 · 默认内置 2 个）",
                "📚 图书馆（公版文章 / 诗词 / 四大名著 · 离线）",
                "⬇ 整页导出（TXT / PDF / DOCX）",
                "🧩 插件（翻译词库 / 书籍全文 · 独立管理）",
                "🕒 打开网页 · 微秒时间戳（按起止微秒查打开了哪些网页）",
                 "🏛 博物馆（两辑合并 · 图文展陈 · 独立入口）",
                 "🌍 世界之最（独立 · 只收现行最新 · 已清旧数据）",
                 "📦 NovaIDE 完整包（可安装 / 转发 · 真 APK）",
                 "⚡ 开启 Pro 版（" + (ProConfig.enabled(MainActivity.this) ? "已开启 · 点此关闭" : "未开启 · 点此开启") + "）",
                 "🗜 解压 ZIP（逐条列出 · 收藏 · 一键下载全部）",
                 "🔐 当前网站权限（24 项 · 逐项开 / 关 / 仅使用时允许）",
                 "⌨️ 输入法与安全键盘（密码框可粘贴 / 默认输入法）",
                 "📋 粘贴到密码框（一键填入剪贴板）"  };
        for (int i = 0; i < rawItems.length; i++) {
            if (i == 39 && !DevMode.enabled(MainActivity.this)) continue;   // 隐藏，不是点了才提示
            // 0.102/0.103：51=解压 ZIP、52=站点权限；51/52 已被 Pro/Plus 动态入口占用，
            // 改派 53 / 54，与 case 一一对应，不重演 0.48 的索引错位。
            // 0.108：53=输入法、54=一键粘贴，继续避开 Pro/Plus 占用的 51/52
            labels.add(rawItems[i]);
            acts.add(i == 51 ? 53 : (i == 52 ? 54 : (i == 53 ? 55 : (i == 54 ? 56 : i))));
        }
        // 0.92：Pro 版设置入口**只有开启后才长出来**；没开时这一项根本不在列表里
        if (ProConfig.enabled(MainActivity.this)) {
            labels.add("⚙ Pro 版设置（" + ProConfig.label() + "）");
            acts.add(51);
            labels.add("✨ Plus 版设置（" + PlusConfig.label() + "）");
            acts.add(52);
        }
        // 0.116：用户要「菜单最上头」——用 add(0) 插到列表首位，
        // 不动 rawItems 的 i→case 映射，避免重演 0.48 的索引错位。
        labels.add(0, "⬇ 当前下载 / 往日下载（速度 · 预计时间）");
        acts.add(0, 57);
        // 0.120：扫码单独追加，不动 rawItems 的 i→case 映射（避开 0.48 菜单索引错位）
        labels.add("📷 扫二维码（URL 打开网页 / 文本直接显示）");
        acts.add(58);
        // 0.121：新建文件单独 add，仍不动 rawItems 的 i→case 映射
        labels.add("📝 新建文件（名字 + 后缀 · 建好直接编辑）");
        acts.add(59);
        // 0.126：真内核 JS 诊断独立 add，仍不动 rawItems 的 i→case 映射
        labels.add("🧪 JS 自检 / 真内核诊断（按钮点不点得动）");
        acts.add(61);
        // 0.125：代码搜索 / 语法检查单独 add，复用 0.123 下线的空号 60，仍不动 rawItems 映射
        labels.add("🔍 代码搜索 / 语法检查（贴一段就找 · JS/HTML/CSS 报行号）");
        acts.add(60);
        // 0.132：canvas 全屏游戏独立入口，仍不动 rawItems 的 i→case 映射
        labels.add("🎮 万维战术（离线射击 · 全屏真内核运行）");
        acts.add(62);
        // 0.136：以用户修过 bug 的源码为基线补回来的零依赖 Py + 新增 GitHub 爬虫
        labels.add("🐍 运行 Python（零依赖 · 打开即跑）");
        acts.add(63);
        labels.add("🕷 GitHub 爬虫（仓库 / 用户 / 搜索 / 直链 · 完整代码）");
        acts.add(64);
        // 0.138：翻译白名单 / 网址黑名单
        labels.add("🈲 翻译白名单（加进去的都不翻 · 保留原文）");
        acts.add(65);
        labels.add("🚫 网址黑名单（域名 / 后缀 com cn / 前缀 · 默认 .xxx）");
        acts.add(66);
        // 0.146：电话守卫源码包 —— 随包内置，点一下取出到下载目录可直接转发
        // 用 69 避开 67/68（那两号被 Test147/148 断言为「不得从菜单暴露」）
        labels.add("📱 电话守卫源码包（可取出 / 转发 · 来电识别应用）");
        acts.add(69);

        new AlertDialog.Builder(this).setTitle("菜单").setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                switch (acts.get(which)) {
                    case 57: downloadCenterDialog(); break;
                    case 58: {
                        MicroLog.event("打开了 扫二维码");
                        startActivityForResult(new Intent(MainActivity.this, QrScanActivity.class),
                                REQ_QR_SCAN);
                        break;
                    }
                    case 59: {
                        MicroLog.event("打开了 新建文件");
                        createFileDialog();
                        break;
                    }
                    case 61: {
                        MicroLog.event("打开了 JS 自检 / 真内核诊断");
                        Intent di = new Intent(MainActivity.this, HtmlRuntimeActivity.class);
                        di.putExtra(HtmlRuntimeActivity.EXTRA_SELFTEST, true);
                        startActivity(di);
                        break;
                    }
                    case 63: {
                        MicroLog.event("打开了 运行 Python（零依赖）");
                        startActivity(new Intent(MainActivity.this, PyCodeActivity.class));
                        break;
                    }
                    case 65: {
                        MicroLog.event("打开了 翻译白名单");
                        ruleListDialog(true);
                        break;
                    }
                    case 66: {
                        MicroLog.event("打开了 网址黑名单");
                        ruleListDialog(false);
                        break;
                    }
                    case 64: {
                        MicroLog.event("打开了 GitHub 爬虫");
                        startActivity(new Intent(MainActivity.this, GitHubSpiderActivity.class));
                        break;
                    }
                    case 69: {
                        MicroLog.event("打开了 电话守卫 源码包");
                        startActivity(new Intent(MainActivity.this, PhoneGuardActivity.class));
                        break;
                    }
                    case 62: {
                        MicroLog.event("打开了 万维战术 全屏游戏");
                        startActivity(new Intent(MainActivity.this, GameActivity.class));
                        break;
                    }
                    case 60: {
                        MicroLog.event("打开了 代码搜索 / 语法检查");
                        startActivity(new Intent(MainActivity.this, CodeSearchActivity.class));
                        break;
                    }
                    case 0: showHome(); break;
                    case 1: newTab(); break;
                    case 2: listDialog(true); break;
                    case 3: listDialog(false); break;
                    case 4: openArticle(); break;
                    case 5: addCurrent(); break;
                    case 6: {
                        String u = addr.getText().toString().trim();
                        if (u.startsWith("http")) Dl.start(MainActivity.this, u, null);
                        else Util.toast(MainActivity.this, "当前没有可下载的地址");
                        break;
                    }
                    case 7: indexDialog(); break;
                    case 8: startActivity(new Intent(MainActivity.this, FileActivity.class)); break;
                    case 9: {
                        // 0.121：选完直接进编辑，不再先弹一个「已载入」列表让人再点一次
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                        i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
                        startActivityForResult(Intent.createChooser(i, "选择要编辑的文件"), REQ_OPEN_EDIT);
                        break;
                    }
                    case 10: translateDialog(lastArticle); break;
                    case 11: dictDialog(null); break;
                    case 12: settingsDialog(); break;
                    case 13: aboutDialog(); break;
                    case 14: changelogDialog(); break;
                    case 15: saveMediaDialog(MediaSaver.VIDEO); break;
                    case 16: saveMediaDialog(MediaSaver.AUDIO); break;
                    case 17: saveMediaDialog(MediaSaver.IMAGE); break;
                    case 18: saveAllMediaDialog(); break;
                    case 19: timingDialog(); break;
                    case 20: openExternal(); break;
                    case 21: openUrl("https://www.windy.com/"); break;
                    case 22: if (semiFull) exitSemiFull(); else enterSemiFull(); break;
                    case 23: toggleWebTranslate(); break;
                    case 24: translateSettingsDialog(); break;
                    case 25: restoreOriginal(); break;
                    case 26: networkDialog(); break;
                    case 27: appHubDialog(); break;
                    case 28: renderDialog(); break;
                    case 29: toggleTranslateHint(); break;
                    case 30: githubDialog(); break;
                    case 31: foreignDialog(curUrl()); break;
                    case 32: foreignSearchDialog(); break;
                    case 33: translatePageDialog(); break;
                    case 34: openTranslateDialog(); break;
                    case 36: perSiteRulesDialog(); break;
                    // 0.59 修真 bug：0.48 把「外观 / GitHub 小白助手」插进 items 的 37、38，
                    // switch 忘了顺移，结果点 index 39「⚙ 开发者选项」落到 githubHubDialog()，
                    // 弹出来的却是 GitHub 小白教程。三项各归各位，索引与文案一一绑定。
                    case 37: themeDialog(); break;
                    case 38: startActivity(new Intent(MainActivity.this, HtmlTutorialActivity.class)); break;
                    case 39:
                        devToolsDialog();       // 只有已开启才会出现在菜单里
                        break;
                    case 35: restoreOriginal();
                             try { Util.toast(MainActivity.this, "持续翻译已关 · 所有原文已还原"); }
                             catch (Throwable ignore) {}
                             break;
                    case 40: mediaSniffDialog(); break;
                    case 41: MicroLog.event("打开了 音乐仓库"); MusicActivity.open(MainActivity.this, curUrl()); break;
                    case 42: MicroLog.event("打开了 HTML 仓库"); startActivity(new Intent(MainActivity.this, HtmlRepoActivity.class)); break;
                    case 43: MicroLog.event("打开了 图书馆"); startActivity(new Intent(MainActivity.this, LibraryActivity.class)); break;
                    case 44: MicroLog.event("打开了 整页导出"); webExportDialog(); break;
                    case 45: {
                        long t0 = MicroLog.begin();
                        OpLog.add("打开了 插件");
                        startActivity(new Intent(MainActivity.this, PluginActivity.class));
                        MicroLog.end(t0, "打开了 插件");
                        break;
                    }
                    case 46: microLogDialog(); break;
                    case 47: {
                        // 0.82：博物馆是独立图文展陈，不再挂在图书馆分类里
                        OpLog.add("打开了 博物馆");
                        startActivity(new Intent(MainActivity.this, MuseumActivity.class));
                        break;
                    }
                    case 48: {
                        // 0.88：世界之最独立入口，与图书馆 / 博物馆互不隶属
                        OpLog.add("打开了 世界之最（独立）");
                        startActivity(new Intent(MainActivity.this, WorldActivity.class));
                        break;
                    }
                    case 49: {
                        // 0.90：完整可安装的 NovaIDE APK，直接装 / 取出转发
                        OpLog.add("打开了 NovaIDE 完整安装包");
                        startActivity(new Intent(MainActivity.this, NovaInstallActivity.class));
                        break;
                    }
                    case 50: {
                        // 0.92：公共区的 Pro 总开关（不在 Pro 设置里，没开的人也能点）
                        boolean now = !ProConfig.enabled(MainActivity.this);
                        ProConfig.setEnabled(MainActivity.this, now);
                        OpLog.add(now ? "开启了 Pro 版" : "关闭了 Pro 版");
                        Util.toast(MainActivity.this, now
                                ? "Pro 版已开启：设置 / 菜单里现在能进 Pro 版设置了"
                                : "Pro 版已关闭：Pro 版设置入口已隐藏");
                        break;
                    }
                    case 51: {
                        // 只在 ProConfig.enabled 为真时才出现在列表里
                        OpLog.add("进入了 Pro 版设置");
                        startActivity(new Intent(MainActivity.this, ProSettingsActivity.class));
                        break;
                    }
                    case 52: {
                        // 0.95：Plus 入口同样只在 Pro 开启后长出；直接进同一页的 Plus 区块
                        PlusConfig.sync(MainActivity.this);
                        OpLog.add("进入了 Plus 版设置");
                        startActivity(new Intent(MainActivity.this, ProSettingsActivity.class));
                        break;
                    }
                    case 53: {
                        // 0.102：浏览器内解压 ZIP，独立于 NovaIDE 的代码工作台
                        OpLog.add("打开了 解压 ZIP");
                        startActivity(new Intent(MainActivity.this, ZipExtractActivity.class));
                        break;
                    }
                    case 54: {
                        // 0.103 / 0.108：不等网站申请，直接给当前站逐项开 / 关 / 仅使用时
                        OpLog.add("打开了 当前网站权限");
                        SitePerms.setForeground(curUrl());
                        SitePerms.settingsDialog(MainActivity.this, curUrl());
                        break;
                    }
                    case 55: {
                        OpLog.add("打开了 输入法与安全键盘");
                        inputFreeDialog();
                        break;
                    }
                    case 56: {
                        // 只记动作，绝不记剪贴板内容
                        OpLog.add("执行了 粘贴到密码框");
                        pasteIntoPassword();
                        break;
                    }
                }
            }
        }).setNegativeButton("取消", null).show();
    }

    /** 0.22 科普综合卡：只列科普原文句子，带 [序号] 与可点出处；音乐一律不进 */
    private void digestCard(final String q, final SearchHub.Out out) {
        final Digest.Out d;
        try { d = Digest.build(q, out.items); }
        catch (Throwable e) { return; }
        sectionTitle("科普综合 · 原文摘录（非 AI 生成）");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 12);
        box.setPadding(p, p, p, p);
        box.setBackgroundDrawable(Util.box(0xFF1B2436, 0xFF3A507E, Util.dp(this, 10)));

        if (!d.ok()) {
            TextView none = Util.tv(this, d.note, 12, 0xFFB2C4E8);
            box.addView(none);
        } else {
            for (Digest.Line l : d.lines) {
                TextView tx = Util.tv(this, "[" + l.ref + "] " + l.text, 13, Util.TEXT);
                tx.setPadding(0, 0, 0, Util.dp(this, 2));
                box.addView(tx);
                TextView src = Util.tv(this, "来源：" + l.host, 10, Util.SUB);
                src.setPadding(0, 0, 0, Util.dp(this, 8));
                box.addView(src);
            }
            // 出处按钮
            LinearLayout refs = new LinearLayout(this);
            refs.setOrientation(LinearLayout.HORIZONTAL);
            for (final Digest.Line l : d.refs) {
                Button rb = Util.ghost(this, "[" + l.ref + "] " + l.host);
                rb.setTextSize(10);
                rb.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { if (l.url.startsWith("http")) openUrl(l.url); }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                lp.rightMargin = Util.dp(this, 4);
                refs.addView(rb, lp);
            }
            box.addView(refs);
        }
        TextView note = Util.tv(this, d.note, 10, Util.SUB);
        note.setPadding(0, Util.dp(this, 8), 0, 0);
        box.addView(note);
        addResult(box, new LinearLayout.LayoutParams(-1, -2));
    }

    /** 0.57：展开状态持久记住（重启 / 重建 Activity 也不丢） */
    private boolean changelogExpanded() {
        try { return getSharedPreferences("wwj_ui", MODE_PRIVATE)
                .getBoolean("changelog_expanded", false); }
        catch (Throwable e) { return false; }
    }
    private void setChangelogExpanded(boolean v) {
        try { getSharedPreferences("wwj_ui", MODE_PRIVATE).edit()
                .putBoolean("changelog_expanded", v).commit(); }
        catch (Throwable ignore) {}
    }

    /**
     * 0.51 ⑳ 默认最近 5 版；0.57 修真 bug：
     * 之前「展开全部」用的是 setPositiveButton，AlertDialog 点任何按钮都会自动 dismiss，
     * 于是 tv.setText(全文) 刚执行对话框就关了 —— 看着就是「一点就退出」；
     * 而且状态没存，再打开又回到最近 5 版。
     * 现在展开 / 收起按钮放进自定义 View，点击只换文字、绝不关闭对话框；
     * 状态写 SharedPreferences，下次打开直接是上次的展开态。
     */
    private void changelogDialog() {
        // 0.73：默认就是全部版本，不再只给最近 5 版；仍保留「收起」按钮可切回
        final boolean[] expanded = { true };
        final int total = Changelog.size();
        final TextView tv = Util.tv(this, expanded[0] ? Changelog.text() : Changelog.recent(5),
                12, Util.TEXT);
        // 5 万字符全文：可选中对超大 TextView 很贵，展开时关掉，收起后恢复
        tv.setTextIsSelectable(!expanded[0]);
        int p = Util.dp(this, 16);
        tv.setPadding(p, p, p, p);
        final ScrollView sv = new ScrollView(this);
        sv.addView(tv);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Button toggle = Util.ghost(this, expanded[0]
                ? "收起回最近 5 版" : "展开全部 " + total + " 版");
        toggle.setTextSize(12);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.setMargins(p, p, p, 0);
        box.addView(toggle, blp);
        // 明确高度：自定义 View 里 ScrollView 用 weight 在 AlertDialog 里会被压成 0
        int h = Math.min(Util.dp(this, 460),
                (int) (getResources().getDisplayMetrics().heightPixels * 0.62f));
        box.addView(sv, new LinearLayout.LayoutParams(-1, h));

        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                expanded[0] = !expanded[0];
                setChangelogExpanded(expanded[0]);
                tv.setTextIsSelectable(!expanded[0]);
                tv.setText(expanded[0] ? Changelog.text() : Changelog.recent(5));
                toggle.setText(expanded[0] ? "收起回最近 5 版" : "展开全部 " + total + " 版");
                sv.post(new Runnable() { public void run() { sv.scrollTo(0, 0); } });
                Util.toast(MainActivity.this, expanded[0]
                    ? "已展开全部 " + total + " 版，滚回开头"
                    : "已收起为最近 5 版（下次打开仍默认全部）");
            }
        });

        new AlertDialog.Builder(this)
            .setTitle("更新日志 · 共 " + total + " 版 · v" + Changelog.CURRENT)
            .setView(box)
            .setNeutralButton("完整日志（运行 / 崩溃）", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { fullLogDialog(); }
            })
            .setNegativeButton("关闭", null)
            .show();
    }

    /** 0.40：关于里点版本号；8 秒窗口内连点 8 次，第 4 次给底部提示 */
    private void onVersionTap() {
        int n = DevMode.tap(System.currentTimeMillis());
        if (DevMode.isHalf(n)) {
            Util.toast(this, DevMode.HALF_HINT);
        } else if (DevMode.reached(n)) {
            DevMode.reset();
            if (DevMode.enabled(this)) { devToolsDialog(); return; }
            new AlertDialog.Builder(this)
                .setTitle("开发者模式")
                .setMessage(DevMode.warning())
                .setPositiveButton("作者明白，仍要开启", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        DevMode.setEnabled(MainActivity.this, true);
                        Util.toast(MainActivity.this, DevMode.toastOn());
                        devToolsDialog();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
        } else if (n > DevMode.HALF) {
            Util.toast(this, "再点 " + DevMode.remaining(n) + " 次即可进入开发者模式");
        }
    }

    /** 危险项统一二次确认 */
    private void devConfirm(String title, String msg, final Runnable act) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton("确认执行", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try { act.run(); } catch (Throwable e) { CrashLog.appendStatic(e); }
                }
            })
            .setNegativeButton("取消", null).show();
    }

    private WebView devWv() {
        try { return tabs.get(curTab).bv == null ? null : tabs.get(curTab).bv.webView(); }
        catch (Throwable e) { return null; }
    }

    private String devRuntime() {
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) / 1048576L;
        long max = rt.maxMemory() / 1048576L;
        return "堆 " + used + " / " + max + " MB · 活动线程 " + Thread.activeCount()
             + " · 标签 " + tabs.size() + " · 当前 " + curUrl() + "\n\n"
             + Dns.stats() + "\n" + Peak.describe() + "\n\n"
             + "内置公共引擎 " + EngineHub.total() + " 个 · ECDICT " + Ecdict.size() + " 条\n"
             + TranslateBridge.note() + "\n\n"
             + AsyncTranslate.describe() + "\n\n"
             + Interactive.describe() + "\n\n"
             + NavAbort.note() + "\n\n" + DevMode.describe();
    }

    /**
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

        // 0.59：之前菜单索引错位，点「开发者选项」弹出的是 GitHub 小白助手，
        // 这里把身份写死在面板顶部，避免再混淆
        TextView tip = Util.tv(this, "这里是「开发者选项 · 调试工具」，不是教程页；"
                + "GitHub 助手在菜单里是单独一项。\n\n" + DevMode.panelNote(), 11, Util.SUB);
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
                                DevMode.TOOLS[which][1] + "\n\n" + DevMode.shortWarning(), act);
                    else act.run();
                }
            });
            all.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        // 0.59：一键发布仓库 / 提交点不动时的无障碍兜底；不改 DevMode.TOOLS，
        // 面板工具数量与历史验证保持一致
        // 0.69：DNS 调试两项，直接挂在面板上，不动 DevMode.TOOLS / devRun 的 case 编号
        Button dnsUp = Util.ghost(this, "🌐 DNS 调试模式 · 切换上游（含 Google 8.8.8.8）");
        dnsUp.setTextSize(12);
        dnsUp.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
        dnsUp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dnsUpDialog(); }
        });
        all.addView(dnsUp, new LinearLayout.LayoutParams(-1, -2));
        Button dnsTtl = Util.ghost(this, "⏱ DNS 缓存清除时间（最少 1 毫秒，无上限）");
        dnsTtl.setTextSize(12);
        dnsTtl.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
        dnsTtl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dnsTtlDialog(); }
        });
        all.addView(dnsTtl, new LinearLayout.LayoutParams(-1, -2));
        Button dnsClear = Util.ghost(this, "🧹 立即清空 DNS 缓存");
        dnsClear.setTextSize(12);
        dnsClear.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
        dnsClear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Dns.clear();
                Util.toast(MainActivity.this, "DNS 缓存已清空（当前 " + Dns.cacheSize() + " 条）");
            }
        });
        all.addView(dnsClear, new LinearLayout.LayoutParams(-1, -2));
        Button acc = Util.ghost(this, "♿ 无障碍辅助点击 · 开启 / 状态（一键发布仓库兜底）");
        acc.setTextSize(12);
        acc.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
        acc.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { accClickDialog(); }
        });
        all.addView(acc, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(all);
        new AlertDialog.Builder(this)
            .setTitle(DevMode.panelTitle())
            .setView(sv)
            .setNegativeButton("关闭面板", null)
            .show();
    }

    /** 0.69：上游切换，写进 Prefs 并立刻作用到 Dns.ordered() */
    private void dnsUpDialog() {
        final String[] names = { "自动（按默认顺序重试）", "阿里 223.5.5.5",
                "腾讯 119.29.29.29", "Cloudflare 1.1.1.1", "Google 8.8.8.8" };
        final String[] ips = { "", "223.5.5.5", "119.29.29.29", "1.1.1.1", "8.8.8.8" };
        String cur = Prefs.dnsPreferredUp(this);
        int sel = 0;
        for (int i = 0; i < ips.length; i++) if (ips[i].equals(cur)) sel = i;
        new AlertDialog.Builder(this).setTitle("DNS 调试模式 · 切换上游")
            .setSingleChoiceItems(names, sel, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    Prefs.setDnsPreferredUp(MainActivity.this, ips[w]);
                    Dns.setPreferredUp(ips[w]);
                    Dns.clear();                       // 换上游先清缓存，避免拿旧结果
                    d.dismiss();
                    Util.toast(MainActivity.this, "已切到 " + names[w] + "，缓存已清");
                }
            }).setNegativeButton("取消", null).show();
    }

    /** 0.69：缓存清除时间，最少 1ms、无最大上限；0 = 恢复默认策略 */
    private void dnsTtlDialog() {
        final android.widget.EditText e = Util.edit(this, "毫秒，例如 1 / 600000 / 999999999");
        long cur = Prefs.dnsTtlMs(this);
        e.setText(cur > 0 ? String.valueOf(cur) : "");
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        new AlertDialog.Builder(this).setTitle("DNS 缓存清除时间")
            .setMessage("最少 1 毫秒，没有最大上限。填 0 或留空 = 恢复默认（10 分钟 / 晚高峰 30 分钟）。\n"
                + "只影响本机 DNS 缓存有效期，不改系统设置。")
            .setView(e)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    String s = e.getText().toString().trim();
                    long ms;
                    try { ms = s.length() == 0 ? 0L : Long.parseLong(s); }
                    catch (Throwable x) { Util.toast(MainActivity.this, "请输入数字"); return; }
                    if (ms < 0) { Util.toast(MainActivity.this, "最少 1 毫秒"); return; }
                    if (ms > 0 && ms < 1) ms = 1;
                    Prefs.setDnsTtlMs(MainActivity.this, ms);
                    Dns.setTtlMs(ms);
                    Dns.clear();
                    Util.toast(MainActivity.this, ms <= 0 ? "已恢复默认缓存策略"
                            : "缓存清除时间 = " + ms + " 毫秒（无上限）");
                }
            }).setNegativeButton("取消", null).show();
    }

    /* ==================== 0.48 外观 / 0.120 教程 ==================== */

    private WebView curWebView() {
        try { return curTab < tabs.size() && tabs.get(curTab).bv != null
                ? tabs.get(curTab).bv.webView() : null; }
        catch (Throwable e) { return null; }
    }

    /**
     * 0.51：文件字节已回灌 / 内容已填入之后，才注入「自动点 Commit changes」。
     * 0.50 在刚进编辑页就注入自动点击，用户还在挑文件（或 0.51 的预览对话框里）
     * 时脚本已经点了提交 —— 这是「文件明明选了却没传上去」的隐性根因。
     * 现在自动提交只在 deliverPicked 末尾触发，文件一定已经就绪。
     */
    private void autoCommitAfterReady(String name) {
        if (!ghAutoCommit) return;
        try {
            String cu = curUrl(); WebView wv = curWebView();
            if (wv != null && cu != null && (cu.contains("/upload/") || cu.contains("/new/"))) {
                injectJs(wv, "window.__wwjFileReady=1;");
                injectJs(wv, GitHubHelper.autoClickJs(GitHubHelper.MODE_UPLOAD,
                        "Add " + name + " via WanWeiJu Browser"));
                OpLog.add("文件就绪后自动点提交 " + name);
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /** 0.51：三种提交目标共用一份逻辑，预览确认后也调它，不重复代码 */
    private void deliverPicked(int target, android.net.Uri u, byte[] bs, String name) {
        if (target == 2) {
            OpLog.add("令牌直连提交文件 " + name);
            apiUpload(ghAssistOwner, ghAssistRepo, name, bs);
            return;
        }
        if (target == 1) {
            ghFillName = name;
            ghFillContent = Util.decode(bs);
            if (ghFillContent.length() > 60000) ghFillContent = ghFillContent.substring(0, 60000);
            String cu = curUrl();
            WebView wv = curWebView();
            if (wv != null && cu != null && (cu.contains("/new/") || cu.contains("/upload/"))) {
                injectJs(wv, GitHubHelper.fillNewFileJs(ghFillName, ghFillContent));
                injectJs(wv, GitHubHelper.fileBridgeJs());
                injectJs(wv, GitHubHelper.fileOkJs(ghFillName));
            }
            OpLog.add("新建文件模式读取 " + name);
            Util.toast(this, "已读取「" + name + "」，跳转编辑器后自动填入");
            autoCommitAfterReady(name);
            return;
        }
        String b64 = android.util.Base64.encodeToString(bs, android.util.Base64.NO_WRAP);
        WebView wv = curWebView();
        if (wv != null) {
            if (b64.length() > GitHubUpload.CHUNK_THRESHOLD) {
                /* 0.144：分段回灌，避免一次把几十 MB 字符串塞进 evaluateJavascript */
                injectJs(wv, "window.__wwjFileBegin&&window.__wwjFileBegin("
                        + GitHubHelper.jsq(name) + ")");
                for (int i = 0; i < b64.length(); i += GitHubUpload.CHUNK) {
                    String part = b64.substring(i, Math.min(b64.length(), i + GitHubUpload.CHUNK));
                    injectJs(wv, "window.__wwjFilePush&&window.__wwjFilePush("
                            + GitHubHelper.jsq(part) + ")");
                }
                injectJs(wv, "window.__wwjFileDone&&window.__wwjFileDone("
                        + GitHubHelper.jsq(name) + ")");
            } else {
                injectJs(wv, "window.__wwjFileRecv&&window.__wwjFileRecv("
                        + GitHubHelper.jsq(name) + "," + GitHubHelper.jsq(b64) + ")");
            }
            injectJs(wv, GitHubHelper.fileOkJs(name));
        } else Util.toast(this, "当前没有网页可接收文件");
        OpLog.add("网页上传模式读取 " + name);
        Util.toast(this, "已把「" + name + "」塞进网页文件框，请在网页里点 Commit changes");
    }

    /** 选一个文件先看内容；target: 0 上传 / 1 新建文件 / 2 令牌直连 / -1 只看 */
    private void pickFileForPreview(int target) {
        previewTarget = target;
        pickFile(REQ_FILE_PREVIEW);
    }

    private long pickedSize(android.net.Uri u, long fallback) {
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(u, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex("size");
                if (i >= 0 && !c.isNull(i)) return c.getLong(i);
            }
        } catch (Throwable ignore) {}
        finally { try { if (c != null) c.close(); } catch (Throwable ignore) {} }
        return fallback;
    }

    /** 视频只读前 64 KiB 判类型，不把整个大文件塞进内存 */
    private byte[] headOf(android.net.Uri u, int max) {
        java.io.InputStream in = null;
        try {
            in = getContentResolver().openInputStream(u);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) {
                int take = Math.min(n, max - bo.size());
                if (take <= 0) break;
                bo.write(b, 0, take);
                if (bo.size() >= max) break;
            }
            return bo.toByteArray();
        } catch (Throwable e) { return new byte[0]; }
        finally { try { if (in != null) in.close(); } catch (Throwable ignore) {} }
    }

    /**
     * 0.51：文本 / 视频预览对话框。先看，再决定要不要传。
     * 文本：等宽 TextView 显示前 8 KiB，超长明确标截断；
     * 视频：原生 VideoView 播 content:// URI，带 MediaController；
     * 图片 / 二进制：只给 HEX 前 512 字节 + 系统打开按钮，不编造预览成功。
     */
    private void showFilePreview(final android.net.Uri u, final String name, final int target) {
        showFilePreview(u, name, target, null);
    }

    /** 0.51 ⑯：PreviewAny 从网络取来的临时副本，也走同一个预览对话框 */
    @Override public void onPreview(android.net.Uri u, String name, boolean truncated,
                                    long size, String onlineUrl) {
        OpLog.add("预览网络文件 " + name);
        Util.toast(this, PreviewAny.headersNote(truncated, size));
        showFilePreview(u, name, -1, onlineUrl);
    }

    private void showFilePreview(final android.net.Uri u, final String name, final int target,
                                 final String onlineUrl) {
        byte[] head = headOf(u, 64 * 1024);
        int kind = FilePreview.kindOf(name, head);
        long size = pickedSize(u, head.length);
        final boolean canUpload = size >= 0 && size <= FilePreview.UPLOAD_LIMIT;
        OpLog.add("预览文件 " + name + "（" + FilePreview.kindName(kind) + "）");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "先看一下 · 再决定要不要传", 17, Util.TEXT));
        TextView meta = Util.tv(this, FilePreview.headLine(name, kind, size, canUpload), 12, Util.SUB);
        meta.setTextIsSelectable(true);
        box.addView(meta);
        if (onlineUrl != null)
            box.addView(Util.tv(this, "这是网络临时预览副本，未正式下载；确认后才落 Download。", 11, Util.SUB));
        if (kind == FilePreview.TEXT) {
            final String previewText = Util.decode(size <= 2 * 1024 * 1024 ? readPicked(u) : head);
            box.addView(Util.tv(this, "📊 " + Reader.line(
                    Reader.of(previewText, previewText.getBytes().length)), 11, Util.SUB));
        }

        if (kind == FilePreview.TEXT) {
            byte[] bs = size <= 2 * 1024 * 1024 ? readPicked(u) : head;
            if (bs == null) bs = head;
            final String rawText = Util.decode(bs);
            String s = FilePreview.textSummary(rawText, FilePreview.PREVIEW_CHARS);
            TextView tv = Util.tv(this, s, 11, Util.TEXT);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextIsSelectable(true);
            tv.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 10)));
            int q = Util.dp(this, 10); tv.setPadding(q, q, q, q);
            box.addView(tv);
            Button rd = Util.ghost(this, "📖 全屏阅读（统计字数 / 缩放 / 沉浸式）");
            rd.setTextSize(13);
            rd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                ReaderActivity.open(MainActivity.this, name, rawText);
                OpLog.add("全屏阅读 " + name);
            }});
            box.addView(rd, new LinearLayout.LayoutParams(-1, -2));
        } else if (kind == FilePreview.VIDEO || kind == FilePreview.AUDIO) {
            TextView hint = Util.tv(this, kind == FilePreview.VIDEO
                    ? "下面用设备自带解码器播放；播不了会如实停在错误状态，不会假装成功。"
                    : "音频按视频控件播放（部分设备无画面）。", 11, Util.SUB);
            box.addView(hint);
            try {
                android.widget.VideoView vv = new android.widget.VideoView(this);
                vv.setVideoURI(u);
                try { vv.setMediaController(new android.widget.MediaController(this)); }
                catch (Throwable ignore) {}
                vv.setLayoutParams(new LinearLayout.LayoutParams(-1, Util.dp(this, 210)));
                box.addView(vv);
                try { vv.start(); } catch (Throwable ignore) {}
            } catch (Throwable e) {
                box.addView(Util.tv(this, "这台设备不能内嵌播放，可点下面「用系统播放器打开」。", 11, Util.ERR));
            }
            if (onlineUrl != null) {
                Button live = Util.ghost(this, "▶ 在线播放完整文件（临时副本可能被截断时用）");
                live.setTextSize(13);
                live.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW);
                        i.setDataAndType(android.net.Uri.parse(onlineUrl),
                                FilePreview.mimeOf(name, FilePreview.kindOf(name, headOf(u, 4096))));
                        startActivity(i);
                    } catch (Throwable e) { Util.toast(MainActivity.this, "没有能播这个地址的 App"); }
                }});
                box.addView(live, new LinearLayout.LayoutParams(-1, -2));
            }
        } else if (kind == FilePreview.IMAGE) {
            // 0.51 ⑯：图片不再是 HEX，真渲染；解码失败才回落 HEX 并如实说明
            byte[] img = size <= 2 * 1024 * 1024 ? readPicked(u) : head;
            if (img == null) img = head;
            android.graphics.Bitmap bm = null;
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(img, 0, img.length, o);
                int scale = 1;
                while (o.outWidth / scale > 1400 || o.outHeight / scale > 1400) scale *= 2;
                o.inJustDecodeBounds = false; o.inSampleSize = scale;
                bm = android.graphics.BitmapFactory.decodeByteArray(img, 0, img.length, o);
            } catch (Throwable ignore) {}
            if (bm != null) {
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setImageBitmap(bm);
                iv.setAdjustViewBounds(true);
                iv.setBackgroundColor(0xFF111111);
                box.addView(iv, new LinearLayout.LayoutParams(-1, Util.dp(this, 220)));
            } else {
                box.addView(Util.tv(this, "图片解码失败，只给前 512 字节 HEX，不编造画面。", 11, Util.ERR));
                TextView hex = Util.tv(this, FilePreview.hex(head, 512), 10, Util.TEXT);
                hex.setTypeface(Typeface.MONOSPACE); hex.setTextIsSelectable(true);
                box.addView(hex);
            }
        } else {
            TextView tv = Util.tv(this,
                    "不是文本 / 视频 / 音频 / 图片，只给前 512 字节 HEX，不编造画面。", 11, Util.SUB);
            box.addView(tv);
            TextView hex = Util.tv(this, FilePreview.hex(head, 512), 10, Util.TEXT);
            hex.setTypeface(Typeface.MONOSPACE);
            hex.setTextIsSelectable(true);
            box.addView(hex);
        }
        box.addView(Util.tv(this, FilePreview.note(), 10, Util.SUB));

        Button sys = Util.ghost(this, "用系统播放器 / 应用打开");
        sys.setTextSize(13);
        sys.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(u, FilePreview.mimeOf(name, FilePreview.kindOf(name, headOf(u, 4096))));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
            } catch (Throwable e) { Util.toast(MainActivity.this, "没有能打开这个文件的 App"); }
        }});
        box.addView(sys, new LinearLayout.LayoutParams(-1, -2));

        if (target >= 0) {
            Button go = Util.btn(this, "✓ 看过了，继续提交到仓库");
            go.setTextSize(14);
            go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (!canUpload) {
                    Util.toast(MainActivity.this, "文件超过 2 MiB，助手上传链路不收；只能预览");
                    return;
                }
                byte[] bs = readPicked(u);
                if (bs == null) { Util.toast(MainActivity.this, "文件读取失败"); return; }
                deliverPicked(target, u, bs, name);
                Util.toast(MainActivity.this, "已继续提交「" + name + "」");
            }});
            box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("文件预览 · " + name).setView(sv)
                .setNegativeButton("先不传", null).show();
    }

    /** 0.51：完整日志 —— 更新 + 运行 + 网络 + 崩溃，一处滚动看全 */
    private void fullLogDialog() {
        OpLog.add("查看完整日志");
        final String s = LogCenter.full(this);
        LinearLayout box = padBox();
        TextView tv = Util.tv(this, s, 11, Util.TEXT);
        tv.setTextIsSelectable(true);
        tv.setTypeface(Typeface.MONOSPACE);
        box.addView(tv);
        Button copy = Util.ghost(this, "复制全部完整日志");
        copy.setTextSize(13);
        copy.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                cm.setText(s);
                Util.toast(MainActivity.this, "已复制 " + s.length() + " 字符");
            } catch (Throwable e) { Util.toast(MainActivity.this, "复制失败，可长按文本选择复制"); }
        }});
        box.addView(copy, new LinearLayout.LayoutParams(-1, -2));
        Button share = Util.ghost(this, "分享完整日志");
        share.setTextSize(13);
        share.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, s);
                startActivity(Intent.createChooser(i, "分享完整日志"));
            } catch (Throwable e) { Util.toast(MainActivity.this, "没有可接收文本的应用"); }
        }});
        box.addView(share, new LinearLayout.LayoutParams(-1, -2));
        Button clog = Util.ghost(this, "查看更新日志（每版改了什么 · 单独一页）");
        clog.setTextSize(13);
        clog.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            changelogDialog();
        }});
        box.addView(clog, new LinearLayout.LayoutParams(-1, -2));
        Button clr = Util.ghost(this, "清空崩溃日志（更新 / 运行日志不清）");
        clr.setTextSize(13);
        clr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            CrashLog.clear(MainActivity.this);
            OpLog.add("清空崩溃日志");
            Util.toast(MainActivity.this, "崩溃日志已清空");
        }});
        box.addView(clr, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, LogCenter.note(), 10, Util.SUB));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle(LogCenter.title()).setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    private void pickFile(int req) {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "选择要添加的文件"), req);
        } catch (Throwable e) { Util.toast(this, "这台设备没有可用的文件选择器"); }
    }

    private byte[] readPicked(android.net.Uri u) { return readPickedLarge(u, 2L * 1024 * 1024); }

    /** 0.144：网页上传走 GitHubUpload.WEB_MAX_BYTES（官方网页端单文件 25 MiB），
     *  其它选文件入口仍保持 2 MiB 不变。 */
    private byte[] readPickedLarge(android.net.Uri u, long max) {
        java.io.InputStream in = null;
        try {
            in = getContentResolver().openInputStream(u);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) {
                bo.write(b, 0, n);
                if (bo.size() > max) return null;   // 防止把内存打爆，调用方给明确上限提示
            }
            return bo.toByteArray();
        } catch (Throwable e) { return null; }
        finally { try { if (in != null) in.close(); } catch (Throwable ignore) {} }
    }

    private String fileNameOf(android.net.Uri u) {
        try {
            String s = u.getLastPathSegment();
            if (s == null) return "file.txt";
            if (s.contains("/")) s = s.substring(s.lastIndexOf('/') + 1);
            s = java.net.URLDecoder.decode(s, "UTF-8");
            return s.length() > 0 ? s : "file.txt";
        } catch (Throwable e) { return "file.txt"; }
    }

    /** 外观三态 + 网页深色可选开关。用自定义 View，不用 setItems+setMessage（0.42 渲染 bug） */
    private void themeDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "当前：" + Theme.label(this), 14, Util.TEXT));
        TextView note = Util.tv(this, Theme.note(), 11, Util.SUB);
        note.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 10));
        box.addView(note);
        String[] ch = Theme.choices();
        for (int i = 0; i < ch.length; i++) {
            final int m = i;
            Button b = Util.ghost(this, ch[i]);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Theme.setMode(MainActivity.this, m);
                try { Util.toast(MainActivity.this, "已切到「" + ch[m] + "」，界面重建中"); }
                catch (Throwable ignore) {}
                recreate();
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        final CheckBox web = check("网页也跟随深色（API 29+ 反射，不支持则只改 App 界面）",
                Prefs.rawBool(this, "themeWebDark", false));
        box.addView(web);
        Button ok = Util.btn(this, "保存并关闭");
        ok.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs.setRawBool(MainActivity.this, "themeWebDark", web.isChecked());
            WebView wv = curWebView();
            if (wv != null) {
                boolean okWeb = Theme.applyWeb(wv.getSettings(), web.isChecked() && Theme.isDark());
                Util.toast(MainActivity.this, okWeb ? "网页深色设置已应用" : "当前系统 WebView 不支持网页深色，仅 App 界面生效");
            }
        }});
        box.addView(ok, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("外观").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    /* ==================== 0.60：隐私政策 / 用户协议 / 首次同意 ==================== */
    private void legalConsentIfNeeded() {
        if (Prefs.rawBool(this, "legalAgreed", false)) return;
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "用户协议与隐私政策 · v" + Legal.VERSION, 16, Util.TEXT));
        TextView tv = Util.tv(this, Legal.consentBrief(), 13, Util.TEXT);
        tv.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 12));
        box.addView(tv);
        final android.app.AlertDialog[] holder = new android.app.AlertDialog[1];
        Button agree = Util.btn(this, "同意并继续");
        agree.setTextSize(14);
        agree.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs.setRawBool(MainActivity.this, "legalAgreed", true);
            Prefs.setRaw(MainActivity.this, "legalVersion", Legal.VERSION);
            if (holder[0] != null) try { holder[0].dismiss(); } catch (Throwable ignore) {}
        }});
        box.addView(agree, new LinearLayout.LayoutParams(-1, -2));
        Button read = Util.ghost(this, "看全文（隐私政策 / 用户协议 / 无障碍 / 权限）");
        read.setTextSize(13);
        read.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (holder[0] != null) try { holder[0].dismiss(); } catch (Throwable ignore) {}
            showLegalFullThenConsent();
        }});
        box.addView(read, new LinearLayout.LayoutParams(-1, -2));
        Button quit = Util.ghost(this, "不同意并退出");
        quit.setTextSize(13);
        quit.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (holder[0] != null) try { holder[0].dismiss(); } catch (Throwable ignore) {}
            finish();
        }});
        box.addView(quit, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        holder[0] = new AlertDialog.Builder(this)
            .setTitle("开始前请确认")
            .setView(sv)
            .setCancelable(false)
            .show();
    }

    /** 全文单独一页，关掉后回到同意框，不会互相盖住 */
    private void showLegalFullThenConsent() {
        TextView tv = Util.tv(this, Legal.all(), 12, Util.TEXT);
        int p = Util.dp(this, 16); tv.setPadding(p, p, p, p);
        tv.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this); sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("协议全文 · v" + Legal.VERSION)
            .setView(sv)
            .setCancelable(false)
            .setPositiveButton("返回并确认", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { legalConsentIfNeeded(); }
            }).show();
    }

    /** 设置 / 关于共用的协议入口：四份全文逐份可看、可复制 */
    private void legalDialog() {
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "隐私政策 · 用户协议 · 无障碍专项说明", 17, Util.TEXT));
        TextView v = Util.tv(this, "版本 " + Legal.VERSION + " · " + Legal.DATE
                + " · 如实列明联网行为与权限，无账号、无自家服务器、无第三方统计。", 11, Util.SUB);
        v.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 10));
        box.addView(v);
        String[] names = { "📄 隐私政策（全文）", "📄 用户协议 / 服务条款（全文）",
                           "♿ 无障碍专项说明（全文）", "🔐 权限清单（逐条用途）",
                           "📋 四份全文合并（可长按复制）" };
        final String[] texts = { Legal.privacy(), Legal.terms(), Legal.accessibility(),
                                 Legal.permissionsText(), Legal.all() };
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            Button b = Util.ghost(this, names[i]);
            b.setTextSize(13);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { devInfo(names[k], texts[k]); }
            });
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("隐私与协议").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    /* ==================== 0.60：无障碍辅助点击（修「开了却没作用」） ==================== */
    /**
     * 系统无障碍开关是否开了本服务。0.60 放宽：不同 ROM 存的是
     * `包名/完整类名` 或短格式，只认服务类名命中即可，不再要求两段同时出现。
     */
    private boolean accEnabled() {
        try {
            String s = android.provider.Settings.Secure.getString(getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return s != null && s.contains("WwjAccService");
        } catch (Throwable e) { return false; }
    }

    private void accSaveState() {
        try { Prefs.setRaw(this, WwjAccService.KEY, AccClick.serialize()); }
        catch (Throwable ignore) {}
    }
    private void accLoadState() {
        try { AccClick.sync(Prefs.raw(this, WwjAccService.KEY, "")); }
        catch (Throwable ignore) {}
    }

    /**
     * 0.60：GitHub 助手 / 开发者面板共用。
     * 0.59 三条真因（状态只在内存 / 纯事件驱动不扫 / 60 秒太短）已在
     * AccClick + WwjAccService 修掉；这里负责显示诊断、写盘、发广播立即触发一次扫描。
     */
    /**
     * 0.67：用户说「点了第一下就不继续、不会点取消、也不会自动串到选文件」。
     * 链式流程由 AccClick.armFlow 驱动，服务按步骤推进；这里只负责写盘 +
     * 发广播立刻扫一次。走到「选文件」就停，选文件与提交仍由用户本人做。
     */
    private void armAccFlow() {
        AccClick.armFlow(System.currentTimeMillis());
        accSaveState();
        try { sendBroadcast(new Intent(WwjAccService.ACTION_SCAN)); }
        catch (Throwable ignore) {}
        Util.toast(this, "已串起：关提示 → Add file → Upload files → 选文件；"
                + "到选文件就停，作者只选文件并点提交（不自动提交）");
    }

    private void accClickDialog() {
        accLoadState();                       // 读回服务写的诊断，跨进程也看得到
        final long now = System.currentTimeMillis();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "♿ 无障碍辅助点击", 17, Util.TEXT));
        TextView st = Util.tv(this,
                "系统开关：" + (accEnabled() ? "已开启 ✓" : "未开启")
              + "\n服务连上：" + (AccClick.connected() ? "是 ✓" : "否")
              + "\n当前状态：" + AccClick.status(now)
              + "\n已扫描 " + AccClick.scans() + " 次 · 拿到根节点 " + AccClick.rootOk() + " 次",
                12, Util.ACCENT);
        st.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        box.addView(st);
        TextView note = Util.tv(this, AccClick.note(), 11, Util.SUB);
        note.setPadding(0, 0, 0, Util.dp(this, 10));
        box.addView(note);

        final android.app.AlertDialog[] holder = new android.app.AlertDialog[1];

        // 0.60 新增：一屏自检，把「明明开了却没作用」的卡点摊开
        Button diag = Util.ghost(this, "🔍 自检 / 诊断：到底卡在哪一步");
        diag.setTextSize(13);
        diag.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            accLoadState();
            devInfo("无障碍自检", AccClick.diagnose(System.currentTimeMillis())
                    + "\n\n系统开关读取：" + (accEnabled() ? "已开启" : "未开启"));
        }});
        box.addView(diag, new LinearLayout.LayoutParams(-1, -2));
        Button legal = Util.ghost(this, "📄 无障碍专项说明 / 隐私");
        legal.setTextSize(12);
        legal.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            devInfo("无障碍专项说明", Legal.accessibility() + "\n\n" + Legal.privacy());
        }});
        box.addView(legal, new LinearLayout.LayoutParams(-1, -2));

        if (!accEnabled()) {
            box.addView(Util.tv(this,
                    "需要先由作者在系统设置里手动开启「万维局浏览器 · 辅助点击」。"
                  + "App 不能替作者打开这个开关，也不会后台偷偷启用；"
                  + "不开启的话，一键按钮仍走原来的网页注入通道，"
                  + "GitHub 改版点不动时请手动点网页里的按钮。", 12, Util.TEXT));
            Button go = Util.btn(this, "去系统设置开启（手动）");
            go.setTextSize(14);
            go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    Util.toast(MainActivity.this, "在系统列表里找到「万维局浏览器 · 辅助点击」并打开，然后回来");
                } catch (Throwable e) {
                    Util.toast(MainActivity.this, "打不开系统无障碍设置：" + e.getMessage());
                }
                if (holder[0] != null) try { holder[0].dismiss(); } catch (Throwable ignore) {}
            }});
            box.addView(go, new LinearLayout.LayoutParams(-1, -2));
            box.addView(Util.tv(this,
                    "开启后回到这里，选一个要帮作者点的按钮组；"
                  + "没找到按钮会如实提示，不会假装已经发布。", 11, Util.SUB));
        } else {
            box.addView(Util.section(this, "⛓ 一键串到选文件（0.67 新增）"));
            TextView fn = Util.tv(this, AccClick.flowNote(), 11, Util.SUB);
            fn.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
            box.addView(fn);
            Button chain = Util.btn(this, "⛓ 串起：关提示 → 添加文件 → 选文件（作者只选文件 + 提交）");
            chain.setTextSize(13);
            chain.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                armAccFlow();
                if (holder[0] != null) try { holder[0].dismiss(); } catch (Throwable ignore) {}
            }});
            box.addView(chain, new LinearLayout.LayoutParams(-1, -2));
            box.addView(Util.tv(this,
                    "第 ① 步「关挡路提示」只点纯取消 / 关闭，表单里的 Cancel / Delete / Sign out 一律不点；"
                  + "6 秒没看到提示会自动跳过，不会卡住。", 10, Util.SUB));
            box.addView(Util.section(this, "选一个要帮作者点的按钮（窗口 " + (AccClick.WINDOW_MS / 1000) + " 秒）"));
            for (int i = 0; i < AccClick.GROUPS.length; i++) {
                final String[] g = AccClick.GROUPS[i];
                Button b = Util.ghost(this, "♿ " + g[0] + " · " + g[1]);
                b.setTextSize(12);
                b.setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
                b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    String[] words = new String[g.length - 2];
                    System.arraycopy(g, 2, words, 0, words.length);
                    AccClick.arm(System.currentTimeMillis(), words);
                    accSaveState();           // 写盘：服务冷启动也能读到
                    try { sendBroadcast(new Intent(WwjAccService.ACTION_SCAN)); }
                    catch (Throwable ignore) {}   // 立刻扫一次，不等窗口事件
                    Util.toast(MainActivity.this,
                            "已就绪：" + (AccClick.WINDOW_MS / 1000) + " 秒内去网页里操作，作者会帮作者点「"
                          + g[0] + "」；只点一下就收工，没找到会如实提示");
                    if (holder[0] != null) try { holder[0].dismiss(); } catch (Throwable ignore) {}
                }});
                box.addView(b, new LinearLayout.LayoutParams(-1, -2));
            }
            Button cancel = Util.ghost(this, "取消待点任务 / 查看结果");
            cancel.setTextSize(12);
            cancel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                AccClick.cancel(); accSaveState();
                Util.toast(MainActivity.this, AccClick.status(System.currentTimeMillis()));
                if (holder[0] != null) try { holder[0].dismiss(); } catch (Throwable ignore) {}
            }});
            box.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        holder[0] = new AlertDialog.Builder(this)
            .setTitle("无障碍辅助点击 · 状态 / 自检 / 开启")
            .setView(sv)
            .setNegativeButton("关闭", null)
            .show();
    }

    /** 0.49：带背景的步骤卡，只做展示，不折叠 */
    private View stepCard(String s) {
        TextView v = Util.tv(this, s, 12, Util.TEXT);
        v.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 12)));
        int p = Util.dp(this, 12);
        v.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Util.dp(this, 8);
        v.setLayoutParams(lp);
        return v;
    }

    private void githubRepoDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "打开仓库 → 添加文件", 18, Util.TEXT));
        TextView lead = Util.tv(this, "按 GitHub 官方文档的步骤自动走，最后一步由作者自己点。", 12, Util.SUB);
        lead.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 14));
        box.addView(lead);

        box.addView(Util.section(this, "① 必填：仓库在哪"));
        final EditText user = Util.plainEdit(this, "GitHub 用户名 *（例如 123gly123）");
        user.setText(Prefs.raw(this, "githubUser", ""));
        box.addView(user, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, "只需填一次 GitHub 用户名；仓库名按官方规则自动推导，想换直接改下面一栏。", 11, Util.SUB));
        final EditText repo = Util.plainEdit(this, "仓库名称 *（例如 wanwei）");
        repo.setText(Prefs.raw(this, "githubRepo", ""));
        // 0.51：仓库名留空就按官方用户站点规则自动推导，用户只需输入一次用户名
        if (repo.getText().toString().trim().length() == 0) {
            String ar = GitHubHelper.siteRepoFor(user.getText().toString().trim());
            if (ar.length() > 0) repo.setText(ar);
        }
        box.addView(repo, new LinearLayout.LayoutParams(-1, -2));
        TextView req = Util.tv(this, "* 两个都必填：不再猜「最新仓库」，拼错就直接 404。", 11, 0xFFD1242F);
        req.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        box.addView(req);
        // 0.50：完整仓库地址明文可选中复制，绝不是密码 / 不是圆点
        final TextView addrCard = Util.addressCard(this,
                GitHubHelper.repoUrl(user.getText().toString(), repo.getText().toString()));
        box.addView(addrCard);
        android.text.TextWatcher watch = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                addrCard.setText(GitHubHelper.repoUrl(
                        user.getText().toString(),
                        ghRepoFor(user.getText().toString(), repo.getText().toString())));
            }
            public void afterTextChanged(android.text.Editable s) {}
        };
        user.addTextChangedListener(watch); repo.addTextChangedListener(watch);
        box.addView(Util.tv(this, "地址一栏是明文、可长按复制；只有访问令牌才用密码样式。", 11, Util.SUB));

        box.addView(Util.section(this, "② 选一种添加方式"));
        final CheckBox upload = check("上传本机文件（推荐：直接弹到选择文件界面）", true);
        box.addView(upload);
        final CheckBox auto = check("自动点 Commit changes 提交（取消则最后一步自己点）", true);
        box.addView(auto);
        final CheckBox pvFirst = check("选完文件先预览再传（文本看字 / 视频先播，推荐）", true);
        box.addView(pvFirst);
        TextView modeHint = Util.tv(this, "不勾 = 新建文件：选本机文件后把内容填进编辑器。", 11, Util.SUB);
        box.addView(modeHint);

        box.addView(Util.section(this, "③ 会按这个顺序自动走"));
        box.addView(stepCard(GitHubHelper.webSteps(GitHubHelper.MODE_UPLOAD)
                + "\n\n【进阶 · 填了令牌】" + GitHubHelper.steps(GitHubHelper.MODE_UPLOAD)));
        box.addView(Util.section(this, "④ 网上资料：仓库里怎么加 / 怎么改文件"));
        box.addView(stepCard(GitHubHelper.editGuide()));
        TextView nt = Util.tv(this, "需要已在 App 内登录 GitHub、且对该仓库有写权限；"
                + "App 不调 API、不存 token、不代提交。", 11, Util.SUB);
        nt.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 12));
        box.addView(nt);

        Button go = Util.btn(this, "开始 → 打开 GitHub 上的这个仓库");
        go.setTextSize(15);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim();
            String r = ghRepoFor(u, repo.getText().toString());
            if (!GitHubHelper.validOwner(u)) {
                Util.toast(MainActivity.this, "请填 GitHub 用户名（仅字母数字 / 连字符，≤39 字符）");
                return;
            }
            if (!GitHubHelper.validRepoName(r)) {
                Util.toast(MainActivity.this, "请填仓库名称（仅字母数字 . - _，≤100 字符）");
                return;
            }
            saveOneUser(u);
            Prefs.setRaw(MainActivity.this, "githubRepo", r);
            ghAssistOwner = u; ghAssistRepo = r;
            ghAssistOwner = u; ghAssistRepo = r;
            ghAssistMode = upload.isChecked() ? GitHubHelper.MODE_UPLOAD : GitHubHelper.MODE_NEW_FILE;
            ghAfterCreate = false; ghCreatePending = false;
            ghAutoCommit = auto.isChecked();
            Prefs.setRaw(MainActivity.this, "previewFirst", pvFirst.isChecked() ? "1" : "0");
            ghFlow = FLOW_NONE; ghStage = STAGE_NONE;
            ghSiteFile = ""; ghSiteContent = "";
            ghFillName = ""; ghFillContent = "";
            // 0.50：填了令牌就完全不用打开网页，选一次文件直接由官方 API 提交
            if (hasToken()) {
                ghStage = STAGE_DONE;
                if (Prefs.raw(MainActivity.this, "previewFirst", "1").equals("1"))
                    pickFileForPreview(2);
                else pickFile(REQ_API_FILE);
                Util.toast(MainActivity.this, "选一个文件先看一眼，确认后 App 直接提交到 " + u + "/" + r);
                return;
            }
            // 免令牌：先弹到 GitHub 官网里的那个仓库；到仓库页后自动进添加文件页并弹选择文件界面
            openUrl(GitHubHelper.repoUrl(u, r));
            Util.toast(MainActivity.this, "正在打开 " + u + "/" + r + "，到仓库页后自动继续");
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        Button pv = Util.ghost(this, "👁 先预览要传的文件（文本 / 视频）");
        pv.setTextSize(14);
        pv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            pickFileForPreview(upload.isChecked() ? 0 : 1);
        }});
        box.addView(pv, new LinearLayout.LayoutParams(-1, -2));
        Button builtin = Util.ghost(this, "🚀 不用选文件：直接发布内置官网到这个仓库");
        builtin.setTextSize(14);
        builtin.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String bu = user.getText().toString().trim(), br = ghRepoFor(bu, repo.getText().toString());
            if (!GitHubHelper.validOwner(bu) || !GitHubHelper.validRepoName(br)) {
                Util.toast(MainActivity.this, "先把用户名和仓库名称都填对"); return;
            }
            saveOneUser(bu);
            Prefs.setRaw(MainActivity.this, "githubRepo", br);
            startSiteFlow(bu, br, GitHubPages.INDEX, "wwj_site_index.html", true);
        }});
        box.addView(builtin, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键添加文件").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    private void githubCreateDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "创建 GitHub 仓库", 18, Util.TEXT));
        TextView lead = Util.tv(this, "资料自己填；官方参数预填表单；创建完自动接添加文件。", 12, Util.SUB);
        lead.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 14));
        box.addView(lead);

        box.addView(Util.section(this, "① 必填：仓库资料"));
        final EditText name = Util.plainEdit(this, "仓库名称 *（仅字母数字 . - _，≤100 字符）");
        String gn = ghRepoAuto();
        if (gn.length() > 0) name.setText(gn);   // 0.51：用户名已记住时，仓库名自动带出
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));
        final EditText desc = Util.plainEdit(this, "描述（可选）");
        box.addView(desc, new LinearLayout.LayoutParams(-1, -2));
        final EditText owner = Util.plainEdit(this, "所有者（留空 = @me 当前登录账号）");
        box.addView(owner, new LinearLayout.LayoutParams(-1, -2));
        final CheckBox priv = check("私有仓库（不勾 = Public）", false);
        box.addView(priv);
        final CheckBox readme = check("尝试自动勾选 Add a README file（无官方 URL 参数）", true);
        box.addView(readme);
        final CheckBox thenAdd = check("创建成功后自动接「添加文件」（同样弹选择文件界面）", true);
        box.addView(thenAdd);
        final CheckBox autoCreate = check("自动点 Create repository 创建（取消则自己点）", true);
        box.addView(autoCreate);
        final CheckBox autoSite = check("创建成功后直接发布内置官网（免选文件，推荐）", true);
        box.addView(autoSite);

        box.addView(Util.section(this, "② 会按这个顺序走"));
        box.addView(stepCard(GitHubHelper.webCreateNote()
                + "\n\n" + GitHubHelper.createNote()
                + "\n\n" + GitHubHelper.afterCreateSteps()));
        TextView nt = Util.tv(this, "App 不调 API、不存 token、不代提交；"
                + "GitHub 改版可能让 README 勾选失效。", 11, Util.SUB);
        nt.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 12));
        box.addView(nt);

        Button go = Util.btn(this, "创建仓库（填完资料即自动创建）");
        go.setTextSize(15);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String n = name.getText().toString().trim();
            if (!GitHubHelper.validRepoName(n)) {
                Util.toast(MainActivity.this, "仓库名称不合法：仅 ASCII 字母数字 . - _，且不超过 100 字符");
                return;
            }
            ghCreatePending = true; ghCreateReadme = readme.isChecked();
            ghWebAutoCreate = autoCreate.isChecked();
            ghAfterCreate = thenAdd.isChecked();
            ghAutoCommit = true;
            ghAssistOwner = owner.getText().toString().trim();
            ghAssistRepo = n;
            // 0.50：填了令牌就 POST /user/repos 直接创建，连网页都不用打开
            if (hasToken()) {
                apiCreateThenPublish(n, desc.getText().toString(), priv.isChecked(),
                        autoSite.isChecked());
                Util.toast(MainActivity.this, "正在用官方 API 创建仓库 …");
                return;
            }
            openUrl(GitHubHelper.createRepoUrl(n, desc.getText().toString(),
                    priv.isChecked(), owner.getText().toString()));
            Util.toast(MainActivity.this, "已预填表单，App 会自动点 Create repository");
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键创建仓库").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    /** 0.49：机器客服。任何问题都给同一份离线操作指引，不联网、不是 AI */
    private void botDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 16); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, BotGuide.TITLE, 17, Util.TEXT));
        TextView note = Util.tv(this, BotGuide.note(), 11, Util.SUB);
        note.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 10));
        box.addView(note);

        final EditText ask = Util.edit(this, "随便问一句（例如：怎么翻译网页？）");
        box.addView(ask, new LinearLayout.LayoutParams(-1, -2));
        final TextView answer = Util.tv(this, BotGuide.welcome(), 13, Util.TEXT);
        answer.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 12)));
        int ap = Util.dp(this, 12);
        answer.setPadding(ap, ap, ap, ap);
        answer.setTextIsSelectable(true);
        answer.setLineSpacing(1f, 1.25f);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = Util.dp(this, 10); alp.bottomMargin = Util.dp(this, 10);
        box.addView(answer, alp);

        Button send = Util.btn(this, "问它（给同一份操作指引）");
        send.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            answer.setText(BotGuide.answer());       // 不看输入内容，永远同一份
            ask.setText("");
            try { Util.toast(MainActivity.this, "已给出完整操作指引"); } catch (Throwable ignore) {}
        }});
        box.addView(send, new LinearLayout.LayoutParams(-1, -2));

        box.addView(Util.section(this, "快捷打开"));
        for (final String[] s : BotGuide.SHORTCUTS) {
            Button b = Util.ghost(this, s[0] + "  ▸");
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                botShortcut(s[1]);
            }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle(BotGuide.TITLE).setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    /** 0.121：打开指定文件并自动弹出编辑器；「打开文件」与新建文件共用。 */
    private void openInEditor(String path) {
        try {
            Intent i = new Intent(MainActivity.this, ViewerActivity.class);
            i.putExtra("path", path);
            i.putExtra("autoEdit", true);
            startActivity(i);
        } catch (Throwable e) { Util.toast(this, "编辑器打不开：" + e.getMessage()); }
    }

    /**
     * 0.121：新建文件 —— 名字与后缀分开填，拼出来文件名一定带后缀。
     * 外层 ScrollView + 固定 px 字号，沿用 0.102 / 0.106 的规矩，大字体不爆版。
     */
    private void createFileDialog() {
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "📝 新建文件", 18, Util.TEXT));
        box.addView(Util.tv(this, FileCreate.note(), 10, Util.SUB));

        final EditText name = Util.edit(this, "文件名（不用带后缀，例：作者的笔记）");
        name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 14));
        box.addView(name);
        final EditText ext = Util.edit(this, "后缀（例：txt / html / md）");
        ext.setText("txt");
        ext.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 14));
        box.addView(ext);

        final EditText content = new EditText(this);
        content.setHint("初始内容（可留空，建好后直接在这里编辑）");
        content.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 13));
        content.setTextColor(Util.TEXT);
        content.setGravity(android.view.Gravity.TOP);
        content.setSingleLine(false);
        content.setMinLines(6);
        content.setMaxLines(10);
        content.setBackgroundDrawable(Util.box(Util.CARD, Util.LINE, Util.dp(this, 12)));
        int p = Util.dp(this, 12);
        content.setPadding(p, p, p, p);
        content.setText(FileCreate.initialContent("txt"));

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        for (final String[] e : FileCreate.EXTS) {
            if (e[1].length() == 0) continue;
            Button b = Util.ghost(this, "." + e[1]);
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 11));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                ext.setText(e[1]);
                // 用户没自己改过内容就跟着换骨架；改过就不动，绝不覆盖已写的字
                String cur = content.getText().toString();
                boolean untouched = cur.length() == 0;
                for (String[] x : FileCreate.EXTS)
                    if (x[1].length() > 0 && cur.equals(FileCreate.initialContent(x[1]))) untouched = true;
                if (untouched) content.setText(FileCreate.initialContent(e[1]));
            }});
            quick.addView(b);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.addView(quick);
        box.addView(hs);
        box.addView(Util.tv(this, "点后缀按钮会换初始骨架；名字里已带后缀不会重复拼，重名自动加 -2 不覆盖。", 10, Util.SUB));
        box.addView(content);

        final AlertDialog[] holder = new AlertDialog[1];
        Button go = Util.btn(this, "✅ 创建并直接编辑");
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String n = name.getText().toString().trim();
            String e = ext.getText().toString().trim();
            String preview = FileCreate.buildFileName(n, e);
            java.io.File f = null; boolean publicOk = true;
            try { f = FileCreate.write(Store.publicDir(), n, e, content.getText().toString()); }
            catch (Throwable ex) {
                publicOk = false;
                try { f = FileCreate.write(FileCreate.fallbackDir(getFilesDir()), n, e,
                        content.getText().toString()); }
                catch (Throwable ex2) { Util.toast(MainActivity.this, "创建失败：" + ex2.getMessage()); return; }
            }
            final java.io.File out = f;
            if (holder[0] != null) holder[0].dismiss();
            MicroLog.event("新建文件 " + preview);
            OpLog.add("新建文件 " + out.getName());
            Util.toast(MainActivity.this, "已创建 " + out.getName()
                    + (publicOk ? "（手机 Download 目录）" : "（公共目录写不了，已存到 App 私有目录）")
                    + " · 现在可以直接编辑");
            openInEditor(out.getAbsolutePath());
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));

        Button qr = Util.ghost(this, "🔳 把当前内容生成二维码给扫码页扫");
        qr.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Util.dp(this, 12));
        qr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String txt = content.getText().toString();
            if (txt.length() == 0) txt = FileCreate.buildFileName(name.getText().toString(), ext.getText().toString());
            if (holder[0] != null) holder[0].dismiss();
            Intent i = new Intent(MainActivity.this, QrScanActivity.class);
            i.putExtra(QrScanActivity.EXTRA_GEN_TEXT, txt);
            startActivityForResult(i, REQ_QR_SCAN);
        }});
        box.addView(qr, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        holder[0] = new AlertDialog.Builder(this).setTitle("📝 新建文件")
                .setView(sv).setNegativeButton("取消", null).show();
    }

    private void botShortcut(String id) {
        try {
            if ("menu".equals(id)) menuDialog();
            else if ("settings".equals(id)) settingsDialog();
            else if ("theme".equals(id)) themeDialog();
            else if ("html".equals(id)) startActivity(new Intent(MainActivity.this, HtmlTutorialActivity.class));
            else if ("qr".equals(id)) startActivityForResult(new Intent(MainActivity.this, QrScanActivity.class), REQ_QR_SCAN);
            else if ("translate".equals(id)) translatePageDialog();
            else if ("changelog".equals(id)) changelogDialog();
            else if ("network".equals(id)) networkDialog();
            else if ("fulllog".equals(id)) fullLogDialog();
            else if ("preview".equals(id)) pickFileForPreview(-1);
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    /* ==================== 0.50：助手双路径 / Pages 操作 ==================== */

    /* ==================== 0.51：只填一次用户名 ==================== */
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

    private byte[] readAssetBytes(String name) {
        java.io.InputStream in = null;
        try {
            in = getAssets().open(name);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            return bo.toByteArray();
        } catch (Throwable e) { return new byte[0]; }
        finally { Util.close(in); }
    }

    private String token() { return Prefs.raw(this, "githubToken", "").trim(); }
    private boolean hasToken() { return GitHubApi.looksToken(token()); }

    /** API 回调统一切回主线程展示，网络全在 daemon 线程（GitHubApi 内部） */
    private GitHubApi.Cb apiCb() {
        return new GitHubApi.Cb() {
            public void ok(final String title, final String body) {
                ui(new Runnable() { public void run() { devInfo(title, body); }});
            }
            public void err(final String title, final String body) {
                ui(new Runnable() { public void run() { devInfo(title, body); }});
            }
        };
    }

    /** 令牌直连：选一次文件，App 直接 PUT 到仓库，完全不点网页按钮 */
    private void apiUpload(String owner, String repo, String path, byte[] bs) {
        OpLog.add("API 直传 " + path + " → " + owner + "/" + repo);
        if (!hasToken()) { Util.toast(this, "没填令牌：已用网页全自动模式，不用管令牌"); return; }
        GitHubApi.putFile(owner, repo, path, bs,
                "Add " + path + " via WanWeiJu Browser", token(), apiCb());
    }

    /** 令牌直连：创建仓库 → 可选自动发布内置官网 */
    private void apiCreateThenPublish(final String name, final String desc,
                                      final boolean priv, final boolean site) {
        final String tk = token();
        GitHubApi.createRepo(name, desc, priv, tk, new GitHubApi.Cb() {
            public void ok(String t1, String b1) {
                if (site) {
                    final String o = ghAssistOwner.length() > 0 ? ghAssistOwner : "";
                    byte[] bs = readAssetBytes("wwj_site_index.html");
                    GitHubApi.putFile(o.length() > 0 ? o : name, name, GitHubPages.INDEX, bs,
                            "Add index.html via WanWeiJu Browser", tk, apiCb());
                    GitHubApi.enablePages(o.length() > 0 ? o : name, name, tk, apiCb());
                }
                final String body = b1;
                ui(new Runnable() { public void run() { devInfo("仓库已创建", body); }});
            }
            public void err(final String t1, final String b1) {
                ui(new Runnable() { public void run() { devInfo(t1, b1); }});
            }
        });
    }

    /**
     * 0.50：一键发布内置官网 / 404 页面。
     * 有令牌 → 官方 REST API 直接提交，连网页都不打开；
     * 无令牌 → 网页全自动：自动进新建文件页、自动填内容、自动点提交、自动开 Pages。
     */
    private void startSiteFlow(final String u, final String r, final String file,
                               final String asset, final boolean thenPages) {
        OpLog.add("一键发布 " + file + " 到 " + u + "/" + r);
        byte[] bs = readAssetBytes(asset);
        String content = Util.decode(bs);
        if (content.length() == 0) { Util.toast(this, "内置页面读取失败"); return; }
        ghAssistOwner = u; ghAssistRepo = r;
        ghSiteFile = file; ghSiteContent = content;
        ghAutoCommit = true; ghCreatePending = false; ghAfterCreate = false;
        if (hasToken()) {
            GitHubApi.putFile(u, r, file, bs,
                    "Add " + file + " via WanWeiJu Browser", token(), apiCb());
            if (thenPages) GitHubApi.enablePages(u, r, token(), apiCb());
            showSiteResult(u, r, true);
            return;
        }
        ghFlow = thenPages ? FLOW_PUBLISH : FLOW_SITEFILE;
        ghStage = STAGE_GO_NEW;
        ghAssistMode = GitHubHelper.MODE_NEW_FILE;
        ghFillName = ""; ghFillContent = "";
        openUrl(GitHubHelper.repoUrl(u, r));
        Util.toast(this, "正在打开 " + u + "/" + r + "，随后自动发布 " + file);
    }

    private void showSiteResult(String u, String r, boolean api) {
        String url = GitHubPages.siteUrl(u, r);
        devInfo("官网发布流程已启动",
                (api ? "已用官方 REST API 直接提交文件" : "已启动网页全自动流程")
              + "\n仓库：" + u + "/" + r
              + "\n站点地址：" + url
              + "\n\n首次部署可能要等 1–10 分钟；项目站点入口必须是根目录 index.html。"
              + "\n把 万维局浏览器.apk 放在同一仓库根目录，官网的「直接下载 APK」按钮就能用。");
    }

    /** 0.50：官网 / 404 一键发布表单，仓库地址明文可复制 */
    private void publishSiteDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "一键发布官网到 GitHub Pages", 18, Util.TEXT));
        TextView lead = Util.tv(this, "不用选文件、不用点 Add file、不用点 Commit changes；"
                + "填完两个必填项，剩下 App 全做完。", 12, Util.SUB);
        lead.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 14));
        box.addView(lead);

        final EditText user = Util.plainEdit(this, "GitHub 用户名 *（例如 123gly123）");
        user.setText(Prefs.raw(this, "githubUser", ""));
        box.addView(user, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, "只需填一次 GitHub 用户名；仓库名按官方规则自动推导，想换直接改下面一栏。", 11, Util.SUB));
        final EditText repo = Util.plainEdit(this, "仓库名称 *（例如 wanwei）");
        repo.setText(Prefs.raw(this, "githubRepo", ""));
        // 0.51：仓库名留空就按官方用户站点规则自动推导，用户只需输入一次用户名
        if (repo.getText().toString().trim().length() == 0) {
            String ar = GitHubHelper.siteRepoFor(user.getText().toString().trim());
            if (ar.length() > 0) repo.setText(ar);
        }
        box.addView(repo, new LinearLayout.LayoutParams(-1, -2));
        final TextView card = Util.addressCard(this,
                GitHubHelper.repoUrl(user.getText().toString(), repo.getText().toString()));
        box.addView(card);
        box.addView(Util.tv(this, "↑ 仓库地址是明文、可长按复制；只有访问令牌才用密码样式。", 11, Util.SUB));
        android.text.TextWatcher watch = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                card.setText(GitHubHelper.repoUrl(user.getText().toString(),
                        ghRepoFor(user.getText().toString(), repo.getText().toString())));
            }
            public void afterTextChanged(android.text.Editable s) {}
        };
        user.addTextChangedListener(watch); repo.addTextChangedListener(watch);

        box.addView(Util.section(this, "会自动做这些事"));
        box.addView(stepCard(GitHubHelper.webSteps(GitHubHelper.MODE_NEW_FILE)
                + "\n\n" + GitHubPages.guide()));
        box.addView(Util.tv(this, GitHubHelper.note(), 11, Util.SUB));

        Button go = Util.btn(this, "🚀 发布内置官网 index.html（免选文件）");
        go.setTextSize(15);
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim(), r = ghRepoFor(u, repo.getText().toString());
            if (!GitHubHelper.validOwner(u)) { Util.toast(MainActivity.this, "请填 GitHub 用户名"); return; }
            if (!GitHubHelper.validRepoName(r)) { Util.toast(MainActivity.this, "请填仓库名称"); return; }
            saveOneUser(u);
            Prefs.setRaw(MainActivity.this, "githubRepo", r);
            ghAssistOwner = u; ghAssistRepo = r;
            startSiteFlow(u, r, GitHubPages.INDEX, "wwj_site_index.html", true);
        }});
        box.addView(go, new LinearLayout.LayoutParams(-1, -2));
        Button f404 = Util.ghost(this, "顺手加一个自定义 404 页面（根目录 404.html）");
        f404.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim(), r = ghRepoFor(u, repo.getText().toString());
            if (!GitHubHelper.validOwner(u) || !GitHubHelper.validRepoName(r)) {
                Util.toast(MainActivity.this, "先填对用户名和仓库名称"); return;
            }
            startSiteFlow(u, r, GitHubPages.NOT_FOUND, "wwj_site_404.html", false);
        }});
        box.addView(f404, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("一键发布官网").setView(sv)
                .setNegativeButton("取消", null).show();
    }

    /** 0.50：Pages 操作面板，依据 pages.github.com 文档目录 */
    private void pagesDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "GitHub Pages 操作", 18, Util.TEXT));
        final EditText user = Util.plainEdit(this, "GitHub 用户名");
        user.setText(Prefs.raw(this, "githubUser", ""));
        box.addView(user, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, "只需填一次 GitHub 用户名；仓库名按官方规则自动推导，想换直接改下面一栏。", 11, Util.SUB));
        final EditText repo = Util.plainEdit(this, "仓库名称");
        repo.setText(Prefs.raw(this, "githubRepo", ""));
        // 0.51：仓库名留空就按官方用户站点规则自动推导，用户只需输入一次用户名
        if (repo.getText().toString().trim().length() == 0) {
            String ar = GitHubHelper.siteRepoFor(user.getText().toString().trim());
            if (ar.length() > 0) repo.setText(ar);
        }
        box.addView(repo, new LinearLayout.LayoutParams(-1, -2));
        final TextView card = Util.addressCard(this,
                GitHubHelper.repoUrl(user.getText().toString(), repo.getText().toString()));
        box.addView(card);

        final String[] pair = new String[] { user.getText().toString().trim(),
                ghRepoFor(user.getText().toString().trim(), repo.getText().toString()) };
        android.text.TextWatcher watch = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                pair[0] = user.getText().toString().trim();
                pair[1] = ghRepoFor(pair[0], repo.getText().toString());
                card.setText(GitHubHelper.repoUrl(pair[0], ghRepoFor(pair[0], pair[1])));
            }
            public void afterTextChanged(android.text.Editable s) {}
        };
        user.addTextChangedListener(watch); repo.addTextChangedListener(watch);

        box.addView(Util.section(this, "可自动做的操作"));
        box.addView(stepCard(GitHubPages.guide()));

        Button enable = Util.ghost(this, "① 配置发布源：main / (root) → Save");
        enable.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!ready(pair)) return;
            if (hasToken()) { GitHubApi.enablePages(pair[0], pair[1], token(), apiCb()); showSiteResult(pair[0], pair[1], true); return; }
            ghAssistOwner = pair[0]; ghAssistRepo = pair[1];
            ghPagesAction = "enable"; ghFlow = FLOW_SITEFILE; ghStage = STAGE_PAGES;
            openUrl(GitHubPages.settingsPagesUrl(pair[0], pair[1]));
        }});
        box.addView(enable, new LinearLayout.LayoutParams(-1, -2));

        final EditText domain = Util.plainEdit(this, "自定义域（例如 www.example.com）");
        box.addView(domain, new LinearLayout.LayoutParams(-1, -2));
        Button d = Util.ghost(this, "② 填自定义域并 Save（DNS 记录要作者自己配）");
        d.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String dm = domain.getText().toString().trim();
            if (!ready(pair) || dm.length() == 0) { Util.toast(MainActivity.this, "先填仓库与域名"); return; }
            ghAssistOwner = pair[0]; ghAssistRepo = pair[1];
            ghPagesAction = "domain"; ghPagesDomain = dm; ghFlow = FLOW_SITEFILE; ghStage = STAGE_PAGES;
            openUrl(GitHubPages.settingsPagesUrl(pair[0], pair[1]));
            devInfo("自定义域 · DNS 还要自己配", GitHubPages.dnsNote());
        }});
        box.addView(d, new LinearLayout.LayoutParams(-1, -2));

        Button https = Util.ghost(this, "③ 勾选 Enforce HTTPS");
        https.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!ready(pair)) return;
            ghAssistOwner = pair[0]; ghAssistRepo = pair[1];
            ghPagesAction = "https"; ghFlow = FLOW_SITEFILE; ghStage = STAGE_PAGES;
            openUrl(GitHubPages.settingsPagesUrl(pair[0], pair[1]));
        }});
        box.addView(https, new LinearLayout.LayoutParams(-1, -2));

        Button unpub = Util.ghost(this, "④ 取消发布站点（会删除当前部署，需二次确认）");
        unpub.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!ready(pair)) return;
            LinearLayout warn = new LinearLayout(MainActivity.this);
            warn.setOrientation(LinearLayout.VERTICAL);
            int wp = Util.dp(MainActivity.this, 18);
            warn.setPadding(wp, wp, wp, wp);
            warn.addView(Util.tv(MainActivity.this,
                    "官方说明：取消发布会删除当前部署，站点会下线。确定继续？", 14, Util.TEXT));
            new AlertDialog.Builder(MainActivity.this).setTitle("取消发布 Pages 站点")
                .setView(warn)
                .setPositiveButton("继续", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dlg, int w) {
                        ghAssistOwner = pair[0]; ghAssistRepo = pair[1];
                        ghPagesAction = "unpublish"; ghFlow = FLOW_SITEFILE; ghStage = STAGE_PAGES;
                        openUrl(GitHubPages.settingsPagesUrl(pair[0], pair[1]));
                    }}).setNegativeButton("取消", null).show();
        }});
        box.addView(unpub, new LinearLayout.LayoutParams(-1, -2));

        Button docs = Util.ghost(this, "📚 pages.github.com 文档依据 / DNS 说明");
        docs.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            devInfo("GitHub Pages · 文档依据",
                    GitHubPages.sources() + "\n\n" + GitHubPages.dnsNote()
                  + "\n\n" + GitHubPages.note());
        }});
        box.addView(docs, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("GitHub Pages 操作").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    private boolean ready(String[] pair) {
        if (!GitHubHelper.validOwner(pair[0]) || !GitHubHelper.validRepoName(pair[1])) {
            Util.toast(this, "请填对 GitHub 用户名与仓库名称"); return false;
        }
        return true;
    }

    /** 0.50：令牌直连设置。密码样式**只用于令牌**，仓库地址一律明文 */
    /** 0.143：从零调用死代码恢复为自包含的「GitHub 上传文件」面板。
     *  用户名 / 仓库名 / 令牌都在这一个框里填，不再依赖 0.120 下线的助手面板。 */
    private void tokenDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18); box.setPadding(p, p, p, p);
        box.addView(Util.tv(this, "⬆ GitHub 上传文件 / 令牌直连", 18, Util.TEXT));
        TextView n = Util.tv(this, GitHubUpload.note(), 11, Util.SUB);
        n.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 12));
        box.addView(n);

        final EditText user = Util.plainEdit(this, "GitHub 用户名（例如 123gly123）");
        user.setText(Prefs.raw(MainActivity.this, "githubUser", ""));
        box.addView(user, new LinearLayout.LayoutParams(-1, -2));
        final EditText repo = Util.plainEdit(this, "仓库名（例如 wwk-browser-app）");
        repo.setText(ghRepoFor(Prefs.raw(MainActivity.this, "githubUser", ""),
                     Prefs.raw(MainActivity.this, "githubRepo", "")));
        box.addView(repo, new LinearLayout.LayoutParams(-1, -2));

        final EditText ed = Util.tokenEdit(this, "GitHub 访问令牌（ghp_ / github_pat_）");
        ed.setText(token());
        box.addView(ed, new LinearLayout.LayoutParams(-1, -2));
        final CheckBox show = check("显示令牌", false);
        box.addView(show);
        show.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                Util.showToken(ed, v);
            }
        });
        Button save = Util.btn(this, "保存（只存本机）");
        save.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim(), r = repo.getText().toString().trim();
            String t = ed.getText().toString().trim();
            Prefs.setRaw(MainActivity.this, "githubUser", u);
            Prefs.setRaw(MainActivity.this, "githubRepo", r);
            Prefs.setRaw(MainActivity.this, "githubToken", t);
            ghAssistOwner = u; ghAssistRepo = r;
            Util.toast(MainActivity.this, hasToken()
                ? "已保存：用户名 / 仓库名 / 令牌，助手将走 API 直连"
                : "已保存用户名与仓库名；没填像样的令牌，走免令牌网页全自动");
        }});
        box.addView(save, new LinearLayout.LayoutParams(-1, -2));
        Button clear = Util.ghost(this, "一键清除令牌（退回免令牌网页全自动）");
        clear.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Prefs.setRaw(MainActivity.this, "githubToken", "");
            ed.setText("");
            Util.toast(MainActivity.this, "令牌已清除");
        }});
        box.addView(clear, new LinearLayout.LayoutParams(-1, -2));

        Button pick = Util.ghost(this, "🔑 用令牌直传一个文件到仓库（选一次即可）");
        pick.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            String u = user.getText().toString().trim(), r = repo.getText().toString().trim();
            String problem = GitHubUpload.validate(ed.getText().toString(), u, r, "index.html", 1);
            if (problem != null) { Util.toast(MainActivity.this, problem); return; }
            Prefs.setRaw(MainActivity.this, "githubUser", u);
            Prefs.setRaw(MainActivity.this, "githubRepo", r);
            Prefs.setRaw(MainActivity.this, "githubToken", ed.getText().toString().trim());
            ghAssistOwner = u; ghAssistRepo = r;
            pickFile(REQ_API_FILE);
        }});
        box.addView(pick, new LinearLayout.LayoutParams(-1, -2));
        Button pv = Util.ghost(this, "👁 先预览要传的文件（文本 / 视频）");
        pv.setTextSize(13);
        pv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            pickFileForPreview(2);
        }});
        box.addView(pv, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, "最小权限：细粒度令牌给目标仓库 Contents(读写) + Pages(读写)；"
                + "创建仓库还需「创建仓库」权限。不需要删除仓库等权限。"
                + "\n文件上限 2 MiB；路径是仓库内相对路径（如 index.html / docs/a.txt）。"
                + "\n爬虫仍是 0.139 起的零 API 只读链路，写文件才用这里的 REST PUT。", 11, Util.SUB));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("GitHub 上传文件").setView(sv)
                .setNegativeButton("关闭", null).show();
    }

    private void injectPages(WebView view) {
        String a = ghPagesAction;
        if ("domain".equals(a)) injectJs(view, GitHubPages.domainJs(ghPagesDomain));
        else if ("https".equals(a)) injectJs(view, GitHubPages.httpsJs());
        else if ("unpublish".equals(a)) injectJs(view, GitHubPages.unpublishJs());
        else if ("siteok".equals(a)) injectJs(view, GitHubPages.siteOkJs(ghAssistOwner, ghAssistRepo));
        else injectJs(view, GitHubPages.enableJs());
        if (ghFlow == FLOW_PUBLISH && "enable".equals(a))
            injectJs(view, GitHubPages.siteOkJs(ghAssistOwner, ghAssistRepo));
        ghPagesAction = "";
        ghFlow = FLOW_NONE; ghStage = STAGE_DONE;
    }

    /**
     * 0.50：助手只在助手激活且当前是 GitHub 页时注入。
     * 顺序：官网仓库页 → 自动进添加文件页 → 自动填内容 → 自动点 Commit changes
     *       → 自动进 Settings/Pages 配置发布源。
     * 404 页只给提示卡，绝不继续导航、绝不弹选择器、绝不翻译。
     */
    private void maybeInjectGhAssist(WebView view, String url) {
        if (view == null || url == null || !GitHub.isGithub(url)) return;
        try {
            String title = "";
            try { title = view.getTitle(); } catch (Throwable ignore) {}
            String[] repo = GitHubHelper.parseRepoUrl(url);
            boolean repoPage = repo != null && !url.contains("/new/")
                    && !url.contains("/upload/")
                    && !url.startsWith("https://github.com/new");

            if (GitHubHelper.is404Title(title)) {
                injectJs(view, GitHubHelper.notFoundJs(ghAssistOwner, ghAssistRepo));
                return;
            }
            // 0.50：Pages 设置页，独立操作也要能注入（放在 flow 判空之前）
            if (url.contains("/settings/pages")) {
                injectPages(view);
                return;
            }
            if (ghCreatePending && url.startsWith("https://github.com/new")) {
                injectJs(view, GitHubHelper.createAssistJs(ghCreateReadme));
                injectJs(view, GitHubHelper.autoCreateRepoJs(ghWebAutoCreate));
                ghCreatePending = false;
                return;   // ghAfterCreate 保留，等创建成功后跳回仓库页
            }
            if (ghAfterCreate && repoPage) {
                ghAfterCreate = false;
                ghAssistOwner = repo[0]; ghAssistRepo = repo[1];
                ghAssistMode = GitHubHelper.MODE_UPLOAD;
                injectJs(view, GitHubHelper.goAddFileJs(ghAssistMode, "main"));
                return;
            }
            if (ghAssistMode < 0 && ghFlow == FLOW_NONE) return;
            if (url.contains("/upload/") || url.contains("/new/")) {
                injectJs(view, GitHubHelper.fileBridgeJs());
                if (ghSiteContent.length() > 0) {
                    // 内置官网 / 404：内容由 App 直接填好，已就绪 → 可以自动点提交
                    injectJs(view, GitHubHelper.fillNewFileJs(ghSiteFile, ghSiteContent));
                    injectJs(view, "window.__wwjFileReady=1;");
                    if (ghAutoCommit)
                        injectJs(view, GitHubHelper.autoClickJs(ghAssistMode,
                                "Add " + ghSiteFile + " via WanWeiJu Browser"));
                } else if (ghFillName.length() > 0) {
                    injectJs(view, GitHubHelper.fillNewFileJs(ghFillName, ghFillContent));
                    injectJs(view, "window.__wwjFileReady=1;");
                    if (ghAutoCommit)
                        injectJs(view, GitHubHelper.autoClickJs(ghAssistMode,
                                "Add " + ghFillName + " via WanWeiJu Browser"));
                } else if (ghAssistMode == GitHubHelper.MODE_UPLOAD) {
                    // 0.51：默认「选完先看一下」—— 文本看字、视频先播，确认后才提交。
                    // 表单里可关掉预览，回到 0.50 的选完直达（兼容旧路径）。
                    if (Prefs.raw(MainActivity.this, "previewFirst", "1").equals("1"))
                        pickFileForPreview(ghAssistMode == GitHubHelper.MODE_UPLOAD ? 0 : 1);
                    else
                        pickFile(ghAssistMode == GitHubHelper.MODE_UPLOAD ? REQ_WEB_FILE : REQ_GH_FILE);
                }
                ghStage = (ghFlow == FLOW_PUBLISH) ? STAGE_GO_PAGES : STAGE_DONE;
                ghAssistMode = -1;
            } else if (repoPage) {
                if (ghStage == STAGE_GO_PAGES) {
                    ghStage = STAGE_PAGES; ghPagesAction = "enable";
                    try { MicroLog.pageOpenIfNew(GitHubPages.settingsPagesUrl(ghAssistOwner, ghAssistRepo)); } catch (Throwable ignore) {}
view.loadUrl(GitHubPages.settingsPagesUrl(ghAssistOwner, ghAssistRepo));
                } else {
                    injectJs(view, GitHubHelper.goAddFileJs(ghAssistMode, "main"));
                }
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); }
    }

    private void devRun(int which) {
        try {
            switch (which) {
                case 0: devInfo("运行时状态", devRuntime()); break;
                case 1: crashLogDialog(); break;
                case 2: changelogDialog(); break;
                case 3: timingDialog(); break;
                case 4: devInfo("翻译桥 / 后台补翻",
                        "同步桥（纯离线，毫秒级）：" + TranslateBridge.total() + " 条中 "
                      + (TranslateBridge.total() - TranslateBridge.uncovered()) + " 条有译文 / "
                      + TranslateBridge.uncovered() + " 条未覆盖\n"
                      + TranslateBridge.note() + "\n\n" + AsyncTranslate.describe()
                      + "\n\n0.40 起网络全在后台线程，JS 不再同步等端点 → 不卡死、离线译文立刻可见。"); break;
                case 5: networkDialog(); break;
                case 6: SearchCache.clear(); Util.toast(this, "搜索缓存已清"); break;
                case 7: forceProxyHosts.clear(); Dns.clear(); Util.toast(this, "DNS 缓存与代理误标已清"); break;
                case 8: AsyncTranslate.clearCache(); Util.toast(this, "后台补翻缓存已清（离线词库不动）"); break;
                case 9:
                    forceProxyHosts.clear(); bareNav = true;
                    if (curTab < tabs.size() && tabs.get(curTab).bv != null)
                        { MicroLog.pageOpenIfNew(curUrl()); tabs.get(curTab).bv.load(curUrl()); }
                    Util.toast(this, "已走裸通道重载（加载完自动恢复）"); break;
                case 10: System.gc(); Util.toast(this, "已请求 GC"); break;
                case 11:
                    Peak.setForced(!Peak.forced());
                    Util.toast(this, Peak.forced() ? "已强制晚高峰优化" : "已取消强制晚高峰"); break;
                case 12:
                    Prefs.setKernel(this, Kernel.CUSTOM);
                    Util.toast(this, "已切自研 WWK：新标签生效，可能全文本 / 白屏"); break;
                case 13:
                    Prefs.setKernel(this, Kernel.SYSTEM);
                    Util.toast(this, "已切系统 WebView：新标签生效"); break;
                case 14: {
                    final EditText ed = Util.edit(this, "document.title");
                    new AlertDialog.Builder(this).setTitle("向当前页注入 JS")
                        .setView(ed)
                        .setPositiveButton("执行", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                WebView wv = devWv();
                                if (wv == null) { Util.toast(MainActivity.this, "当前没有网页"); return; }
                                injectJs(wv, ed.getText().toString());
                                Util.toast(MainActivity.this, "已注入");
                            }
                        }).setNegativeButton("取消", null).show();
                    break;
                }
                case 15:
                    // 编译用的 android.jar 较老，反射调用，低版本不存在就跳过
                    try {
                        java.lang.reflect.Method m = android.webkit.WebView.class.getMethod(
                                "setWebContentsDebuggingEnabled", boolean.class);
                        m.invoke(null, Boolean.TRUE);
                        Util.toast(this, "已开启 WebView 远程调试（chrome://inspect 可看）");
                    } catch (Throwable e) {
                        Util.toast(this, "当前系统 WebView 不支持远程调试");
                    }
                    break;
                case 16:
                    try { Thread.sleep(8000L); } catch (Throwable ignore) {}
                    Util.toast(this, "主线程阻塞 8 秒结束"); break;
                case 17:
                    throw new RuntimeException("DevMode crash test · 用来验证崩溃日志是否写得下");
                case 18:
                    Prefs.clearAll(this);
                    Prefs.setDevMode(this, true);     // 调试入口保留，别把自己锁在外面
                    refreshHotPrefs();
                    Util.toast(this, "全部设置已清空（开发者模式保留）"); break;
                case 19: githubRepoDialog(); break;
                case 20: githubCreateDialog(); break;
                case 21: {
                    int m = Theme.mode(this);
                    Theme.setMode(this, m == Theme.FOLLOW ? Theme.LIGHT : m == Theme.LIGHT ? Theme.DARK : Theme.FOLLOW);
                    Util.toast(this, "外观 → " + Theme.label(this) + "（界面重建）");
                    recreate(); break;
                }
                case 22: devInfo("DNS 查询记录 · " + Dns.queryCount() + " 条", Dns.queryText()); break;
                case 23: devCookieDialog(); break;
                case 24:
                    DevMode.setEnabled(this, false); DevMode.reset();
                    Util.toast(this, DevMode.toastOff()); break;
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); throw new RuntimeException(e); }
    }

    /** 0.73：开发者面板看当前页 Cookie。只读，不导出、不上传、不写回。 */
    private void devCookieDialog() {
        String u = curUrl() == null ? "" : curUrl();
        String ck = "";
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            ck = cm.getCookie(u);
        } catch (Throwable e) { ck = ""; }
        String body = "当前页：" + (u.length() == 0 ? "（没有打开的网页）" : u) + "\n\n"
            + (ck == null || ck.length() == 0
                ? "这一页没有可见 Cookie（或站点没设置 Cookie）。"
                : ck.replace("; ", ";\n"))
            + "\n\n如实说明：CookieManager 只给得出当前页可见的 Cookie；"
            + "HttpOnly、分区 Cookie 与第三方存储由系统 WebView 管理，App 拿不到也不导出。"
            + "这里只在本机显示，不复制外发、不上传、不写回。";
        devInfo("Cookie 列表（只读）", body);
    }

    /** 0.77：网页打开 · 微秒时间戳查看器，按起止微秒筛「这段时间打开了哪些网页」 */
    private void microLogDialog() {
        // 0.78 兜底：若本次会话确实开着网页却一条网页记录都没有（旧入口漏记 / 进程重启），
        // 补一条明确标注的「当前页」记录，时间为补记时刻，不假装是真实打开时刻。
        try {
            if (MicroLog.pageCount() == 0) {
                String u = curUrl();
                if (u != null && (u.startsWith("http://") || u.startsWith("https://")))
                    MicroLog.pageRestore(u);
            }
        } catch (Throwable ignore) {}
        LinearLayout box = padBox();
        box.addView(Util.tv(this, "🕒 打开网页 · " + MicroLog.pageCount() + " 次（精确到秒 + 微秒余量）", 16, Util.TEXT));
        box.addView(Util.tv(this, MicroLog.note(), 10, Util.SUB));
        final EditText from = Util.edit(this, "起点绝对微秒（留空不限）");
        final EditText to = Util.edit(this, "终点绝对微秒（留空不限）");
        from.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        to.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        box.addView(from, new LinearLayout.LayoutParams(-1, -2));
        box.addView(to, new LinearLayout.LayoutParams(-1, -2));
        final TextView out = Util.tv(this, MicroLog.pageText(), 10, Util.TEXT);
        out.setTextIsSelectable(true);
        int p = Util.dp(this, 8); out.setPadding(p, p, p, p);
        final ScrollView sv = new ScrollView(this); sv.addView(out);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button q = Util.ghost(this, "查区间");
        q.setTextSize(11);
        q.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            long a = -1, b = -1;
            try { a = Long.parseLong(from.getText().toString().trim()); } catch (Throwable ignore) {}
            try { b = Long.parseLong(to.getText().toString().trim()); } catch (Throwable ignore) {}
            out.setText(MicroLog.pageRangeText(a, b));
            sv.scrollTo(0, 0);
        }});
        row.addView(q, new LinearLayout.LayoutParams(0, -2, 1));
        Button all = Util.ghost(this, "全部网页（新→旧）");
        all.setTextSize(11);
        all.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            out.setText(MicroLog.pageText()); sv.scrollTo(0, 0);
        }});
        row.addView(all, new LinearLayout.LayoutParams(0, -2, 1));
        Button axis = Util.ghost(this, "内部时间轴");
        axis.setTextSize(11);
        axis.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            out.setText("【内部调试时间轴 · 不只是网页】\n\n" + MicroLog.text());
            sv.scrollTo(0, 0);
        }});
        row.addView(axis, new LinearLayout.LayoutParams(0, -2, 1));
        Button clr = Util.ghost(this, "清空");
        clr.setTextSize(11);
        clr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            MicroLog.clear(); out.setText(MicroLog.pageText()); sv.scrollTo(0, 0);
        }});
        row.addView(clr, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, "基准绝对微秒 " + MicroLog.baseUs()
                + " · 当前 " + MicroLog.nowUs() + " μs · " + MicroLog.clock(MicroLog.nowUs()),
                10, Util.SUB));
        int h = Math.min(Util.dp(this, 420),
                (int) (getResources().getDisplayMetrics().heightPixels * 0.58f));
        box.addView(sv, new LinearLayout.LayoutParams(-1, h));
        new AlertDialog.Builder(this).setTitle("打开网页 · 时间戳（精确到秒）").setView(box)
            .setPositiveButton("关闭", null).show();
    }

    private void devInfo(String title, String body) {
        TextView tv = Util.tv(this, body, 11, Util.TEXT);
        tv.setTextIsSelectable(true);
        int p = Util.dp(this, 14); tv.setPadding(p, p, p, p);
        ScrollView s = new ScrollView(this); s.addView(tv);
        new AlertDialog.Builder(this).setTitle(title).setView(s)
            .setPositiveButton("关闭", null).show();
    }

    private void aboutDialog() {
        final String u = Prefs.myWork(this);
        LinearLayout box = padBox();
        TextView h = Util.tv(this, "万维局浏览器", 20, Util.TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(h);
        box.addView(Util.tv(this, "当前版本 v" + Changelog.CURRENT + " · " + Changelog.CURRENT_TIME
                + " · 共 " + Changelog.size() + " 版更新日志", 12, Util.ACCENT));
        box.addView(Util.tv(this, "本版更新：" + Changelog.latestSummary(), 11, Util.SUB));
        TextView v = Util.tv(this, "version " + Changelog.CURRENT + " · 全天加速 / 主文档绝不代发 / 开发者面板修好\nWWK + 自研 JS 内核 · 无广告、无热点信息流", 12, Util.SUB);
        v.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        // 0.40：像 Android 一样连点版本号 8 次开启开发者模式。
        // 第 4 次在底部 Toast「再点 4 次即可进入开发者模式」，第 8 次先弹危险警告。
        v.setClickable(true);
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { onVersionTap(); }
        });
        // 0.69：版本号放在关于页最底部，不放在标题下面，避免谁都能一眼看到去连点
        TextView kn = Util.tv(this, Kernel.note(this, Prefs.kernel(this))
                + "\n" + Kernel.NOTE_024 + "\n" + Kernel.NOTE_025
                + "\n" + Kernel.NOTE_026 + "\n" + Kernel.NOTE_028, 11, Util.SUB);
        kn.setPadding(0, 0, 0, Util.dp(this, 12));
        box.addView(kn);
        box.addView(Util.tv(this, "作者的作品（点按钮才会打开，不会自动弹出）", 12, Util.ACCENT));
        TextView link = Util.tv(this, u, 12, Util.TEXT);
        link.setTextIsSelectable(true);
        link.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        box.addView(link);
        Button legal = Util.ghost(this, "📄 隐私政策 · 用户协议 · 无障碍专项说明（v" + Legal.VERSION + "）");
        legal.setTextSize(12);
        legal.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { legalDialog(); }
        });
        box.addView(legal, new LinearLayout.LayoutParams(-1, -2));
        Button clog = Util.ghost(this, "更新日志 · 每版改了什么 + 时间（" + Changelog.size() + " 版）");
        clog.setTextSize(12);
        clog.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { changelogDialog(); }
        });
        box.addView(clog, new LinearLayout.LayoutParams(-1, -2));
        Button log = Util.ghost(this, "查看上次崩溃日志");
        log.setTextSize(12);
        log.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { crashLogDialog(); }
        });
        box.addView(log, new LinearLayout.LayoutParams(-1, -2));
        Button full = Util.ghost(this, "📖 完整日志（更新 + 运行 + 崩溃，一处看全）");
        full.setTextSize(12);
        full.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { fullLogDialog(); }
        });
        box.addView(full, new LinearLayout.LayoutParams(-1, -2));
        Button hr = Util.ghost(this, "📦 HTML 仓库（导入 HTML 即可运行，默认内置 2 个）");
        hr.setTextSize(12);
        hr.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { startActivity(new Intent(MainActivity.this, HtmlRepoActivity.class)); }
        });
        box.addView(hr, new LinearLayout.LayoutParams(-1, -2));
        Button pv = Util.ghost(this, "👁 预览一个文件（文本 / 视频，先看再传）");
        pv.setTextSize(12);
        pv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { pickFileForPreview(-1); }
        });
        box.addView(pv, new LinearLayout.LayoutParams(-1, -2));
        // 0.69：开发者入口在最底下，且只是版本号这一行；连点 8 次才开
        TextView dv = Util.tv(this, "version " + Changelog.CURRENT, 10, Util.SUB);
        dv.setPadding(0, Util.dp(this, 18), 0, Util.dp(this, 4));
        dv.setClickable(true);
        dv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { onVersionTap(); }
        });
        box.addView(dv);
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("关于").setView(sv)
            .setPositiveButton("打开作者的作品", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { openUrl(u); }
            }).setNegativeButton("关闭", null).show();
    }

    /** 崩了以后把真实堆栈发作者，就能精确定位，不用猜 */
    private void crashLogDialog() {
        final String s = CrashLog.read(this);
        LinearLayout box = padBox();
        TextView t = Util.tv(this, s.length() == 0 ? "没有崩溃记录，说明这版稳住了 👍" : s, 11, Util.TEXT);
        t.setTextIsSelectable(true);
        t.setTypeface(Typeface.MONOSPACE);
        box.addView(t);
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("崩溃日志（长按可复制）").setView(sv)
            .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    CrashLog.clear(MainActivity.this);
                    Util.toast(MainActivity.this, "已清空");
                }
            }).setNeutralButton("完整日志", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { fullLogDialog(); }
            }).setNegativeButton("关闭", null).show();
    }

    private void listDialog(final boolean bookmark) {
        final List<Prefs.Entry> l = bookmark ? Prefs.bookmarks(this) : Prefs.history(this);
        List<String> names = new ArrayList<String>();
        for (Prefs.Entry e : l) names.add(e.title + "\n" + e.url);
        if (names.isEmpty()) names.add(bookmark ? "还没有书签" : "还没有历史");
        new AlertDialog.Builder(this).setTitle(bookmark ? "书签" : "历史")
            .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (which < l.size()) openUrl(l.get(which).url);
                }
            })
            .setPositiveButton(bookmark ? "收藏当前页" : "清空", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (bookmark) {
                        String u = addr.getText().toString().trim();
                        if (u.startsWith("http")) {
                            Prefs.addBookmark(MainActivity.this, shortTitle(u), u);
                            Util.toast(MainActivity.this, "已收藏");
                        } else Util.toast(MainActivity.this, "先打开一个网页");
                    } else {
                        Prefs.clearHistory(MainActivity.this);
                        Util.toast(MainActivity.this, "历史已清空");
                    }
                }
            }).setNegativeButton("关闭", null).show();
    }

    /* ============================ 正文 / 翻译 / 词典 ============================ */
    private void addCurrent() {
        final String u = addr.getText().toString().trim();
        if (!u.startsWith("http")) { Util.toast(this, "先打开一个网页"); return; }
        new Thread(new Runnable() { public void run() {
            try {
                final Index.Doc d = Crawler.fromUrl(u);
                Index.put(MainActivity.this, d);
                lastArticle = d.body;
                runOnUiThread(new Runnable() { public void run() {
                    Util.toast(MainActivity.this, "已入库：" + (d.title.length() > 0 ? d.title : u));
                }});
            } catch (final Exception e) {
                runOnUiThread(new Runnable() { public void run() {
                    Util.toast(MainActivity.this, "入库失败：" + e.getMessage());
                }});
            }
        }}).start();
    }

    private void openArticle() {
        final String u = addr.getText().toString().trim();
        if (!u.startsWith("http")) { Util.toast(this, "先打开一个网页"); return; }
        new Thread(new Runnable() { public void run() {
            try {
                final String t = Net.article(u);
                lastArticle = t;
                runOnUiThread(new Runnable() { public void run() {
                    ScrollView sv = new ScrollView(MainActivity.this);
                    TextView v = Util.tv(MainActivity.this, t, 14, Util.TEXT);
                    v.setTextIsSelectable(true);
                    int p = Util.dp(MainActivity.this, 14);
                    v.setPadding(p, p, p, p);
                    sv.addView(v);
                    new AlertDialog.Builder(MainActivity.this).setTitle("阅读正文 · " + shortTitle(u))
                        .setView(sv).setPositiveButton("翻译", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int x) { translateDialog(t); }
                        }).setNegativeButton("关闭", null).show();
                }});
            } catch (final Exception e) {
                runOnUiThread(new Runnable() { public void run() {
                    Util.toast(MainActivity.this, "抓取失败：" + e.getMessage());
                }});
            }
        }}).start();
    }

    private void translateDialog(String preset) {
        final LinearLayout box = padBox();
        final EditText in = Util.edit(this, "粘贴长句 / 长段落");
        in.setSingleLine(false); in.setMaxLines(7); in.setMinLines(4); in.setGravity(Gravity.TOP);
        if (preset != null && preset.length() > 0)
            in.setText(preset.length() > 4000 ? preset.substring(0, 4000) : preset);
        box.addView(in, new LinearLayout.LayoutParams(-1, -2));
        final EditText lang = Util.edit(this, "目标语言：zh-CN / en / ja / ko");
        lang.setText("zh-CN");
        box.addView(lang, new LinearLayout.LayoutParams(-1, -2));
        final TextView out = Util.tv(this, "译文", 14, Util.TEXT);
        out.setTextIsSelectable(true);
        box.addView(out, new LinearLayout.LayoutParams(-1, -2));
        Button b = Util.btn(this, "翻译");
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final String text = in.getText().toString();
            final String to = lang.getText().toString().trim().length() > 0 ? lang.getText().toString().trim() : "zh-CN";
            if (text.trim().length() == 0) return;
            out.setText("处理中…");
            new Thread(new Runnable() { public void run() {
                try {
                    String host = "";
                    try { String au = addr.getText().toString().trim();
                          if (au.startsWith("http")) host = new java.net.URL(au).getHost(); }
                    catch (Throwable ignore) {}
                    final String r = Net.translateWithCtx(text, to,
                            Prefs.translateEndpoint(MainActivity.this),
                            new Translator.Ctx(host, "", "万维局浏览器"));
                    runOnUiThread(new Runnable() { public void run() { out.setText(r); }});
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() { public void run() { out.setText("失败：" + e.getMessage()); }});
                }
            }}).start();
        }});
        box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("翻译").setView(sv)
                .setPositiveButton("关闭", null).show();
    }

    private void dictDialog(String word) {
        final LinearLayout box = padBox();
        final EditText in = Util.edit(this, "输入英文单词");
        if (word != null) in.setText(word);
        box.addView(in, new LinearLayout.LayoutParams(-1, -2));
        final TextView out = Util.tv(this, "释义", 14, Util.TEXT);
        out.setTextIsSelectable(true);
        box.addView(out, new LinearLayout.LayoutParams(-1, -2));
        Button b = Util.btn(this, "查词");
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            final String q = in.getText().toString().trim();
            if (q.length() == 0) return;
            out.setText("查询中…");
            new Thread(new Runnable() { public void run() {
                try {
                    final String r = Net.dict(q, Prefs.translateEndpoint(MainActivity.this));
                    runOnUiThread(new Runnable() { public void run() { out.setText(r); }});
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() { public void run() { out.setText("失败：" + e.getMessage()); }});
                }
            }}).start();
        }});
        box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("词典").setView(sv)
                .setPositiveButton("关闭", null).show();
    }

    @Override public void onBackPressed() {
        if (fullscreenView != null) { hideFullscreen(); return; }
        try {
            if (webBox.getVisibility() == View.VISIBLE && curTab < tabs.size()
                    && tabs.get(curTab).bv != null && tabs.get(curTab).bv.canGoBack()) {
                tabs.get(curTab).bv.goBack();
                return;
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); }
        if (homeView.getVisibility() != View.VISIBLE) { showHome(); return; }
        super.onBackPressed();
    }

    /* ------------------------------------------------------------------ 0.66 整页导出 */

    /** 菜单 44：把当前正在看的网页导出成 TXT / PDF / DOCX */
    private void webExportDialog() {
        final WebView v = currentWebView();
        if (v == null) { Util.toast(this, "当前没有打开网页，先打开一个页面再导出"); return; }
        final String[] names = { "TXT（纯文字，最轻）", "PDF（系统渲染，分页）", "DOCX（Word / WPS 可开）" };
        new AlertDialog.Builder(this).setTitle("⬇ 整页导出当前网页")
            .setItems(names, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) { fetchPageForExport(v, which); }
            }).setNegativeButton("取消", null).show();
    }

    /** 只在用户点导出时取一次当前 DOM；API16~18 明确拒绝，不用 JS Bridge 冒险 */
    private void fetchPageForExport(final WebView v, final int fmt) {
        if (android.os.Build.VERSION.SDK_INT < 19) {
            Util.toast(this, "当前系统低于 Android 4.4，取不到页面 DOM；请改用「下载当前地址」");
            return;
        }
        try { Util.toast(this, "正在读取当前页…"); } catch (Throwable ignore) {}
        try {
            java.lang.reflect.Method m = v.getClass().getMethod("evaluateJavascript",
                    String.class, android.webkit.ValueCallback.class);
            m.invoke(v, WebPageExporter.JS, new android.webkit.ValueCallback<String>() {
                public void onReceiveValue(String raw) {
                    ui(new Runnable() { public void run() {
                        try {
                            String[] h = WebPageExporter.splitCallback(raw);
                            boolean cut = "1".equals(h[0]);
                            final String fTitle = h[1].trim().length() == 0
                                    ? addr.getText().toString().trim() : h[1].trim();
                            final String fUrl = h[2].trim().length() == 0 ? curUrl() : h[2].trim();
                            final WebPageExporter.Page pg = WebPageExporter.fromHtml(h[3], cut);
                            // 0.69：空文本也给一份「标题+链接」的最小导出，不再静默当失败
                            if (pg.chars() == 0)
                                Util.toast(MainActivity.this, "页面没取到可见文字，仍会导出标题与链接清单");
                            new AlertDialog.Builder(MainActivity.this)
                                .setTitle("确认导出 " + BookExporter.FORMATS[fmt])
                                .setMessage(WebPageExporter.preview(pg, fUrl, fTitle, fmt))
                                .setNegativeButton("取消", null)
                                .setPositiveButton("确认导出", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        BookExporter.Result r = WebPageExporter.export(
                                                MainActivity.this, pg, fUrl, fTitle, fmt);
                                        Util.toast(MainActivity.this, r.message);
                                        if (r.ok && r.uri != null && r.uri.length() > 0) {
                                            final String openUri = r.uri;
                                            new AlertDialog.Builder(MainActivity.this)
                                                .setTitle("导出完成").setMessage(r.message)
                                                .setPositiveButton("打开看看", new DialogInterface.OnClickListener() {
                                                    public void onClick(DialogInterface d, int w) {
                                                        try {
                                                            Intent oi = new Intent(Intent.ACTION_VIEW);
                                                            oi.setDataAndType(android.net.Uri.parse(openUri),
                                                                    fmt == 0 ? "text/plain" : fmt == 1 ? "application/pdf"
                                                                    : "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
                                                            oi.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                                            startActivity(Intent.createChooser(oi, "打开导出文件"));
                                                        } catch (Throwable e) {
                                                            Util.toast(MainActivity.this, "打开失败：" + e.getMessage());
                                                        }
                                                    }
                                                }).setNegativeButton("好", null).show();
                                        } else if (!r.ok) {
                                            new AlertDialog.Builder(MainActivity.this).setTitle("导出失败")
                                                .setMessage(r.message + "\n\n可改用「下载当前地址」或「阅读正文」。")
                                                .setPositiveButton("知道了", null).show();
                                        }
                                        if (r.ok) try {
                                            OpLog.add("整页导出 " + BookExporter.FORMATS[fmt] + " → " + r.path);
                                        } catch (Throwable ignore) {}
                                    }
                                }).show();
                        } catch (Throwable e) {
                            Util.toast(MainActivity.this, "解析当前页失败："
                                    + (e.getMessage() == null ? "未知错误" : e.getMessage()));
                        }
                    }});
                }
            });
        } catch (Throwable e) {
            final String why = e.getMessage() == null ? "未知错误" : e.getMessage();
            new AlertDialog.Builder(this).setTitle("取不到当前页 DOM")
                .setMessage("原因：" + why + "\n\n多半是当前用的是自研 WWK 内核或页面还没加载完。"
                    + "可切回系统 WebView、等页面加载完再导出，或改用「下载当前地址」「阅读正文」。"
                    + "不再静默当成功。")
                .setPositiveButton("知道了", null)
                .setNeutralButton("去设置切内核", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Util.toast(MainActivity.this, "请在「设置 → 渲染内核」里切回系统 WebView");
                    }
                }).show();
        }
    }

}

