# -*- coding: utf-8 -*-

# ---------- Bilingual：接 UiCoverage ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Bilingual.java'
t = open(p, encoding='utf-8').read()
old = '''        // 0.41：用户自导入词库 / 人工整句表优先级最高（0.35 不回归）。
        // 站点术语表只补它们的空缺，不能把用户的「我的仓库」压成「仓库」。
        boolean tableHit = hasTableHit(text.trim(), dir);
        String dt = tableHit ? null : DomainTerms.lookup(text.trim(),
                ctx == null ? "" : ctx.domain, ctx == null ? "" : ctx.path);
        if (dt != null) {
            if (isBareSecretWord(text)) return text;
            if (!(strict && strictSecretWord(text))) return punct(text, dt, dir);
        }
        String r = translateRaw(text, dir, ctx, strict);'''
new = '''        // 0.41：用户自导入词库 / 人工整句表优先级最高（0.35 不回归）。
        // 站点术语表只补它们的空缺，不能把用户的「我的仓库」压成「仓库」。
        boolean tableHit = hasTableHit(text.trim(), dir);
        // 0.43：UI 词条表精确命中（人工校对，干净中文，直接放行）。
        // 之前「有一些就没有翻译」的多半是这类短标签：
        // Explore / Followers / Pull requests / Mark all as read / Getting started…
        if (!tableHit) {
            String ui = UiCoverage.lookup(text.trim(), dir);
            if (ui != null) {
                if (dir == EN2ZH && TranslateQuality.mostlyChinese(text.trim())) return text;
                if (isBareSecretWord(text)) return text;
                if (!(strict && strictSecretWord(text))) return punct(text, ui, dir);
            }
        }
        String dt = tableHit ? null : DomainTerms.lookup(text.trim(),
                ctx == null ? "" : ctx.domain, ctx == null ? "" : ctx.path);
        if (dt != null) {
            if (isBareSecretWord(text)) return text;
            if (!(strict && strictSecretWord(text))) return punct(text, dt, dir);
        }
        // 0.43：短文本兜底 —— **所有实词都认识才整句翻**，
        // 有一个不认识就整句保留原文，绝不出现「设备 Verification 代码」那种半翻。
        if (!tableHit && dir == EN2ZH) {
            String full = UiCoverage.fullReplace(text, dir);
            if (full != null && !full.equals(text.trim())) {
                if (!(strict && strictSecretWord(text))) return punct(text, full, dir);
            }
        }
        String r = translateRaw(text, dir, ctx, strict);'''
assert old in t, 'bilingual main'
t = t.replace(old, new, 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- TranslateBridge：会话覆盖率 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/TranslateBridge.java'
t = open(p, encoding='utf-8').read()
t = t.replace('''    private static volatile int sTotal = 0;''',
'''    private static volatile int sTotal = 0;
    /** 0.43：会话累计覆盖率，供「完整覆盖」面板显示 */
    private static volatile int sSessionTotal = 0, sSessionHit = 0;''', 1)
t = t.replace('''    public static int total() { return sTotal; }''',
'''    public static int total() { return sTotal; }
    public static int sessionTotal() { return sSessionTotal; }
    public static int sessionHit() { return sSessionHit; }
    public static int sessionCoveredPct() {
        return sSessionTotal == 0 ? 0 : (int) (100L * sSessionHit / sSessionTotal);
    }
    /** 0.43：如实写覆盖率，不空口说「完整覆盖」 */
    public static String coverageNote() {
        return "本会话覆盖 " + sSessionHit + "/" + sSessionTotal + " 条（"
             + sessionCoveredPct() + "%）· " + UiCoverage.note() + "\\n"
             + "未收录的长句保留原文（不乱翻），由后台补翻异步补；"
             + "短标签已尽量收全，覆盖率不是 100% 也不是逐词硬翻。";
    }''', 1)
t = t.replace('''        sUncovered = uncovered;
        sNote =''',
'''        sUncovered = uncovered;
        sSessionTotal += arr.length;
        sSessionHit += Math.max(0, arr.length - uncovered);
        sNote =''', 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- WarmConnect：扩 GitHub 子域 + 启动预热常用域 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/WarmConnect.java'
t = open(p, encoding='utf-8').read()
old = '''        EXTRA.put("github.com", new String[] {
            "raw.githubusercontent.com", "avatars.githubusercontent.com",
            "camo.githubusercontent.com", "gist.githubusercontent.com",
            "github.githubassets.com", "api.github.com" });'''
new = '''        // 0.43：GitHub 子域补全 —— 登录 / 验证 / 通知 / 首页会真实请求这些域，
        // 进地址栏就并发预解析，等页面里逐个发请求时才查 DNS 就晚了。
        EXTRA.put("github.com", new String[] {
            "github.com", "www.github.com", "docs.github.com", "support.github.com",
            "gist.github.com", "api.github.com", "github.githubassets.com",
            "raw.githubusercontent.com", "avatars.githubusercontent.com",
            "camo.githubusercontent.com", "gist.githubusercontent.com",
            "user-images.githubusercontent.com", "private-user-images.githubusercontent.com",
            "objects.githubusercontent.com", "repository-images.githubusercontent.com",
            "media.githubusercontent.com", "alive.github.com" });
        EXTRA.put("gitlab.com", new String[] { "gitlab.com", "assets.gitlab.com" });
        EXTRA.put("npmjs.com", new String[] { "registry.npmjs.org", "www.npmjs.com" });
        EXTRA.put("pypi.org", new String[] { "pypi.org", "files.pythonhosted.org" });'''
assert old in t, 'warm github'
t = t.replace(old, new, 1)
anchor = '''    public static String describe() {'''
add = '''    /** 0.43：启动时后台预热一批常用域，第一次打开 GitHub 不用现查 DNS */
    private static final String[] COMMON = {
        "github.com", "docs.github.com", "raw.githubusercontent.com",
        "github.githubassets.com", "avatars.githubusercontent.com",
        "gitee.com", "stackoverflow.com", "developer.mozilla.org"
    };
    public static String[] commonHosts() { return COMMON.clone(); }
    public static int commonCount() { return COMMON.length; }

    public static void kickCommon() {
        POOL.execute(new Runnable() { public void run() {
            int n = 0;
            for (String h : COMMON) {
                Long at = null;
                synchronized (warmed) { at = warmed.get(h); }
                if (at != null && System.currentTimeMillis() - at < TTL) continue;
                try { Dns.preheat("https://" + h + "/"); } catch (Throwable ignore) {}
                synchronized (warmed) { warmed.put(h, System.currentTimeMillis()); }
                n++;
            }
            domains += n;
            rounds++;
        }});
    }

'''
assert anchor in t, 'warm describe'
t = t.replace(anchor, add + anchor, 1)
t = t.replace('''        return "关键子域预解析 " + EXTRA.size() + " 组（Windy 5 / GitHub 6 / Gitee 2 / SO 2 / B站 3）\\n"
             + "本会话预热 " + rounds + " 轮 / " + domains + " 个域名 · 缓存 5 分钟\\n"''',
'''        return "关键子域预解析 " + EXTRA.size() + " 组（GitHub " + extraCount("github.com")
             + " / Windy 5 / Gitee 2 / SO 2 / B站 3）\\n"
             + "启动预热 " + COMMON.length + " 个常用域 · 本会话 " + rounds + " 轮 / "
             + domains + " 个域名 · 缓存 5 分钟\\n"''', 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- GitHub：表单/验证页用 light 模式，保护登录能打开 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/GitHub.java'
t = open(p, encoding='utf-8').read()
anchor = '''    /** 内容资源明确不拦（单测用） */'''
add = '''    /**
     * 0.43：「至少还可以打开 GitHub 之类的」。
     * 登录 / 设备验证 / 改密 / 2FA 这些表单页，翻译脚本**不装常驻 Observer**：
     * 0.37 的持续翻译靠 MutationObserver，GitHub 这类页 DOM 一变就重批，
     * 会把输入框与验证按钮拖住。这些页用 light（只翻一次 + 一次延迟补）。
     */
    private static final String[] FORM_PATH = {
        "/login", "/session", "/sessions", "/password_reset", "/two-factor",
        "/verify", "/account_recovery", "/settings/two-factor",
        "/settings/security", "/settings/sessions", "/signup", "/join"
    };
    public static boolean isFormPage(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        if (!u.contains("github.com") && !u.contains("gitee.com")) return false;
        for (String p : FORM_PATH) if (u.contains(p)) return true;
        return false;
    }
    public static int formPathCount() { return FORM_PATH.length; }

'''
assert anchor in t, 'github anchor'
t = t.replace(anchor, add + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)

# ---------- Peak：全天加速下预热更早（仍不切线路） ----------
p = '/data/workspace/app/java/com/wanweiju/browser/Peak.java'
t = open(p, encoding='utf-8').read()
t = t.replace('''    public static int slowMs() { return active() ? 1100 : 1800; }''',
'''    /** 0.43：全天加速下 800ms 就补一次无损预热（仍是纯 DNS 预热，不切线路） */
    public static int slowMs() { return active() ? 800 : 1800; }''', 1)
open(p, 'w', encoding='utf-8').write(t)
print('patch43_libs 完成')
