# -*- coding: utf-8 -*-
"""
0.46：动态抽屉（汉堡菜单 / 通知面板 / 账号菜单）整片英文的真因。

WebTranslate 只靠 MutationObserver 补翻，而两种情况下它不生效：
  ① LIGHT 模式（表单 / 验证页）根本不装 Observer；
  ② 抽屉是点击后才由 React portal 插进 body，Observer 若正在 disconnect→rescan
     →observe 的空窗期插入，就漏掉这一批。
0.39 又证明常驻高频 Observer 会把 SPA 主线程打满（「能打开但是点不动」），
所以**不能**改成更激进的观察器。

改法：加一条**真人点击驱动的补翻**。
  - 监听 document 的 click（capture、passive、绝不 preventDefault）
  - 只在 e.isTrusted 时排一次 debounce(DB=800ms) 的 rescan
  - rescan 内部已有的 prune / done / __wwjPending 去重保证不会重复翻
  - 全程无常驻轮询、不 hook history、不改 DOM，只在用户真的点了一下之后跑一次
这样点开汉堡 → 抽屉插入 → 一次补翻 → 菜单全中文；平时零开销。
"""
p = '/data/workspace/app/java/com/wanweiju/browser/WebTranslate.java'
t = open(p, encoding='utf-8').read()

old = '''          + "if(!LIGHT){"
          + "try{var _ps=history.pushState,_rs=history.replaceState;"'''
new = '''          + "/* 0.46：真人点击后补翻一次，覆盖点击才插入的动态抽屉/弹层。" */
          + "/* 无常驻轮询、不 hook history、不 preventDefault；平时零开销。 */"
          + "try{document.addEventListener('click',function(e){"
          + "if(e.isTrusted)rescanSoon();},true);}catch(e){}"
          + "if(!LIGHT){"
          + "try{var _ps=history.pushState,_rs=history.replaceState;"'''
assert old in t, 'js anchor'
t = t.replace(old, new, 1)

# 顺手把 SKIP 里会误伤侧栏的宽泛选择器收窄：
# [class*=token] 会命中 GitHub 某些 icon/按钮类名，整块菜单被跳过。
old2 = '''      + "[data-testid*=filename],[class*=token],[class*=sha],input[type=password],"'''
new2 = '''      + "[data-testid*=filename],input[type=password],"'''
assert old2 in t, 'skip anchor'
t = t.replace(old2, new2, 1)

open(p, 'w', encoding='utf-8').write(t)
print('WebTranslate 0.46 点击补翻 + SKIP 收窄完成')
