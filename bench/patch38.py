# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag):
    global t
    assert old in t, tag
    t = t.replace(old, new, 1)

# ① 根因：删掉 loadUrl 前的 stopLoading()
rep('''            // 0.37 即时导航：旧版把 loadUrl 排队 post 到消息队列末尾，
            // 于是上一页的 onPageFinished / 迟到 reload 先跑一遍，用户看到的就是
            // 「先把上一次网页加载了，才加载下一个」。现在直接 stop + load，
            // 并用 navGen 让排队的旧回调全部作废。
            try { bv.stop(); } catch (Throwable e) {}''',
'''            // 0.38 根因修复：0.37 在这里调了 bv.stop() → stopLoading()，
            // 紧接着 loadUrl() —— Chromium 的 stop 信号会串到新导航上，
            // 连接刚发起就被取消 → net::ERR_CONNECTION_ABORTED，卡在 10%。
            // WebView.loadUrl() 本身已会取消上一次导航，**根本不需要手动 stop**。
            // 0.36 能开是因为 stop 在 post() 里跑、那时上一页导航已结束；
            // 0.37 挪到调用栈直接跑就撞上了。保留「不 post 排队」的即时导航，
            // 保留 navGen/liveNav 7 处守卫（旧回调重试照样丢弃），只删 stop。
            NavAbort.reset();                     // 每次真新导航重置中止重试预算''', 'remove stop')

# ② onReceivedError：aborted 专项处理，放在 DNS 分支之前
rep('''                                // 0.17：快导航下第一次失败，先只对这个域名切自研 DNS 代理重试。
                                // 正常页面完全不代发，所以这一步只在真出问题时发生。
                                if (Prefs.fastNav(MainActivity.this) && Prefs.dnsBoost(MainActivity.this)''',
'''                                // 0.38 截图修复：net::ERR_CONNECTION_ABORTED 不是 DNS 失败。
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
                                if (NavAbort.shouldDnsRetry(code, desc)
                                        && Prefs.fastNav(MainActivity.this) && Prefs.dnsBoost(MainActivity.this)''', 'aborted branch')

# ③ 错误页重试按钮：从 reload() 改成不带 stop 的 load()
rep('''            Button retry = Util.btn(this, "重试");
            retry.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
                hideError();
                try { if (curTab < tabs.size() && tabs.get(curTab).bv != null) tabs.get(curTab).bv.reload(); }
                catch (Throwable e) {}
            }});''',
'''            Button retry = Util.btn(this, "重试（不掐断连接）");
            retry.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
                hideError();
                // 0.38：不用 reload()，也不用 stop()；直接 load 一次，避免重演 abort 循环
                String ru = url == null ? "" : url;
                String rh = Index.hostOfCompat(ru);
                if (rh.length() > 0) forceProxyHosts.remove(rh);   // 清掉可能的误标
                NavAbort.reset();
                try { if (curTab < tabs.size() && tabs.get(curTab).bv != null)
                          tabs.get(curTab).bv.load(ru); }
                catch (Throwable e) {}
            }});''', 'retry button')

# ④ 错误页加一行专项说明（aborted 时）
rep('''            TextView d = Util.tv(this, url == null ? "" : url, 12, Util.SUB);''',
'''            if (WvErrors.isAborted(code, desc)) {
                TextView ab = Util.tv(this, NavAbort.note(), 11, 0xFF2E7D32);
                ab.setPadding(0, Util.dp(this, 8), 0, 0);
                box.addView(ab);
            }
            TextView d = Util.tv(this, url == null ? "" : url, 12, Util.SUB);''', 'error note')

# ⑤ 网络面板加中止状态
rep('''          + WarmConnect.describe() + "\\n\\n"''',
'''          + WarmConnect.describe() + "\\n\\n"
          + "0.38 连接中止保护：" + NavAbort.aborts() + " 次中止 / 拦下 "
          + NavAbort.dnsSkipped() + " 次 DNS 误标\\n"
          + NavAbort.note() + "\\n\\n"''', 'network panel')

# ⑥ 版本文案
t = t.replace('''version 0.37 · 持续翻译 / 懒加载 / 即时导航 / Windy·GitHub 提速''',
              '''version 0.38 · 修 GitHub 连接中止 / 停止误标自研 DNS / 持续翻译与懒加载保留''')
open(p, 'w', encoding='utf-8').write(t)
print('MainActivity 0.38 修复完成')
