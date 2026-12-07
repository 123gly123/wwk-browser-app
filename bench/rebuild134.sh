#!/bin/bash
# 0.134 重出：手机没装任何外部 App 也能跑 Py（打开即跑 + 零依赖文案 + 子集补厚），
# 14 道同步 + 9 个针对性测试 + 全量有效回归。日志写 _t143/ 持久目录，不用 /tmp。
cd /data/workspace || exit 1
set -e
echo "=== 0.134 重出（零外部依赖运行 Python）==="
APP='app/java/com/wanweiju/browser'
echo "=== 1. 编译本轮改动类 + 13 个测试（含 Test139）==="
java -jar _build/ecj.jar -source 1.8 -target 1.8 -encoding UTF-8 -nowarn \
  -cp _build/android.jar:_t64/stubcls:_t77/classes -d _t77/classes \
  $APP/PyLite.java $APP/PyRunner.java $APP/PyCodeActivity.java \
  $APP/ApkGuard.java $APP/CodeLint.java $APP/CodeSearch.java $APP/CodeSearchActivity.java \
  $APP/HtmlRuntimeActivity.java $APP/ExportGuard.java $APP/Store.java $APP/Prefs.java \
  $APP/AppDownload.java $APP/DownloadGate.java $APP/DownloadBackend.java $APP/HtmlViewActivity.java \
  $APP/SourceFlat.java $APP/NovaInstallActivity.java $APP/NovaShare.java $APP/NovaPlugin.java \
  $APP/GameDetect.java $APP/GameActivity.java \
  $APP/FileCreate.java $APP/QrEncode.java $APP/QrDecode.java $APP/QrResult.java \
  $APP/QrScanActivity.java $APP/FileActivity.java \
  $APP/ViewerActivity.java $APP/ImageFullActivity.java $APP/MainActivity.java $APP/Changelog.java \
  _t124/Test120.java _t125/Test121.java _t126/Test122.java _t127/Test123.java \
  _t128/Test124.java _t129/Test125.java _t130/Test126.java _t131/Test127.java \
  _t135/Test131.java _t136/Test132.java _t137/Test133.java _t138/Test134.java \
  _t139/Test135.java _t140/Test136.java _t141/Test137.java _t142/Test138.java \
  _t143/Test139.java _t51/DumpLog.java \
  > _t143/ecj134.log 2>&1 || { echo "✗ 编译失败"; cat _t143/ecj134.log; exit 1; }
echo "  ✓ 编译通过"
echo "=== 2. 日志 134 版 + 注入脚本语法卡口 ==="
java -cp _t77/classes:_build/android.jar DumpLog | tail -1
grep -c '^v0\.' _t51/changelog_full.txt | grep -q '^134$' || { echo "✗ 日志不是 134 版"; exit 1; }
python3 _t119/check_js.py | tail -1
echo "=== 2a. 重建《万维战术》独立游戏 APK + V1/V2/V3 真验 ==="
python3 -u _t141/build_game_apk.py > _t143/buildgame134.log 2>&1 || { tail -20 _t143/buildgame134.log; exit 1; }
java -cp _t141/chkcls:_build/apksig.jar ChkGame 万维战术.apk 21 | tail -1
echo "=== 2b. V4 伴随签名真验（ApkVerifier 带 .idsig）==="
java -jar _build/ecj.jar -source 1.8 -target 1.8 -encoding UTF-8 -nowarn \
  -cp _build/apksig.jar -d _t131/cls _t131/ChkV4.java > _t143/ecjv4chk134.log 2>&1 || { cat _t143/ecjv4chk134.log; exit 1; }
java -cp _t131/cls:_build/apksig.jar ChkV4 NovaIDE-release.apk NovaIDE-release.apk.idsig 30 | tail -1
java -cp _t131/cls:_build/apksig.jar ChkV4 NovaIDE-release.apk NovaIDE-release.apk.idsig 21 | tail -1
echo "=== 3. 源码页 / 轻量版 / APK ==="
python3 _t68/make_src_html.py > _t143/ms134.log && tail -1 _t143/ms134.log
python3 - <<'PY'
import re
p='万维局浏览器_全部源码.html'; t=open(p,encoding='utf-8').read(); n=0
for f in ['WorldFacts.java','WorldDataset.java','WorldIndex.java','WorldDatasetActivity.java']:
    t2=re.sub(r'<h3[^>]*>[^<]*'+re.escape(f)+r'[^<]*</h3>\s*<pre[^>]*>.*?</pre>','',t,flags=re.S)
    t2=re.sub(r'<a href="#f\d+">[^<]*'+re.escape(f)+r'</a>\n','',t2)
    if t2!=t: n+=1; t=t2
open(p,'w',encoding='utf-8',newline='\n').write(t)
print('✓ 源码页剔除旧类',n,'| PyLite',t.count('PyLite'),'| PyRunner',t.count('PyRunner'),
      '| 打开即跑',t.count('autoRun'),'| 零依赖',t.count('没装任何外部 App'))
PY
cp 万维局浏览器_全部源码.html app/assets/all_source.html
python3 _t71/build_site.py lite > _t143/l134.log && tail -1 _t143/l134.log
python3 -u _t77/rebuild_fast.py > _t143/rb134.log 2>&1; echo "APK=$(tail -1 _t143/rb134.log)"
echo "=== 3b. 重出 0.134 纯 TXT 源码（全量 + 三卷）==="
python3 -u _t143/make_src_txt_final.py
echo "=== 4. 源码包 ==="
python3 _t56/pack56.py > /dev/null 2>&1
python3 _t143/pack134.py
echo "=== 5. 运行 把APK搬进官网.py（重渲染 + 14 道同步）==="
python3 把APK搬进官网.py > _t143/embed134.log 2>&1; echo "搬APK=$?"; grep -E '14 项|完成：' _t143/embed134.log | tail -3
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
print('官网 0.134 口径', all(x in t for x in ['共 134 版','Asia/Shanghai','v0.134','v0.133','v0.132',
      '零外部依赖照跑','（v0.134）','PyLite','PyRunner','autoRun','可选：外部 CPython',
      "split(','",'没装就如实列出来','nova_full.txt','仅 APK','EACCES','万维局加速']) and 'v0.123）' not in t)
print('dex 已无 0.123 类', all(x.encode() not in dex for x in
      ['Lcom/wanweiju/browser/ColorGrid;','Lcom/wanweiju/browser/FrameSeq;',
       'Lcom/wanweiju/browser/PixelActivity;']))
print('dex 保留 0.122~0.134', all(x.encode() in dex for x in
      ['SourceFlat','ASSET_IDSIG','nova_src.zip','CodeLint','CodeSearchActivity',
       'HtmlRuntimeActivity','WWJDiag','ExportGuard','selfDlPublish',
       "dlg[0].dismiss",'WebChromeClient','isMarkupFile','ApkGuard','SIZE_ONLY',
       'nonApkTools','仅 APK','NovaShare','uniqueName','GameDetect','GameActivity',
       'PyLite','PyRunner','PyCodeActivity','autoRun','0.134']))
key=open('_build/keystore/key.pem','rb').read(); probe=key.splitlines()[1][:40]
print('私钥残留',sum(probe in z.read(n) for n in z.namelist()),sum(probe in zs.read(n) for n in zs.namelist()),probe in tb)
open('_t143/_c134.der','wb').write(z.read('META-INF/CERT.RSA'))
subprocess.run(['openssl','pkcs7','-inform','DER','-in','_t143/_c134.der','-print_certs','-out','_t143/_c134.pem'],capture_output=True)
fp=subprocess.run(['openssl','x509','-in','_t143/_c134.pem','-noout','-fingerprint','-sha256'],capture_output=True,text=True).stdout.strip()
print('原证书','EB:3B:26:E1:20:50:D7:14' in fp,'| V2/V3',b'APK Sig Block 42' in apk)
print('源码包已剔除 0.123 功能/脚本', all(not any(n.endswith(x) for n in zs.namelist()) for x in
      ['ColorGrid.java','FrameSeq.java','PixelActivity.java','Test128.java',
       '色号渲染示例.png','rebuild123.sh','pack123.py','run_regress123.py']))
print('源码包本轮文件', all(any(n.endswith(x) for n in zs.namelist()) for x in
      ['PyLite.java','PyRunner.java','PyCodeActivity.java','Test139.java','rebuild134.sh',
       'pack134.py','run_regress134.py','make_src_txt_final.py','万维局浏览器_源码_全量.txt',
       '万维战术.apk','tactical_native.cpp','GameDetect.java','GameActivity.java']))
txt=open('万维局浏览器_源码_全量.txt','rb').read()
print('全量 TXT 含 PyLite / 纯 UTF-8 / 无 ZIP 魔数',b'PyLite.java' in txt,b'\x00' not in txt,b'PK\x03\x04' not in txt)
PY
echo "=== 7. 针对性回归（本轮 9 个仍有效的类；Test137/138 写死旧版本号的快照断言已按 0.104 先例改动态口径）==="
for T in Test120 Test121 Test122 Test123 Test124 Test125 Test137 Test138 Test139; do timeout 150 java -cp _t77/classes:_build/android.jar $T 2>&1 | tail -2; done
echo "=== 8. 全量有效回归（结果写 _t143/reg134.log）==="
python3 _t143/run_regress134.py > _t143/reg134.log 2>&1 || true
grep -E '有效回归|不计入的类' _t143/reg134.log | head -3
echo "  通过类数 $(grep -c '  ✓ Test' _t143/reg134.log) / 不计入 $(grep -c '  - Test' _t143/reg134.log)"
echo "=== 完成 ==="
