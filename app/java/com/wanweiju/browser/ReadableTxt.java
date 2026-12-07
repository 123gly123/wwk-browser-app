
package com.wanweiju.browser;

import java.util.*;

/**
 * 0.113 安卓版优化：把文件 / ZIP 转成「带目录的可读 TXT」。
 * ZIP 自动展开成目录树、中文名原样保留、文本类给预览、二进制如实写明「没有解码器」。
 * 不假装能读图片、视频、dex、压缩流。纯 JVM 可测。
 */
public final class ReadableTxt {
    private ReadableTxt() {}
    public static final class Entry {
        public final String name;      // 已按 UTF-8 / GB18030 解出的名字，中文正常
        public final long size;
        public final int method;       // 0 = STORED
        public final String encoding;
        public final String text;      // 空串 = 二进制 / 没解码器
        public Entry(String n, long s, int m, String enc, String t) {
            name = n; size = s; method = m; encoding = enc; text = t;
        }
    }
    public static String build(String archive, List<Entry> es) {
        StringBuilder out = new StringBuilder();
        out.append("# 可读目录 · ").append(archive).append('\n');
        out.append("# 0.113：ZIP 自动展开，中文名按 UTF-8 / GB18030 原样保留；不假装能读二进制\n");
        out.append("# 共 ").append(es.size()).append(" 条 · 按包内原始顺序\n\n");
        out.append("目录结构\n");
        Set<String> seen = new HashSet<String>();
        for (Entry e : es) {
            String[] parts = e.name.replace('\\', '/').split("/");
            StringBuilder path = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) path.append('/');
                path.append(parts[i]);
                String p = path.toString();
                if (!seen.add(p)) continue;
                for (int j = 0; j < i; j++) out.append("  ");
                out.append("├─ ").append(parts[i]);
                if (i == parts.length - 1) out.append("  ").append(e.size).append(" B");
                else out.append('/');
                out.append('\n');
            }
        }
        out.append("\n逐条内容\n");
        for (int i = 0; i < es.size(); i++) {
            Entry e = es.get(i);
            out.append("── ").append(String.format(Locale.ROOT, "%03d", i + 1))
               .append("  ").append(e.name).append("  ").append(e.size).append(" B  ")
               .append(e.method == 0 ? "STORED" : "DEFLATED");
            if (e.encoding != null && !e.encoding.equals("utf-8"))
                out.append(" · ").append(e.encoding);
            out.append('\n');
            if (e.text != null && e.text.length() > 0) {
                String p = e.text.length() > 800 ? e.text.substring(0, 800) + "\n…（仅预览前 800 字）" : e.text;
                out.append(p).append('\n');
            } else {
                out.append("（二进制 / 压缩条目：App 内没有解码器，只列不解压，不拿假内容冒充）\n");
            }
        }
        return out.toString();
    }
    public static String note() { return "带目录树 · ZIP 自动展开 · 中文名正常 · 文本预览 · 二进制如实标注"; }
}

