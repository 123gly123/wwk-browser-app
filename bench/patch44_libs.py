# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/Prefs.java'
t = open(p, encoding='utf-8').read()
anchor = '''    /* ---- 0.40：开发者模式（关于里连点版本号 8 次开启，默认关） ---- */'''
add = '''    /* ---- 0.44：按站点规则（禁 APK 下载 / 禁弹到另一个网页） ---- */
    public static String perSiteRules(Context c) { return p(c).getString("perSiteRules", ""); }
    public static void setPerSiteRules(Context c, String v) {
        p(c).edit().putString("perSiteRules", v == null ? "" : v).commit();
    }

'''
assert anchor in t, 'prefs anchor'
if 'perSiteRules(Context' not in t:
    t = t.replace(anchor, add + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)
print('patch44_libs 完成')
