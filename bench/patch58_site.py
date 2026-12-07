# -*- coding: utf-8 -*-
"""改 finalize56.py 的 text 阶段：官网/轻量版更新日志分块且可重复同步。
外层点开默认最近 3 版，内层「展开全部 N 版全文」才是 44K 全文。
"""
p = '/data/workspace/_t56/finalize56.py'
t = open(p, encoding='utf-8').read()

old = '''LOG_RE = re.compile(
    r'(展开完整更新日志（)(\\d+)( 字符）\\s*</summary>\\s*<pre[^>]*>)(.*?)(</pre>)', re.S)'''
new = '''# 旧结构（单次迁移用）与带标记的新结构（之后幂等同步用）
LOG_OLD = re.compile(
    r'<details>\\s*<summary[^>]*>展开完整更新日志（\\d+ 字符）</summary>'
    r'\\s*<pre[^>]*>.*?</pre>\\s*</details>', re.S)
LOG_MARK_START = '<!--WWJ_LOG_START-->'
LOG_MARK_END = '<!--WWJ_LOG_END-->'
LOG_MARK = re.compile(re.escape(LOG_MARK_START) + r'.*?' + re.escape(LOG_MARK_END), re.S)


def recent_versions(txt, n):
    """Changelog.text() 由新到旧，按行首 v<数字> 切版；返回最近 n 版的小块。"""
    parts = re.split(r'(?m)^(?=v\\d)', txt)
    total = len(parts) - 1
    head = parts[0].rstrip()
    body = ''.join(parts[1:1 + n]).rstrip()
    tail = ('\\n\\n— 以上只列出最近 %d 版；全部 %d 版在下面的内层折叠里，'
            '不点就不会一次铺满屏幕。' % (min(n, total), total))
    return head + '\\n\\n' + body + tail'''
assert old in t, 'LOG_RE 锚点'
t = t.replace(old, new, 1)

old = '''def sync_text(path, txt):
    t = open(path, encoding='utf-8').read()
    esc = html.escape(txt, quote=False)
    m = LOG_RE.search(t)
    assert m, '全文日志区块未命中: ' + path
    new = m.group(1) + str(len(txt)) + m.group(3) + esc + m.group(5)
    t = t[:m.start()] + new + t[m.end():]
    open(path, 'w', encoding='utf-8').write(t)
    print('text 同步', os.path.basename(path), len(txt), '字符 /', os.path.getsize(path), 'B')'''
new = '''def sync_text(path, txt):
    t = open(path, encoding='utf-8').read()
    esc = html.escape(txt, quote=False)
    recent = html.escape(recent_versions(txt, 3), quote=False)
    versions = len(re.split(r'(?m)^(?=v\\\\d)', txt)) - 1
    block = (
        '<details>\\n'
        + '       <summary style="cursor:pointer;color:var(--accent);font-weight:600;padding:10px 0">'
        + '展开更新日志（默认最近 3 版，不用滑完 44K）</summary>\\n'
        + '       <pre style="max-height:420px">' + recent + '</pre>\\n'
        + '       <p class="sub">上面是最近 3 版，几屏就能看完。'
        + '想核对全部改动，再点下面这一层展开全文；不点就不会一次铺 44K 字。</p>\\n'
        + '       <details>\\n'
        + '         <summary style="cursor:pointer;color:var(--accent);font-weight:600;padding:10px 0">'
        + '展开全部 %d 版全文（%d 字符）</summary>\\n' % (versions, len(txt))
        + '         <pre style="max-height:420px">' + esc + '</pre>\\n'
        + '       </details>\\n'
        + '     </details>')
    wrapped = LOG_MARK_START + block + LOG_MARK_END
    if LOG_MARK.search(t):
        t = LOG_MARK.sub(lambda m: wrapped, t, count=1)
    else:
        m = LOG_OLD.search(t)
        assert m, '日志区块未命中（旧结构或标记都没有）: ' + path
        t = t[:m.start()] + wrapped + t[m.end():]
    # 说明段：两个入口互不重复（只在第一次生效，重复跑无害）
    t = t.replace(
        'App 里点「更新日志」→「完整日志」还能把',
        'App 里「更新日志」与「完整日志」是两个独立入口：'
        '前者看每版改了什么（默认最近 5 版），后者把', 1)
    t = t.replace('合成一份一起看，', '合成一份一起看，互不重复；', 1)
    open(path, 'w', encoding='utf-8').write(t)
    print('text 同步', os.path.basename(path), len(txt), '字符 / 最近 3 版 /',
          os.path.getsize(path), 'B')'''
assert old in t, 'sync_text 锚点'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('finalize56 text 阶段已改为幂等双层折叠')

# 顺手把轻量版定稿里的检查放宽：新结构里全文仍带 UEsDB 之外的明文，检查数据块即可
q = t
print('finalize_lite 保留原样')
