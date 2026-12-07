# -*- coding: utf-8 -*-
"""0.51 收尾：
  text : 把 JVM 导出的 Changelog.text() 全文同步进交付版 / 轻量版官网，
         更新 summary 字符数与构建时间（不动其它文案、不动内嵌 APK 数据）。
  apk  : 用最终构建的 APK 逐字节替换交付版官网的 apk-data / SHA-256 / 大小。
"""
import sys, re, os, html, base64, hashlib, datetime

ROOT = '/data/workspace'
FULL = os.path.join(ROOT, '万维局浏览器官网.html')
LITE = os.path.join(ROOT, 'app/assets/wwj_site_index.html')
APK = os.path.join(ROOT, '万维局浏览器.apk')
LOG = os.path.join(ROOT, '_t51/changelog_full.txt')
NOW = datetime.datetime.now().strftime('%Y-%m-%d %H:%M')

PRE = re.compile(r'(<pre style="max-height:420px">)(.*?)(</pre>)', re.S)
SUM = re.compile(r'(展开完整更新日志（)\d+( 字符）)')
VER = re.compile(r'(<dt>版本</dt><dd>0\.51（)[^）]*(，Asia/Shanghai）</dd>)')


def sync_text(path, raw_text):
    t = open(path, encoding='utf-8').read()
    esc = html.escape(raw_text, quote=True)
    t, n1 = PRE.subn(lambda m: m.group(1) + esc + m.group(3), t, count=1)
    assert n1 == 1, 'pre 全文区块未命中: ' + path
    t, n2 = SUM.subn(lambda m: m.group(1) + str(len(raw_text)) + m.group(2), t, count=1)
    assert n2 == 1, 'summary 字符数未命中: ' + path
    t, n3 = VER.subn(lambda m: m.group(1) + NOW + m.group(2), t, count=1)
    assert n3 == 1, '版本时间未命中: ' + path
    open(path, 'w', encoding='utf-8').write(t)
    print('text 同步', os.path.basename(path), '全文', len(raw_text), '字符 /', os.path.getsize(path), 'B')


def sync_apk():
    raw = open(APK, 'rb').read()
    sha = hashlib.sha256(raw).hexdigest()
    size = len(raw)
    b64 = base64.b64encode(raw).decode('ascii')
    t = open(FULL, encoding='utf-8').read()
    m = re.search(r'(<script type="text/plain" id="apk-data">)(.*?)(</script>)', t, re.S)
    assert m, 'apk-data 块缺失'
    t = t[:m.start(2)] + b64 + t[m.end(2):]
    t, n1 = re.subn(r'<dt>大小</dt><dd>[^<]*</dd>',
                    '<dt>大小</dt><dd>' + str(size) + ' 字节</dd>', t, count=1)
    assert n1 == 1
    t, n2 = re.subn(r'(<code id="shaText">)[^<]*(</code>)',
                    lambda x: x.group(1) + sha + x.group(2), t, count=1)
    assert n2 == 1
    open(FULL, 'w', encoding='utf-8').write(t)
    print('apk 注入完成', size, 'B /', sha[:16], '… / HTML', os.path.getsize(FULL), 'B')
    # 立即回读校验
    tt = open(FULL, encoding='utf-8').read()
    mm = re.search(r'<script type="text/plain" id="apk-data">(.*?)</script>', tt, re.S)
    emb = base64.b64decode(mm.group(1))
    assert emb == raw, '内嵌 APK 与交付 APK 不一致'
    assert str(size) + ' 字节' in tt and sha in tt
    print('回读校验：内嵌 APK 与交付 APK 逐字节一致 ✓')


if __name__ == '__main__':
    mode = sys.argv[1] if len(sys.argv) > 1 else ''
    if mode == 'text':
        txt = open(LOG, encoding='utf-8').read()
        assert 'v0.51' in txt and '⑬ 预览默认化' in txt
        sync_text(FULL, txt)
        sync_text(LITE, txt)
    elif mode == 'apk':
        sync_apk()
    else:
        raise SystemExit('用法: finalize51.py text|apk')
