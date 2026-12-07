# -*- coding: utf-8 -*-
"""0.128 源码包：覆盖编辑器 dismiss / 真内核预览 / WebChromeClient 改动 + Manifest，注入 Test133 与本轮脚本。"""
import os, shutil, zipfile

P = '万维局浏览器_源码.zip'
lite = open('app/assets/wwj_site_index.html', 'rb').read()
zi = zipfile.ZipFile(P)
tmp = P + '.cl'
zo = zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED)

swap = ('万维局浏览器/万维局浏览器官网.html', '万维局浏览器/app/assets/wwj_site_index.html')
repl = [('-----BEGIN PRIVATE KEY-----', '[已移除]'), ('-----END PRIVATE KEY-----', '[已移除]'),
        ('PRIVATE KEY-----', '[已移除]-----'), ('_build/keystore/', '[构建环境私有目录]/'),
        ('keystore/key.pem', '[私钥由构建环境提供]')]
LEGACY = ('WorldFacts.java', 'WorldDataset.java', 'WorldIndex.java', 'WorldDatasetActivity.java',
          'world_dataset.tsv', 'build_merge.py',
          # 0.124：0.123 做错的小点色号功能整体下线，功能类 / 测试 / 脚本 / 示例图不继续分发
          'ColorGrid.java', 'FrameSeq.java', 'PixelActivity.java', 'Test128.java',
          '色号渲染示例.png', 'rebuild123.sh', 'pack123.py', 'run_regress123.py')

OVERRIDE = {}
for cls in ['QrDecode', 'QrScanActivity', 'MainActivity', 'FileActivity',
            'ViewerActivity', 'Changelog', 'NovaInstallActivity', 'NovaPlugin',
            'SourceFlat', 'ImageFullActivity',
            'CodeLint', 'CodeSearch', 'CodeSearchActivity', 'HtmlRuntimeActivity',
            'ExportGuard', 'Store', 'Prefs', 'AppDownload', 'DownloadGate',
            'DownloadBackend', 'HtmlViewActivity']:
    OVERRIDE['万维局浏览器/app/java/com/wanweiju/browser/' + cls + '.java'] = \
        'app/java/com/wanweiju/browser/' + cls + '.java'
OVERRIDE['万维局浏览器/app/AndroidManifest.xml'] = 'app/AndroidManifest.xml'

# 0.121：脚本 / 测试若在上一个包里已存在，INJECT 会因 seen 跳过 —— 必须强制覆盖，
# 否则源码包里留的是旧版 rebuild 脚本（for 循环少一个测试、核验列表还是上轮的）。
FORCE = {
    '万维局浏览器/bench/rebuild128.sh': '_t137/rebuild128.sh',
    '万维局浏览器/bench/pack128.py': '_t137/pack128.py',
    '万维局浏览器/bench/run_regress128.py': '_t137/run_regress128.py',
    '万维局浏览器/bench/Test133.java': '_t137/Test133.java',
}

INJECT = ([
    ('_t134/Test130.java', '万维局浏览器/bench/Test130.java'),
    ('_t134/Test130.java', '万维局浏览器/bench/Test130.java'),
    ('_t135/Test131.java', '万维局浏览器/bench/Test131.java'),
    ('_t136/Test132.java', '万维局浏览器/bench/Test132.java'),
    ('_t137/Test133.java', '万维局浏览器/bench/Test133.java'),
    ('_t137/rebuild128.sh', '万维局浏览器/bench/rebuild128.sh'),
    ('_t137/pack128.py', '万维局浏览器/bench/pack128.py'),
    ('_t137/run_regress128.py', '万维局浏览器/bench/run_regress128.py'),
    ('_t136/run_regress127.py', '万维局浏览器/bench/run_regress127.py'),
    ('_t136/rebuild127.sh', '万维局浏览器/bench/rebuild127.sh'),
    ('_t136/pack127.py', '万维局浏览器/bench/pack127.py'),
    ('app/java/com/wanweiju/browser/CodeLint.java',
     '万维局浏览器/app/java/com/wanweiju/browser/CodeLint.java'),
    ('app/java/com/wanweiju/browser/CodeSearch.java',
     '万维局浏览器/app/java/com/wanweiju/browser/CodeSearch.java'),
    ('app/java/com/wanweiju/browser/CodeSearchActivity.java',
     '万维局浏览器/app/java/com/wanweiju/browser/CodeSearchActivity.java'),
    ('app/java/com/wanweiju/browser/HtmlRuntimeActivity.java',
     '万维局浏览器/app/java/com/wanweiju/browser/HtmlRuntimeActivity.java'),
    ('app/java/com/wanweiju/browser/ExportGuard.java',
     '万维局浏览器/app/java/com/wanweiju/browser/ExportGuard.java'),
    # 0.122 的 V4 重签 APK / .idsig / 无目录 ZIP / 单 TXT 源码继续随包交付
    ('app/assets/nova_ide.apk', '万维局浏览器/app/assets/nova_ide.apk'),
    ('app/assets/nova_ide.apk.idsig', '万维局浏览器/app/assets/nova_ide.apk.idsig'),
    ('app/assets/nova_src.zip', '万维局浏览器/app/assets/nova_src.zip'),
    ('app/assets/nova_full.txt', '万维局浏览器/app/assets/nova_full.txt'),
    ('NovaIDE-release.apk', '万维局浏览器/NovaIDE-release.apk'),
    ('NovaIDE-release.apk.idsig', '万维局浏览器/NovaIDE-release.apk.idsig'),
])

seen = set()
for it in zi.infolist():
    n = it.filename
    if n.endswith('wwj_site_source.txt') or any(n.endswith(x) for x in LEGACY):
        continue
    if n.endswith('app/assets/nova_full.txt') or n.endswith('app/assets/nova_ide.apk'):
        continue
    path = FORCE.get(n) or OVERRIDE.get(n)
    d = lite if n in swap else (open(path, 'rb').read() if path else zi.read(n))
    if n.endswith(('.java', '.py', '.md', '.html', '.txt', '.xml', '.js', '.tsv', '.sh')):
        try:
            s = d.decode('utf-8')
            o = s
            for a, b in repl:
                s = s.replace(a, b)
            if s != o:
                d = s.encode('utf-8')
        except UnicodeDecodeError:
            pass
    zo.writestr(it, d)
    seen.add(n)

for src, dst in INJECT:
    if os.path.exists(src) and dst not in seen:
        zo.write(src, dst)
        seen.add(dst)

zo.close()
zi.close()
shutil.move(tmp, P)

z = zipfile.ZipFile(P)
ns = z.namelist()
ns = z.namelist()
ns = z.namelist()
ns = z.namelist()
print('源码包', os.path.getsize(P), 'B |', len(ns), '文件 | 重复', len(ns) - len(set(ns)))
print('0.123 功能/脚本已剔除', all(not any(n.endswith(x) for n in ns) for x in
      ['ColorGrid.java','FrameSeq.java','PixelActivity.java','Test128.java',
       '色号渲染示例.png','rebuild123.sh','pack123.py','run_regress123.py']))
print('本轮改动类/Test/资产', all(any(n.endswith(x) for n in ns) for x in
      ['ExportGuard.java','Store.java','Prefs.java','AppDownload.java','DownloadGate.java',
      'DownloadBackend.java','MainActivity.java','FileActivity.java','ViewerActivity.java',
      'HtmlViewActivity.java','Changelog.java','HtmlRuntimeActivity.java',
      'Test131.java','Test132.java','rebuild127.sh','pack127.py','run_regress127.py',
      'nova_src.zip','nova_ide.apk.idsig','NovaIDE-release.apk.idsig','nova_full.txt']))
print('鸿蒙目录已下线', not any('harmony' in n for n in ns))
