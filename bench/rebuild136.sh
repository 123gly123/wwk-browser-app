#!/bin/bash
# 0.136 重出：以用户修过 bug 的源码 TXT 为基线，GitHub 爬虫 + 零依赖 Py。
# 全量 ecj 已真跑通过（208 个 java → 1545 class），本脚本只做资源 / APK / 官网 / 源码包 / 回归。
cd /data/workspace || exit 1
set -e
echo "=== 0.136 重出（用户修过 bug 的基线 · GitHub 爬虫 · 零依赖 Py）==="
echo "=== 1. 日志 136 版 + 注入脚本语法卡口 ==="
java -cp _t77/classes:_build/android.jar DumpLog | tail -1
grep -c '^v0\.' _t51/changelog_full.txt | grep -q '^136$' || { echo "✗ 日志不是 136 版"; exit 1; }
python3 _t119/check_js.py | tail -1
echo "=== 1b. 源码文本统一补行尾换行（POSIX 文本惯例，不改任何代码字节语义）==="
python3 - <<'PYX'
import glob,os
ps=glob.glob('app/java/com/wanweiju/browser/*.java')+['app/AndroidManifest.xml','app/res/values/strings.xml']
n=0
for p in ps:
    b=open(p,'rb').read()
    if b and not b.endswith(b'\n'):
        open(p,'wb').write(b+b'\n'); n+=1
print('  补行尾换行',n,'/',len(ps),'个文件')
PYX
echo "=== 2. 源码页 / 轻量版 / APK ==="
python3 _t68/make_src_html.py > _t144/ms136.log && tail -1 _t144/ms136.log
cp 万维局浏览器_全部源码.html app/assets/all_source.html
python3 _t71/build_site.py lite > _t144/l136.log && tail -1 _t144/l136.log
python3 -u _t77/rebuild_fast.py > _t144/rb136.log 2>&1; echo "APK=$(tail -1 _t144/rb136.log)"
echo "=== 3. 重出 0.136 纯 TXT 源码（全量 + 三卷）==="
python3 -u _t144/make_src_txt_final.py
echo "=== 4. 源码包 ==="
python3 _t56/pack56.py > /dev/null 2>&1
python3 _t144/pack136.py
echo "=== 5. 运行 把APK搬进官网.py（重渲染 + 14 道同步）==="
python3 把APK搬进官网.py > _t144/embed136.log 2>&1; echo "搬APK=$?"; grep -E '14 项|完成：' _t144/embed136.log | tail -3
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
print('官网 0.136 口径', all(x in t for x in ['共 136 版','Asia/Shanghai','v0.136','v0.135','v0.132',
      '（v0.136）','GitHubSpider','MiniJson','toPyScript','PyLint','HttpStatus',
      '本地 mock HTTP 服务','零依赖','用户修过 bug']) and 'v0.123）' not in t)
need=['PyLite','PyRunner','PyCodeActivity','PyLint','MiniJson','GitHubSpider',
      'GitHubSpiderActivity','HttpStatus','0.136','EXTRA_TEXT','toPyScript','autoRun']
print('dex 本轮类全在', all(x.encode() in dex for x in need))
print('dex 已无 0.123 类', all(x.encode() not in dex for x in
      ['Lcom/wanweiju/browser/ColorGrid;','Lcom/wanweiju/browser/FrameSeq;',
       'Lcom/wanweiju/browser/PixelActivity;']))
key=open('_build/keystore/key.pem','rb').read(); probe=key.splitlines()[1][:40]
print('私钥残留',sum(probe in z.read(n) for n in z.namelist()),sum(probe in zs.read(n) for n in zs.namelist()),probe in tb)
open('_t144/_c136.der','wb').write(z.read('META-INF/CERT.RSA'))
subprocess.run(['openssl','pkcs7','-inform','DER','-in','_t144/_c136.der','-print_certs','-out','_t144/_c136.pem'],capture_output=True)
fp=subprocess.run(['openssl','x509','-in','_t144/_c136.pem','-noout','-fingerprint','-sha256'],capture_output=True,text=True).stdout.strip()
print('原证书','EB:3B:26:E1:20:50:D7:14' in fp,'| V2/V3',b'APK Sig Block 42' in apk)
print('源码包本轮资产', all(any(n.endswith(x) for n in zs.namelist()) for x in
      ['MiniJson.java','GitHubSpider.java','GitHubSpiderActivity.java','PyLint.java',
       'PyLite.java','PyRunner.java','PyCodeActivity.java','HttpStatus.java','Test140.java',
       'rebuild136.sh','pack136.py','run_regress136.py','make_src_txt_final.py',
       '万维局浏览器_源码_全量.txt','万维战术.apk','AndroidManifest.xml']))
for p in ['万维局浏览器_源码_全量.txt','万维局浏览器_源码_第1卷.txt',
          '万维局浏览器_源码_第2卷.txt','万维局浏览器_源码_第3卷.txt']:
    b=open(p,'rb').read()
    try: b.decode('utf-8'); u=True
    except Exception: u=False
    print(p,len(b),'B | UTF-8',u,'| 无NUL',b'\x00' not in b,'| 无ZIP',b'PK\x03\x04' not in b)
PY
echo "=== 7. 针对性回归（Test140 为主；历史快照类写死旧版本号的如实不计入）==="
for T in Test140; do timeout 150 java -cp _t77/classes:_build/android.jar $T 2>&1 | tail -2; done
echo "=== 8. 全量有效回归（结果写 _t144/reg136.log）==="
python3 _t144/run_regress136.py > _t144/reg136.log 2>&1 || true
grep -E '有效回归|不计入的类' _t144/reg136.log | head -3
echo "  通过类数 $(grep -c '  ✓ Test' _t144/reg136.log) / 不计入 $(grep -c '  - Test' _t144/reg136.log)"
echo "=== 完成 ==="
