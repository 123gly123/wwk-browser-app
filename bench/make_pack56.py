# -*- coding: utf-8 -*-
t = open('/data/workspace/_t53/pack53.py', encoding='utf-8').read()

# 1) bench README 追加 ⑱⑲
old = "r = open('_bench/big/README.txt', encoding='utf-8').read()\nif 'Test52' not in r:"
new = """r = open('_bench/big/README.txt', encoding='utf-8').read()
if 'Test56' not in r:
    r += '''
0.51 ⑱ / ⑲ 新增：
  DownloadGate.java   所有下载入口统一先弹确认，四出口（预览 / 确认 / 复制 / 取消）
  PreviewAny.java     URL 取 ≤8 MiB 临时副本，任意格式预览（文本 / 视频 / 音频 / 图片真渲染 / HEX）
  Reader.java         字符 / 汉字 / 英文词 / 行 / 段 / 字节统计，字号 10~36sp 钳制
  ReaderActivity.java 沉浸式全屏阅读 + A−/A+ 缩放 + 记住字号
  Test56.java         本轮 42 组验证：下载确认 / 任意预览 / 全屏阅读 / 官网真实字节 / 历史回归
  finalize56.py       官网全文日志同步 + APK / 源码包逐字节注入（text / data 两步）
  patch56_docs.py     Changelog ⑱ / README ⑬
  交付版官网内嵌最终 APK 与源码包；源码包内附轻量版官网副本（无内嵌数据，避免循环依赖）
'''
    open('_bench/big/README.txt','w',encoding='utf-8').write(r)

if False and 'Test52' not in r:"""
assert old in t
t = t.replace(old, new, 1)

# 2) 官网副本改用轻量版（无内嵌数据）
old = "    z.write('万维局浏览器官网.html', '万维局浏览器/万维局浏览器官网.html')\n    z.write('电话守卫-下载修复版.html', '万维局浏览器/电话守卫-下载修复版.html')"
assert old in t, '官网副本写入行'
t = t.replace(old,
    "    # 0.51 ⑰：源码包里放轻量版官网副本（不含 apk-data / src-data），避免「包里装着自己」\n"
    "    z.write('app/assets/wwj_site_index.html', '万维局浏览器/万维局浏览器官网.html')", 1)

# 3) 测试文件按存在与否收，范围到 56
old = "    for n in [str(x) for x in range(12, 53)]:\n        z.write('_t' + n + '/Test' + n + '.java', '万维局浏览器/bench/Test' + n + '.java')"
assert old in t, '测试循环'
t = t.replace(old,
    "    for n in [str(x) for x in range(12, 57)]:\n"
    "        p = '_t' + n + '/Test' + n + '.java'\n"
    "        if os.path.exists(p):\n"
    "            z.write(p, '万维局浏览器/bench/Test' + n + '.java')", 1)

# 4) extras 追加本轮文件
anchor = "        ('_t53/sim53.js', 'sim53.js'),\n    ]"
add = """        ('_t53/sim53.js', 'sim53.js'),
        ('_t54/patch54_dl.py', 'patch54_dl.py'), ('_t54/patch54_main.py', 'patch54_main.py'),
        ('_t54/patch54_site.py', 'patch54_site.py'), ('_t54/patch54_docs.py', 'patch54_docs.py'),
        ('_t55/patch55_site.py', 'patch55_site.py'), ('_t55/patch55_docs.py', 'patch55_docs.py'),
        ('_t55/refresh_src.py', 'refresh_src.py'), ('_t55/clean_comments.py', 'clean_comments.py'),
        ('_t56/Test56.java', 'Test56.java'), ('_t56/patch56_docs.py', 'patch56_docs.py'),
        ('_t56/finalize56.py', 'finalize56.py'), ('_t56/make_pack56.py', 'make_pack56.py'),
        ('_t51/changelog_full.txt', 'changelog_full.txt'),
    ]"""
assert anchor in t, 'extras 锚点'
t = t.replace(anchor, add, 1)

# 5) need 列表
t = t.replace("        'sim52.js', 'sim53.js', 'scan53.js', '电话守卫-下载修复版.html']",
              "        'sim52.js', 'sim53.js', 'scan53.js',\n"
              "        'Test56.java', 'DownloadGate.java', 'PreviewAny.java', 'Reader.java',\n"
              "        'ReaderActivity.java', 'finalize56.py']", 1)
t = t.replace("print('  0.53 关键文件齐:'", "print('  0.51 ⑱ 关键文件齐:'", 1)
open('/data/workspace/_t56/pack56.py', 'w', encoding='utf-8').write(t)
print('pack56.py 生成')
