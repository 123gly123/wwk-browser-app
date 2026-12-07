# -*- coding: utf-8 -*-
"""0.51 ⑱ 官网收尾（分 text / data 两步，避免循环依赖）：

  text : 把 JVM 导出的 Changelog.text() 全文同步进交付版与轻量版官网，
         同步 summary 字符数；不动内嵌数据。
  data : 用最终 APK 与最终源码包逐字节写入交付版官网的 apk-data / src-data，
         并写入真实大小与 SHA-256；轻量版不含内嵌数据，只改标注文案。
"""
import sys, re, os, html, base64, hashlib

ROOT = '/data/workspace'
FULL = os.path.join(ROOT, '万维局浏览器官网.html')
LITE = os.path.join(ROOT, 'app/assets/wwj_site_index.html')
APK = os.path.join(ROOT, '万维局浏览器.apk')
SRC = os.path.join(ROOT, '万维局浏览器_源码.zip')
LOG = os.path.join(ROOT, '_t51/changelog_full.txt')

# 旧结构（单次迁移用）与带标记的新结构（之后幂等同步用）
LOG_OLD = re.compile(
    r'<details>\s*<summary[^>]*>展开完整更新日志（\d+ 字符）</summary>'
    r'\s*<pre[^>]*>.*?</pre>\s*</details>', re.S)
LOG_MARK_START = '<!--WWJ_LOG_START-->'
LOG_MARK_END = '<!--WWJ_LOG_END-->'
LOG_MARK = re.compile(re.escape(LOG_MARK_START) + r'.*?' + re.escape(LOG_MARK_END), re.S)


def recent_versions(txt, n):
    """Changelog.text() 由新到旧，按行首 v<数字> 切版；返回最近 n 版的小块。"""
    parts = re.split(r'(?m)^(?=v\d)', txt)
    total = len(parts) - 1
    head = parts[0].rstrip()
    body = ''.join(parts[1:1 + n]).rstrip()
    tail = ('\n\n— 以上只列出最近 %d 版；全部 %d 版在下面的内层折叠里，'
            '不点就不会一次铺满屏幕。' % (min(n, total), total))
    return head + '\n\n' + body + tail


def sync_text(path, txt):
    t = open(path, encoding='utf-8').read()
    esc = html.escape(txt, quote=False)
    recent = html.escape(recent_versions(txt, 3), quote=False)
    versions = len(re.split(r'(?m)^(?=v\d)', txt)) - 1
    block = (
        '<details>\n'
        + '       <summary style="cursor:pointer;color:var(--accent);font-weight:600;padding:10px 0">'
        + '展开更新日志（默认最近 3 版，不用滑完 44K）</summary>\n'
        + '       <pre style="max-height:420px">' + recent + '</pre>\n'
        + '       <p class="sub">上面是最近 3 版，几屏就能看完。'
        + '想核对全部改动，再点下面这一层展开全文；不点就不会一次铺 44K 字。</p>\n'
        + '       <details>\n'
        + '         <summary style="cursor:pointer;color:var(--accent);font-weight:600;padding:10px 0">'
        + '展开全部 %d 版全文（%d 字符）</summary>\n' % (versions, len(txt))
        + '         <pre style="max-height:420px">' + esc + '</pre>\n'
        + '       </details>\n'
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
    if '合成一份一起看，互不重复' not in t:
        t = t.replace('合成一份一起看，', '合成一份一起看，互不重复；', 1)
    t = t.replace('<h2>📖 完整更新日志（全部 51 版，点开看全文）</h2>',
                  '<h2>📖 更新日志（默认最近 3 版，点开看全文）</h2>', 1)
    # 0.53：标题/说明里的版数逐版递增，改成动态值，不再写死 51（全局替换）
    t = re.sub(r'可展开全部 \d+ 版全文', '可展开全部 %d 版全文' % versions, t)
    t = re.sub(r'全部 \d+ 版，点开看全文', '全部 %d 版，点开看全文' % versions, t)
    t = re.sub(r'共 \d+ 版全文', '共 %d 版全文' % versions, t)
    open(path, 'w', encoding='utf-8').write(t)
    print('text 同步', os.path.basename(path), len(txt), '字符 / 最近 3 版 /',
          os.path.getsize(path), 'B')



def finalize_lite():
    """0.51 ⑲：轻量版在打包 / 构建 APK 之前定稿，之后不再改动，
    保证源码包里的官网副本、APK 内的 assets 与磁盘轻量版三者逐字节一致。"""
    l = open(LITE, encoding='utf-8').read()
    l, _ = re.subn(r'(<code id="srcSize">)[^<]*(</code>)',
                   lambda x: x.group(1) + '轻量版不含内嵌数据' + x.group(2), l, count=1)
    l, _ = re.subn(r'(<code id="srcSha">)[^<]*(</code>)',
                   lambda x: x.group(1) + '见交付版官网' + x.group(2), l, count=1)
    l = re.sub(r'(<script type="text/plain" id="src-data">).*?(</script>)',
               lambda x: x.group(1) + x.group(2), l, count=1, flags=re.S)
    assert 'UEsDB' not in l.split('id="apk-data"')[-1][:40], '轻量版不该有内嵌 APK'
    open(LITE, 'w', encoding='utf-8').write(l)
    print('轻量版定稿', os.path.getsize(LITE), 'B')

def inject(path, block_id, raw):
    t = open(path, encoding='utf-8').read()
    pat = re.compile(r'(<script type="text/plain" id="' + block_id + r'">)(.*?)(</script>)', re.S)
    m = pat.search(t)
    assert m, block_id + ' 块缺失'
    b64 = base64.b64encode(raw).decode('ascii')
    t = t[:m.start(2)] + b64 + t[m.end(2):]
    return t


def sync_data():
    apk = open(APK, 'rb').read()
    src = open(SRC, 'rb').read()
    a_sha, s_sha = hashlib.sha256(apk).hexdigest(), hashlib.sha256(src).hexdigest()
    t = inject(FULL, 'apk-data', apk)
    t = inject_from_text(t, 'src-data', src)
    t, n1 = re.subn(r'(<code id="apkSizeText">)\d+( 字节</code>)',
                    lambda x: x.group(1) + str(len(apk)) + x.group(2), t, count=1)
    if n1 == 0:
        t, n1 = re.subn(r'万维局浏览器\.apk · \d+ 字节',
                        '万维局浏览器.apk · ' + str(len(apk)) + ' 字节', t, count=1)
    assert n1 == 1, 'APK 大小标注'
    t, n2 = re.subn(r'(<code id="shaText">)[^<]*(</code>)',
                    lambda x: x.group(1) + a_sha + x.group(2), t, count=1)
    assert n2 == 1, 'APK SHA'
    t, n3 = re.subn(r'(<code id="srcSize">)[^<]*(</code>)',
                    lambda x: x.group(1) + str(len(src)) + ' 字节' + x.group(2), t, count=1)
    assert n3 == 1, '源码包大小'
    t, n4 = re.subn(r'(<code id="srcSha">)[^<]*(</code>)',
                    lambda x: x.group(1) + s_sha + x.group(2), t, count=1)
    assert n4 == 1, '源码包 SHA'
    assert 'buf[i]=bin.charCodeAt(i)' in t, 'emit 仍用 charAt'
    open(FULL, 'w', encoding='utf-8').write(t)

    # 回读逐字节校验
    tt = open(FULL, encoding='utf-8').read()
    for bid, want in [('apk-data', apk), ('src-data', src)]:
        mm = re.search(r'<script type="text/plain" id="' + bid + r'">(.*?)</script>', tt, re.S)
        got = base64.b64decode(mm.group(1))
        assert got == want, bid + ' 与交付文件不一致'
    assert a_sha in tt and s_sha in tt
    print('data 注入：APK', len(apk), 'B /', a_sha[:16], '… | 源码包', len(src), 'B /', s_sha[:16], '…')
    print('HTML', os.path.getsize(FULL), 'B | 轻量版', os.path.getsize(LITE), 'B | 回读逐字节一致 ✓')


def inject_from_text(t, block_id, raw):
    pat = re.compile(r'(<script type="text/plain" id="' + block_id + r'">)(.*?)(</script>)', re.S)
    m = pat.search(t)
    assert m, block_id + ' 块缺失'
    b64 = base64.b64encode(raw).decode('ascii')
    return t[:m.start(2)] + b64 + t[m.end(2):]


if __name__ == '__main__':
    mode = sys.argv[1] if len(sys.argv) > 1 else ''
    if mode == 'text':
        txt = open(LOG, encoding='utf-8').read()
        assert '⑱ 下载前确认' in txt and 'v0.62' in txt and '㉜' in txt
        sync_text(FULL, txt)
        sync_text(LITE, txt)
        finalize_lite()
    elif mode == 'data':
        sync_data()
    else:
        raise SystemExit('用法: finalize56.py text|data')
