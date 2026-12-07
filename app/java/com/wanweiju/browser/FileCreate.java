
package com.wanweiju.browser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.util.Locale;

/**
 * 0.121：新建文件 —— 名字、后缀分开填，拼出来的文件名后缀一定在。
 *
 * 纯 Java，不碰 Android，JVM 可真跑。落盘位置由调用方给（公共 Download 或 App 私有目录），
 * 写失败由调用方回退，这个类只负责「名字怎么拼、初始内容给什么、重名怎么办」。
 */
public final class FileCreate {
    private FileCreate() {}

    /** {显示文字, 后缀}；第一个是默认。用户也能在输入框里写自定义后缀。 */
    public static final String[][] EXTS = {
        { "纯文本 .txt",       "txt"  },
        { "网页 .html",        "html" },
        { "Markdown .md",      "md"   },
        { "JSON .json",        "json" },
        { "CSS .css",          "css"  },
        { "JavaScript .js",    "js"   },
        { "XML .xml",          "xml"  },
        { "CSV .csv",          "csv"  },
        { "日志 .log",         "log"  },
        { "自定义",            ""     },
    };

    /** 文件名非法字符（Windows / Android 都通用的那批），空格允许但首尾去掉。 */
    public static String cleanName(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
    }

    /** 后缀规范化：去掉前面的点、空白、非法字符；空后缀返回 ""。 */
    public static String cleanExt(String s) {
        if (s == null) return "";
        String e = s.trim();
        while (e.startsWith(".")) e = e.substring(1);
        e = e.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.US);
        return e.length() > 12 ? e.substring(0, 12) : e;
    }

    /**
     * 名字 + 后缀 → 最终文件名。
     * 关键：名字里已经带了同一个后缀时不再重复拼（用户写「笔记.txt」再选 .txt，
     * 不会变成「笔记.txt.txt」）；带的是别的后缀则保留原样不再追加。
     */
    public static String buildFileName(String name, String ext) {
        String n = cleanName(name);
        if (n.length() == 0) n = "新建文件";
        String e = cleanExt(ext);
        int dot = n.lastIndexOf('.');
        if (dot > 0 && dot < n.length() - 1) {
            String has = cleanExt(n.substring(dot + 1));
            if (has.length() > 0) return n;              // 名字里已带后缀，直接用
            n = n.substring(0, dot);                     // 结尾是个孤立点，去掉
        } else if (dot == n.length() - 1) {
            n = n.substring(0, dot);
        }
        return e.length() == 0 ? n : n + "." + e;
    }

    /** 按后缀给一份能直接编辑的初始内容；不编造，HTML 那份就是教程里的最小骨架。 */
    public static String initialContent(String ext) {
        String e = cleanExt(ext);
        if ("html".equals(e) || "htm".equals(e))
            // 0.128：骨架自带一个真能点的按钮，且 <script> 放 body 末尾。
            // 新手最常见的「按钮点了跟没点一样」是把绑定写在 <head> 里：
            // 那时 body 还没解析，getElementById 拿到 null，整段脚本抛错、后面全断。
            return "<!doctype html>\n<html>\n<head>\n  <meta charset=\"utf-8\">\n"
                 + "  <meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n"
                 + "  <title>作者的网页</title>\n</head>\n<body>\n"
                 + "  <h1>作者好，网页！</h1>\n  <p id=\"out\">在这里写内容。</p>\n"
                 + "  <button id=\"btn\">点作者（示例）</button>\n"
                 + "  <!-- 脚本放 body 末尾：按钮先解析出来再绑定，别放 <head> -->\n"
                 + "  <script>\n"
                 + "    document.getElementById('btn').onclick = function () {\n"
                 + "      document.getElementById('out').textContent = '按钮生效了 ✅';\n"
                 + "    };\n  </script>\n</body>\n</html>\n";
        if ("json".equals(e)) return "{\n  \"key\": \"value\"\n}\n";
        if ("md".equals(e))   return "# 标题\n\n在这里写正文。\n";
        if ("css".equals(e))  return "/* 在这里写样式 */\n";
        if ("xml".equals(e))  return "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<root>\n</root>\n";
        if ("csv".equals(e))  return "列1,列2\n值1,值2\n";
        if ("js".equals(e))   return "// 在这里写脚本\n";
        return "";
    }

    /** 重名不覆盖：笔记.txt → 笔记-2.txt → 笔记-3.txt … */
    public static File unique(File dir, String fileName) {
        File f = new File(dir, fileName);
        if (!f.exists()) return f;
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        String ext = dot > 0 ? fileName.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            File c = new File(dir, base + "-" + i + ext);
            if (!c.exists()) return c;
        }
        return new File(dir, base + "-" + System.currentTimeMillis() + ext);
    }

    /** 真正写盘，UTF-8；返回落盘的文件。目录不存在就建，失败抛异常由调用方回退。 */
    public static File write(File dir, String name, String ext, String content) throws Exception {
        if (dir == null) throw new Exception("没有可写的目录");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("建不了目录：" + dir.getAbsolutePath());
        File f = unique(dir, buildFileName(name, ext));
        Writer w = new OutputStreamWriter(new FileOutputStream(f),
                Charset.forName("UTF-8"));
        try { w.write(content == null ? "" : content); }
        finally { try { w.close(); } catch (Throwable ignore) {} }
        return f;
    }

    /** 兜底路径：公共目录写不了就退到 App 私有 files/新建文件/。 */
    public static File fallbackDir(File appFiles) {
        File d = new File(appFiles, "新建文件");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static String note() {
        return "0.121：新建文件 —— 名字与后缀分开填，拼出来文件名一定带后缀；"
             + "名字里已带后缀不重复拼，重名自动加 -2 / -3 不覆盖旧文件；"
             + "按后缀给可直接编辑的初始骨架（0.128 HTML 骨架自带可点按钮 + body 末尾脚本）；"
             + "创建完直接打开并进入编辑，菜单「打开文件」也能再选中它编辑。";
    }
}

