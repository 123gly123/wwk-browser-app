# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag):
    global t
    assert old in t, tag
    t = t.replace(old, new, 1)

# ① 错误回调：在 postDelayed **创建时**捕获代次，不是 1.4s 后执行时
rep('''                        final String target = f.length() > 0 ? f
                                : (cur.length() > 0 ? cur : t.loadingUrl);
                        view.postDelayed(new Runnable() { public void run() {''',
'''                        final String target = f.length() > 0 ? f
                                : (cur.length() > 0 ? cur : t.loadingUrl);
                        final long genDelay = navGen;   // 0.37：建回调时就固定代次
                        view.postDelayed(new Runnable() { public void run() {''', 'genDelay decl')
rep('''                                if (!liveNav(view, gen)) return;   // 0.37 新导航已开始，旧页抢切作废
                    if (curTab >= tabs.size() || tabs.get(curTab) != t) return;''',
'''                                if (!liveNav(view, genDelay)) return;   // 0.37 旧页迟到，整个错误兜底丢弃
                                if (curTab >= tabs.size() || tabs.get(curTab) != t) return;''', 'genDelay use')

# ② 删除 run 内部运行时才取 navGen 的 genErr（会误判），统一用 genDelay
rep('''                                final long genErr = navGen;   // 0.37 错误确认有延迟，期间可能已开新页
                                if (Prefs.autoRetry(MainActivity.this) && t.retries == 0) {''',
'''                                if (Prefs.autoRetry(MainActivity.this) && t.retries == 0) {''', 'remove genErr')
rep('''                                        if (!liveNav(view, genErr)) return;   // 0.37 旧页迟到，丢弃''',
'''                                        if (!liveNav(view, genDelay)) return;   // 0.37 旧页迟到，丢弃''', 'alt uses genDelay')

# ③ 错误回调里另一处 view.reload() 也加校验
rep('''                                    if (h.length() > 0 && !forceProxyHosts.contains(h)) {
                                        forceProxyHosts.add(h);''',
'''                                    if (h.length() > 0 && !forceProxyHosts.contains(h)) {
                                        if (!liveNav(view, genDelay)) return;   // 0.37
                                        forceProxyHosts.add(h);''', 'reload guard')

# ④ peakSlowWatch 的 run 里正确插入（用唯一长锚点）
rep('''            public void run() {
                try {
                    if (curTab >= tabs.size() || tabs.get(curTab) != t) return;
                    if (t.navStart == 0 || t.peakSwitched) return;''',
'''            public void run() {
                try {
                    if (!liveNav(view, gen)) return;   // 0.37 新导航已开始，旧页抢切作废
                    if (curTab >= tabs.size() || tabs.get(curTab) != t) return;
                    if (t.navStart == 0 || t.peakSwitched) return;''', 'peak run')

open(p, 'w', encoding='utf-8').write(t)
print('fix37 完成')
