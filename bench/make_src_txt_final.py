# -*- coding: utf-8 -*-
"""最终交付：① 一份全量单 TXT ② 三卷分卷 TXT（每卷约 1.3MB）。
两者内容相同、用途不同：单份给能吃大文本的解析工具，分卷给会超时的解析服务。
均为 UTF-8 纯文本，无 ZIP / APK / base64 / 二进制，不写路径、只写文件名 + 正文。"""
import os, glob, re, hashlib
WS='/data/workspace'
fs=sorted(glob.glob(WS+'/app/java/com/wanweiju/browser/*.java'))
extra=[(WS+'/app/AndroidManifest.xml','AndroidManifest.xml'),
       (WS+'/app/res/values/strings.xml','strings.xml')]
extra=[e for e in extra if os.path.exists(e[0])]
items=[(f,os.path.basename(f)) for f in fs]+extra
sz=[os.path.getsize(p) for p,_ in items]; n=len(items); tot=sum(sz)
P=[0]
for x in sz: P.append(P[-1]+x)
MARK='##### WWJ_SRC_FILE {idx:03d} {name} #####'
allnames=[nm for _,nm in items]

def header(k,N,cnt,start):
    o=['='*64,
       '万维局浏览器 · 源码纯文本 TXT　' + ('全量单份' if N==1 else '第 %d / %d 卷'%(k,N)),
       '='*64,
       '版本：0.142（共 142 版）　编码：UTF-8　格式：纯文本，无压缩、无 base64、无二进制',
       '内容：Android App 全部 Java 源码 + 两份纯文本配置，按文件名平铺；',
       '      不写目录路径、不建子目录，只写文件名与正文。',
       '分隔：每个文件以 `##### WWJ_SRC_FILE 序号 文件名 #####` 开头，正文原样，下一分隔符结束。',
       '本次文件数：%d　交付总文件数：%d　源码总字节：%d'%(cnt,len(allnames),tot),
       '-'*64,'【全部文件清单（按本交付顺序）】']
    for j,nm in enumerate(allnames,1):
        o.append('%03d  %s%s'%(j,nm,('   ← 本卷' if start<j<=start+cnt else '') if N>1 else ''))
    o += ['-'*64,'']
    return [x+'\n' for x in o]

def body_lines(seq,base):
    o=[]
    for j,(p,nm) in enumerate(seq,base+1):
        txt=open(p,'rb').read().decode('utf-8')
        if not txt.endswith('\n'): txt+='\n'
        o.append(MARK.format(idx=j,name=nm)+'\n')
        o.append(txt)
    return o

def write(path,lines):
    # 所有元素自带行尾换行，直接拼接：两个 MARK 之间恰好是文件正文，还原无歧义。
    b=''.join(lines).encode('utf-8')
    open(path,'wb').write(b)
    return b

# ---------- ① 全量单份 ----------
b=write(WS+'/万维局浏览器_源码_全量.txt',
        header(1,1,n,0)+body_lines(items,0))
print('全量单份 %d 文件 %d B (%.2f MiB) SHA=%s'%(n,len(b),len(b)/1024/1024,hashlib.sha256(b).hexdigest()[:16]))

# ---------- ② 三卷：DP 按文件边界均分 ----------
N=3; target=tot/N
INF=float('inf')
dp=[[INF]*(n+1) for _ in range(N+1)]; pre=[[-1]*(n+1) for _ in range(N+1)]
dp[0][0]=0
for k in range(1,N+1):
    for j in range(k,n+1):
        for i in range(k-1,j):
            if dp[k-1][i]==INF: continue
            v=dp[k-1][i]+(P[j]-P[i]-target)**2
            if v<dp[k][j]: dp[k][j]=v; pre[k][j]=i
bounds=[n]; j=n
for k in range(N,0,-1):
    bounds.append(pre[k][j]); j=pre[k][j]
bounds=sorted(bounds)
start=0
for k in range(N):
    seq=items[bounds[k]:bounds[k+1]]
    b=write(WS+'/万维局浏览器_源码_第%d卷.txt'%(k+1),
            header(k+1,N,len(seq),start)+body_lines(seq,start))
    print('第%d卷 %3d 文件 %8d B (%.2f MiB) SHA=%s'%
          (k+1,len(seq),len(b),len(b)/1024/1024,hashlib.sha256(b).hexdigest()[:16]))
    start+=len(seq)

# ---------- 校验：两种交付都能逐字节还原全部文件 ----------
pat=re.compile(r'^##### WWJ_SRC_FILE (\d{3}) (\S+) #####$',re.M)
disk={nm:open(p,'rb').read() for p,nm in items}
def recover(paths):
    got={}
    for p in paths:
        t=open(p,'rb').read().decode('utf-8')
        ms=list(pat.finditer(t))
        for i,m in enumerate(ms):
            end=ms[i+1].start() if i+1<len(ms) else len(t)
            s=t[m.end():end]
            if s.startswith('\n'): s=s[1:]
            got[m.group(2)]=s.encode('utf-8')
    return got
for label,paths in [('全量',[WS+'/万维局浏览器_源码_全量.txt']),
                    ('三卷',[WS+'/万维局浏览器_源码_第%d卷.txt'%k for k in range(1,4)])]:
    got=recover(paths); bad=[nm for nm in disk if got.get(nm)!=disk[nm]]
    print('%s还原：%d/%d 一致，不一致 %d'%(label,len(disk)-len(bad),len(disk),len(bad)))
    if bad: print(bad[:5]); raise SystemExit(2)
for p in [WS+'/万维局浏览器_源码_全量.txt']+[WS+'/万维局浏览器_源码_第%d卷.txt'%k for k in range(1,4)]:
    b=open(p,'rb').read(); b.decode('utf-8')
    assert b'\x00' not in b and b'PK\x03\x04' not in b and b'dex\n035' not in b
print('✓ 纯 UTF-8 / 无二进制 / 两种交付都 %d 文件逐字节可还原' % len(disk))
