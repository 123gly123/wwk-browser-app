
package com.wanweiju.browser;

/**
 * 0.120：HTML 小白教程（离线内置，替换下线的 GitHub 小白助手）。
 *
 * 纯数据类，不碰 Android，JVM 可真跑。面向完全没写过网页的人：
 * 从「HTML 是什么」讲到「怎么在本浏览器里预览自己写的第一页」，
 * 每章配一段能直接复制的示例代码，最后给一个可对照的小练习。
 *
 * 如实：这里只教静态 HTML + 一点点内联样式，不教框架、不教后端、
 * 不联网取任何资料；示例都是能直接存成 .html 打开的最小片段。
 */
public final class HtmlTutorial {
    private HtmlTutorial() {}

    /** {章节标题, 正文}；正文里的换行原样显示。 */
    public static final String[][] CHAPTERS = {
        { "1 · HTML 是什么",
          "HTML 全称「超文本标记语言」，它不是编程语言，而是给网页内容贴标签的一张说明书。\n\n"
          + "你写的是纯文本，浏览器读到标签后，把它显示成标题、段落、图片、链接。\n"
          + "比如 <h1> 表示「这是一级标题」，<p> 表示「这是一段话」。\n\n"
          + "一个 HTML 文件就是普通的文本文件，只是后缀改成 .html，用浏览器打开就能看到效果。\n"
          + "不需要安装任何软件、不需要联网、不需要账号。" },

        { "2 · 第一个网页：最小骨架",
          "每个网页都长这个样子，先照抄一遍，存成 hello.html，用浏览器打开就能看到一句话。\n\n"
          + "<!doctype html>  ：告诉浏览器「按现代标准来解析」\n"
          + "<html>           ：整页的根\n"
          + "<head>           ：给浏览器看的设置（标题、编码），不显示在页面上\n"
          + "<body>           ：真正显示在屏幕上的内容\n\n"
          + "注意 <meta charset=\"utf-8\"> 这一行，有它中文才不会变乱码。" },

        { "3 · 标签怎么写",
          "大多数标签成对出现：\n"
          + "    <标签名>内容</标签名>\n"
          + "前面是「开始标签」，后面带斜杠的是「结束标签」，别漏掉斜杠。\n\n"
          + "少数标签没有内容，叫「空标签」，写成一个就够了，例如 <br>（换行）、<img>（图片）、<hr>（分割线）。\n\n"
          + "开始标签里可以加属性，格式是 属性名=\"值\"：\n"
          + "    <a href=\"https://example.com\">点我去例子</a>\n"
          + "href 就是「点了这个链接去哪儿」，等号后面的值要用引号包起来。\n\n"
          + "标签可以套娃，但要按顺序关：<p><strong>加粗</strong></p> 对，"
          + "<p><strong>加粗</p></strong> 错。" },

        { "4 · 常用标签速查",
          "标题：<h1> 到 <h6>，数字越大字越小\n"
          + "段落：<p>一段话</p>\n"
          + "链接：<a href=\"网址\">文字</a>，加 target=\"_blank\" 会在新标签打开\n"
          + "图片：<img src=\"图片地址\" alt=\"图片说明\" width=\"300\">\n"
          + "换行：<br>    分割线：<hr>\n"
          + "加粗：<strong>重要</strong>    斜体：<em>强调</em>\n"
          + "无序列表：<ul><li>第一项</li><li>第二项</li></ul>\n"
          + "有序列表：<ol><li>第一步</li><li>第二步</li></ol>\n"
          + "表格：<table><tr><th>表头</th></tr><tr><td>单元格</td></tr></table>\n"
          + "按钮：<button>点我</button>    输入框：<input type=\"text\">\n"
          + "分区：<div>一大块</div>    行内小块：<span>几个字</span>\n\n"
          + "看不懂没关系，用到哪一个回来查哪一个就行。" },

        { "5 · 让页面好看一点",
          "给标签加 style 属性，就能改颜色、字号、间距，这叫「内联样式」：\n\n"
          + "    <p style=\"color:#d33; font-size:20px\">这行是红色、大一点</p>\n\n"
          + "常用写法：\n"
          + "    color: 文字颜色        background: 背景色\n"
          + "    font-size: 字号         text-align: center 居中\n"
          + "    padding: 内边距         margin: 外边距\n"
          + "    border: 1px solid #ccc 边框\n\n"
          + "颜色可以写英文（red、skyblue），也可以写 #RRGGBB 六位十六进制。\n"
          + "样式写多了会乱，正式项目会把它们集中放进 <style> 标签或单独的 .css 文件，"
          + "这就是 CSS，本教程只带你入门到这一步。" },

        { "6 · 中文乱码 & 图片不显示",
          "中文变「锟斤拷」：99% 是忘了在 <head> 里写 <meta charset=\"utf-8\">，"
          + "并且保存文件时要选 UTF-8 编码。\n\n"
          + "图片不显示：src 要写对路径。图片和 html 放同一个文件夹时，写文件名就够了：\n"
          + "    <img src=\"cat.png\" alt=\"一只猫\">\n"
          + "放在子文件夹就写 <img src=\"images/cat.png\">。\n"
          + "也可以直接写完整网址：<img src=\"https://example.com/cat.png\">。\n\n"
          + "alt 属性一定要写：图片加载失败时会显示这段文字，读屏软件也靠它。" },

        { "7 · 怎么预览自己写的网页",
          "① 用手机上的文本编辑器把代码存成 .html 文件（注意后缀不是 .txt）。\n"
          + "② 在本浏览器菜单点「📦 HTML 仓库」→ 导入这个 .html，可以直接运行看效果。\n"
          + "③ 也可以在地址栏输入文件路径打开，或者菜单「打开文件」选中它。\n"
          + "④ 改完保存，回到浏览器刷新一下就能看到新结果。\n\n"
          + "写错标签不会「报错崩溃」，浏览器会尽量猜着显示 —— 所以页面不对劲时，"
          + "先回去检查有没有漏掉结束标签、引号是不是成对的。" },

        { "8 · 新手最容易踩的 6 个坑",
          "① 忘了写 </p>、</div> 这类结束标签，后面的排版全乱。\n"
          + "② 属性值没加引号，或者中文引号「」混进代码里。\n"
          + "③ 文件名带空格 / 中文 / 特殊符号，手机上容易找不到。\n"
          + "④ 忘了 <meta charset=\"utf-8\">，中文乱码。\n"
          + "⑤ 把 <head> 里的内容当成会显示的东西，实际只有 <body> 里才看得见。\n"
          + "⑥ 复制代码时把行号、箭头、多余空格一起复制进去了。\n\n"
          + "遇到怪现象：先简化到最小骨架，再一行一行加回去，很快能定位是哪一行出的问题。" },

        { "9 · 小练习：做一张自我介绍页",
          "试着写一页包含：一级标题（你的名字）、一段自我介绍、一个你常去的网站链接、"
          + "一个用 <ul> 写的爱好列表、一条 <hr> 分割线。\n\n"
          + "写完存成 me.html，用「📦 HTML 仓库」导入运行。\n"
          + "卡住了再点开下面这份参考答案对照，别一开始就抄。" },
    };

    /** 与章节一一对应的可复制代码；没有代码的章节为空串。 */
    public static final String[] SNIPPETS = {
        "",
        "<!doctype html>\n<html>\n<head>\n  <meta charset=\"utf-8\">\n"
          + "  <title>我的第一个网页</title>\n</head>\n<body>\n"
          + "  <h1>你好，网页！</h1>\n  <p>这是我写的第一行 HTML。</p>\n"
          + "</body>\n</html>",
        "<a href=\"https://example.com\" target=\"_blank\">点我去例子</a>\n"
          + "<p><strong>加粗</strong> 和 <em>斜体</em> 可以套在段落里</p>",
        "<h2>我的爱好</h2>\n<ul>\n  <li>看书</li>\n  <li>拍照</li>\n</ul>\n"
          + "<img src=\"cat.png\" alt=\"一只猫\" width=\"300\">\n<hr>",
        "<p style=\"color:#d33; font-size:20px; text-align:center\">\n"
          + "  红色、居中、大一点\n</p>",
        "<meta charset=\"utf-8\">\n<img src=\"images/cat.png\" alt=\"一只猫\">",
        "",
        "",
        "<!doctype html>\n<html>\n<head>\n  <meta charset=\"utf-8\">\n"
          + "  <title>自我介绍</title>\n</head>\n<body>\n"
          + "  <h1>小明</h1>\n  <p>你好，我刚开始学做网页。</p>\n"
          + "  <p>常去：<a href=\"https://example.com\">例子网站</a></p>\n"
          + "  <h2>爱好</h2>\n  <ul><li>看书</li><li>跑步</li></ul>\n"
          + "  <hr>\n  <p style=\"color:#888\">2026 · 第一页</p>\n"
          + "</body>\n</html>",
    };

    /** 整份教程的纯文本，供「复制全部」与 JVM 自检。 */
    public static String fullText() {
        StringBuilder b = new StringBuilder("HTML 小白教程 · 万维局浏览器内置\n\n");
        for (int i = 0; i < CHAPTERS.length; i++) {
            b.append(CHAPTERS[i][0]).append('\n').append(CHAPTERS[i][1]).append('\n');
            if (SNIPPETS[i].length() > 0) b.append("\n【示例代码】\n").append(SNIPPETS[i]).append('\n');
            b.append('\n');
        }
        return b.toString();
    }

    public static String exampleOf(int chapter) {
        return chapter >= 0 && chapter < SNIPPETS.length ? SNIPPETS[chapter] : "";
    }

    public static String note() {
        return "0.120：内置离线 HTML 小白教程，共 " + CHAPTERS.length + " 章，"
             + "从最小骨架、标签、常用标签、内联样式、中文编码、本机预览、常见坑到小练习，"
             + "每章配可直接复制的示例代码。纯静态内容，不联网、不执行脚本、不教框架。";
    }
}

