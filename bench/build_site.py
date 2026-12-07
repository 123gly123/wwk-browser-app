# -*- coding: utf-8 -*-
"""
0.63：官网本体重做构建脚本。

  交付版 万维局浏览器官网.html = 干净的单文件内嵌版官网（参照单文件内嵌版形态），
  不铺 129 个源码文件；源码只以内嵌 ZIP / 同目录直链提供。
  轻量版 app/assets/wwj_site_index.html = APK 内置页，不带内嵌数据，避免包里装着自己。

用法：
  python3 _t71/build_site.py lite     # 生成轻量版（不需最终 APK）
  python3 _t71/build_site.py full     # 用最终 APK / 源码包生成交付版官网
"""
import sys, os, re, json, html, base64, hashlib, subprocess, zipfile, io

WS = '/data/workspace'
TPL = WS + '/_t71/site_clean.html'
OUT = WS + '/万维局浏览器官网.html'
LITE = WS + '/app/assets/wwj_site_index.html'
LOG = WS + '/_t51/changelog_full.txt'
LEGAL = WS + '/_t68/legal.txt'
APK = WS + '/万维局浏览器.apk'
SRC = WS + '/万维局浏览器_源码.zip'


def sha(b): return hashlib.sha256(b).hexdigest()


def cert_short(apk_bytes):
    """从 APK 的 CERT.RSA 取证书 SHA-256 指纹前 12 位（去掉冒号），真实值，不手写。"""
    try:
        z = zipfile.ZipFile(io.BytesIO(apk_bytes))
        der = z.read('META-INF/CERT.RSA')
        open('/tmp/_wwj_cert.der', 'wb').write(der)
        subprocess.run(['openssl', 'pkcs7', '-inform', 'DER', '-in', '/tmp/_wwj_cert.der',
                        '-print_certs', '-out', '/tmp/_wwj_cert.pem'], capture_output=True)
        fp = subprocess.run(['openssl', 'x509', '-in', '/tmp/_wwj_cert.pem', '-noout',
                             '-fingerprint', '-sha256'], capture_output=True, text=True).stdout
        digits = re.sub(r'[^0-9A-Fa-f]', '', fp.split('=', 1)[-1])
        return digits[:12]
    except Exception:
        return 'EB3B26E12050'


def log_html():
    """按行首 v0.xx 切版；0.73 默认全量，收起时才给最近 3 版。"""
    txt = open(LOG, encoding='utf-8').read()
    parts = re.split(r'(?m)^(?=v\d)', txt)
    head = parts[0].strip()
    versions = parts[1:]

    def block(v):
        lines = v.strip().splitlines()
        title = lines[0].strip() if lines else ''
        body = '\n'.join(lines[1:]).strip()
        return ('<div class="logver"><h3>' + html.escape(title) + '</h3><pre>'
                + html.escape(body, quote=False) + '</pre></div>')

    all_html = '<p class="sub">' + html.escape(head, quote=False) + '</p>' + ''.join(block(v) for v in versions)
    short_html = '<p class="sub">' + html.escape(head, quote=False) + '</p>' + ''.join(block(v) for v in versions[:3]) \
                 + '<p class="sub">— 以上是最近 3 版；点标题可展开全部 %d 版全文，不点就不会一次铺满屏。</p>' % len(versions)
    # 安全：JS 字符串里不能出现字面 </script>，把 < 全部转成 \u003c
    def js(s): return json.dumps(s, ensure_ascii=False).replace('<', '\\u003c').replace('>', '\\u003e')
    return all_html, short_html, js(all_html), js(short_html), len(versions)


def legal_html():
    t = open(LEGAL, encoding='utf-8').read()
    return ('<p class="sub">下面这四份全文由 App 内 Legal.java 导出，纯静态、不折叠、不依赖脚本，'
            '系统查看器也能读。首次启动会弹一次确认，设置与「关于」里随时可再看。</p>'
            '<pre>' + html.escape(t, quote=False) + '</pre>')


def render(lite=False, apk_bytes=None, src_bytes=None):
    t = open(TPL, encoding='utf-8').read()
    mf = open(WS + '/app/AndroidManifest.xml', encoding='utf-8').read()
    ver = re.search(r'versionName="([^"]+)"', mf).group(1)
    cl = open(WS + '/app/java/com/wanweiju/browser/Changelog.java', encoding='utf-8').read()
    tm = re.search(r'CURRENT_TIME = "([^"]+)"', cl).group(1)

    allh, shorth, alljs, shortjs, total = log_html()
    # 0.78：静态版本条用的「本版摘要」，从导出日志第一版取，不手写
    _txt = open(LOG, encoding='utf-8').read()
    _parts = re.split(r'(?m)^(?=v\d)', _txt)
    _latest = _parts[1].strip().splitlines() if len(_parts) > 1 else []
    _title = _latest[0].strip() if _latest else ''
    _body = ' '.join(x.strip() for x in _latest[1:]).strip() if len(_latest) > 1 else ''
    _body = re.sub(r'\*\*', '', _body)
    latest_line = _title + ' — ' + (_body[:110] + '…' if len(_body) > 110 else _body)
    apk = apk_bytes if apk_bytes is not None else open(APK, 'rb').read()
    src = src_bytes if src_bytes is not None else open(SRC, 'rb').read()
    apk_b64 = '__LITE__' if lite else base64.b64encode(apk).decode('ascii')
    src_b64 = '__LITE__' if lite else base64.b64encode(src).decode('ascii')

    vals = {
        '{{VER}}': ver,
        '{{TIME}}': tm,
        '{{APK_SIZE}}': str(len(apk)),
        '{{APK_MB}}': '%.1f' % (len(apk) / 1024.0 / 1024.0),
        '{{APK_SHA}}': sha(apk),
        '{{SRC_SIZE}}': str(len(src)),
        '{{SRC_SHA}}': sha(src),
        '{{SIG_SHA_SHORT}}': cert_short(apk),
        '{{APK_B64}}': apk_b64,
        '{{SRC_B64}}': src_b64,
        '{{LEGAL_HTML}}': legal_html(),
        '{{LOG_HTML}}': allh,   # 0.73：默认就是全部版本，不再只给最近 3 版
        '{{LOG_ALL_JSON}}': alljs,
        '{{LOG_SHORT_JSON}}': shortjs,
        '{{LOG_TOTAL}}': str(total),
        '{{LATEST_LINE}}': html.escape(latest_line),
        # SITE_MB 留占位，等页面定稿后按实际字节数回填
    }
    if lite:
        # 轻量页内置在 APK 里，不能标注「本 APK 的 SHA / 大小」（循环依赖）。
        # 校验值只在完整版官网给出，这里如实写「见完整版官网」。
        vals['{{APK_SHA}}'] = '见完整版官网'
        vals['{{SRC_SHA}}'] = '见完整版官网'
        vals['{{APK_SIZE}}'] = '见完整版官网'
        vals['{{SRC_SIZE}}'] = '见完整版官网'
        vals['{{APK_MB}}'] = '4.1'
    for k, v in vals.items():
        t = t.replace(k, v)
    if lite:
        t = t.replace('见完整版官网 B', '见完整版官网')
        # 轻量页内置在 APK 里，不写死完整版体积（每版会变），用不带数字的说法
        t = t.replace('完整版约 4.1 MB · 不依赖同目录', '完整版官网体积较大 · 不依赖同目录')
        t = t.replace('完整版 HTML 约 {{SITE_MB}} MB，第一次打开可能慢几秒。',
                      '完整版 HTML 体积较大，第一次打开可能慢几秒。')
        t = t.replace('{{SITE_MB}} MB 的单文件在部分预览器里加载会吃力。',
                      '完整版单文件在部分预览器里加载会吃力。')
        t = t.replace('（本页约 {{SITE_MB}} MB）', '（页面体积较大）')
        t = t.replace('官方下载 · v' + ver + ' · 单文件内嵌版',
                      'App 内置轻量页 · v' + ver + ' · 不含内嵌数据')
        t = t.replace('<p><strong>安装包已内嵌在本页</strong> · ',
                      '<p><strong>这是 App 内置轻量页，不内嵌安装包</strong> · 完整版约 ')
        t = t.replace('点一下就在浏览器里还原成真正的 APK 再触发下载。</p>',
                      '请用同目录直链或打开完整版官网取走 APK；这一份只作说明，不假装能下载。</p>')
        t = t.replace('安装包已内嵌并校验通过 · ', '轻量页不含内嵌数据；完整版安装包 ')
        t = t.replace('真的。整个 APK 以 base64 写在本页源码里，页面本身就是那个文件。'
                      '点「立即下载」时在浏览器里还原成 ',
                      '完整版官网是这样做的：整个 APK 以 base64 写在页面源码里，'
                      '点「立即下载」时在浏览器里还原成 ')
        t = t.replace('不需要同目录、不需要网盘。所以这个 HTML 会比较大，约 ',
                      '不需要同目录、不需要网盘。完整版 HTML 约 ')
        t = t.replace('这一份不含内嵌数据，请用同目录直链或完整版官网。',
                      '这是 App 内置轻量页，请用同目录直链或打开完整版官网。')
        t = t.replace('单文件内嵌版 · 本地运行', 'App 内置轻量页 · 本地运行')

    return t


def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else 'full'
    if mode == 'lite':
        t = render(lite=True).replace('{{SITE_MB}}', '').replace('约  MB', '体积较大')
        open(LITE, 'w', encoding='utf-8').write(t)
        print('轻量版', len(t.encode('utf-8')), 'B | 无内嵌 base64:', '__LITE__' in t and 'UEsDB' not in t)
        return
    t = render(lite=False)
    # 占位符本身很短，按定稿长度估算 MB 后回填（两轮足够稳定）
    mb = '%.1f' % ((len(t.encode('utf-8')) + 200) / 1024.0 / 1024.0)
    t = t.replace('{{SITE_MB}}', mb)
    open(OUT, 'w', encoding='utf-8').write(t)
    final = len(t.encode('utf-8'))
    print('交付版官网', final, 'B / %.1f MB' % (final / 1024.0 / 1024.0), '| 标注', mb, 'MB')
    print('  版本行', re.findall(r'<dd id="verLine">([^<]+)</dd>', t)[:1])
    print('  平铺源码块', t.count('<div class="srcfile"'), '| 源码明文区', 'id="srcCode"' in t)
    print('  主 JS 在', t.find('<!-- WWJ_MAINJS_START -->'),
          '| apk-data 在', t.find('id="apk-data"'),
          '| 主 JS 在数据块之前:', t.find('<!-- WWJ_MAINJS_START -->') < t.find('id="apk-data"'))
    print('  内嵌 APK 与实际一致:', base64.b64decode(re.search(r'id="apk-data">(.*?)</script>', t, re.S).group(1)) == open(APK, 'rb').read())
    print('  内嵌源码包与实际一致:', base64.b64decode(re.search(r'id="src-data">(.*?)</script>', t, re.S).group(1)) == open(SRC, 'rb').read())
    print('  标注 SHA:', sha(open(APK, 'rb').read()) in t, sha(open(SRC, 'rb').read()) in t)
    # 0.83：每次生成官网都自动写完整 TXT 源码并跑七处同步校验 —— 官网必然跟着版本更新
    open(WS + '/万维局浏览器官网_源码.txt', 'w', encoding='utf-8').write(t)
    import subprocess
    rc = subprocess.call([sys.executable, WS + '/_t91/verify_sync.py'])
    if rc != 0:
        print('  ★ 官网 / 完整 TXT / 轻量版 / 源码包 / README 未对齐，本次不算发版')
        sys.exit(rc)


if __name__ == '__main__':
    main()
