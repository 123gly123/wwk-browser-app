# -*- coding: utf-8 -*-
"""0.145 源码包：以用户修过 bug 的源码为基线 / GitHub 爬虫 / 零依赖 Py / Test140 / 源码 TXT。"""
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
            'DownloadBackend', 'HtmlViewActivity', 'ApkGuard', 'FileCreate', 'NovaShare',
            'GameDetect', 'GameActivity', 'PyLite', 'PyRunner', 'PyCodeActivity']:
    OVERRIDE['万维局浏览器/app/java/com/wanweiju/browser/' + cls + '.java'] = \
        'app/java/com/wanweiju/browser/' + cls + '.java'
OVERRIDE['万维局浏览器/app/AndroidManifest.xml'] = 'app/AndroidManifest.xml'

# 0.121：脚本 / 测试若在上一个包里已存在，INJECT 会因 seen 跳过 —— 必须强制覆盖，
# 否则源码包里留的是旧版 rebuild 脚本（for 循环少一个测试、核验列表还是上轮的）。
FORCE = {
    '万维局浏览器/bench/rebuild145.sh': '_t150/rebuild145.sh',
    '万维局浏览器/bench/pack145.py': '_t150/pack145.py',
    '万维局浏览器/bench/run_regress145.py': '_t150/run_regress145.py',
    '万维局浏览器/bench/Test142.java': '_t150/Test142.java',
    '万维局浏览器/bench/Test143.java': '_t150/Test143.java',
    '万维局浏览器/bench/Test144.java': '_t150/Test144.java',
    '万维局浏览器/bench/Test145.java': '_t150/Test145.java',
    '万维局浏览器/bench/Test146.java': '_t150/Test146.java',
    '万维局浏览器/bench/Test147.java': '_t150/Test147.java',
    '万维局浏览器/bench/Test148.java': '_t150/Test148.java',
    '万维局浏览器/bench/make_src_txt_final.py': '_t150/make_src_txt_final.py',
    '万维局浏览器/bench/rebuild136.sh': '_t144/rebuild136.sh',
    '万维局浏览器/bench/pack136.py': '_t144/pack136.py',
    '万维局浏览器/bench/run_regress136.py': '_t144/run_regress136.py',
    '万维局浏览器/bench/Test140.java': '_t150/Test140.java',
    '万维局浏览器/bench/make_src_txt_final.py': '_t144/make_src_txt_final.py',
    '万维局浏览器/bench/rebuild134.sh': '_t143/rebuild134.sh',
    '万维局浏览器/bench/pack134.py': '_t143/pack134.py',
    '万维局浏览器/bench/run_regress134.py': '_t143/run_regress134.py',
    '万维局浏览器/bench/make_src_txt_final.py': '_t143/make_src_txt_final.py',
    '万维局浏览器/bench/rebuild133.sh': '_t142/rebuild133.sh',
    '万维局浏览器/bench/pack133.py': '_t142/pack133.py',
    '万维局浏览器/bench/run_regress133.py': '_t142/run_regress133.py',
    '万维局浏览器/bench/rebuild132.sh': '_t142/rebuild132.sh',
    '万维局浏览器/bench/pack132.py': '_t142/pack132.py',
    '万维局浏览器/bench/run_regress132.py': '_t142/run_regress132.py',
    '万维局浏览器/bench/Test137.java': '_t142/Test137.java',
    '万维局浏览器/bench/build_game_apk.py': '_t142/build_game_apk.py',
    '万维局浏览器/bench/ChkGame.java': '_t142/ChkGame.java',
}

INJECT = ([
    ('_t150/assets/万维局浏览器_源码_UI优化版.txt', '万维局浏览器/作者原始_UI优化版.txt'),
    ('_t134/Test130.java', '万维局浏览器/bench/Test130.java'),
    ('_t134/Test130.java', '万维局浏览器/bench/Test130.java'),
    ('_t135/Test131.java', '万维局浏览器/bench/Test131.java'),
    ('_t136/Test132.java', '万维局浏览器/bench/Test132.java'),
    ('_t137/Test133.java', '万维局浏览器/bench/Test133.java'),
    ('_t142/Test134.java', '万维局浏览器/bench/Test134.java'),
    ('_t142/Test135.java', '万维局浏览器/bench/Test135.java'),
    ('_t142/Test136.java', '万维局浏览器/bench/Test136.java'),
    ('_t142/Test137.java', '万维局浏览器/bench/Test137.java'),
    ('_t142/build_game_apk.py', '万维局浏览器/bench/build_game_apk.py'),
    ('_t142/ChkGame.java', '万维局浏览器/bench/ChkGame.java'),
    ('_t142/rebuild133.sh', '万维局浏览器/bench/rebuild133.sh'),
    ('_t142/pack133.py', '万维局浏览器/bench/pack133.py'),
    ('_t142/run_regress133.py', '万维局浏览器/bench/run_regress133.py'),
    ('_t143/rebuild134.sh', '万维局浏览器/bench/rebuild134.sh'),
    ('_t143/pack134.py', '万维局浏览器/bench/pack134.py'),
    ('_t143/run_regress134.py', '万维局浏览器/bench/run_regress134.py'),
    ('_t150/Test142.java', '万维局浏览器/bench/Test142.java'),
    ('_t150/Test143.java', '万维局浏览器/bench/Test143.java'),
    ('_t150/Test144.java', '万维局浏览器/bench/Test144.java'),
    ('_t150/Test145.java', '万维局浏览器/bench/Test145.java'),
    ('_t150/Test146.java', '万维局浏览器/bench/Test146.java'),
  ('_t150/Test147.java', '万维局浏览器/bench/Test147.java'),
  ('_t150/Test148.java', '万维局浏览器/bench/Test148.java'),
  ('_t145/stubsrc/android/webkit/WebChromeClient$FileChooserParams.java', '万维局浏览器/compile_stub/WebChromeClient$FileChooserParams.java'),
  ('_t145/stubcls/android/webkit/WebChromeClient$FileChooserParams.class', '万维局浏览器/compile_stub/WebChromeClient$FileChooserParams.class'),
  ('app/java/com/wanweiju/browser/GitHubUpload.java', '万维局浏览器/app/java/com/wanweiju/browser/GitHubUpload.java'),
    ('_t150/rebuild145.sh', '万维局浏览器/bench/rebuild145.sh'),
    ('_t150/pack145.py', '万维局浏览器/bench/pack145.py'),
    ('_t150/run_regress145.py', '万维局浏览器/bench/run_regress145.py'),
    ('_t150/make_src_txt_final.py', '万维局浏览器/bench/make_src_txt_final.py'),
    ('app/java/com/wanweiju/browser/RepoCrawl.java',
     '万维局浏览器/app/java/com/wanweiju/browser/RepoCrawl.java'),
    ('app/java/com/wanweiju/browser/RepoClone.java',
     '万维局浏览器/app/java/com/wanweiju/browser/RepoClone.java'),
    ('app/java/com/wanweiju/browser/RepoQueueService.java',
     '万维局浏览器/app/java/com/wanweiju/browser/RepoQueueService.java'),
    ('app/java/com/wanweiju/browser/TranslateGate.java',
     '万维局浏览器/app/java/com/wanweiju/browser/TranslateGate.java'),
    ('app/java/com/wanweiju/browser/WebBlack.java',
     '万维局浏览器/app/java/com/wanweiju/browser/WebBlack.java'),
    ('app/java/com/wanweiju/browser/GitHubSpiderActivity.java',
     '万维局浏览器/app/java/com/wanweiju/browser/GitHubSpiderActivity.java'),
    ('_t150/Test140.java', '万维局浏览器/bench/Test140.java'),
    ('_t144/rebuild136.sh', '万维局浏览器/bench/rebuild136.sh'),
    ('_t144/pack136.py', '万维局浏览器/bench/pack136.py'),
    ('_t144/run_regress136.py', '万维局浏览器/bench/run_regress136.py'),
    ('_t144/make_src_txt_final.py', '万维局浏览器/bench/make_src_txt_final.py'),
    ('app/java/com/wanweiju/browser/MiniJson.java',
     '万维局浏览器/app/java/com/wanweiju/browser/MiniJson.java'),
    ('app/java/com/wanweiju/browser/GitHubSpider.java',
     '万维局浏览器/app/java/com/wanweiju/browser/GitHubSpider.java'),
    ('app/java/com/wanweiju/browser/GitHubSpiderActivity.java',
     '万维局浏览器/app/java/com/wanweiju/browser/GitHubSpiderActivity.java'),
    ('app/java/com/wanweiju/browser/PyLint.java',
     '万维局浏览器/app/java/com/wanweiju/browser/PyLint.java'),
    ('app/java/com/wanweiju/browser/PyLite.java',
     '万维局浏览器/app/java/com/wanweiju/browser/PyLite.java'),
    ('app/java/com/wanweiju/browser/PyRunner.java',
     '万维局浏览器/app/java/com/wanweiju/browser/PyRunner.java'),
    ('app/java/com/wanweiju/browser/PyCodeActivity.java',
     '万维局浏览器/app/java/com/wanweiju/browser/PyCodeActivity.java'),
    ('app/java/com/wanweiju/browser/HttpStatus.java',
     '万维局浏览器/app/java/com/wanweiju/browser/HttpStatus.java'),
    ('user_base/HttpStatus.java', '万维局浏览器/用户基线备份/HttpStatus.java'),
    ('_t143/make_src_txt_final.py', '万维局浏览器/bench/make_src_txt_final.py'),
    ('app/java/com/wanweiju/browser/PyLite.java',
     '万维局浏览器/app/java/com/wanweiju/browser/PyLite.java'),
    ('app/java/com/wanweiju/browser/PyRunner.java',
     '万维局浏览器/app/java/com/wanweiju/browser/PyRunner.java'),
    ('app/java/com/wanweiju/browser/PyCodeActivity.java',
     '万维局浏览器/app/java/com/wanweiju/browser/PyCodeActivity.java'),
    ('万维局浏览器_源码_全量.txt', '万维局浏览器/万维局浏览器_源码_全量.txt'),
    ('万维局浏览器_源码_第1卷.txt', '万维局浏览器/万维局浏览器_源码_第1卷.txt'),
    ('万维局浏览器_源码_第2卷.txt', '万维局浏览器/万维局浏览器_源码_第2卷.txt'),
    ('万维局浏览器_源码_第3卷.txt', '万维局浏览器/万维局浏览器_源码_第3卷.txt'),
    ('_t142/rebuild132.sh', '万维局浏览器/bench/rebuild132.sh'),
    ('_t142/pack132.py', '万维局浏览器/bench/pack132.py'),
    ('_t142/run_regress132.py', '万维局浏览器/bench/run_regress132.py'),
    ('app/java/com/wanweiju/browser/GameDetect.java',
     '万维局浏览器/app/java/com/wanweiju/browser/GameDetect.java'),
    ('app/java/com/wanweiju/browser/GameActivity.java',
     '万维局浏览器/app/java/com/wanweiju/browser/GameActivity.java'),
    ('app/assets/wanwei_tactical.html', '万维局浏览器/app/assets/wanwei_tactical.html'),
    ('万维战术.apk', '万维局浏览器/万维战术.apk'),
    ('_t142/native/tactical_native.cpp', '万维局浏览器/native/tactical_native.cpp'),
    ('_t142/native/CMakeLists.txt', '万维局浏览器/native/CMakeLists.txt'),
    ('_t142/native/NativeBridge.java', '万维局浏览器/native/NativeBridge.java'),
    ('_t142/native/README.md', '万维局浏览器/native/README.md'),
    ('_t142/game/AndroidManifest.xml', '万维局浏览器/游戏工程/AndroidManifest.xml'),
    ('_t142/game/java/com/wanwei/tactical/MainActivity.java',
     '万维局浏览器/游戏工程/java/com/wanwei/tactical/MainActivity.java'),
    ('_t142/game/java/com/wanwei/tactical/NativeBridge.java',
     '万维局浏览器/游戏工程/java/com/wanwei/tactical/NativeBridge.java'),
    ('_t142/game/jni/tactical_native.cpp', '万维局浏览器/游戏工程/jni/tactical_native.cpp'),
    ('_t142/game/jni/CMakeLists.txt', '万维局浏览器/游戏工程/jni/CMakeLists.txt'),
    ('_t142/game/res/values/strings.xml', '万维局浏览器/游戏工程/res/values/strings.xml'),
    ('_t142/game/assets/game.html', '万维局浏览器/游戏工程/assets/game.html'),
    ('app/java/com/wanweiju/browser/NovaShare.java',
     '万维局浏览器/app/java/com/wanweiju/browser/NovaShare.java'),
    ('_t142/rebuild131.sh', '万维局浏览器/bench/rebuild131.sh'),
    ('_t142/pack131.py', '万维局浏览器/bench/pack131.py'),
    ('_t142/run_regress131.py', '万维局浏览器/bench/run_regress131.py'),
    ('_t142/rebuild129.sh', '万维局浏览器/bench/rebuild129.sh'),
    ('_t142/pack129.py', '万维局浏览器/bench/pack129.py'),
    ('_t142/run_regress129.py', '万维局浏览器/bench/run_regress129.py'),
    ('_t137/rebuild128.sh', '万维局浏览器/bench/rebuild128.sh'),
    ('_t137/pack128.py', '万维局浏览器/bench/pack128.py'),
    ('_t137/run_regress128.py', '万维局浏览器/bench/run_regress128.py'),
    ('_t136/run_regress127.py', '万维局浏览器/bench/run_regress127.py'),
    ('_t136/rebuild127.sh', '万维局浏览器/bench/rebuild127.sh'),
    ('_t136/pack127.py', '万维局浏览器/bench/pack127.py'),
    ('app/java/com/wanweiju/browser/ApkGuard.java',
     '万维局浏览器/app/java/com/wanweiju/browser/ApkGuard.java'),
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
      ['ZipToTxt.java','ViewerActivity.java','Changelog.java','SourceFlat.java',
       'GitHubSpiderActivity.java','RepoCrawl.java','RepoQueueService.java',
       'MiniJson.java','GitHubApi.java','GitHubSpider.java',
       'RepoClone.java','PyCodeActivity.java','PyLite.java','PyRunner.java',
       'PyLint.java','TranslateGate.java','WebBlack.java',
       'Test140.java','Test142.java','Test143.java','Test144.java','Test145.java','Test146.java','Test147.java','Test148.java',
       'rebuild145.sh','pack145.py','run_regress145.py','make_src_txt_final.py',
       '作者原始_UI优化版.txt','GitHubUpload.java','WebChromeClient$FileChooserParams.java','nova_src.zip','nova_full.txt']))
print('鸿蒙目录已下线', not any('harmony' in n for n in ns))
