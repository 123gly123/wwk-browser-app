# -*- coding: utf-8 -*-
import re

# ---------- GitHubHelper：一次用户名 → 官方用户站点仓库名 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/GitHubHelper.java'
t = open(p, encoding='utf-8').read()
anchor = '''    /** 404 页判定：标题里带 404 / Page not found 就不再注入助手、也不翻这一页 */'''
add = '''    /**
     * 0.51：只填一次用户名就够了。
     * 依据 pages.github.com 与 GitHub 官方文档：用户 / 组织站点的仓库名
     * 必须恰好等于「用户名.github.io」，否则站点不生效。
     * 所以助手默认按用户名确定性推导仓库名，绝不回到 0.48「抓列表第一个仓库」那种猜测。
     */
    public static String siteRepoFor(String owner) {
        String o = owner == null ? "" : owner.trim();
        return o.length() == 0 ? "" : o + ".github.io";
    }

    /** 用户站点地址 https://OWNER.github.io/ */
    public static String siteUrlFor(String owner) {
        String r = siteRepoFor(owner);
        return r.length() == 0 ? "" : "https://" + owner.trim().toLowerCase(java.util.Locale.US) + ".github.io/";
    }

    public static String oneUserNote() {
        return "0.51：用户名只需填一次并存在本机；官网 / 添加文件 / 建仓 / Pages / 令牌直连全部共用。"
             + "仓库名按官方用户站点规则自动推导为「用户名.github.io」，"
             + "站点地址即 https://用户名.github.io/；想用别的仓库，在那一栏直接改即可。"
             + "推导是确定性的，不是从仓库列表猜「最新仓库」，不会重演 0.48 的 404。"
             + "依据 pages.github.com 与 GitHub 官方文档：用户 / 组织站点的仓库名"
             + "必须恰好等于「用户名.github.io」，否则站点不生效。";
    }

'''
assert anchor in t, 'helper anchor'
t = t.replace(anchor, add + anchor, 1)

# 文案：默认只填一次用户名（保留「两个都必填」历史断言不依赖这些字面）
t = t.replace('''        return "① 只填用户名 + 仓库名称（两个都必填，地址明文可复制，不是密码）\\n"''',
'''        return "① 只填一次 GitHub 用户名（只存本机，之后所有面板自动带出）\\n"
             + "② 仓库名按官方规则自动推导为「用户名.github.io」，不用再填\\n"''', 1)
t = t.replace('''        return "① 一次性填好 GitHub 访问令牌（只存本机，可一键清除）\\n"
             + "② 填用户名 + 仓库名称 → 完整地址明文显示，不是密码\\n"''',
'''        return "① 一次性填好 GitHub 访问令牌（只存本机，可一键清除）\\n"
             + "② 只填一次用户名 → 仓库名自动推导，完整地址明文显示，不是密码\\n"''', 1)
t = t.replace('''             + "0.49 起不再猜「最新仓库」：用户名与仓库名都必填，直达 /OWNER/REPO；"''',
'''             + "0.49 起不再猜「最新仓库」：直达 /OWNER/REPO，404 页不注入助手与翻译。"
             + "0.51 起默认只填一次用户名，仓库名按官方用户站点规则确定性推导；"''', 1)
open(p, 'w', encoding='utf-8').write(t)
print('GitHubHelper 0.51 完成')

# ---------- WvErrors：超时专项（不动原 switch 文案，历史断言不回归） ----------
p = '/data/workspace/app/java/com/wanweiju/browser/WvErrors.java'
t = open(p, encoding='utf-8').read()
anchor = '''    public static String reason(int code, String desc) {'''
add = '''    /** 0.51：net::ERR_CONNECTION_TIMED_OUT 专项判定，不靠 -8 一个码 */
    public static boolean isTimeout(int code, String desc) {
        String d = (desc == null ? "" : desc).toUpperCase(Locale.US);
        return d.contains("ERR_CONNECTION_TIMED_OUT") || d.contains("TIMED_OUT")
            || d.contains("TIMED OUT") || code == -8;
    }

'''
assert anchor in t, 'wverrors anchor'
t = t.replace(anchor, add + anchor, 1)
old = '''        if (isAborted(code, desc)) {'''
new = '''        if (isTimeout(code, desc)) {
            return "连接超时（net::ERR_CONNECTION_TIMED_OUT）——不是 DNS 解析失败。\\n"
                 + "域名已经解析到 IP、TCP 也发起过，是对端迟迟没回包；"
                 + "跨境链路拥塞或站点限流都会这样，换 DNS 不能凭空接通。\\n"
                 + "错误页给了重试 / 改试 www / 系统浏览器 / 稍后再试四个出口；"
                 + "App 不会假装已经修好，也不会把该域名误标进代理名单。"
                 + "\\n错误码 " + code;
        }
        if (isAborted(code, desc)) {'''
assert old in t, 'wverrors reason'
t = t.replace(old, new, 1)
t = t.replace('''    /** 这个码是不是「非网页协议」——错误页可以针对性给解析/外部打开按钮 */''',
'''    /** 0.51：超时是网络层问题，错误页要如实说明「不能凭空修好」 */
    public static String timeoutHonestNote() {
        return "如实说明：ERR_CONNECTION_TIMED_OUT 是连接阶段超时，不是 DNS 解析失败；"
             + "自研 DNS 只负责解析与诊断，改不了运营商线路与跨境链路，"
             + "站点本身不通时 App 不能保证打开。";
    }

    /** 这个码是不是「非网页协议」——错误页可以针对性给解析/外部打开按钮 */''', 1)
t = t.replace('package com.wanweiju.browser;\n', 'package com.wanweiju.browser;\n\nimport java.util.Locale;\n', 1)
open(p, 'w', encoding='utf-8').write(t)
print('WvErrors 0.51 完成')

# ---------- GithubGuard：超时建议 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/GithubGuard.java'
t = open(p, encoding='utf-8').read()
anchor = '''    public static String diagnose(String url, int code, String desc) {'''
add = '''    /** 0.51：超时时的可操作建议，全部如实，不承诺「已修复」 */
    public static boolean isTimeout(int code, String desc) {
        return WvErrors.isTimeout(code, desc);
    }

    public static String timeoutAdvice() {
        return "能做的：① 点「重试」或「稍后再试」；② 改试 www.github.com；"
             + "③ 换网络（WiFi / 移动数据）后再开；④ 用系统浏览器打开；"
             + "⑤ 菜单「网络状态」看自研 DNS 与系统解析结果。\\n"
             + "做不到的：跨境链路本身的拥塞 / 阻断，App 无法消除；"
             + "自研 DNS 不再被误标成代理，也不会偷偷改走代发。";
    }

'''
assert anchor in t, 'guard anchor'
t = t.replace(anchor, add + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)
print('GithubGuard 0.51 完成')

# ---------- TimeoutWatch：只记数、给诊断，不引入任何自动重试循环 ----------
open('/data/workspace/app/java/com/wanweiju/browser/TimeoutWatch.java', 'w', encoding='utf-8').write('''package com.wanweiju.browser;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 0.51：连接超时计数。
 * 只用于诊断展示与「稍后再试」按钮的提示，不触发任何自动 reload / 代理切换。
 * 0.38 / 0.42 的教训：自动重试与代发都会把卡 10% 变成死循环。
 */
public final class TimeoutWatch {
    private TimeoutWatch() {}
    private static final AtomicInteger N = new AtomicInteger(0);
    private static volatile long last = 0L;

    public static void note() { N.incrementAndGet(); last = System.currentTimeMillis(); }
    public static int count() { return N.get(); }
    public static long lastAt() { return last; }
    public static void reset() { N.set(0); last = 0L; }

    public static String noteText() {
        int n = N.get();
        return n == 0 ? "本会话没有连接超时"
             : "本会话连接超时 " + n + " 次（网络层，不是 DNS 解析失败）；"
               + "主文档始终 WebView 直连，没有自动代发、没有循环重试。";
    }
}
''')
print('TimeoutWatch 完成')

# ---------- BotGuide：指引改成只填一次用户名 ----------
p = '/data/workspace/app/java/com/wanweiju/browser/BotGuide.java'
t = open(p, encoding='utf-8').read()
t = t.replace('''只填用户名和仓库名，App 自动建 index.html''', '''只填一次用户名（仓库名自动推导），App 自动建 index.html''', 1)
t = t.replace('''             + "⑫ 仓库地址一律明文可复制，不是密码；只有访问令牌才用密码样式。\\n"''',
'''             + "⑫ 仓库地址一律明文可复制，不是密码；只有访问令牌才用密码样式。\\n"
             + "⑬ GitHub 只填一次用户名就够：仓库名按官方规则推导为 用户名.github.io；"
             + "打开 github.com 若显示 ERR_CONNECTION_TIMED_OUT，是跨境链路超时不是 DNS 错，"
             + "底部诊断卡可重试 / 改试 www / 换网络 / 外部浏览器。\\n"''', 1)
t = t.replace('''             + "⑬ 官网 HTML''', '''             + "⑭ 官网 HTML''', 1)
t = t.replace('''             + "⑭ 开发者选项''', '''             + "⑮ 开发者选项''', 1)
open(p, 'w', encoding='utf-8').write(t)
print('BotGuide 0.51 完成')
