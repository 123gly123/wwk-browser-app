# -*- coding: utf-8 -*-
import re

# ---------- Prefs ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Prefs.java'
t = open(p, encoding='utf-8').read()
anchor = '''    /* ---- 0.40：开发者模式（关于里连点版本号 8 次开启，默认关） ---- */'''
add = '''    /* ---- 0.42：主文档绝不代发 / 全天加速（都是默认，用户明确要求） ---- */
    /**
     * 「千万不要返回之前的」——旧版把主文档交给 App 自写 socket 代发，
     * 连 GitHub 不通就永远不返回，进度卡在 10% 且 WebView 不报错。
     * 这个开关默认 false，且不再提供 UI 打开，彻底掐掉那条老路。
     */
    public static boolean mainProxyEnabled(Context c) { return p(c).getBoolean("mainProxyEnabled", false); }
    /** 保留 setter 仅供开发者模式实验，普通设置里没有入口 */
    public static void setMainProxyEnabled(Context c, boolean v) {
        p(c).edit().putBoolean("mainProxyEnabled", v).commit();
    }
    /** 「连白天也必须要加速」：默认 true，白天也跑全套无损加速 */
    public static boolean alwaysFast(Context c) { return p(c).getBoolean("alwaysFast", true); }
    public static void setAlwaysFast(Context c, boolean v) {
        p(c).edit().putBoolean("alwaysFast", v).commit();
    }

'''
assert anchor in t, 'prefs anchor'
t = t.replace(anchor, add + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- Peak ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Peak.java'
t = open(p, encoding='utf-8').read()
t = t.replace('''    private static volatile boolean forced = false;''',
              '''    private static volatile boolean forced = false;
    /** 0.42：用户「连白天也必须要加速」——不再只看 19–24 点时钟 */
    private static volatile boolean alwaysFast = true;''', 1)
t = t.replace('''    public static void setForced(boolean v) { forced = v; }
    public static boolean forced() { return forced; }''',
'''    public static void setForced(boolean v) { forced = v; }
    public static boolean forced() { return forced; }
    public static void setAlwaysFast(boolean v) { alwaysFast = v; }
    public static boolean alwaysFast() { return alwaysFast; }''', 1)
t = t.replace('''    public static boolean active() { return enabled && (forced || inWindow() || congested()); }''',
'''    /** 0.42：全天加速 = 默认就生效，白天不再等时段 / 等 RTT 采样攒够 */
    public static boolean active() {
        return enabled && (alwaysFast || forced || inWindow() || congested());
    }''', 1)
t = t.replace('''    public static String describe() {
        if (!enabled) return "晚高峰优化：已关闭";
        if (active()) {
            String why = forced ? "手动开启" : (inWindow() ? "时段" : "RTT 偏高");
            return "晚高峰优化已生效（" + why + " · 平均首包 " + avgRtt() + " ms）";
        }
        return "常规模式（平均首包 " + avgRtt() + " ms · 高峰 " + startHour + ":00–"
                + (endHour == 24 ? "24:00" : endHour + ":00") + "）";
    }''',
'''    public static String describe() {
        if (!enabled) return "加速：已关闭";
        if (active()) {
            String why = alwaysFast ? "全天加速" : (forced ? "手动开启" : (inWindow() ? "时段" : "RTT 偏高"));
            return "加速已生效（" + why + " · 平均首包 " + avgRtt() + " ms · DNS 缓存 "
                 + (dnsTtl() / 60000) + " 分钟 · 后台任务让路）";
        }
        return "常规模式（平均首包 " + avgRtt() + " ms）";
    }
    /** 0.42：全天加速下，慢启动只做无损预热，绝不切线路 / reload */
    public static boolean harmlessBoost() { return active(); }''', 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- DevMode 面板文案压缩（原来一大段把列表挤没了） ----------
p = '/data/workspace/app/java/com/wanweiju/browser/DevMode.java'
t = open(p, encoding='utf-8').read()
old = '''    public static String panelNote() {
        return "已开启，不再重复确认。点任一工具直接执行；\\n"
             + "只有标〔危险〕的项会二次确认（且只确认一次）。\\n"
             + "底部「关闭面板」只是收起，不会撤销已开启的状态。";
    }'''
new = '''    public static String panelNote() {
        return "已开启 · " + TOOLS.length + " 项工具，点任一按钮直接执行；"
             + "〔危险〕项只确认一次。底部「关闭面板」仅收起面板。";
    }
    /** 0.42：面板改用自定义 View + 一排按钮；不再 setMessage+setItems 互相挤 */
    public static String panelTitle() { return "⚙ 开发者选项 · " + TOOLS.length + " 项"; }'''
assert old in t, 'devmode panelNote'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- Interactive 看门狗更快 + 多次救援 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Interactive.java'
t = open(p, encoding='utf-8').read()
t = t.replace('''    public static final int STALL_MS = 6000;''',
              '''    /** 0.42：4 秒就救（原来 6 秒太慢，用户「卡在 10%」等不及） */
    public static final int STALL_MS = 4000;''', 1)
t = t.replace('''             + "· 进度看门狗：" + STALL_MS / 1000 + " 秒仍低于 " + STALL_PROGRESS''',
              '''             + "· 进度看门狗：" + STALL_MS / 1000 + " 秒仍低于 " + STALL_PROGRESS''', 1)
open(p, 'w', encoding='utf-8').write(t)
print('patch42_libs 完成')
