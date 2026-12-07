
package com.wanweiju.browser;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.35：网页翻译双向引擎（英→中 / 中→英）。
 *
 * 按版本需求调整（注释已中性化，不收录对话原文）
 * 「新 GitHub?」「创建账户」几条有灰色译文，且「Sign in to GitHub」被译成
 * 「请先登录以 GitHub」这种半通不通的句子；「Username or email address」
 * 「Forgot password?」「Sign in」按钮整片没译文。
 *
 * 三个真根因：
 *   ① 0.32 的 SKIP 里加了 `label`，GitHub 的用户名 / 密码标签整个被跳过
 *   ② safeText 用 `indexOf("password")` 子串匹配，一句里出现这个词就整句不送翻译
 *   ③ 离线引擎只有散文句型模板，登录页这种 **UI 短句 / 表单标签** 不在模板里，
 *      clause() 翻不出就返回原文，注入脚本发现「译文 == 原文」就不插入 →「有的没翻译」
 *
 * 这版做法：
 *   - 一张**双向 UI 短句表**，整句精确匹配优先于任何模板/逐词，登录页、表单、
 *     导航、按钮、错误提示全覆盖；zh→en 用同一张表反向
 *   - 中→英从 Lexicon 的 8623 条英→中自动反向构建中文词表，再加常用中文词，
 *     按最长匹配翻，不是逐字乱拼
 *   - 「密码之类的都不翻译」重新界定：**真正的凭据值**（输入框内容、token、
 *     ghp_/sk-/Bearer、长 hash、掩码、commit sha）两方向都不翻；
 *     界面上的文字标签（Username / Forgot password? / Sign in）属于可见正文，照翻。
 *     设置里给「严格模式」开关，想要连标签也不翻可以自己开。
 *   - 代码 / @名字 / 文件名 / 路径 / 版本号 / URL 沿用 0.32 两层保护，不回归
 *
 * 纯 Java，可 JVM 单测，不联网。「去 GitHub 找」的可插拔源在 OpenTranslate.java。
 */
public final class Bilingual {
    private Bilingual() {}

    public static final int EN2ZH = 0, ZH2EN = 1;

    /* ==================== UI 短句表（英 → 中） ==================== */
    public static final LinkedHashMap<String, String> UI = new LinkedHashMap<String, String>();
    /** 保留原始大小写，供中→英反向输出 */
    private static final LinkedHashMap<String, String> ORIG_EN = new LinkedHashMap<String, String>();
    private static final LinkedHashMap<String, String> UI_ZH2EN = new LinkedHashMap<String, String>();
    private static void u(String en, String zh) {
        String k = key(en);
        if (!UI.containsKey(k)) { UI.put(k, zh); ORIG_EN.put(k, en); }
    }

    static {
        // —— GitHub 登录页（截图里那条） ——
        u("Sign in to GitHub", "登录 GitHub");
        u("Sign in", "登录");
        u("Sign out", "退出登录");
        u("Sign up", "注册");
        u("Username or email address", "用户名或邮箱地址");
        u("Username", "用户名");
        u("Email address", "邮箱地址");
        u("Password", "密码");
        u("Forgot password?", "忘记密码？");
        u("New to GitHub?", "刚接触 GitHub？");
        u("Create an account", "创建账户");
        u("Continue with GitHub", "使用 GitHub 继续");
        u("Two-factor authentication", "两步验证");
        u("Authentication code", "验证码");
        u("Remember me", "记住我");
        u("Having trouble signing in?", "登录遇到问题？");
        u("Welcome back", "欢迎回来");
        // —— 通用网页 / 导航 / 按钮 ——
        u("Home", "首页");           u("Search", "搜索");
        u("Settings", "设置");        u("Profile", "个人资料");
        u("Account", "账户");         u("Log in", "登录");
        u("Log out", "退出登录");      u("Register", "注册");
        u("Submit", "提交");          u("Cancel", "取消");
        u("Save", "保存");            u("Delete", "删除");
        u("Edit", "编辑");            u("Close", "关闭");
        u("Open", "打开");            u("Back", "返回");
        u("Next", "下一步");          u("Previous", "上一步");
        u("Continue", "继续");        u("Confirm", "确认");
        u("Retry", "重试");           u("Refresh", "刷新");
        u("Download", "下载");        u("Upload", "上传");
        u("Copy", "复制");            u("Share", "分享");
        u("Show more", "显示更多");    u("Show less", "收起");
        u("Load more", "加载更多");    u("Read more", "阅读更多");
        u("Learn more", "了解更多");   u("See all", "查看全部");
        u("View all", "查看全部");     u("More", "更多");
        u("Help", "帮助");            u("About", "关于");
        u("Contact", "联系");         u("Privacy", "隐私");
        u("Terms of Service", "服务条款");
        u("Privacy Policy", "隐私政策");
        u("Please try again", "请重试");
        u("No results found", "没有找到结果");
        u("Page not found", "页面未找到");
        u("Something went wrong", "出了点问题");
        u("Loading...", "加载中…");
        u("Please enable JavaScript to continue.", "请启用 JavaScript 以继续。");
        // —— GitHub / 技术站常见 ——
        u("New repository", "新建仓库");
        u("New issue", "新建议题");
        u("New pull request", "新建拉取请求");
        u("Pull requests", "拉取请求");
        u("Issues", "议题");           u("Actions", "操作");
        u("Projects", "项目");         u("Wiki", "维基");
        u("Security", "安全");         u("Insights", "洞察");
        u("Code", "代码");             u("Commits", "提交");
        u("Branches", "分支");         u("Releases", "版本发布");
        u("Contributors", "贡献者");   u("License", "许可证");
        u("Readme", "自述文件");       u("Star", "加星标");
        u("Fork", "派生");             u("Clone", "克隆");
        u("Watch", "关注");            u("Merge", "合并");
        u("Documentation", "文档");    u("Getting started", "快速开始");
        u("There are no open issues in this repository.", "此仓库中没有待处理议题。");
        u("You can clone this repository to your local machine.", "你可以克隆此仓库到你的本地机器。");
        u("Click New pull request to compare changes across branches.", "点击新建拉取请求以比较跨分支变更。");
        // 反向表：中文 → 原始英文（保留大小写）
        for (Map.Entry<String, String> e : UI.entrySet()) {
            String zh = key(e.getValue());
            if (!UI_ZH2EN.containsKey(zh)) UI_ZH2EN.put(zh, ORIG_EN.get(e.getKey()));
        }
    }

    /** 归一化：去首尾空白、压多重空白、小写、去句末标点 */
    public static String key(String s) {
        if (s == null) return "";
        String t = s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.US);
        while (t.endsWith(".") || t.endsWith("!") || t.endsWith("?")
                || t.endsWith("。") || t.endsWith("！") || t.endsWith("？"))
            t = t.substring(0, t.length() - 1).trim();
        return t;
    }
    public static int uiSize() { return UI.size(); }

    /* ==================== 中文 → 英文词表 ====================
     * ① 从 Lexicon 的 8623 条英→中自动反向（先到先得）
     * ② 再补一张常用中文词 / 单字表，覆盖 UI 短句表里没有的散文 */
    private static final LinkedHashMap<String, String> ZH_WORDS = new LinkedHashMap<String, String>();
    static {
        for (Map.Entry<String, String> e : Lexicon.PHRASES.entrySet())
            if (!ZH_WORDS.containsKey(e.getValue())) ZH_WORDS.put(e.getValue(), e.getKey());
        for (Map.Entry<String, String> e : Lexicon.GIT.entrySet())
            if (!ZH_WORDS.containsKey(e.getValue())) ZH_WORDS.put(e.getValue(), e.getKey());
        for (Map.Entry<String, String> e : Lexicon.WORDS.entrySet())
            if (!ZH_WORDS.containsKey(e.getValue())) ZH_WORDS.put(e.getValue(), e.getKey());
        String[] extra = {
            "这=this", "那=that", "是=is", "不是=is not", "有=have", "没有=there is no",
            "在=in", "和=and", "与=and", "或=or", "的=of",
            "我=I", "你=you", "他=he", "她=she", "我们=we", "他们=they",
            "可以=can", "能=can", "会=will", "要=need", "需要=need", "请=please",
            "点击=click", "打开=open", "查看=view", "使用=use", "输入=enter",
            "选择=select", "添加=add", "创建=create", "删除=delete", "修改=edit",
            "保存=save", "提交=submit", "取消=cancel", "确认=confirm", "返回=back",
            "搜索=search", "下载=download", "上传=upload", "登录=sign in",
            "注册=sign up", "密码=password", "用户名=username", "邮箱=email",
            "账户=account", "设置=settings", "首页=home", "页面=page", "网页=web page",
            "网站=website", "浏览器=browser", "文件=file", "文件夹=folder",
            "内容=content", "文章=article", "视频=video", "图片=image", "音乐=music",
            "翻译=translate", "语言=language", "中文=Chinese", "英文=English",
            "系统=system", "网络=network", "服务器=server", "错误=error",
            "失败=failed", "成功=success", "加载=loading", "当前=current",
            "所有=all", "更多=more", "其他=other", "关于=about", "帮助=help",
            "时间=time", "日期=date", "版本=version", "更新=update",
            "没有找到=not found", "请稍后=please wait", "为什么=why", "怎么=how",
            "什么=what", "哪里=where", "哪个=which", "多少=how many",
            "因为=because", "所以=so", "但是=but", "如果=if", "然后=then",
            "已经=already", "正在=in progress", "支持=support", "不支持=not supported",
            "开启=enable", "关闭=disable", "默认=default", "自动=automatic",
            "手动=manual", "原文=original text", "译文=translation",
            "源代码=source code", "开源=open source", "仓库=repository",
            "分支=branch", "提交=commit", "合并=merge", "发布=release",
            "文档=documentation", "接口=API", "数据=data", "请求=request",
            "响应=response", "缓存=cache", "索引=index", "抓取=crawl",
            "结果=result", "来源=source", "地址=address", "网址=URL",
            "格式=format", "二进制=binary", "预览=preview", "编辑=edit"
        };
        // 0.35：人工表**强制覆盖**自动反向。自动反向里出现过
        // 「thened → 然后」「stuff → 内容」这类派生/边缘词条，先到先得会占住键，
        // 把「然后打开文档查看内容」翻成「thened open document view stuff」。
        // 人工校对过的表比机器反表可靠，直接 put 覆盖。
        for (String s : extra) {
            int i = s.indexOf('=');
            if (i > 0) {
                String zh = s.substring(0, i), en = s.substring(i + 1);
                if (en.length() > 0) ZH_WORDS.put(zh, en);
            }
        }
        // 0.35：单字虚词补齐。自由中文句里这些字最容易残留成「先」「的」「了」，
        // 逐字保留会让译文支离破碎。给它们英文对应（空串表示纯功能字，直接吸收）。
        String[] particles = {
            "先=first", "再=again", "也=also", "都=all", "就=then", "还=still",
            "很=very", "太=too", "更=more", "最=most", "被=be", "把=make",
            "让=let", "给=to", "从=from", "到=to", "对=for", "为=for",
            "以=by", "及=and", "等=etc", "中=in", "上=on", "下=under",
            "里=in", "外=out", "前=before", "后=after", "时=when", "已=already",
            "将=will", "会=will", "可=can", "能=can", "要=need", "须=must",
            "并=and", "而=and", "但=but", "则=then", "若=if", "其=its",
            "之=of", "者=one who", "所=what", "由=by", "于=in", "与=and",
            "或=or", "且=and", "即=namely", "如=as", "此=this", "该=the",
            "各=each", "每=every", "另=another", "某=some", "无=no", "不=not",
            "是=is", "有=has", "了=", "着=", "过=", "吗=", "呢=", "吧=",
            "，=,", "、=,", "；=;", "：=:"
        };
        for (String s : particles) {
            int i = s.indexOf('=');
            if (i > 0) {
                String zh = s.substring(0, i), en = s.substring(i + 1);
                ZH_WORDS.put(zh, en);   // 空串 = 纯功能字，直接吸收；也强制覆盖反表
            }
        }
    }
    public static int zhWordSize() { return ZH_WORDS.size(); }

    /* ==================== 用户从 GitHub 导入的词库 ==================== */
    private static final LinkedHashMap<String, String> USER_EN2ZH = new LinkedHashMap<String, String>();
    private static final LinkedHashMap<String, String> USER_ZH2EN = new LinkedHashMap<String, String>();

    /**
     * 解析开源词库 TXT：每行 `a=b`，自动判方向（含汉字的一侧当中文）。
     * 支持 `#` 注释、空行、`\t` 分隔。返回成功导入条数。用户词库优先级最高。
     */
    public static int importTxt(String txt) {
        if (txt == null) return 0;
        int n = 0;
        for (String line : txt.split("\\r?\\n")) {
            String s = line.trim();
            if (s.length() == 0 || s.startsWith("#") || s.startsWith("//")) continue;
            int i = s.indexOf('=');
            if (i < 0) i = s.indexOf('\t');
            if (i <= 0 || i >= s.length() - 1) continue;
            String a = s.substring(0, i).trim(), b = s.substring(i + 1).trim();
            if (a.length() == 0 || b.length() == 0 || a.length() > 80 || b.length() > 80) continue;
            boolean aHan = hasHan(a), bHan = hasHan(b);
            if (aHan && !bHan) { USER_ZH2EN.put(a, b); n++; }
            else if (!aHan && bHan) { USER_EN2ZH.put(key(a), b); n++; }
            else if (!aHan && !bHan) { USER_EN2ZH.put(key(a), b); n++; }
        }
        return n;
    }
    public static void clearUser() { USER_EN2ZH.clear(); USER_ZH2EN.clear(); }
    public static int userSize() { return USER_EN2ZH.size() + USER_ZH2EN.size(); }
    private static boolean hasHan(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= 0x3400 && s.charAt(i) <= 0x9fff) return true;
        return false;
    }

    /* ==================== 主入口 ==================== */
    /**
     * @param dir EN2ZH / ZH2EN
     * @param strict true = 连含 password/token 字样的界面标签也不翻（0.32 的严格口径）
     */
    public static String translate(String text, int dir, Translator.Ctx ctx, boolean strict) {
        if (text == null || text.length() == 0) return "";
        // 0.41：中文页在英→中方向原样保留。截图 14/15 就是把中文文档里的
        // 「2FA / TOTP」这些英文片段拆去查词典，翻出一串「足球协会 / 战地救护车」。
        if (dir == EN2ZH && TranslateQuality.mostlyChinese(text.trim())) return text;
        // 0.43：议题 / PR 状态词优先级最高（Open=待处理，压过旧 UI 表的「打开」）
        if (dir == EN2ZH && ctx != null) {
            String sw = DomainTerms.statusWord(text.trim(), ctx.domain, ctx.path);
            if (sw != null) return punct(text, sw, dir);
        }
        // 0.41：用户自导入词库 / 人工整句表优先级最高（0.35 不回归）。
        // 站点术语表只补它们的空缺，不能把用户的「我的仓库」压成「仓库」。
        boolean tableHit = hasTableHit(text.trim(), dir);
        // 0.106：GitHub Docs 官方中英整句 / 术语译文（真实抓取），优先级排在用户自导入之后、
        // 站点术语表之前。命中就用官方中文，不再逐词硬拼；未命中照旧走原链路。
        if (!tableHit) {
            String gh = WebCorpus.lookup(text.trim(), dir == EN2ZH);
            if (gh != null && !isProtectedSecretLabel(text) && !(strict && strictSecretWord(text)))
                return punct(text, gh, dir);
        }
        String host = ctx == null ? "" : ctx.domain;
        String path = ctx == null ? "" : ctx.path;
        boolean technical = DomainTerms.isTechnical(host, path);
        // 0.43：技术站**先**查站点术语表，挑最和代码有关的义项
        // （议题页 Open=待处理，不能让通用表翻成「打开」）；
        // 通用站则先查 UI 词条表（Open=打开）。两者顺序按站点类型切换。
        String dt = (tableHit || !technical) ? null : DomainTerms.lookup(text.trim(), host, path);
        // 0.46：术语表「保留原文」的条目不算命中，继续往下查 UiCoverage，
        // 否则 Copilot 这类产品名会被一条 t("copilot","Copilot") 永久挡在原文状态。
        if (dt != null && dt.equals(text.trim())) dt = null;
        if (dt != null) {
            if (isProtectedSecretLabel(text)) return text;
            if (!(strict && strictSecretWord(text))) return punct(text, dt, dir);
        }
        // 0.43：UI 词条表精确命中（人工校对，干净中文，直接放行）。
        // 之前「有一些就没有翻译」的多半是这类短标签：
        // Explore / Followers / Pull requests / Mark all as read / Getting started…
        if (!tableHit) {
            String ui = UiCoverage.lookup(text.trim(), dir);
            // 0.53：精确表没命中时，再试「N 个星标 / 本周新增 N 个星标」这类动态数字句，
            // 数字每天变，不可能逐条写死，用校对过的模板出干净中文
            if (ui == null) ui = UiCoverage.patternLookup(text.trim(), dir);
            if (ui != null) {
                if (dir == EN2ZH && TranslateQuality.mostlyChinese(text.trim())) return text;
                if (isProtectedSecretLabel(text)) return text;
                if (!(strict && strictSecretWord(text))) return punct(text, ui, dir);
            }
        }
        if (!technical) {
            dt = tableHit ? null : DomainTerms.lookup(text.trim(), host, path);
            if (dt != null && dt.equals(text.trim())) dt = null;
            if (dt != null) {
                if (isProtectedSecretLabel(text)) return text;
                if (!(strict && strictSecretWord(text))) return punct(text, dt, dir);
            }
        }
        // 0.43：短文本兜底 —— **所有实词都认识才整句翻**，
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
        String r = translateRaw(text, dir, ctx, strict);
        // 人工整句表是校对过的标准译文，直接放行，不被启发式闸门误杀
        // （例「刚接触 GitHub？」汉字占比低但完全正确）。
        if (tableHit) return r;
        // 0.41：宁可保留原文，也绝不插入词典 dump / 逐词拼接的残骸
        if (!TranslateQuality.accept(text, r, dir)) return text;
        return r;
    }

    /**
     * 0.45：按标点切段，逐段只做**只读可信查表**（人工整句 / UI 词条 / 站点术语 /
     * 全词命中的 short 替换），不走启发式 Translator，不联网。
     * 全部段都命中才拼回并保留原标点；任一段失败返回 null → 整句保留原文。
     */
    private static String translateBySegments(String text, String host, String path, boolean strict) {
        String[] parts = UiCoverage.splitKeep(text);
        if (parts.length < 2) return null;
        StringBuilder b = new StringBuilder();
        for (String seg : parts) {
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
            // isProtected 必须对**剥掉句点后的正文**判：
            // 「Repositories.」「Docs.」带尾点会被 P_FILE / P_VER 误当成文件名 / 版本号，
            // 导致整段放弃（0.45 分段覆盖率的一个真 bug）。
            if (Translator.isProtected(core)) return null;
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
            // 中文译文里把段尾英文标点换成中文标点，且段间不留空格：
            // 「探索, 应用市场, 仓库.」→「探索，应用市场，仓库。」
            if (TranslateQuality.hanRatio(hit) > 0.5) {
                tail = tail.replace(',', '，').replace(';', '；').replace(':', '：')
                           .replace('!', '！').replace('?', '？').replace('.', '。');
            }
            b.append(hit).append(tail);
        }
        String out = b.toString().trim();
        if (out.length() == 0 || out.equals(text)) return null;
        // 每段已单独过 TranslateQuality.accept；拼回后只查「确实是中文」，
        // 不再跑整句闸门 —— isDictDump 会把中文逗号「，」误判成词典多义项分隔符，
        // 把「关于，条款，隐私，文档。」这种合法分段译文整句丢掉（0.45 真 bug）。
        if (!TranslateQuality.hasHan(out) || TranslateQuality.hanRatio(out) < 0.5) return null;
        return out;
    }

    /** 用户词库 / UI 整句表是否已收录这句 */
    public static boolean hasTableHit(String text, int dir) {
        String k = key(text);
        if (k.length() == 0) return false;
        return dir == ZH2EN
                ? (USER_ZH2EN.containsKey(k) || UI_ZH2EN.containsKey(k))
                : (USER_EN2ZH.containsKey(k) || UI.containsKey(k));
    }

    /** 0.41 之前的原主流程，包一层做质量闸门 */
    public static String translateRaw(String text, int dir, Translator.Ctx ctx, boolean strict) {
        if (text == null || text.length() == 0) return "";
        String k = key(text);
        // 0.35：UI 整句表**先于**保护规则命中。否则 0.32 的 isProtected 会把
        // 「Forgot password?」「Username or email address」也当成凭据整句挡掉，
        // 这正是截图里「有的没翻译」的第三层原因。
        // 但「Password / Token / API key」这种**光秃秃一个凭据词**仍不翻，
        // 遵守上一轮「密码之类的都不翻译」。
        String hit = dir == ZH2EN ? USER_ZH2EN.get(k) : USER_EN2ZH.get(k);
        if (hit == null) hit = dir == ZH2EN ? UI_ZH2EN.get(k) : UI.get(k);
        if (hit != null) {
            if (isProtectedSecretLabel(text)) return text;
            if (!(strict && strictSecretWord(text))) return punct(text, hit, dir);
        }
        if (Translator.isProtected(text.trim())) return text;   // 代码/凭据/名字/路径，两方向原样
        if (strict && strictSecretWord(text)) return text;
        if (dir == ZH2EN) return zh2en(text);
        return en2zh(text, ctx);
    }
    private static final java.util.Set<String> BARE_SECRET = new java.util.HashSet<String>(
        java.util.Arrays.asList("password", "passwd", "token", "secret", "api key",
            "credential", "private key", "access key", "otp", "pin", "passphrase"));
    public static boolean isBareSecretWord(String s) { return BARE_SECRET.contains(key(s)); }

    /**
     * 0.107：把「界面标签」和「用户输入的凭据值」分开。
     * 「Password / Token / API key」这类**光秃秃的单词**以前一律不翻，于是 GitHub 登录页
     * 的可见标签「Password」也跟着留英文。但它在人工校对 UI 表里有确定译名「密码」，
     * 翻它不泄露任何凭据；真正要挡的是输入框里用户敲进去的值、随机 token、密钥串
     * —— 那些不在任何校对表里，仍原样保留、不送后台。
     */
    public static boolean isProtectedSecretLabel(String s) {
        String k = key(s);
        if (!BARE_SECRET.contains(k)) return false;
        if (UI.containsKey(k) || USER_EN2ZH.containsKey(k)
                || UI_ZH2EN.containsKey(k) || USER_ZH2EN.containsKey(k)) return false;
        return true;
    }
    public static String translate(String text, int dir, Translator.Ctx ctx) {
        return translate(text, dir, ctx, false);
    }

    private static final Pattern SECRET_WORD = Pattern.compile(
        "(?i).*\\b(password|passwd|secret|token|api[_ -]?key|credential|private[_ -]?key|"
      + "access[_ -]?key|client[_ -]?secret|otp|2fa|pin|passphrase)\\b.*");
    public static boolean strictSecretWord(String s) {
        return s != null && s.length() <= 60 && SECRET_WORD.matcher(s.trim()).matches();
    }

    /** 英→中：UI 整句优先 → 用户词库 → 原 0.29 整句引擎 → UI 词级兜底 */
    private static String en2zh(String text, Translator.Ctx ctx) {
        String k = key(text);
        String hit = USER_EN2ZH.get(k);
        if (hit != null) return punct(text, hit, EN2ZH);
        hit = UI.get(k);
        if (hit != null) return punct(text, hit, EN2ZH);
        String r = Translator.translate(text, ctx);
        if (r.equals(text)) {
            String w = uiWordFallback(text, ctx);
            if (!w.equals(text)) return w;
        }
        return r;
    }

    private static final LinkedHashMap<String, String> UI_WORD = new LinkedHashMap<String, String>();
    static {
        for (Map.Entry<String, String> e : UI.entrySet()) {
            String en = ORIG_EN.get(e.getKey());
            if (en != null && en.indexOf(' ') < 0 && en.length() <= 16 && !UI_WORD.containsKey(en.toLowerCase(Locale.US)))
                UI_WORD.put(en.toLowerCase(Locale.US), e.getValue());
        }
    }
    private static String uiWordFallback(String text, Translator.Ctx ctx) {
        int kind = ctx == null ? DomainTerms.GENERAL
                : DomainTerms.kind(ctx.domain, ctx.path);
        Matcher m = Pattern.compile("[A-Za-z][A-Za-z0-9'-]*").matcher(text);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (m.find()) {
            String w = m.group();
            String zh = UI_WORD.get(w.toLowerCase(Locale.US));
            if (zh == null) {
                String raw = Lexicon.lookup(w, ctx == null ? "" : ctx.domain);
                // 0.41：按站点类型挑最相关的义项，并把词典原始字段洗干净
                if (raw != null) zh = DomainTerms.pick(raw, kind);
            }
            if (zh != null && !zh.equals(w)) { m.appendReplacement(sb, Matcher.quoteReplacement(zh)); changed = true; }
            else m.appendReplacement(sb, Matcher.quoteReplacement(w));
        }
        m.appendTail(sb);
        return changed ? sb.toString() : text;
    }
    /** 兼容旧单测签名 */
    private static String uiWordFallback(String text) { return uiWordFallback(text, null); }

    /** 中→英：UI 整句反向 → 用户词库 → 中文词表最长匹配 */
    private static String zh2en(String text) {
        String hit = USER_ZH2EN.get(key(text));
        if (hit != null) return punct(text, hit, ZH2EN);
        hit = UI_ZH2EN.get(key(text));
        if (hit != null) return punct(text, hit, ZH2EN);

        StringBuilder out = new StringBuilder();
        int st = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '。' || c == '！' || c == '？' || c == '；') {
                if (i > st) out.append(zhClause(text.substring(st, i)));
                out.append(c == '\n' ? '\n' : (c == '。' ? '.' : c == '！' ? '!' : c == '？' ? '?' : ';'));
                st = i + 1;
            }
        }
        if (st < text.length()) out.append(zhClause(text.substring(st)));
        return tidyEn(out.toString());
    }

    private static String zhClause(String s) {
        if (s == null || s.trim().length() == 0) return "";
        String t = s.trim();
        String hit = USER_ZH2EN.get(key(t));
        if (hit != null) return hit;
        hit = UI_ZH2EN.get(key(t));
        if (hit != null) return hit;

        StringBuilder b = new StringBuilder();
        int i = 0;
        while (i < t.length()) {
            String best = null;
            int used = 1;
            for (int len = Math.min(8, t.length() - i); len >= 1; len--) {
                String sub = t.substring(i, i + len);
                String v = USER_ZH2EN.get(sub);
                if (v == null) v = ZH_WORDS.get(sub);
                if (v != null) { best = v; used = len; break; }   // 空串 = 纯功能字，吸收
            }
            char c = t.charAt(i);
            if (best != null) {
                if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
                b.append(best).append(' ');
                i += used;
            } else if (c >= 0x3400 && c <= 0x9fff) {
                String one = ZH_WORDS.get(String.valueOf(c));
                if (one != null && one.length() > 0) {
                    if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
                    b.append(one).append(' ');
                } else {
                    if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
                    b.append(c);      // 没映射的汉字保留原字，不编造
                }
                i++;
            } else {
                if (Character.isWhitespace(c)) { if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' '); }
                else b.append(c);
                i++;
            }
        }
        return b.toString().trim();
    }

    /**
     * 把原句的句末标点补到译文上；译文自带同义标点就不重复加。
     * 0.35 修探针实锤的「忘记密码？？」「此仓库中没有待处理议题。.」——
     * UI 表里的中文译文已经带「？」「。」，旧版又按原句英文标点补了一次。
     * 中英标点互认：？/?、。/.、！/! 视为同一个，不再叠加。
     */
    private static String punct(String orig, String tr, int dir) {
        if (orig == null || orig.length() == 0 || tr == null || tr.length() == 0) return tr;
        char c = orig.charAt(orig.length() - 1);
        String mark;
        if (c == '?' || c == '？') mark = dir == ZH2EN ? "?" : "？";
        else if (c == '!' || c == '！') mark = dir == ZH2EN ? "!" : "！";
        else if (c == '.' || c == '。') mark = dir == ZH2EN ? "." : "。";
        else return tr;
        String last = String.valueOf(tr.charAt(tr.length() - 1));
        if (last.equals(mark)) return tr;
        // 中英同义标点互认，避免重复
        if (("?".equals(mark) || "？".equals(mark)) && ("?".equals(last) || "？".equals(last))) return tr;
        if (("!".equals(mark) || "！".equals(mark)) && ("!".equals(last) || "！".equals(last))) return tr;
        if ((".".equals(mark) || "。".equals(mark)) && (".".equals(last) || "。".equals(last))) return tr;
        return tr + mark;
    }
    private static String tidyEn(String s) {
        return s.replaceAll("\\s+([,.!?;:])", "$1").replaceAll(" {2,}", " ").trim();
    }

    /** 单测用：这句有没有整句映射 */
    public static boolean covers(String s, int dir) {
        String k = key(s);
        if (dir == EN2ZH) return UI.containsKey(k) || USER_EN2ZH.containsKey(k);
        return UI_ZH2EN.containsKey(k) || USER_ZH2EN.containsKey(k);
    }
    public static String dirName(int d) { return d == ZH2EN ? "中 → 英" : "英 → 中"; }
    public static int dirOf(String k) { return "zh2en".equals(k) ? ZH2EN : EN2ZH; }
    public static String dirKey(int d) { return d == ZH2EN ? "zh2en" : "en2zh"; }
}

