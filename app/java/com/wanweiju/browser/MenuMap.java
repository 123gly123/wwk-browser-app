
package com.wanweiju.browser;

/**
 * 0.59：菜单「标签 ↔ 动作」的单一映射表。
 *
 * 之前菜单有两处各自维护的顺序：AlertDialog 的 items 数组，和 onClick 里手写的
 * switch(which) case 数字。0.48 往数组里插了「外观」「GitHub 小白助手」两项，
 * case 没跟着挪，结果 37 / 38 / 39 整体错位一格 —— 点「⚙ 开发者选项」(index 39)
 * 实际串到了当时第 38 项的助手面板（0.120 已下线，改为 HTML 小白教程），
 * 用户看到的就是「点开发者模式，弹出来一个教程给作者官网 HTML 代码」。
 *
 * 现在这张表是唯一事实来源：
 *   · MainActivity 的 items 数组顺序必须与 ROWS[i][0] 一致
 *   · acts[] 里第 i 个 Runnable 调用的方法名必须等于 ROWS[i][1]
 *   · menuDialog 运行时做 items.length / acts.length / size() 三方自检
 *   · Test67 逐条比对源码里的标签与方法名，错位一格立刻报失败
 *
 * 纯 Java，无 SDK 依赖，JVM 可真跑。
 */
public final class MenuMap {
    private MenuMap() {}

    /** { 标签关键字, 动作方法名 }；顺序即菜单顺序 */
    public static final String[][] ROWS = {
        { "首页",                       "showHome" },
        { "新标签",                     "newTab" },
        { "书签",                       "menuBookmarks" },
        { "历史",                       "menuHistory" },
        { "阅读正文",                   "openArticle" },
        { "当前页入库",                 "addCurrent" },
        { "下载当前地址",               "downloadCurrentAddress" },
        { "扩充索引 / 添加网址",        "indexDialog" },
        { "下载文件",                   "menuFileList" },
        { "打开文件",                   "menuFilePicker" },
        { "翻译",                       "menuTranslate" },
        { "词典",                       "menuDict" },
        { "设置",                       "settingsDialog" },
        { "关于",                       "aboutDialog" },
        { "更新日志（每版改了什么 + 时间）", "changelogDialog" },
        { "保存视频",                   "menuSaveVideo" },
        { "保存音乐",                   "menuSaveAudio" },
        { "保存图片",                   "menuSaveImage" },
        { "保存媒体（全部）",            "saveAllMediaDialog" },
        { "请求耗时（分段）",            "timingDialog" },
        { "外部浏览器打开当前页",        "openExternal" },
        { "打开 Windy",                 "menuWindy" },
        { "显示 / 隐藏底栏",            "menuBottomBar" },
        { "网页翻译 开 / 关",           "toggleWebTranslate" },
        { "翻译设置（词库 / 模式 / 服务）", "translateSettingsDialog" },
        { "显示原文（撤销网页翻译）",    "restoreOriginal" },
        { "网络状态 / 晚高峰优化",      "networkDialog" },
        { "应用直达",                   "appHubDialog" },
        { "渲染状态 / 夸克入口",        "renderDialog" },
        { "右上角英文提示 开 / 关",     "toggleTranslateHint" },
        { "GitHub 轻加载状态",          "githubDialog" },
        { "（语言随系统）",             "menuForeign" },
        { "国外搜索引擎",               "foreignSearchDialog" },
        { "翻译网页（英↔中 · 手动 · 无弹窗）", "translatePageDialog" },
        { "翻译引擎池（全网内置 / 重测）", "openTranslateDialog" },
        { "关闭持续翻译（还原所有原文）", "closeContinuousTranslate" },
        { "当前网页规则",               "perSiteRulesDialog" },
        { "外观（浅色 / 深色 / 跟随系统）", "themeDialog" },
        { "📖 HTML 小白教程",           "htmlTutorial" },
        { "⚙ 开发者选项",              "menuDevTools" },
        { "🎬 嗅探本页媒体",            "mediaSniffDialog" },
        { "🎵 音乐仓库",                "menuMusic" },
        { "📦 HTML 仓库",               "menuHtmlRepo" }
    };

    public static int size() { return ROWS.length; }
    public static String key(int i) { return ROWS[i][0]; }
    public static String action(int i) { return ROWS[i][1]; }

    /** 按关键字找索引；找不到返回 -1 */
    public static int indexOf(String kw) {
        if (kw == null) return -1;
        for (int i = 0; i < ROWS.length; i++)
            if (ROWS[i][0].contains(kw)) return i;
        return -1;
    }

    /** 表里三项关键映射，供 UI 提示与单测共用，不再手写第二份 */
    public static int THEME = 37, HTML_TUTORIAL = 38, DEV_TOOLS = 39;

    public static String note() {
        return "菜单 " + size() + " 项，标签与动作绑定在同一张表；"
             + "第 " + DEV_TOOLS + " 项「⚙ 开发者选项」→ menuDevTools → devToolsDialog，"
             + "不再串到教程面板；0.120 起第 38 项由「GitHub 小白助手」改为「📖 HTML 小白教程」。";
    }

    /** 自检：每行两列且方法名合法标识符，供 JVM 真跑 */
    public static boolean consistent() {
        if (ROWS.length == 0) return false;
        for (String[] r : ROWS) {
            if (r.length != 2 || r[0].length() == 0 || r[1].length() == 0) return false;
            if (!r[1].matches("[A-Za-z_][A-Za-z0-9_]*")) return false;
        }
        return true;
    }

    public static String[] keys() {
        String[] s = new String[ROWS.length];
        for (int i = 0; i < ROWS.length; i++) s[i] = ROWS[i][0];
        return s;
    }
    public static String[] actions() {
        String[] s = new String[ROWS.length];
        for (int i = 0; i < ROWS.length; i++) s[i] = ROWS[i][1];
        return s;
    }
}

