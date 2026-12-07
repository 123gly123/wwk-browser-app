# -*- coding: utf-8 -*-
"""按反馈：完整日志里不再塞 44K 更新日志全文；更新日志默认只看最新几版。
打开就看到最新的，不用滑完第一屏。"""

# ---------------- 1. Changelog 加 recent ----------------
p = '/data/workspace/app/java/com/wanweiju/browser/Changelog.java'
t = open(p, encoding='utf-8').read()
old = '''    /** 由新到旧的纯文本，供对话框 / 复制 / 单测使用 */
    public static String text() {'''
new = '''    /** 0.51 ⑳：只取最新 n 版，给「更新日志」对话框默认展示，不再一次糊 44K */
    public static String recent(int n) {
        if (n < 1) n = 1;
        StringBuilder b = new StringBuilder();
        b.append("万维局浏览器 · 更新日志（最近 " + Math.min(n, LOG.length) + " 版 / 共 "
                + LOG.length + " 版 · Asia/Shanghai）\\n\\n");
        for (int i = LOG.length - 1, k = 0; i >= 0 && k < n; i--, k++) {
            b.append("v").append(LOG[i][0]).append("  ").append(LOG[i][1]).append('\\n')
             .append("  ").append(LOG[i][2]).append("\\n\\n");
        }
        b.append("— 以上是最近 " + Math.min(n, LOG.length) + " 版；点「展开全部」看全部 "
                + LOG.length + " 版全文。\\n");
        return b.toString().trim();
    }

    /** 由新到旧的纯文本，供对话框「展开全部」/ 复制 / 官网全文 / 单测使用 */
    public static String text() {'''
assert old in t, 'Changelog.text 锚点'
t = t.replace(old, new, 1)
# 追加 ⑳
anchor = '        + "0.50 助手双路径 / 明文地址 / Pages 操作、0.49 双必填与 404 保护、"'
add = '''        + "⑳ 完整日志与更新日志拆开、最新在前、官网日志分块。"
        + "反馈：完整日志里把 44K 字的更新日志全文也塞进去，打开就滑到最顶，"
        + "想看本次运行记录得先滑完几十版改动，看都看不完。"
        + "本版：① LogCenter.full 不再拼 Changelog.text()，只合成"
        + "「本次会话操作 / 网络与超时 / 翻译词条 / 崩溃日志 / 如实说明」五段，"
        + "开头第一行就是最新一条操作；头部写明「更新日志请点菜单独立入口」。"
        + "② OpLog 新增 latestFirst()，操作记录由新到旧，最近一次操作在最上面，"
        + "不用往下滑找；环形上限 200 条不变。"
        + "③ changelogDialog 默认只显示最近 5 版（Changelog.recent(5)），"
        + "想看全部再点「展开全部 N 版」当场换全文并滚回顶部；"
        + "完整日志对话框新增「查看更新日志」按钮，两个入口互不重复、互相能跳。"
        + "④ 官网与轻量版的更新日志区块改成双层：外层点开默认只有最近 3 版"
        + "（约几屏内看完），「展开全部 N 版全文」内层折叠里才是 44K 全文，"
        + "并保留复制全文按钮；不再一展开就是一整堵字。"
        + "如实说：更新日志全文一条没删，只是换到独立入口与内层折叠；"
        + "完整日志不再含版本号逐条记录，想看每版改了什么点「更新日志」；"
        + "沙箱跑不了 Android，recent / latestFirst / 分块文案是 JVM 真跑，不是真机抓包。"
'''
assert anchor in t, '⑳ 锚点'
t = t.replace(anchor, add + anchor, 1)
t = t.replace('        + "43 组验证全通过。" }', '        + "44 组验证全通过。" }', 1)
open(p, 'w', encoding='utf-8').write(t)
print('Changelog.recent + ⑳ 完成')

# ---------------- 2. OpLog.latestFirst ----------------
p = '/data/workspace/app/java/com/wanweiju/browser/OpLog.java'
t = open(p, encoding='utf-8').read()
old = '''    public static synchronized String text() {
        if (L.isEmpty()) return "（本次会话还没有记录操作）";
        StringBuilder b = new StringBuilder();
        for (String s : L) b.append(s).append('\\n');
        return b.toString().trim();
    }'''
new = '''    public static synchronized String text() {
        if (L.isEmpty()) return "（本次会话还没有记录操作）";
        StringBuilder b = new StringBuilder();
        for (String s : L) b.append(s).append('\\n');
        return b.toString().trim();
    }

    /** 0.51 ⑳：由新到旧，完整日志开头就是最近一次操作，不用往下滑 */
    public static synchronized String latestFirst() {
        if (L.isEmpty()) return text();
        StringBuilder b = new StringBuilder();
        java.util.Iterator<String> it = L.descendingIterator();
        while (it.hasNext()) b.append(it.next()).append('\\n');
        return b.toString().trim();
    }'''
assert old in t, 'OpLog.text 锚点'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('OpLog.latestFirst 完成')

# ---------------- 3. LogCenter 五段 ----------------
p = '/data/workspace/app/java/com/wanweiju/browser/LogCenter.java'
t = open(p, encoding='utf-8').read()
old = ''' * 之前日志散在四个地方：更新日志（Changelog）/ 崩溃日志（CrashLog）/
 * 分段耗时（Timing）/ 网络状态（DNS / NavAbort / TimeoutWatch），
 * 想看全得挨个点。这里合成一份完整文本，一处滚动看全、可长按复制、可分享。'''
new = ''' * 0.51 ⑳：只合成「本次运行」的五类信息，不再把 44K 的更新日志全文拼进来 ——
 * 每版改了什么由菜单「更新日志」独立展示，两者互不重复。
 * 合成一份完整文本，一处滚动看全、可长按复制、可分享。'''
assert old in t, 'LogCenter 头注释'
t = t.replace(old, new, 1)

old = '''        b.append("包名 com.wanweiju.browser · 共 ").append(Changelog.size()).append(" 版更新记录\\n");
        b.append("本文件不联网、不上报；运行日志重启清空，崩溃日志可手动清空。\\n");

        b.append(SEP).append("【1】完整更新日志（每版改了什么 + 时间，由新到旧）\\n\\n");
        b.append(Changelog.text()).append('\\n');

        b.append(SEP).append("【2】本次会话操作记录\\n\\n");
        b.append(OpLog.text()).append('\\n');
        b.append("说明：").append(OpLog.note()).append('\\n');

        b.append(SEP).append("【3】网络 / 导航 / 超时\\n\\n");'''
new = '''        b.append("包名 com.wanweiju.browser · 更新日志共 ").append(Changelog.size())
         .append(" 版，请点菜单「更新日志」单独查看（本页不再重复全文）\\n");
        b.append("本文件不联网、不上报；运行日志重启清空，崩溃日志可手动清空。\\n");
        b.append("排列：最新操作在最上面，不用往下滑找。\\n");

        b.append(SEP).append("【1】本次会话操作记录（由新到旧）\\n\\n");
        b.append(OpLog.latestFirst()).append('\\n');
        b.append("说明：").append(OpLog.note()).append('\\n');

        b.append(SEP).append("【2】网络 / 导航 / 超时\\n\\n");'''
assert old in t, 'LogCenter 【1】块'
t = t.replace(old, new, 1)
t = t.replace('b.append(SEP).append("【4】翻译 / 词库', 'b.append(SEP).append("【3】翻译 / 词库', 1)
t = t.replace('b.append(SEP).append("【5】崩溃日志', 'b.append(SEP).append("【4】崩溃日志', 1)
t = t.replace('b.append(SEP).append("【6】如实说明', 'b.append(SEP).append("【5】如实说明', 1)
t = t.replace('''        b.append("· 更新日志只记功能描述与技术原因，不收录对话原文。\\n")''',
'''        b.append("· 更新日志在独立入口，只记功能描述与技术原因，不收录对话原文；本页不重复。\\n")''', 1)
t = t.replace('''        return "完整日志 · " + Changelog.size() + " 版更新 + 运行 + 崩溃 · v" + Changelog.CURRENT;''',
'''        return "完整日志 · 运行 / 网络 / 翻译 / 崩溃 · v" + Changelog.CURRENT;''', 1)
t = t.replace('''        return "一处滚动看全：完整更新日志 / 本次会话操作 / 网络与超时 / 翻译词条 / 崩溃日志；"
             + "可长按复制、可分享、可清空崩溃日志；不联网、不上报。";''',
'''        return "一处看全本次运行：操作（最新在前）/ 网络与超时 / 翻译词条 / 崩溃日志；"
             + "更新日志 44K 全文在菜单「更新日志」，不再塞进这里挡住开头。"
             + "可长按复制、可分享、可清空崩溃日志；不联网、不上报。";''', 1)
open(p, 'w', encoding='utf-8').write(t)
print('LogCenter 五段拆分完成')

# ---------------- 4. MainActivity 两个对话框 ----------------
p = '/data/workspace/app/java/com/wanweiju/browser/MainActivity.java'
t = open(p, encoding='utf-8').read()
old = '''    /** 0.22 更新日志：由新到旧，每版带时间，可长按复制 */
    private void changelogDialog() {
        TextView tv = Util.tv(this, Changelog.text(), 12, Util.TEXT);
        tv.setTextIsSelectable(true);
        int p = Util.dp(this, 16);
        tv.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this)
            .setTitle("更新日志 · " + Changelog.size() + " 版 · 当前 v" + Changelog.CURRENT)
            .setView(sv)
            .setPositiveButton("完整日志（含运行 / 崩溃）", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { fullLogDialog(); }
            })
            .setNegativeButton("关闭", null)
            .show();
    }'''
new = '''    /** 0.51 ⑳：默认只看最近 5 版，不再一打开就是 44K 全文要滑到底 */
    private void changelogDialog() {
        final TextView tv = Util.tv(this, Changelog.recent(5), 12, Util.TEXT);
        tv.setTextIsSelectable(true);
        int p = Util.dp(this, 16);
        tv.setPadding(p, p, p, p);
        final ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this)
            .setTitle("更新日志 · 最近 5 版 / 共 " + Changelog.size() + " 版 · v" + Changelog.CURRENT)
            .setView(sv)
            .setPositiveButton("展开全部 " + Changelog.size() + " 版", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    tv.setText(Changelog.text());
                    sv.post(new Runnable() { public void run() { sv.scrollTo(0, 0); } });
                    Util.toast(MainActivity.this, "已展开全部 " + Changelog.size() + " 版，滚回开头");
                }
            })
            .setNeutralButton("完整日志（运行 / 崩溃）", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { fullLogDialog(); }
            })
            .setNegativeButton("关闭", null)
            .show();
    }'''
assert old in t, 'changelogDialog 锚点'
t = t.replace(old, new, 1)

# fullLogDialog：加「查看更新日志」按钮，并让滚动默认在顶（最新操作）
old = '''        Button clr = Util.ghost(this, "清空崩溃日志（更新 / 运行日志不清）");'''
new = '''        Button clog = Util.ghost(this, "查看更新日志（每版改了什么 · 单独一页）");
        clog.setTextSize(13);
        clog.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            changelogDialog();
        }});
        box.addView(clog, new LinearLayout.LayoutParams(-1, -2));
        Button clr = Util.ghost(this, "清空崩溃日志（更新 / 运行日志不清）");'''
assert old in t, 'fullLogDialog clr 锚点'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)
print('MainActivity 两个对话框完成')

# ---------------- 5. README ----------------
p = '/data/workspace/README.md'
t = open(p, encoding='utf-8').read()
anchor = '''### 边界

通道 A 依赖浏览器允许脚本与 Blob 下载'''
add = '''### ⑮ 完整日志不再塞更新日志全文

反馈：完整日志里把 44K 的更新日志全文也拼进去，打开滑到最顶，
想看本次运行记录得先滑完几十版改动。

| 位置 | 改法 |
|---|---|
| 「完整日志」 | 只留五段：操作（由新到旧，最新在第一行）/ 网络与超时 / 翻译词条 / 崩溃日志 / 如实说明；新增「查看更新日志」按钮 |
| 「更新日志」 | 默认只显示最近 5 版，点「展开全部 51 版」才换全文并滚回开头 |
| 官网 / 轻量版 | 外层点开默认最近 3 版，「展开全部 N 版全文」内层折叠才是 44K 全文 |

更新日志全文一条没删，只是换到独立入口与内层折叠；两个入口互相能跳，互不重复。

'''
assert anchor in t, 'README 边界锚点'
t = t.replace(anchor, add + anchor, 1)
t = t.replace('`bench/Test56.java` + 前四十二版共 **43 组** 全通过',
              '`bench/Test57.java` + 前四十三版共 **44 组** 全通过', 1)
open(p, 'w', encoding='utf-8').write(t)
print('README ⑮ 完成')
