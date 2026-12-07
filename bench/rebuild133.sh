#!/bin/bash
# 0.133 重出：运行 Python（PyLite 子集 / PyRunner 并行 / CodeLint 行号），14 道同步 + 8 个针对性测试 + 全量有效回归。
cd /data/workspace || exit 1
set -e
echo "=== 0.133 重出（运行 Python · 并行 · 查语法）==="
APP='app/java/com/wanweiju/browser'
echo "=== 1. 编译本轮改动类 + 12 个测试（含 Test138）==="
java -jar _build/ecj.jar -source 1.8 -target 1.8 -encoding UTF-8 -nowarn \
  -cp _build/android.jar:_t64/stubcls:_t77/classes -d _t77/classes \
  $APP/ApkGuard.java $APP/CodeLint.java $APP/CodeSearch.java $APP/CodeSearchActivity.java \
  $APP/HtmlRuntimeActivity.java $APP/ExportGuard.java $APP/Store.java $APP/Prefs.java \
  $APP/AppDownload.java $APP/DownloadGate.java $APP/DownloadBackend.java $APP/HtmlViewActivity.java \
  $APP/SourceFlat.java $APP/NovaInstallActivity.java $APP/NovaShare.java $APP/NovaPlugin.java \
  $APP/GameDetect.java $APP/GameActivity.java \
  $APP/PyLite.java $APP/PyRunner.java $APP/PyCodeActivity.java \
  $APP/FileCreate.java $APP/QrEncode.java $APP/QrDecode.java $APP/QrResult.java \
  $APP/QrScanActivity.java $APP/FileActivity.java \
  $APP/ViewerActivity.java $APP/ImageFullActivity.java $APP/MainActivity.java $APP/Changelog.java \
  _t124/Test120.java _t125/Test121.java _t126/Test122.java _t127/Test123.java \
  _t128/Test124.java _t129/Test125.java _t130/Test126.java _t131/Test127.java _t135/Test131.java _t136/Test132.java _t137/Test133.java _t138/Test134.java _t139/Test135.java _t140/Test136.java _t141/Test137.java _t142/Test138.java _t51/DumpLog.java \
  > /tmp/ecj121c.log 2>&1 || { echo "✗ 编译失败"; cat /tmp/ecj121c.log; exit 1; }
echo "  ✓ 编译通过"
echo "=== 2. 日志 133 版 + 注入脚本语法卡口 ==="
java -cp _t77/classes:_build/android.jar DumpLog | tail -1
grep -c '^v0\.' _t51/changelog_full.txt | grep -q '^133$' || { echo "✗ 日志不是 133 版"; exit 1; }
python3 _t119/check_js.py | tail -1
echo "=== 2a. 重建《万维战术》独立游戏 APK + V1/V2/V3 真验 ==="
python3 -u _t141/build_game_apk.py > /tmp/buildgame133.log 2>&1 || { tail -20 /tmp/buildgame133.log; exit 1; }
java -cp _t141/chkcls:_build/apksig.jar ChkGame 万维战术.apk 21 | tail -1
echo "=== 2b. V4 伴随签名真验（ApkVerifier 带 .idsig）==="
java -jar _build/ecj.jar -source 1.8 -target 1.8 -encoding UTF-8 -nowarn \
  -cp _build/apksig.jar -d _t131/cls _t131/ChkV4.java > /tmp/ecjv4chk133.log 2>&1 || { cat /tmp/ecjv4chk133.log; exit 1; }
java -cp _t131/cls:_build/apksig.jar ChkV4 NovaIDE-release.apk NovaIDE-release.apk.idsig 30 | tail -1
java -cp _t131/cls:_build/apksig.jar ChkV4 NovaIDE-release.apk NovaIDE-release.apk.idsig 21 | tail -1
echo "=== 3. 源码页 / 轻量版 / APK ==="
python3 _t68/make_src_html.py > /tmp/ms133.log && tail -1 /tmp/ms133.log
python3 - <<'PY'
import re
p='万维局浏览器_全部源码.html'; t=open(p,encoding='utf-8').read(); n=0
for f in ['WorldFacts.java','WorldDataset.java','WorldIndex.java','WorldDatasetActivity.java']:
    t2=re.sub(r'<h3[^>]*>[^<]*'+re.escape(f)+r'[^<]*</h3>\s*<pre[^>]*>.*?</pre>','',t,flags=re.S)
    t2=re.sub(r'<a href="#f\d+">[^<]*'+re.escape(f)+r'</a>\n','',t2)
    if t2!=t: n+=1; t=t2
open(p,'w',encoding='utf-8',newline='\n').write(t)
print('✓ 源码页剔除旧类',n,'| 编码器',t.count('QrEncode'),'| 新建文件',t.count('FileCreate'),'| 平铺',t.count('SourceFlat'),'| 查错',t.count('CodeLint'),'| 真内核',t.count('HtmlRuntimeActivity'),
      '| 保护',t.count('ExportGuard'),'| JS按钮',t.count('WebChromeClient'),
      '| APK边界',t.count('ApkGuard'),'| 仅APK',t.count('仅 APK'),'| EACCES',t.count('EACCES'),'| NovaShare',t.count('NovaShare'),
      '| 游戏',t.count('GameActivity')+t.count('万维战术'))
PY
cp 万维局浏览器_全部源码.html app/assets/all_source.html
python3 _t71/build_site.py lite > /tmp/l133.log && tail -1 /tmp/l133.log
python3 -u _t77/rebuild_fast.py > /tmp/rb133.log 2>&1; echo "APK=$(tail -1 /tmp/rb133.log)"
echo "=== 3b. 重出 0.133 纯 TXT 源码（全量 + 三卷）==="
python3 -u _t142/make_src_txt_final.py
echo "=== 4. 源码包 ==="
python3 _t56/pack56.py > /dev/null 2>&1
python3 _t142/pack133.py
echo "=== 5. 运行 把APK搬进官网.py（重渲染 + 14 道同步）==="
python3 把APK搬进官网.py > /tmp/embed133.log 2>&1; echo "搬APK=$?"; grep -E '14 项|完成：' /tmp/embed133.log | tail -3
echo "=== 6. 最终核验 ==="
python3 _t91/verify_sync.py | tail -1
python3 - <<'PY'
import re,zipfile,io,base64,hashlib,subprocess
t=open('万维局浏览器官网.html',encoding='utf-8',errors='replace').read()
tb=open('万维局浏览器官网.html','rb').read(); apk=open('万维局浏览器.apk','rb').read()
src=open('万维局浏览器_源码.zip','rb').read(); full=open('万维局浏览器官网_源码.txt','rb').read()
z=zipfile.ZipFile(io.BytesIO(apk)); zs=zipfile.ZipFile(io.BytesIO(src)); dex=z.read('classes.dex')
print('版本行',re.findall(r'<dd id="verLine">([^<]+)</dd>',t)[:1])
print('完整TXT==官网',full==tb,'| 内嵌APK',base64.b64decode(re.search(r'id="apk-data">(.*?)</script>',t,re.S).group(1))==apk,
      '| 内嵌源码包',base64.b64decode(re.search(r'id="src-data">(.*?)</script>',t,re.S).group(1))==src)
print('SHA 标注',hashlib.sha256(apk).hexdigest() in t and hashlib.sha256(src).hexdigest() in t)
print('官网 0.133 口径', all(x in t for x in ['共 133 版','Asia/Shanghai','v0.133','v0.131','v0.130','v0.129',
      'v0.128','v0.127','代码搜索','HtmlRuntimeActivity','ExportGuard','MediaStore',
      '万维局加速','WebChromeClient','ApkGuard','SIZE_ONLY','反汇编','nova_full.txt',
      '仅 APK','nonApkTools()','0.130 补正','open failed: EACCES',
      'nova.cloudEndpoint','NovaIDE-release-2.apk','NovaShare']) and 'v0.123）' not in t)
print('dex 已无 0.123 类', all(x.encode() not in dex for x in
      ['Lcom/wanweiju/browser/ColorGrid;','Lcom/wanweiju/browser/FrameSeq;',
       'Lcom/wanweiju/browser/PixelActivity;']))
print('dex 保留 0.122 / 0.125 / 0.126 / 0.127 / 0.128 / 0.129 / 0.130 / 0.131 / 0.133', all(x.encode() in dex for x in
      ['SourceFlat','ASSET_IDSIG','ASSET_ZIP','nova_src.zip','REQ_SRC','0.122',
       'CodeLint','CodeSearch','CodeSearchActivity','EXTRA_HIGHLIGHT','0.125',
       'HtmlRuntimeActivity','WWJDiag','js_selftest.html','0.126',
       'ExportGuard','selfDlPublish','publishNote','MAX_PUBLISH','lastExportKind','0.127',
       'dlg[0].dismiss','保存并运行 JS','WebChromeClient','isMarkupFile','0.128',
       'ApkGuard','apkHexDebug','showApkInfo','SIZE_ONLY','0.129',
       'nonApkTools','scopeNote','仅 APK','0.130',
       'NovaShare','uniqueName','eaccesCause','0.131',
       'GameDetect','GameActivity','0.133']))
key=open('_build/keystore/key.pem','rb').read(); probe=key.splitlines()[1][:40]
print('私钥残留',sum(probe in z.read(n) for n in z.namelist()),sum(probe in zs.read(n) for n in zs.namelist()),probe in tb)
open('/tmp/_c121.der','wb').write(z.read('META-INF/CERT.RSA'))
subprocess.run(['openssl','pkcs7','-inform','DER','-in','/tmp/_c121.der','-print_certs','-out','/tmp/_c121.pem'],capture_output=True)
fp=subprocess.run(['openssl','x509','-in','/tmp/_c121.pem','-noout','-fingerprint','-sha256'],capture_output=True,text=True).stdout.strip()
print('原证书','EB:3B:26:E1:20:50:D7:14' in fp,'| V2/V3',b'APK Sig Block 42' in apk)
print('源码包已剔除 0.123 功能/脚本', all(not any(n.endswith(x) for n in zs.namelist()) for x in
      ['ColorGrid.java','FrameSeq.java','PixelActivity.java','Test128.java',
       '色号渲染示例.png','rebuild123.sh','pack123.py','run_regress123.py']))
print('源码包本轮文件', all(any(n.endswith(x) for n in zs.namelist()) for x in
      ['CodeLint.java','CodeSearch.java','CodeSearchActivity.java',
      'MainActivity.java','FileActivity.java','ViewerActivity.java','Changelog.java',
      'Test131.java','Test133.java','Test133.java','Test134.java','Test135.java','Test136.java','Test137.java',
      'rebuild133.sh','pack133.py','build_game_apk.py','ChkGame.java','GameDetect.java','GameActivity.java',
      'wanwei_tactical.html','万维战术.apk','tactical_native.cpp','CMakeLists.txt',
      'NovaShare.java','NovaInstallActivity.java','Prefs.java',
      'ExportGuard.java','Store.java','AppDownload.java',
      'HtmlRuntimeActivity.java','FileCreate.java','ApkGuard.java','ViewerActivity.java',
      'nova_src.zip','nova_ide.apk.idsig']))
PY
echo "=== 7. 针对性回归（本轮 8 个仍有效的类；Test137 三条写死 0.132 的快照断言已按 0.104 先例改动态口径；Test136 写死 0.131 的 3 条继续如实不计入）==="
for T in Test120 Test121 Test122 Test123 Test124 Test125 Test137 Test138; do timeout 150 java -cp _t77/classes:_build/android.jar $T 2>&1 | tail -2; done
echo "=== 8. 全量有效回归 ===="
python3 _t142/run_regress133.py | tail -3
echo "=== 完成 ==="
