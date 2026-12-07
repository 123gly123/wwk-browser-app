# -*- coding: utf-8 -*-
p = '/data/workspace/_t51/Test51.java'
t = open(p, encoding='utf-8').read()
old = '''        ok("完整日志含 6 段 + 全部 51 版更新 + 崩溃堆栈",
                full.contains("【1】完整更新日志") && full.contains("【2】本次会话操作")
             && full.contains("【3】网络 / 导航 / 超时") && full.contains("【4】翻译 / 词库")
             && full.contains("【5】崩溃日志") && full.contains("【6】如实说明")
             && full.contains("v0.51") && full.contains("v0.12")
             && full.contains("java.lang.RuntimeException: test")
             && full.contains(Changelog.CURRENT));'''
new = '''        ok("完整日志只含运行五段，不再塞更新日志全文（0.51 ⑳）",
                full.contains("【1】本次会话操作记录（由新到旧）")
             && full.contains("【2】网络 / 导航 / 超时")
             && full.contains("【3】翻译 / 词库")
             && full.contains("【4】崩溃日志") && full.contains("【5】如实说明")
             && !full.contains("【1】完整更新日志") && !full.contains("v0.12")
             && !full.contains("v0.01") && full.length() < 12000
             && full.contains("java.lang.RuntimeException: test")
             && full.contains(Changelog.CURRENT));'''
assert old in t, 'Test51 完整日志断言'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Test51 更新')

p = '/data/workspace/_t56/Test56.java'
t = open(p, encoding='utf-8').read()
old = '''        Matcher mp = Pattern.compile("展开完整更新日志（(\\\\d+) 字符）", Pattern.DOTALL).matcher(site);'''
new = '''        Matcher mp = Pattern.compile("展开全部 51 版全文（(\\\\d+) 字符）", Pattern.DOTALL).matcher(site);'''
assert old in t, 'Test56 summary 正则'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Test56 更新')

p = '/data/workspace/_t57/Test57.java'
