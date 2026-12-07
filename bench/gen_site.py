# -*- coding: utf-8 -*-
"""
生成官网 HTML 的两个形态：

  lite : app/assets/wwj_site_index.html —— App 内置 / 一键发布到 Pages 的轻量版。
         不含内嵌 APK（否则 APK 会自己把自己包进去，体积翻倍并循环依赖）。
         页面里的通道 A 会如实禁用并提示改用通道 B/C。
  full : 万维局浏览器官网.html —— 交付版，把**最终 APK 的字节**内嵌进页面，
         点通道 A 由浏览器本地 Blob 生成文件，不依赖同目录、不依赖服务端。

交付版同时写入真实 SHA-256 与字节数，下载后可核对，杜绝「说是最新版其实不是」。
"""
import base64, hashlib, os, sys, datetime

ROOT = '/data/workspace'
TEMPLATE = os.path.join(ROOT, '_t51/site_template.html')
APK = os.path.join(ROOT, '万维局浏览器.apk')
FULL = os.path.join(ROOT, '万维局浏览器官网.html')
LITE = os.path.join(ROOT, 'app/assets/wwj_site_index.html')

BEGIN = '<!--WWJ_EMBED_BEGIN-->'
END = '<!--WWJ_EMBED_END-->'
EMBED_NOTE = ('<!-- 轻量版：内嵌直下数据仅在交付版官网 HTML 中；'
              '发布到 Pages 时请把 APK 放到同目录，使用通道 B/C -->')


def build(mode, version, build_time):
    tpl = open(TEMPLATE, encoding='utf-8').read()
    assert BEGIN in tpl and END in tpl, '模板缺少内嵌标记'

    if mode == 'lite':
        s = tpl.index(BEGIN)
        e = tpl.index(END) + len(END)
        tpl = tpl[:s] + EMBED_NOTE + tpl[e:]
        sha = '（轻量版不含内嵌文件，校验值见交付版官网 HTML）'
        size = '—'
        b64 = ''
    else:
        raw = open(APK, 'rb').read()
        b64 = base64.b64encode(raw).decode('ascii')
        sha = hashlib.sha256(raw).hexdigest()
        size = str(len(raw))

    html = (tpl.replace('__APK_BASE64__', b64)
               .replace('__APK_SHA256__', sha)
               .replace('__APK_SIZE__', size)
               .replace('__APK_VERSION__', version)
               .replace('__BUILD_TIME__', build_time))

    out = LITE if mode == 'lite' else FULL
    open(out, 'w', encoding='utf-8').write(html)
    print('%s -> %s (%d B, b64=%d B, sha=%s)' %
          (mode, out, os.path.getsize(out), len(b64), sha[:16]))
    return sha, size


if __name__ == '__main__':
    mode = sys.argv[1] if len(sys.argv) > 1 else 'lite'
    version = sys.argv[2] if len(sys.argv) > 2 else '0.51'
    bt = sys.argv[3] if len(sys.argv) > 3 else datetime.datetime.now().strftime('%Y-%m-%d %H:%M')
    assert mode in ('lite', 'full'), 'mode 只能是 lite / full'
    build(mode, version, bt)
