# -*- coding: utf-8 -*-
# ① UiCoverage 追加 GitHub Pages / GitHub Docs 词条（依据用户给的 pages.github.com 目录）
p = '/data/workspace/app/java/com/wanweiju/browser/UiCoverage.java'
t = open(p, encoding='utf-8').read()
block = '''
    /* ==================== 0.50：GitHub Pages / Docs 文档页 ====================
       依据 pages.github.com 文档目录与 GitHub 官方文档页；
       人工校对的整句，天然过质量闸门，长句精确命中即可翻，不逐词拼接。 */
    static {
        w("GitHub Pages", "GitHub Pages");
        w("What is GitHub Pages?", "什么是 GitHub Pages？");
        w("Create a GitHub Pages site", "创建 GitHub Pages 站点");
        w("Set up a GitHub Pages site", "设置 GitHub Pages 站点");
        w("Learn about GitHub Pages", "了解 GitHub Pages");
        w("GitHub Pages limits", "GitHub Pages 限制");
        w("Using custom workflows", "使用自定义工作流");
        w("Configuring a publishing source", "配置发布源");
        w("Deleting a GitHub Pages site", "删除 GitHub Pages 站点");
        w("Unpublishing a Pages site", "取消发布 Pages 站点");
        w("Unpublish site", "取消发布站点");
        w("Creating a custom 404 page", "创建自定义 404 页面");
        w("Securing your site with HTTPS", "使用 HTTPS 保护站点");
        w("Using submodules with Pages", "将子模块与 Pages 一起使用");
        w("Troubleshooting 404 errors", "排查 404 错误");
        w("GitHub Pages and Jekyll", "GitHub Pages 和 Jekyll");
        w("Using Jekyll to create a site", "使用 Jekyll 创建站点");
        w("Testing your Jekyll site locally", "本地测试 Jekyll 站点");
        w("Adding content to your Pages site", "向 Pages 站点添加内容");
        w("Setting a Markdown processor", "设置 Markdown 处理器");
        w("Adding a theme to your Pages site", "为 Pages 站点添加主题");
        w("Jekyll build errors", "Jekyll 构建错误");
        w("Troubleshooting Jekyll errors", "排查 Jekyll 错误");
        w("About custom domains and GitHub Pages", "关于自定义域与 GitHub Pages");
        w("Managing a custom domain", "管理自定义域");
        w("Verifying your custom domain", "验证自定义域");
        w("Troubleshooting custom domains", "自定义域故障排查");
        w("GitHub Pages documentation", "GitHub Pages 文档");
        w("Quickstart", "快速入门");
        w("Articles", "文章");
        w("Category: All categories", "类别：所有类别");
        w("Skip to content", "跳到正文");
        w("Skip to main content", "跳到主要内容");
        w("Collapse sidebar", "折叠边栏");
        w("Expand sidebar", "展开侧边栏");
        w("Search or ask Copilot", "搜索或询问 Copilot");
        w("Back to top", "返回页首");
        w("Help and support", "帮助和支持");
        w("Was this doc helpful?", "此文档是否有帮助？");
        w("Still need help?", "仍需帮助？");
        w("Ask the GitHub community", "询问 GitHub 社区");
        w("Contact support", "联系支持人员");
        w("Expert services", "专家服务");
        w("Terms", "条款");
        w("Privacy", "隐私");
        w("Status", "状态");
        w("Pricing", "定价");
        w("Showing 1-9 of 24", "显示 24 项中的 1-9 项");
        w("Some content on this page may be machine translated or AI translated.",
                "此页面部分内容可能是机器翻译或 AI 翻译的内容。");
        w("GitHub Pages turns any GitHub repository into a live website - no separate hosting needed.",
                "GitHub Pages 将任何 GitHub 仓库转换为实时网站，无需单独托管。");
        w("Build and deployment", "构建与部署");
        w("Deploy from a branch", "从分支部署");
        w("Publishing source", "发布源");
        w("Custom domain", "自定义域");
        w("Enforce HTTPS", "强制使用 HTTPS");
        w("Your site is live at", "你的站点已上线于");
        w("Create a repository", "创建仓库");
        w("Create an index file", "创建 index.html 文件");
        w("Commit the file", "提交文件");
        w("Repository Settings", "仓库设置");
        w("Choose a theme", "选择主题");
        w("Start from scratch", "从零开始");
        w("Use a theme", "使用主题");
        w("This is not the web page you are looking for.", "这不是你要找的网页。");
    }
'''
idx = t.rfind('\n}')
t = t[:idx] + block + t[idx:]
open(p, 'w', encoding='utf-8').write(t)
print('UiCoverage Pages 词条追加完成')

# ② GitHub.mustTranslate：Pages / Docs 文档站自动翻译（无需先点「翻译网页」）
p2 = '/data/workspace/app/java/com/wanweiju/browser/GitHub.java'
g = open(p2, encoding='utf-8').read()
anchor = '''    /** 主站（不是静态资源域）才需要翻译提示 / 轻加载统计 */'''
add = '''    /**
     * 0.50：GitHub Pages / GitHub Docs 文档站**必须整页翻译**，
     * 不用等用户先点「翻译网页」。其它站点保持手动翻译的既有口径。
     */
    public static boolean mustTranslate(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        return u.contains("pages.github.com") || u.contains("docs.github.com");
    }

'''
assert anchor in g, 'github anchor'
g = g.replace(anchor, add + anchor, 1)
open(p2, 'w', encoding='utf-8').write(g)
print('GitHub.mustTranslate 完成')
