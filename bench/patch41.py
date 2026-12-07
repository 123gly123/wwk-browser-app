# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/DevMode.java'
t = open(p, encoding='utf-8').read()
anchor = '''    public static String toastOn() { return "开发者模式已开启 · 菜单里有「开发者选项」"; }'''
add = '''    /** 0.41：面板里不再重复弹整段警告 —— 开启时已确认过一次 */
    public static String panelNote() {
        return "已开启，不再重复确认。点任一工具直接执行；\n"
             + "只有标〔危险〕的项会二次确认（且只确认一次）。\n"
             + "底部「关闭面板」只是收起，不会撤销已开启的状态。";
    }
    /** 0.41：危险项二次确认用短句，不再把整段开启警告贴一遍 */
    public static String shortWarning() {
        return "⚠ 此操作可能让浏览器崩溃 / 卡死 / 白屏 / 丢失设置，且不可撤销。\n"
             + "确认只问这一次，之后立即执行。";
    }

'''
assert anchor in t, 'devmode anchor'
t = t.replace(anchor, add + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()

def rep(old, new, tag, count=1):
    global t
    assert old in t, tag
    t = t.replace(old, new, count)

# ① 开发者面板：去掉重复 warning（用户「还得确认一遍」），按钮文案不再像确认
rep('''            .setMessage(DevMode.warning())
            .setItems(labels, new DialogInterface.OnClickListener() {''',
'''            // 0.41：开启时已确认过，面板里不再重复整段警告。
            // 旧版 setMessage(长警告) + setItems 会把列表挤到只剩一点，
            // 底部只剩「关闭」，看起来像「确认变成了关闭」。
            .setMessage(DevMode.panelNote())
            .setItems(labels, new DialogInterface.OnClickListener() {''', 'panel message')
rep('''                        devConfirm("⚠ " + DevMode.TOOLS[which][0],
                                DevMode.TOOLS[which][1] + "\\n\\n" + DevMode.warning(), act);''',
'''                        devConfirm("⚠ " + DevMode.TOOLS[which][0],
                                DevMode.TOOLS[which][1] + "\\n\\n" + DevMode.shortWarning(), act);''', 'confirm msg')
rep('''            .setNegativeButton("关闭", null)
            .show();
    }

    private void devRun(int which) {''',
'''            .setNegativeButton("关闭面板", null)
            .show();
    }

    private void devRun(int which) {''', 'panel button')

# ② 翻译对话框文案：默认直接替换原文
rep('''        box.addView(Util.tv(this,
            "不再有自动弹窗：只有你在这里主动点才注入脚本。译文以灰色双语条显示，"
          + "点「还原原文」或再点菜单即可撤掉。", 10, Util.SUB));''',
'''        box.addView(Util.tv(this,
            "0.41 默认**直接替换原文**，不再留灰色双语条；设置里可切回双语。"
          + "按站点类型挑技术义项（GitHub 是代码站），词典多义项 / 词性标注 / 中文页一律不翻；"
          + "宁可保留原文也不插垃圾译文。点「还原原文」可撤掉。", 10, Util.SUB));''', 'translate dialog note')

# ③ 翻译面板加站点类型 + 闸门状态
rep('''            AsyncTranslate.describe() + "\\n"
          + "本页覆盖：" + TranslateBridge.total() + " 条中 "''',
'''            AsyncTranslate.describe() + "\\n"
          + DomainTerms.note() + "\\n" + TranslateQuality.note() + "\\n\\n"
          + "本页覆盖：" + TranslateBridge.total() + " 条中 "''', 'translate panel')

# ④ 网络面板也带一句
rep('''          + "0.40 翻译：" + AsyncTranslate.describe() + "\\n\\n"''',
'''          + "0.41 译文质量：" + TranslateQuality.note() + "\\n"
          + DomainTerms.note() + "\\n\\n"
          + "0.40 翻译：" + AsyncTranslate.describe() + "\\n\\n"''', 'network panel')

# ⑤ 设置里翻译分组补一句
rep('''        box.addView(Util.tv(this, "网页翻译 · 双向 / 手动 / 开源源", 12, Util.TEXT));''',
'''        box.addView(Util.tv(this, "网页翻译 · 双向 / 手动 / 开源源", 12, Util.TEXT));
        box.addView(Util.tv(this, "0.41：默认直接替换原文；按站点类型挑技术义项；"
              + "词典 dump / 逐词拼接一律保留原文。" + TranslateQuality.note(), 10, Util.SUB));''', 'settings note')

open(p, 'w', encoding='utf-8').write(t)
print('patch41 完成')
