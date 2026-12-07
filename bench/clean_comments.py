# -*- coding: utf-8 -*-
"""
0.51 ⑰ 附带：既然要把「全部代码」明文公开到官网，源码注释里还留着若干
历史对话原话与转述措辞。之前只清过更新日志，这里把注释也中性化，
避免代码公开后等于把原话一并放出去。注释改动不影响任何可执行逻辑。
"""
import glob, re

TRIG = ['用户原话', '用户「', '用户澄清', '用户反馈', '用户截图', '用户问「',
        '按用户要求', '按用户本轮要求', '按用户', '用户这一轮', '用户中途',
        '用户当时原话', '千万不要返回之前的', '狂点八次', '叽里咕噜',
        '做得跟屎一样', '你是不是有病', '口风琴', '怎么不动了', '用户要求']

files = [f for f in glob.glob('/data/workspace/app/java/com/wanweiju/browser/*.java')
         if not f.endswith('Changelog.java')]
changed = []
for f in files:
    lines = open(f, encoding='utf-8').read().split('\n')
    out, skip, hit = [], 0, False
    for l in lines:
        if skip:
            if '」' in l: skip = 0
            continue                      # 这些都是注释行，丢弃不影响代码
        s = l.lstrip()
        isc = s.startswith('//') or s.startswith('*') or s.startswith('/*')
        if isc and any(x in l for x in TRIG):
            hit = True
            prefix = l[:len(l) - len(s)]
            marker = '//' if s.startswith('//') else ('*' if s.startswith('*') else '/*')
            mv = re.search(r'0\.\d+', l)
            v = mv.group(0) + '：' if mv else ''
            out.append(prefix + marker + ' ' + v + '按版本需求调整（注释已中性化，不收录对话原文）')
            if '「' in l and '」' not in l: skip = 1
        else:
            out.append(l)
    if hit:
        open(f, 'w', encoding='utf-8').write('\n'.join(out))
        changed.append(f.split('/')[-1])

print('中性化注释文件数:', len(changed))
print(', '.join(changed))

# ⑰ 里补一句如实说明
p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
anchor = '        + "⑰ 全部源码明文进官网 + 两个下载真 bug 修复 + 撤回独立修复页。"'
add = ('        + "⑰ 全部源码明文进官网 + 两个下载真 bug 修复 + 撤回独立修复页。"\n'
       '        + "因全部源码改为明文公开，另把源码注释里残留的历史对话原话统一中性化，"\n'
       '        + "只保留版本号与技术描述；注释改动不影响任何可执行逻辑。"')
assert anchor in t
t = t.replace(anchor, add, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Changelog ⑰ 补充注释中性化说明')
