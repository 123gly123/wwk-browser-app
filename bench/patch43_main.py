# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, count=1):
    global t
    assert old in t, tag
    t = t.replace(old, new, count)

# ---------- ① 启动预热常用域（后台，不阻塞冷启动） ----------
rep('''        try { Dns.setSelfPrimary(Prefs.selfDns(this)); } catch (Throwable ignore) {}      // 0.18：热路径配置缓存''',
'''        // 0.43：启动时后台把 GitHub / docs / raw / assets 等常用域的 DNS 暖起来，
        // 第一次打开不用等页面里逐个资源现查。纯后台线程，不拖冷启动。
        if (hotWarm) try { WarmConnect.kickCommon(); } catch (Throwable ignore) {}
        try { Dns.setSelfPrimary(Prefs.selfDns(this)); } catch (Throwable ignore) {}      // 0.18：热路径配置缓存''', 'onCreate warm')

# ---------- ② 四处注入：GitHub 表单/验证页一律 light，保护登录能打开 ----------
rep('''                            injectJs(view, WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                    GitHub.isGithub(url), pure || interactive));''',
'''                            // 0.43：登录 / 设备验证 / 2FA / 改密页也用 light，
                            // 不装常驻 Observer，保证「至少还可以打开 GitHub」。
                            injectJs(view, WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                    GitHub.isGithub(url),
                                    pure || interactive || GitHub.isFormPage(url)));''', 'inject 2487')
rep('''        injectJs(w, WebTranslate.js(Prefs.translateMode(this), GitHub.isGithub(curUrl())));''',
'''        injectJs(w, WebTranslate.js(Prefs.translateMode(this), GitHub.isGithub(curUrl()),
                GitHub.isFormPage(curUrl()) || Interactive.isInteractive(curUrl())));''', 'inject 4041')
rep('''                    injectJs(v, WebTranslate.js(Prefs.translateMode(this)));''',
'''                    injectJs(v, WebTranslate.js(Prefs.translateMode(this),
                            GitHub.isGithub(curUrl()), GitHub.isFormPage(curUrl())));''', 'inject 4183')
rep('''                                WebTranslate.js(Prefs.translateMode(MainActivity.this)));''',
'''                                WebTranslate.js(Prefs.translateMode(MainActivity.this),
                                        GitHub.isGithub(curUrl()), GitHub.isFormPage(curUrl())));''', 'inject 4303')

# ---------- ③ 翻译对话框：覆盖率 + 词条数 ----------
rep('''              + "\\nUI 短句表 " + Bilingual.uiSize() + " 条 / 中文词表 " + Bilingual.zhWordSize()
              + " 条；代码、@名字、令牌密钥、文件名一律不翻。", 11, Util.SUB));''',
'''              + "\\nUI 短句表 " + Bilingual.uiSize() + " 条 / 中文词表 " + Bilingual.zhWordSize()
              + " 条 / " + UiCoverage.note()
              + "\\n代码、@名字、令牌密钥、文件名一律不翻。", 11, Util.SUB));
        box.addView(Util.tv(this, TranslateBridge.coverageNote(), 11, Util.ACCENT));''', 'translate dialog')

# ---------- ④ 翻译面板：覆盖率 ----------
rep('''            AsyncTranslate.describe() + "\\n"
          + DomainTerms.note() + "\\n" + TranslateQuality.note() + "\\n\\n"''',
'''            TranslateBridge.coverageNote() + "\\n"
          + UiCoverage.note() + "\\n\\n"
          + AsyncTranslate.describe() + "\\n"
          + DomainTerms.note() + "\\n" + TranslateQuality.note() + "\\n\\n"''', 'translate panel')

# ---------- ⑤ 网络面板：加速 + 覆盖率 ----------
rep('''          + "0.42 加速：" + (hotAlwaysFast ? "全天" : "按时段") + " · "''',
'''          + "0.43 打开速度：启动预热 " + WarmConnect.commonCount() + " 个常用域 · GitHub 关键子域 "
          + WarmConnect.extraCount("github.com") + " 个 · 无损预热 " + Peak.slowMs() + " ms\\n"
          + "表单 / 验证页翻译用轻量模式（不装常驻 Observer），登录页打得开\\n"
          + TranslateBridge.coverageNote() + "\\n"
          + "0.42 加速：" + (hotAlwaysFast ? "全天" : "按时段") + " · "''', 'network panel')

# ---------- ⑥ 设置里翻译分组补一句 ----------
rep('''        box.addView(Util.tv(this, "0.41：默认直接替换原文；按站点类型挑技术义项；"
              + "词典 dump / 逐词拼接一律保留原文。" + TranslateQuality.note(), 10, Util.SUB));''',
'''        box.addView(Util.tv(this, "0.41：默认直接替换原文；按站点类型挑技术义项；"
              + "词典 dump / 逐词拼接一律保留原文。" + TranslateQuality.note(), 10, Util.SUB));
        box.addView(Util.tv(this, "0.43 覆盖率：" + UiCoverage.note()
              + "\\n未收录长句保留原文，不硬翻；" + TranslateBridge.coverageNote(), 10, Util.SUB));''', 'settings note')

open(p, 'w', encoding='utf-8').write(t)
print('patch43_main 完成')
