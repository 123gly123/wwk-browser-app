# -*- coding: utf-8 -*-
"""0.51 官网：如实说明 + 只填一次用户名 + 最终 APK 内嵌数据注入。

用法：
  python3 make_site51.py stage1   # 文案 + 内置轻量版（构建 APK 之前跑）
  python3 make_site51.py stage2   # 用最终 APK 注入交付版 HTML（构建之后跑）
"""
import sys, re, os, base64, hashlib, datetime

SITE = '/data/workspace/万维局浏览器官网.html'
LITE = '/data/workspace/app/assets/wwj_site_index.html'
APK = '/data/workspace/万维局浏览器.apk'
TIME = datetime.datetime.now().strftime('%Y-%m-%d %H:%M')

# ---------- 共同文案替换：去掉夸大 / 改成一次用户名 / 补超时如实说明 ----------
def rewrite(t):
    rep = [
      ('<b>🌐 自研 DNS 与加速</b>', '<b>🌐 自研 DNS（解析与诊断）</b>'),
      ('<span class="yes">双必填直达仓库；自动进添加文件页、按可见文本点按钮、填内容并点提交；可选官方 REST API 直连</span>',
       '<span class="yes">只填一次用户名；仓库名按官方规则确定性推导；自动进添加文件页、按可见文本点按钮、填内容并点提交；可选官方 REST API 直连</span>'),
      ('<span class="no">自动点击依赖 GitHub 当前页面结构，改版会失效并提示手动点；需要登录与写权限</span>',
       '<span class="no">自动点击依赖 GitHub 当前页面结构，改版会失效并提示手动点；需要登录与写权限；推导的是用户站点仓库，不是从列表猜「最新仓库」</span>'),
      ('<li>填 <b>用户名</b> 和 <b>仓库名称</b>（两个都必填；地址明文显示、可选中复制，不是密码）</li>',
       '<li><b>只填一次用户名</b>（只存本机，之后所有面板自动带出）；仓库名按 GitHub 官方用户站点规则自动推导为 <code>用户名.github.io</code>，地址明文可复制、不是密码；想用别的仓库在那栏直接改</li>'),
      ('<li>站点地址：项目站 <code>https://用户名.github.io/仓库名/</code>；仓库名等于 <code>用户名.github.io</code> 时为 <code>https://用户名.github.io/</code></li>',
       '<li>默认站点地址：<code>https://用户名.github.io/</code>（用户站点）；若改用别的仓库名，则是项目站 <code>https://用户名.github.io/仓库名/</code></li>'),
      ('<dt>版本</dt><dd>0.51（2026-11-23 12:52，Asia/Shanghai）</dd>',
       '<dt>版本</dt><dd>0.51（' + TIME + '，Asia/Shanghai）</dd>'),
    ]
    for o, n in rep:
        assert o in t, '文案未命中: ' + o[:40]
        t = t.replace(o, n, 1)

    # 新增：GitHub 打不开 / 下载不了的如实说明（放在「联网行为」之前）
    anchor = '  <h2>联网行为（如实列出，不写「不上传数据」）</h2>'
    block = '''  <h2>GitHub 打不开 / 下载不了时，如实说明</h2>
  <div class="card" style="margin-top:0">
    <div class="callout warn">
      <code>net::ERR_CONNECTION_TIMED_OUT</code> 是<strong>连接阶段超时</strong>：域名已经解析到 IP、TCP 也发起过，
      是对端迟迟没回包。它<strong>不是 DNS 解析失败</strong>（那是 <code>ERR_NAME_NOT_RESOLVED</code>），
      换 DNS、清缓存都救不了跨境链路本身的拥塞或阻断。<strong>App 不承诺能把 GitHub 打开。</strong>
    </div>
    <p>这一版不再让超时干等两三轮自动重试：直接给底部诊断卡，明写失败阶段，并给四个出口 ——
    重试 / 稍后再试 / 改试 <code>www.github.com</code> / 用系统浏览器打开；
    自研 DNS 只做解析与诊断，主文档始终 WebView 直连，不偷偷切代发、不循环 reload。</p>
    <p>下载方面：这一页给了三条通道。<strong>通道 A</strong> 把安装包内嵌在页面里，点按钮由浏览器本地生成文件，
    不依赖同目录、不依赖服务端；它的大小与 SHA-256 和当前交付的 APK <strong>逐字节一致</strong>（生成时自动写入，不手写）。
    <strong>通道 B</strong> 需要 APK 与本页同目录；<strong>通道 C</strong> 用于 APK 放在别处。
    任何一条失败，页面都会如实提示，不显示「下载成功」的假状态。</p>
    <p class="sub">把本页发布到 Pages 时请同时把 APK 放进仓库根目录，否则通道 B 会是 404；
    通道 A 的内嵌数据只在交付版官网 HTML 里，内置轻量版不含它。</p>
  </div>

'''
    if anchor not in t:
        raise SystemExit('联网行为锚点缺失')
    t = t.replace(anchor, block + anchor, 1)
    return t


def stage1():
    t = open(SITE, encoding='utf-8').read()
    t = rewrite(t)
    open(SITE, 'w', encoding='utf-8').write(t)

    # 内置轻量版：与交付版同文案，但清掉 apk-data 的大段 base64，文件信息写明差异
    lite = t
    m = re.search(r'(<script type="text/plain" id="apk-data">)(.*?)(</script>)', lite, re.S)
    if m:
        lite = lite[:m.start(2)] + '' + lite[m.end(2):]
    lite = lite.replace('<dt>大小</dt><dd>1587230 字节</dd>',
                        '<dt>大小</dt><dd>— 字节（轻量版不含内嵌文件）</dd>', 1)
    lite = re.sub(r'(<code id="shaText">)[^<]*(</code>)',
                  r'\1（轻量版不含内嵌文件，校验值见交付版官网 HTML）\2', lite, count=1)
    lite = lite.replace('<!--WWJ_EMBED_BEGIN-->', '<!--WWJ_EMBED_BEGIN · 轻量版：apk-data 为空，通道 A 会提示改用 B/C，不假装下载成功-->', 1)
    open(LITE, 'w', encoding='utf-8').write(lite)
    print('stage1 完成：官网文案 / 内置轻量版', os.path.getsize(SITE), os.path.getsize(LITE))


def stage2():
    raw = open(APK, 'rb').read()
    sha = hashlib.sha256(raw).hexdigest()
    size = len(raw)
    b64 = base64.b64encode(raw).decode('ascii')
    t = open(SITE, encoding='utf-8').read()
    t = rewrite(t)   # 幂等：文案已替换过，这里再跑会因 assert 失败 —— 于是不重复跑
    open(SITE, 'w', encoding='utf-8').write(t)
    print('stage2 完成', sha, size)


if __name__ == '__main__':
    cmd = sys.argv[1] if len(sys.argv) > 1 else ''
    if cmd == 'stage1':
        stage1()
    elif cmd == 'stage2':
        # stage2 单独实现：文案已在 stage1 完成，这里只注入最终 APK 数据
        raw = open(APK, 'rb').read()
        sha = hashlib.sha256(raw).hexdigest()
        size = len(raw)
        b64 = base64.b64encode(raw).decode('ascii')
        t = open(SITE, encoding='utf-8').read()
        m = re.search(r'(<script type="text/plain" id="apk-data">)(.*?)(</script>)', t, re.S)
        assert m, 'apk-data 缺失'
        t = t[:m.start(2)] + b64 + t[m.end(2):]
        t = re.sub(r'<dt>大小</dt><dd>[^<]*</dd>',
                   '<dt>大小</dt><dd>' + str(size) + ' 字节</dd>', t, count=1)
        t = re.sub(r'(<code id="shaText">)[^<]*(</code>)',
                   lambda x: x.group(1) + sha + x.group(2), t, count=1)
        t = re.sub(r'<dt>版本</dt><dd>0\.51（[^）]*）</dd>',
                   '<dt>版本</dt><dd>0.51（' + TIME + '，Asia/Shanghai）</dd>', t, count=1)
        open(SITE, 'w', encoding='utf-8').write(t)
        print('stage2 完成：注入最终 APK', size, '字节 /', sha[:16], '… / HTML', os.path.getsize(SITE), '字节')
    else:
        raise SystemExit('用法: make_site51.py stage1|stage2')
