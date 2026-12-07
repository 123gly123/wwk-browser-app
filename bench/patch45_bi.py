# -*- coding: utf-8 -*-
p = '/data/workspace/app/java/com/wanweiju/browser/Bilingual.java'
t = open(p, encoding='utf-8').read()

old = '''        // 0.43：短文本兜底 —— **所有实词都认识才整句翻**，
        // 有一个不认识就整句保留原文，绝不出现「设备 Verification 代码」那种半翻。
        if (!tableHit && dir == EN2ZH) {
            String full = UiCoverage.fullReplace(text, dir);
            if (full != null && !full.equals(text.trim())) {
                if (!(strict && strictSecretWord(text))) return punct(text, full, dir);
            }
        }
        String r = translateRaw(text, dir, ctx, strict);'''
new = '''        // 0.43：短文本兜底 —— **所有实词都认识才整句翻**，
        // 有一个不认识就整句保留原文，绝不出现「设备 Verification 代码」那种半翻。
        if (!tableHit && dir == EN2ZH) {
            String full = UiCoverage.fullReplace(text, dir);
            if (full != null && !full.equals(text.trim())) {
                if (!(strict && strictSecretWord(text))) return punct(text, full, dir);
            }
        }
        // 0.45：长句分段。**每一段都必须有可信译文才拼回**，
        // 任一段翻不出就整句保留原文 —— 这是「翻译不全」与「别翻得乱七八糟」
        // 之间唯一安全的扩覆盖方式：不逐词 dump、不半英半中、不调启发式引擎。
        if (!tableHit && dir == EN2ZH) {
            String seg = translateBySegments(text.trim(), host, path, strict);
            if (seg != null) return seg;
        }
        String r = translateRaw(text, dir, ctx, strict);'''
assert old in t, 'bi anchor'
t = t.replace(old, new, 1)

anchor = '''    /** 用户词库 / UI 整句表是否已收录这句 */'''
add = '''    /**
     * 0.45：按标点切段，逐段只做**只读可信查表**（人工整句 / UI 词条 / 站点术语 /
     * 全词命中的 short 替换），不走启发式 Translator，不联网。
     * 全部段都命中才拼回并保留原标点；任一段失败返回 null → 整句保留原文。
     */
    private static String translateBySegments(String text, String host, String path, boolean strict) {
        String[] parts = UiCoverage.splitKeep(text);
        if (parts.length < 2) return null;
        StringBuilder b = new StringBuilder();
        for (String seg : parts) {
            if (Translator.isProtected(seg)) return null;
            if (strict && strictSecretWord(seg)) return null;
            String core = seg.trim();
            // 尾部标点单独留着，只对正文做查表
            String tail = "";
            while (core.length() > 0) {
                char c = core.charAt(core.length() - 1);
                if (c == ',' || c == ';' || c == ':' || c == '!' || c == '?'
                        || c == '.' || c == '，' || c == '；' || c == '：'
                        || c == '！' || c == '？' || c == '。') {
                    tail = c + tail;
                    core = core.substring(0, core.length() - 1).trim();
                } else break;
            }
            if (core.length() == 0) return null;
            String hit = UI.get(key(core));
            if (hit == null) hit = USER_EN2ZH.get(key(core));
            if (hit == null) hit = UiCoverage.lookup(core, EN2ZH);
            if (hit == null) {
                String t = DomainTerms.statusWord(core, host, path);
                if (t == null) t = DomainTerms.lookup(core, host, path);
                hit = t;
            }
            if (hit == null) hit = UiCoverage.fullReplace(core, EN2ZH);
            if (hit == null) return null;                 // 有一段不认识 → 整句不翻
            // 每段译文同样过质量闸门（人工表已很干净，这里只挡意外脏值）
            if (!TranslateQuality.accept(core, hit, EN2ZH)) return null;
            if (b.length() > 0) b.append(' ');
            b.append(hit).append(tail);
        }
        String out = b.toString().trim();
        if (out.length() == 0 || out.equals(text)) return null;
        if (!TranslateQuality.accept(text, out, EN2ZH)) return null;
        return out;
    }

'''
assert anchor in t, 'bi method anchor'
t = t.replace(anchor, add + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)
print('Bilingual 分段翻译完成')
