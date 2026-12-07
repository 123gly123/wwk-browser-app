# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(o, n, tag, cnt=1):
    global t
    assert o in t, '未命中: ' + tag
    t = t.replace(o, n, cnt)

# ---------- 1. import ----------
rep('import android.webkit.DownloadListener;',
    'import android.webkit.DownloadListener;\nimport android.webkit.JavascriptInterface;', 'import')

# ---------- 2. 页面 URL 的线程安全快照（IO 线程不能读 UI） ----------
rep('''    private volatile boolean ghAltTried = false;''',
'''    private volatile boolean ghAltTried = false;
    /** 0.51 ⑮：shouldInterceptRequest 在 IO 线程跑，这里存一份页面 URL 快照，不碰 UI */
    private volatile String sniffPage = "";''', 'sniffPage field')

rep('''            pendingNav = u;''', '''            pendingNav = u;
            sniffPage = u;''', 'sniffPage set')

# ---------- 3. JS 桥：接收 DOM / performance / outerHTML ----------
rep('''        try { v.addJavascriptInterface(new FileBridge(new FileBridge.OnPick() {
                    public void pick() {
                        ui(new Runnable() { public void run() { pickFile(REQ_WEB_FILE); } });
                    }
                }), "WWJFile"); } catch (Throwable ignore) {}''',
'''        try { v.addJavascriptInterface(new FileBridge(new FileBridge.OnPick() {
                    public void pick() {
                        ui(new Runnable() { public void run() { pickFile(REQ_WEB_FILE); } });
                    }
                }), "WWJFile"); } catch (Throwable ignore) {}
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
                }, "WWJMedia"); } catch (Throwable ignore) {}''', 'WWJMedia bridge')

# ---------- 4. shouldInterceptRequest 第一行：只记录，不拦截 ----------
rep('''            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                try {
                    // 0.43：Windy「打开太慢」的主因之一''',
'''            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                try {
                    // 0.51 ⑮：资源嗅探放在所有短路之前，但只记录 URL、绝不返回非 null。
                    // 主文档仍 WebView 直连、不代发、不改响应；纯净站 / 快车道也能嗅到请求。
                    try { MediaSniff.seen(sniffPage, url, ""); } catch (Throwable ignore) {}
                    // 0.43：Windy「打开太慢」的主因之一''', 'intercept seen')

# ---------- 5. onPageFinished：一次性扫描脚本 ----------
rep('''                        final boolean interactive = hotInteractive && Interactive.isInteractive(url);''',
'''                        final boolean interactive = hotInteractive && Interactive.isInteractive(url);
                        // 0.51 ⑮：一次性媒体嗅探。不装 Observer、不改 DOM、不拦事件，
                        // 纯净站 / 快车道不注入（但 native 的请求记录那条路仍然生效）。
                        if (!noInject && !wasBare && url != null && url.startsWith("http"))
                            injectJs(view, MediaSniff.scanJs());''', 'pagefinished scan')

# ---------- 6. 老「保存视频 / 保存媒体」接上嗅探结果 ----------
rep('''    private void saveMediaDialog(final int kind) {
        final String u = curUrl();
        final List<MediaSaver.M> all = MediaSaver.get(u, kind);''',
'''    /** 0.51 ⑮：老抽取器 + 新嗅探结果合并去重，点「保存视频」不再永远是空的 */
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
        final List<MediaSaver.M> all = allMediaOf(u, kind);''', 'saveMediaDialog')

rep('''    private void saveAllMediaDialog() {
        final String u = curUrl();
        final List<MediaSaver.M> all = MediaSaver.get(u);''',
'''    private void saveAllMediaDialog() {
        final String u = curUrl();
        final List<MediaSaver.M> all = allMediaOf(u, -1);''', 'saveAllMediaDialog')

# ---------- 7. 新的「嗅探本页媒体」对话框 ----------
anchor = '''    /* ============================ 菜单 / 关于 ============================ */'''
add = '''    /* ==================== 0.51 ⑮：嗅探本页媒体（视频 / 音频） ==================== */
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
        if (all.isEmpty()) {
            box.addView(Util.tv(this, "还没嗅到媒体地址。可以：① 在页面上点一下播放再回来重新嗅探；"
                    + "② 有些站用 blob: / MSE，App 拿不到直链（如实说明，不假装能下）；"
                    + "③ 地址栏本身就是 mp4 直链时，用菜单「下载当前地址」。", 13, Util.TEXT));
        }
        for (int i = 0; i < all.size(); i++) {
            final MediaSniff.Hit h = all.get(i);
            String title = "[" + MediaSniff.label(h.kind) + "] " + h.name
                         + "\\n来源：" + h.source + (h.direct ? " · 可交给系统下载器" : " · " + h.reason);
            Button b = Util.ghost(this, title);
            b.setTextSize(12);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { mediaHitDialog(h, u); }});
            box.addView(b, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView note = Util.tv(this, MediaSniff.note(), 10, Util.SUB);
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
                ? "可交给系统下载器。若站点校验登录 / Referer，可能返回 403；可试「带 Referer 下载」。"
                : "不能直接下载：" + h.reason, 12, h.direct ? Util.SUB : 0xFFB42318));
        if (h.direct) {
            Button dl = Util.btn(this, "⬇️ 下载到手机 Download");
            dl.setTextSize(14);
            dl.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Dl.start(MainActivity.this, h.url, MediaSaver.fileName(
                        new MediaSaver.M(h.url, h.kind == MediaSniff.AUDIO ? MediaSaver.AUDIO
                                : h.kind == MediaSniff.IMAGE ? MediaSaver.IMAGE : MediaSaver.VIDEO)));
                OpLog.add("下载媒体 " + h.name);
                Util.toast(MainActivity.this, "已交给系统下载器，通知栏可看进度");
            }});
            box.addView(dl, new LinearLayout.LayoutParams(-1, -2));
            Button ref = Util.ghost(this, "⬇️ 带当前页 Referer / Cookie 下载（更易过校验）");
            ref.setTextSize(13);
            ref.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Dl.start(MainActivity.this, h.url, MediaSaver.fileName(
                        new MediaSaver.M(h.url, h.kind == MediaSniff.AUDIO ? MediaSaver.AUDIO
                                : h.kind == MediaSniff.IMAGE ? MediaSaver.IMAGE : MediaSaver.VIDEO)), page);
                OpLog.add("带 Referer 下载媒体 " + h.name);
                Util.toast(MainActivity.this, "已带当前页来源信息交给系统下载器");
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

'''
assert anchor in t, 'menu anchor'
t = t.replace(anchor, add + anchor, 1)

# ---------- 8. 菜单追加（不改已有 case 索引） ----------
rep('''                "⚙ 开发者选项（调试 / 危险）" };''',
'''                "⚙ 开发者选项（调试 / 危险）", "🎬 嗅探本页媒体（视频 / 音频 / MP4 下载）" };''', 'menu item')
rep('''                    case 35: restoreOriginal();
                             try { Util.toast(MainActivity.this, "持续翻译已关 · 所有原文已还原"); }
                             catch (Throwable ignore) {}
                             break;''',
'''                    case 35: restoreOriginal();
                             try { Util.toast(MainActivity.this, "持续翻译已关 · 所有原文已还原"); }
                             catch (Throwable ignore) {}
                             break;
                    case 40: mediaSniffDialog(); break;''', 'menu case')

# ---------- 9. 网络面板显示嗅探统计 ----------
rep('''          + "0.51 连接超时：" + TimeoutWatch.noteText() + "\\n"''',
'''          + "0.51 媒体嗅探：" + MediaSniff.describe(curUrl()) + "\\n"
          + "0.51 连接超时：" + TimeoutWatch.noteText() + "\\n"''', 'network panel')

open(p, 'w', encoding='utf-8').write(t)
print('patch53_main 完成')

# ---------- 10. Dl：带 Referer / Cookie 的下载重载 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Dl.java'
t = open(p, encoding='utf-8').read()
old = '''    public static void start(final Activity a, String url, final String customName) {
        String u = url == null ? "" : url.trim();
        if (u.length() == 0) { Util.toast(a, "先填下载地址"); return; }
        if (!Net.isUrl(u)) u = "https://" + u;
        final String finalUrl = u;

        if (!Prefs.sysDownload(a)) {
            ownDownload(a, finalUrl, customName);
            return;
        }
        sysDownload(a, finalUrl, customName);
    }'''
new = '''    public static void start(final Activity a, String url, final String customName) {
        start(a, url, customName, null);
    }

    /**
     * 0.51 ⑮：媒体嗅探专用重载。很多视频站校验 Referer / Cookie，
     * 裸交给 DownloadManager 会 403；这里带上当前页来源与本机该域 Cookie。
     * 回退自连写盘那条路不带自定义头，如实说明，不假装一致。
     */
    public static void start(final Activity a, String url, final String customName, final String referer) {
        String u = url == null ? "" : url.trim();
        if (u.length() == 0) { Util.toast(a, "先填下载地址"); return; }
        if (!Net.isUrl(u)) u = "https://" + u;
        final String finalUrl = u;

        if (!Prefs.sysDownload(a)) {
            ownDownload(a, finalUrl, customName);
            return;
        }
        sysDownload(a, finalUrl, customName, referer);
    }'''
assert old in t, 'Dl.start'
t = t.replace(old, new, 1)
t = t.replace('''    private static void sysDownload(final Activity a, final String url, final String customName) {''',
'''    private static void sysDownload(final Activity a, final String url, final String customName,
                                     final String referer) {''', 1)
old2 = '''            req.addRequestHeader("User-Agent", Net.UA_MOBILE);
            req.addRequestHeader("Accept", "*/*");'''
new2 = '''            req.addRequestHeader("User-Agent", Net.UA_MOBILE);
            req.addRequestHeader("Accept", "*/*");
            // 0.51 ⑮：视频站常见 Referer / Cookie 校验，带当前页来源信息提高成功率
            if (referer != null && referer.startsWith("http"))
                req.addRequestHeader("Referer", referer);
            try {
                String ck = android.webkit.CookieManager.getInstance().getCookie(url);
                if (ck != null && ck.length() > 0) req.addRequestHeader("Cookie", ck);
            } catch (Throwable ignore) {}'''
assert old2 in t, 'Dl headers'
t = t.replace(old2, new2, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Dl 带 Referer 重载完成')
