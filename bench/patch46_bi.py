# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/Bilingual.java'
t = open(p, encoding='utf-8').read()
if '0.46：术语表' in t:
    print('patch46_bi 已应用，跳过'); raise SystemExit(0)

# 真因：DomainTerms 里有一批「产品名保留原文」的条目（Copilot / GitHub Copilot …），
# 技术站分支先查它，返回原文也被当成「命中」直接 return，
# 于是后面 UiCoverage 的新词条永远轮不到 —— 截图里 Copilot 一直没翻就是这个。
old = '''        String dt = (tableHit || !technical) ? null : DomainTerms.lookup(text.trim(), host, path);
        if (dt != null) {
            if (isBareSecretWord(text)) return text;
            if (!(strict && strictSecretWord(text))) return punct(text, dt, dir);
        }'''
new = '''        String dt = (tableHit || !technical) ? null : DomainTerms.lookup(text.trim(), host, path);
        // 0.46：术语表「保留原文」的条目不算命中，继续往下查 UiCoverage，
        // 否则 Copilot 这类产品名会被一条 t("copilot","Copilot") 永久挡在原文状态。
        if (dt != null && dt.equals(text.trim())) dt = null;
        if (dt != null) {
            if (isBareSecretWord(text)) return text;
            if (!(strict && strictSecretWord(text))) return punct(text, dt, dir);
        }'''
assert old in t, 'dt technical'
t = t.replace(old, new, 1)

old2 = '''        if (!technical) {
            dt = tableHit ? null : DomainTerms.lookup(text.trim(), host, path);
            if (dt != null) {'''
new2 = '''        if (!technical) {
            dt = tableHit ? null : DomainTerms.lookup(text.trim(), host, path);
            if (dt != null && dt.equals(text.trim())) dt = null;
            if (dt != null) {'''
assert old2 in t, 'dt generic'
t = t.replace(old2, new2, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Bilingual 0.46 术语表不挡词条完成')
