# -*- coding: utf-8 -*-

# ---------- Changelog 追加 ⑮ ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
old = '''        + "0.50 助手双路径 / 明文地址 / Pages 操作、0.49 双必填与 404 保护、"
        + "0.48 深色模式、0.47 点击安全层、0.42 全天加速全部不回归；"
        + "41 组验证全通过。" }'''
new = '''        + "⑮ 媒体嗅探真正接线（下载网页里的 MP4）：用户问「就不能去嗅到文件？」。"
        + "查到的根因不是没有功能 —— VideoSaver / MediaSaver 的抽取器早就写好，"
        + "菜单里也有「保存视频 / 保存音乐 / 保存媒体」，但 put(pageUrl, html) "
        + "从头到尾没有任何调用点，采集端根本没接线，点开永远是「这个页面没抓到媒体地址」。"
        + "本版新增 MediaSniff 三路采集：① shouldInterceptRequest 在 IO 线程只记录每个资源"
        + "请求的 URL（放在所有短路之前，能抓到动态插入、XHR / MediaSource 拉起的 mp4），"
        + "绝不返回非 null、不改响应、主文档仍 WebView 直连；② onPageFinished 注入一次性脚本，"
        + "扫 video / audio / source 的 src 与 currentSrc、data-src、poster、"
        + "带媒体后缀的 a[href]、performance.getEntriesByType('resource')，"
        + "经 WWJMedia 桥回传，不装常驻 Observer、不改 DOM、不拦事件；"
        + "③ 把 outerHTML 回传后喂给 VideoSaver / MediaSaver 的老正则抽取器，补上断掉的接线。"
        + "三路结果按 URL 去重、每页上限 80 条、线程安全；菜单新增「🎬 嗅探本页媒体」，"
        + "点开先重扫再列候选，标出来源（请求 / DOM / 链接 / HTML）与能不能直下。"
        + "原有的「保存视频 / 保存媒体」改为合并嗅探结果，不再永远是空的。"
        + "如实边界：blob: / data: / MSE 没有可下载直链，标明「拿不到」而不是假装能下；"
        + "m3u8 / mpd 只是播放列表或分片清单，下到的是文本或碎片而不是完整 MP4，"
        + "App 不合并、不假装能下；站点校验 Cookie / Referer 时系统下载器可能 403，"
        + "所以 Dl 新增带当前页 Referer 与该域 Cookie 的重载，并给「复制地址」出口，"
        + "回退自连写盘那条路不带自定义头也如实说明；只记录、不自动下载、不绕鉴权。"
        + "网络面板加一行本页嗅探统计。官网与内置轻量版同步加「媒体嗅探」能做到 / 做不到卡片。"
        + "0.50 助手双路径 / 明文地址 / Pages 操作、0.49 双必填与 404 保护、"
        + "0.48 深色模式、0.47 点击安全层、0.42 全天加速全部不回归；"
        + "41 组验证全通过。" }'''
assert old in t, 'changelog 尾部'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Changelog ⑮ 完成')

# ---------- README 追加 ⑩ ----------
p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read()
anchor = '''### 边界

通道 A 依赖浏览器允许脚本与 Blob 下载'''
add = '''### ⑩ 媒体嗅探：下载网页里的 MP4

**根因不是没有功能**：`VideoSaver` / `MediaSaver` 的抽取器早写好，菜单里也有
「保存视频 / 保存媒体」，但 `put(pageUrl, html)` 从来没被调用 —— 采集端没接线，
点开永远提示「这个页面没抓到媒体地址」。

| 采集路 | 抓什么 |
|---|---|
| `shouldInterceptRequest` | 每个资源请求 URL（动态插入 / XHR / MediaSource 的 mp4 分片），只记录不拦截 |
| 一次性 JS | `<video>/<audio>/<source>` 的 src·currentSrc·data-src·poster、带媒体后缀的 `a[href]`、`performance` 资源表 |
| `outerHTML` | 回传后喂给老正则抽取器，补上断掉的接线 |

三路去重、每页上限 80 条、线程安全。菜单「🎬 嗅探本页媒体」列候选并标来源；
原有「保存视频 / 保存媒体」改为合并嗅探结果。`Dl` 新增带当前页 **Referer + Cookie** 的重载，
提高视频站通过校验的概率。

**如实边界**：`blob:` / MSE 没有直链（标明拿不到）、`m3u8` / `mpd` 只是播放列表不是完整 MP4
（App 不合并）、校验严格的站可能仍 403（给复制地址）；只记录、不自动下载、不绕鉴权，
主文档仍 WebView 直连。

'''
assert anchor in t, 'README 边界锚点'
t = t.replace(anchor, add + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)
print('README ⑩ 完成')

# ---------- 官网 / 内置轻量版：加一张卡片 + 如实说明 ----------
FILES = ['/data/workspace/万维局浏览器官网.html',
         '/data/workspace/app/assets/wwj_site_index.html']
CARD = '''    <div class="item"><b>🎬 媒体嗅探（网页里的 MP4）</b>
      <span class="yes">三路记录真实地址：资源请求 / DOM 与 performance / 页面 HTML；列表标来源，可带 Referer 下载</span>
      <span class="no">blob: 与 MSE 没有直链、m3u8 只是播放列表不是完整 MP4，App 不合并也不假装能下；只记录不自动下载</span></div>
'''
for f in FILES:
    s = open(f, encoding='utf-8').read()
    anchor = '''    <div class="item"><b>📚 搜索与来源</b>'''
    assert anchor in s, '卡片锚点 ' + f
    if '<b>🎬 媒体嗅探' not in s:
        s = s.replace(anchor, CARD + anchor, 1)
    # 在「上传前先预览」段前加一段嗅探说明
    a2 = '''  <h2>👁 上传前先预览（文本 / 视频）</h2>'''
    b2 = '''  <h2>🎬 网页里的视频，可以嗅到再下载</h2>
  <div class="card" style="margin-top:0">
    <p>之前菜单里就有「保存视频」，但<strong>采集端没接线</strong> —— 抽取器写好了却从没拿到页面内容，
      点开永远提示「没抓到媒体地址」。这一版真正接上三路嗅探：资源请求回调、
      一次性扫描 <code>video / audio / source</code> 与 <code>performance</code> 资源表、
      页面 HTML 正则，全部只记录<strong>当前页真实出现 / 真实发出的地址</strong>，不猜、不拼、不破解。</p>
    <p>菜单「🎬 嗅探本页媒体」会列出候选、标出来历，能直下的交给系统下载器；
      视频站常校验 <code>Referer</code> / Cookie，所以另给「带当前页来源信息下载」和「复制地址」两个出口。</p>
    <div class="callout warn">
      <strong>如实边界</strong>：<code>blob:</code> / MediaSource 没有可下载直链，App 会标明「拿不到」；
      <code>m3u8</code> / <code>mpd</code> 只是播放列表或分片清单，下到的是文本或碎片，
      <strong>不是完整 MP4，App 不合并也不假装能下</strong>；校验严格的站点仍可能 403。
      只记录、不自动下载、不绕鉴权，主文档始终 WebView 直连。
    </div>
  </div>

'''
    if a2 in s and '网页里的视频，可以嗅到再下载' not in s:
        s = s.replace(a2, b2 + a2, 1)
    open(f, 'w', encoding='utf-8').write(s)
    print('官网卡片', f, '完成')
