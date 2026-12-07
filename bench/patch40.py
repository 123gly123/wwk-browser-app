# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, count=1):
    global t
    assert old in t, tag
    t = t.replace(old, new, count)

# ---------- ① 翻译桥：注册 Sink，后台补翻结果异步回灌 ----------
rep('''        // 0.29 翻译桥 + 0.32 语言探测回调（void，不阻塞页面；回调方自己切 UI 线程）
        try { v.addJavascriptInterface(new TranslateBridge(new TranslateBridge.OnLang() {
                    public void onEnglish(final String host, final String title, final String url) {
                        onEnglishDetected(host, title, url);
                    }
                }), "WWJTranslate"); }
        catch (Throwable e) { CrashLog.appendStatic(e); }''',
'''        // 0.40：翻译桥加 Sink。同步 translate() 只跑离线（毫秒级），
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
        catch (Throwable e) { CrashLog.appendStatic(e); }''', 'bridge sink')

# ---------- ② 设置页手风琴 ----------
# 把若干 SUB 色小标题改成主文字色，让 Accordion 能识别成分组
for s in [
    '"网页翻译 · 双向 / 手动 / 开源源", 12, Util.SUB',
    '"右上角英文提示 / GitHub 轻加载", 12, Util.SUB',
    '"渲染 / 自研 WWK", 12, Util.SUB',
    '"晚高峰自适应（默认开）", 12, Util.SUB',
    '"主渲染（0.28 默认系统 WebView，真网页；自研 WWK 可选）", 12, Util.SUB',
    '"我的作品网址（只在「关于」里展示，首页不放卡片）", 12, Util.SUB',
    '"结果页一次显示条数（默认 300；越大越全，列表越长）", 12, Util.SUB',
]:
    assert s in t, 'heading ' + s[:18]
    t = t.replace(s, s.replace('Util.SUB', 'Util.TEXT'), 1)

rep('''        box.addView(Util.tv(this, stats(), 12, Util.ACCENT));
        Button idx = Util.ghost(this, "扩充索引 / 添加网址");
        idx.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { indexDialog(); } });
        box.addView(idx, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this); sv.addView(box);
        new AlertDialog.Builder(this).setTitle("设置").setView(sv)''',
'''        box.addView(Util.tv(this, stats(), 12, Util.ACCENT));
        Button idx = Util.ghost(this, "扩充索引 / 添加网址");
        idx.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { indexDialog(); } });
        box.addView(idx, new LinearLayout.LayoutParams(-1, -2));
        box.addView(Util.tv(this, Accordion.note(), 10, Util.SUB));

        // 0.40：手风琴 —— 长列表折成分组，一次只展开一组。
        // 控件只是换父容器，checked / 输入都不丢，保存按钮仍读原来的局部变量。
        LinearLayout accBox = Accordion.wrap(this, box);
        ScrollView sv = new ScrollView(this); sv.addView(accBox);
        new AlertDialog.Builder(this).setTitle("设置 · 手风琴").setView(sv)''', 'accordion')

# ---------- ③ 关于：版本号连点 8 次 ----------
rep('''        TextView v = Util.tv(this, "version 0.39 · SPA 交互站点得动 / 进度看门狗修卡 10%\\nWWK + 自研 JS 内核 · 无广告、无热点信息流", 12, Util.SUB);
        v.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        box.addView(v);''',
'''        TextView v = Util.tv(this, "version " + Changelog.CURRENT + " · 翻译不卡死 / 手风琴设置 / 开发者模式\\nWWK + 自研 JS 内核 · 无广告、无热点信息流", 12, Util.SUB);
        v.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 8));
        // 0.40：像 Android 一样连点版本号 8 次开启开发者模式。
        // 第 4 次在底部 Toast「再点 4 次即可进入开发者模式」，第 8 次先弹危险警告。
        v.setClickable(true);
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { onVersionTap(); }
        });
        box.addView(v);''', 'about version tap')

# ---------- ④ 菜单末尾加开发者选项 ----------
rep('''                "关闭持续翻译（还原所有原文）" };
        new AlertDialog.Builder(this).setTitle("菜单").setItems(items,''',
'''                "关闭持续翻译（还原所有原文）",
                "⚙ 开发者选项（调试 / 危险）" };
        new AlertDialog.Builder(this).setTitle("菜单").setItems(items,''', 'menu item')
rep('''                    case 35:''',
'''                    case 36:
                        if (DevMode.enabled(MainActivity.this)) devToolsDialog();
                        else Util.toast(MainActivity.this, "开发者模式未开启：关于里连点版本号 8 次");
                        break;
                    case 35:''', 'menu case')

# ---------- ⑤ 面板里显示翻译补翻状态 ----------
rep('''          + "0.39 进度看门狗：本会话救援 " + stallHint + " 次 · "''',
'''          + "0.40 翻译：" + AsyncTranslate.describe() + "\\n\\n"
          + "0.39 进度看门狗：本会话救援 " + stallHint + " 次 · "''', 'network translate')
rep('''            "本页覆盖：" + TranslateBridge.total() + " 条中 "''',
'''            AsyncTranslate.describe() + "\\n"
          + "本页覆盖：" + TranslateBridge.total() + " 条中 "''', 'translate panel')

# ---------- ⑥ 开发者模式：计数 / 警告 / 工具面板 ----------
anchor = '''    private void aboutDialog() {'''
dev = r'''    /** 0.40：关于里点版本号；8 秒窗口内连点 8 次，第 4 次给底部提示 */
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
                .setPositiveButton("我明白，仍要开启", new DialogInterface.OnClickListener() {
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

    /** 0.40：开发者模式里「一大堆功能」，危险项都有警告 + 二次确认 */
    private void devToolsDialog() {
        if (!DevMode.enabled(this)) { Util.toast(this, "开发者模式未开启"); return; }
        String[] labels = new String[DevMode.toolCount()];
        for (int i = 0; i < labels.length; i++) labels[i] = DevMode.label(i);
        new AlertDialog.Builder(this)
            .setTitle("⚙ 开发者选项 · " + DevMode.toolCount() + " 项")
            .setMessage(DevMode.warning())
            .setItems(labels, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, final int which) {
                    final String danger = DevMode.TOOLS[which][2];
                    Runnable act = new Runnable() { public void run() { devRun(which); } };
                    if ("危险".equals(danger))
                        devConfirm("⚠ " + DevMode.TOOLS[which][0],
                                DevMode.TOOLS[which][1] + "\n\n" + DevMode.warning(), act);
                    else act.run();
                }
            })
            .setNegativeButton("关闭", null)
            .show();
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
                        tabs.get(curTab).bv.load(curUrl());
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
                    if (android.os.Build.VERSION.SDK_INT >= 19)
                        android.webkit.WebView.setWebContentsDebuggingEnabled(true);
                    Util.toast(this, "已开启 WebView 远程调试（重启 App 后可在 chrome://inspect 看到）"); break;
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
                case 19:
                    DevMode.setEnabled(this, false); DevMode.reset();
                    Util.toast(this, DevMode.toastOff()); break;
            }
        } catch (Throwable e) { CrashLog.appendStatic(e); throw new RuntimeException(e); }
    }

    private void devInfo(String title, String body) {
        TextView tv = Util.tv(this, body, 11, Util.TEXT);
        tv.setTextIsSelectable(true);
        int p = Util.dp(this, 14); tv.setPadding(p, p, p, p);
        ScrollView s = new ScrollView(this); s.addView(tv);
        new AlertDialog.Builder(this).setTitle(title).setView(s)
            .setPositiveButton("关闭", null).show();
    }

'''
assert anchor in t, 'about anchor'
t = t.replace(anchor, dev + anchor, 1)

open(p, 'w', encoding='utf-8').write(t)
print('MainActivity 0.40 接线完成')
