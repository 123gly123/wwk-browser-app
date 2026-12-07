# -*- coding: utf-8 -*-
"""
0.46：截图里 GitHub 通知页左侧抽屉菜单整片英文。
真跑定位（JVM）：13 个词里 3 个完全没译（Codespaces / Copilot / MCP registry），
其中 Copilot 只在长句里出现过、没有独立词条；另有 1 个误译
「Top repositories → 顶部仓库」（逐词拼出来的，GitHub 实际指「常用/置顶仓库」）。
另有 6 个已经能翻但截图仍是英文 —— 那是动态抽屉插入后没被补翻，
由 patch46_js.py 的「点击后补翻」解决，本脚本只管词库与译法。
"""
p = '/data/workspace/app/java/com/wanweiju/browser/UiCoverage.java'
t = open(p, encoding='utf-8').read()

anchor = '''    /** 功能词：fullReplace 时不必命中，其余实词必须全部命中 */'''
extra = '''    /* ==================== 0.46：截图导航菜单补齐 + 译法修正 ==================== */
    static {
        /* 抽屉主菜单：精确整句优先于 fullReplace，避免逐词直译 */
        w("All issues", "全部议题"); w("All pull requests", "全部拉取请求");
        w("All repositories", "全部仓库"); w("Top repositories", "常用仓库");
        w("My repositories", "我的仓库"); w("Your repositories", "你的仓库");
        w("Recent repositories", "最近访问的仓库");
        w("Starred repositories", "已加星标的仓库");
        w("MCP registry", "MCP 注册中心");
        w("Codespaces", "云端代码空间"); w("Copilot", "Copilot 助手");
        w("Explore", "探索"); w("Marketplace", "应用市场");
        w("Discussions", "讨论"); w("Projects", "项目");
        w("Feed", "动态"); w("Home", "首页");
        w("Inbox", "收件箱"); w("Saved", "已保存"); w("Starred", "已加星标");

        /* 通知页 / 侧栏常见短句 */
        w("All notifications", "全部通知"); w("Unread", "未读");
        w("Mark all as read", "全部标为已读"); w("Mark as read", "标为已读");
        w("Mark as unread", "标为未读"); w("Done", "完成");
        w("Notifications", "通知"); w("You're all caught up", "已全部处理完毕");
        w("No new notifications", "没有新通知");
        w("Participating", "参与的"); w("All activity", "全部动态");
        w("Mentioned", "被提及"); w("Review requested", "请求审阅");
        w("Security alerts", "安全警报"); w("Dependencies", "依赖项");
        w("Watching", "正在关注"); w("Unwatch", "取消关注");

        /* 抽屉 / 账号区 */
        w("Your profile", "你的个人资料"); w("Your stars", "你的星标");
        w("Your organizations", "你的组织"); w("Your projects", "你的项目");
        w("Your sponsors", "你的赞助"); w("Upgrade", "升级");
        w("Set status", "设置状态"); w("Sign out", "退出登录");
        w("Switch account", "切换账号"); w("Add account", "添加账号");
        w("Appearance", "外观"); w("Settings", "设置");
        w("Help", "帮助"); w("Keyboard shortcuts", "键盘快捷键");
        w("Give feedback", "提供反馈"); w("New repository", "新建仓库");
        w("New gist", "新建 Gist"); w("New organization", "新建组织");
        w("Import repository", "导入仓库");
        w("Create a repository", "创建仓库");
        w("Search or jump to...", "搜索或跳转到…");
        w("Type / to search", "输入 / 进行搜索");
    }

'''
assert anchor in t, 'cov anchor'
t = t.replace(anchor, extra + anchor, 1)
open(p, 'w', encoding='utf-8').write(t)
print('UiCoverage 0.46 补齐完成')
