# -*- coding: utf-8 -*-
import re
p = '/data/workspace/app/AndroidManifest.xml'
t = open(p, encoding='utf-8').read()
t = t.replace('versionCode="40"', 'versionCode="41"').replace('versionName="0.40"', 'versionName="0.41"')
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
t = t.replace('public static final String CURRENT = "0.40";', 'public static final String CURRENT = "0.41";')
t = re.sub(r'public static final String CURRENT_TIME = "[^"]+";',
           'public static final String CURRENT_TIME = "2026-11-22 12:55";', t)
t = t.replace('{ "0.40", CURRENT_TIME,', '{ "0.40", "2026-11-22 12:08",', 1)
old = '''        + "0.36 引擎池与 ECDICT 全部不回归；29 组 1641 项验证全通过。" }
    };'''
new = '''        + "0.36 引擎池与 ECDICT 全部不回归；29 组 1641 项验证全通过。" },
        { "0.41", CURRENT_TIME,
          "修「你这翻译的是个啥」：直接替换原文、标准译文、按站点类型挑义项；"
        + "顺带修开发者模式「确认一遍又一遍 / 底部确认变成关闭」。"
        + "六张 GitHub 截图实证：① 「设备 Verification 代码」「Verify / 验证」"
        + "「Having 故障验证邮箱?」「Re-send authentication 代码」是逐词拼接；"
        + "② 「尝试 GitHub a. 移动的, 易变的, 机动的\\n. 活动物体 simplified 设备 verification」"
        + "和「2(英国)足球协会, 战地救护车, 野战炮, 野战炮兵, 美术, 急救\\n[医] 脂肪酸」"
        + "是把 ECDICT 原始 translation 字段整条倒进页面（词性 a./n.、学科 [医]、"
        + "字面 \\n、分号多义项全带着）；③ 「模型( model的名词复数 ); 模特儿; 模式; 典型」"
        + "「管理家常小甜饼, 饼干, 普通小饼, 巨型炸弹…」「让副驾驶员处理模型」"
        + "「全部 a. 没有人读过的, 读书不多的」同因；④ 中文 2FA 文档页里的英文缩写"
        + "「2FA / TOTP」也被逐词拆去查词典，把整段中文毁掉；⑤ 通知页灰色双语条"
        + "与原文叠在一起（页面 CSS 覆盖了 span 的 display）。"
        + "根因不是词不够，是**通用词典不知道当前是代码站、且没做译文质量闸门**。"
        + "修法四层：① 新增 TranslateQuality —— cleanMeaning 只留一个干净义项"
        + "（去词性前缀 / [医] 学科标记 / 字面 \\n / 括号注释 / 分号多义项），"
        + "cleanDictText 在 Ecdict.load 时清洗整份词库（52516 条，脏条目与站点保留词丢弃），"
        + "isDictDump + accept 做最终闸门：词性残留、多义项、汉字占比过低、长度膨胀、"
        + "中文页一律拒绝 → **宁可保留原文，也不插垃圾译文**；"
        + "② 新增 DomainTerms —— kind() 判站点类型（代码站 / 技术文档 / 购物 / 社区 / 通用），"
        + "GitHub / docs.github / StackOverflow / MDN / Gitee / 掘金 / CSDN 等用技术术语表"
        + "（2FA=双重身份验证、TOTP=TOTP 应用、Copilot=Copilot、model=模型、"
        + "models=模型、cookie=Cookie、mobile=移动版、code=验证码/代码、"
        + "repository=仓库、issue=议题、commit=提交、branch=分支、star=加星标…），"
        + "pick() 从多义项里挑含「模型/代码/数据/设备/验证」等技术关键词的那个，"
        + "整句表 34 条覆盖六张截图逐条给出标准译文（不再是逐词拼接）。"
        + "③ 默认改成**直接替换原文**：Prefs.translateMode 默认 replace，"
        + "老用户存的 bilingual 一次性迁移（设置里仍可切回双语），"
        + "双语 span 也补 !important / position:static 防被页面 CSS 挤到重叠；"
        + "脚本加 quality() 同款闸门，AsyncTranslate 后台回灌也过 accept；"
        + "中文页只在**英→中**方向原样保留（0.35「哪怕是中文也能翻成英文」不回归，"
        + "中→英照常翻）。"
        + "④ 开发者模式：旧版 devToolsDialog 里又 setMessage(完整警告)，"
        + "用户已经确认开启、点进面板像「还得确认一遍」，长 message 把 items 挤没、"
        + "底部只剩「关闭」→ 看着像「确认变成了关闭」。现在面板只显示"
        + "DevMode.panelNote()（已开启，不再重复确认），危险项用 shortWarning() 只问一次，"
        + "负按钮明确写「关闭面板」。"
        + "如实说：整句表 + 术语表 + 质量闸门不是神经机器翻译，没收录的句子会保留原文而不是硬翻；"
        + "「标准」指的是不出现词典 dump 和逐词拼接，不是承诺任意长句都地道。"
        + "沙箱跑不了 Android，句子与闸门是 JVM 真跑、注入 JS 过了语法检查。"
        + "0.40 异步补翻 / 手风琴 / 开发者模式、0.39 交互站保护、0.38 中止修复全部不回归。" }
    };'''
assert old in t, 'changelog anchor'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read().replace('versionCode 40', 'versionCode 41')
head = '''## 0.41：标准翻译 / 直接替换原文 / 站点术语

> 六张 GitHub 截图：「翻译的是个啥」「直接替换原文」「标准翻译」
> 「按照网站是什么类型？比如 GitHub 是代码，就挑选出最和代码有关的」
> 「开发者模式都已经确认了，结果点了一个还得确认一遍，底下的确认变成了关闭了」。

### 根因

不是词不够，是**把 ECDICT 原始 `translation` 字段整条塞进句子**：

| 截图 | 实际输出 | 来源 |
|---|---|---|
| 设备验证 | `设备 Verification 代码`、`Having 故障验证邮箱?` | 逐词拼接 |
| 2FA 文档 | `2(英国)足球协会, 战地救护车…\\n[医] 脂肪酸` | `fa=` 词条未清洗 |
| GitHub 首页 | `让副驾驶员处理模型( model的名词复数 ); 模特儿…` | `copilot=副驾驶员` + 多义项 |
| 密码重置 | `管理家常小甜饼, 饼干…巨型炸弹` | `cookie=` 词条未清洗 |
| 通知页 | 灰色双语条与原文叠在一起 | 页面 CSS 覆盖 `display:block` |

中文文档页里的 `2FA / TOTP` 也被逐词拆去查词典，把整段中文毁掉。

### 四层修法

1. **`TranslateQuality`**：`cleanMeaning` 只留一个干净义项；`cleanDictText` 在
   `Ecdict.load` 时清洗整份词库（5.25 万条，脏条目与站点保留词丢弃）；
   `isDictDump` + `accept` 最终闸门 —— 词性残留、多义项、汉字占比过低、
   长度膨胀、中文页一律拒绝。**宁可保留原文，也不插垃圾译文。**
2. **`DomainTerms`**：判站点类型（代码站 / 技术文档 / 购物 / 社区 / 通用）；
   GitHub 等用技术术语表（`2FA→双重身份验证`、`Copilot→Copilot`、
   `model→模型`、`cookie→Cookie`、`mobile→移动版`、`code→验证码/代码`…），
   `pick()` 从多义项里挑技术义项；整句表 34 条覆盖截图逐条标准译文。
3. **默认直接替换原文**：`Prefs.translateMode` 默认 `replace`，老配置一次性迁移；
   双语 span 补 `!important` 防重叠；注入脚本 `quality()` 与后台回灌同过闸门。
   中文页只在**英→中**方向保留原文，**中→英照常翻**（0.35 不回归）。
4. **开发者模式**：面板不再重复弹整段警告（那是「还得确认一遍」），
   长 message 把 items 挤没、底部只剩「关闭」的问题一并去掉；
   危险项用短警告只问一次，负按钮明确写「关闭面板」。

**如实说**：整句表 + 术语表 + 闸门不是神经机器翻译，未收录的句子保留原文；
「标准」指不出现词典 dump 和逐词拼接，不是承诺任意长句都地道。
沙箱跑不了 Android，句子/闸门是 JVM 真跑，注入 JS 过了语法检查。

### 验证

`bench/Test41.java` + 前二十九版共 **30 组** 全通过。
V1+V2+V3、包名和固定证书不变，直接覆盖安装。

---

'''
marker = '## 0.40：翻译不卡死 / 手风琴设置 / 开发者模式'
assert marker in t, 'readme marker'
t = t.replace(marker, head + marker, 1)
t = t.replace('| **0.40** | **11-22 12:08** | **翻译不卡死 / 手风琴设置 / 开发者模式** |',
              '| 0.40 | 11-22 12:08 | 翻译不卡死 / 手风琴设置 / 开发者模式 |\n'
              '| **0.41** | **11-22 12:55** | **标准翻译 / 直接替换原文 / 站点术语 / 开发者面板修确认** |')
open(p, 'w', encoding='utf-8').write(t)
print('版本 0.41 / Changelog / README 完成')
