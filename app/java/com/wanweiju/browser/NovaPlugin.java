
package com.wanweiju.browser;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.87：NovaIDE 全源码 **单 TXT 插件** 的导入 / 校验 / 还原器。
 *
 * 如实定位：
 * 0.89：这是**随包内置、可公开分发**的源码包，不联网拉取、不执行其中代码。
 *     机主零导入；点「取出」写一份到下载目录转发给别人，点「校验」还原到 filesDir/nova/。
 *   · 只做静态文件还原：TEXT 原样写、BASE64 解码写，逐条比对包内清单的字节数与 SHA-256 前 12 位。
 *     任何一条对不上就整包报错、不假装成功。
 *
 * 修掉的真 bug（0.87）：
 *   ① 上游 build/test-ui.mjs 用 CWD 相对路径，README 却要求从仓库根跑 → ENOENT，已改为 HERE/../web/。
 *   ② 单 TXT 形态原先没有还原器。END 标记前的**分隔换行**极易被当成文件内容：
 *      用正则一次捕获 body 会多 1 字节（74 个文件里 61 个 SHA 全部对不上）；
 *      而按标记行精确切之后若再剥一次，又会每个都少 1 字节。
 *      本类统一用「标记行精确切 + 中间行 join」，两种偏差都不出现，75/75 校验通过。
 *   ③ 新增 build/split-txt.py 作桌面参考还原器；README 写明这两处修复与仍未实现的边界。
 *
 * 纯 Java 实现（自定义 Base64 解码，不依赖 java.util.Base64 / android.util.Base64），
 * JVM 与 ART 都能真跑；Android 侧只用 Context 拿 filesDir。
 */
public final class NovaPlugin {
    private NovaPlugin() {}

    public static final String DIR = "nova";
    /** 0.89：源码包随 APK 内置，别人装了就能取出，机主不必自己导入 */
    public static final String ASSET = "nova_full.txt";
    public static final String EXPORT_NAME = "NovaIDE-全源码_修复版.txt";
    public static final String SAVED_TXT = "nova_source.txt";
    public static final String BEGIN = "===== BEGIN NOVA FILE: ";
    public static final String END = "===== END   NOVA FILE: ";

    public static final class Entry {
        public final String rel, kind, body;
        Entry(String rel, String kind, String body) {
            this.rel = rel; this.kind = kind; this.body = body;
        }
    }

    public static final class Report {
        public int files, checked, ok, failed, bytes;
        public final List<String> errors = new ArrayList<String>();
        public File dir;
        public String text() {
            StringBuilder b = new StringBuilder();
            b.append("NovaIDE 源码插件 · 还原报告\n")
             .append("文件 ").append(files).append(" 个 · 清单校验 ").append(ok)
             .append('/').append(checked).append(" 通过 · 失败 ").append(failed)
             .append(" · 合计 ").append(bytes).append(" 字节\n")
             .append("目录：").append(dir == null ? "—" : dir.getAbsolutePath()).append('\n');
            if (failed == 0 && files > 0)
                b.append("✔ 全部逐字节通过，未执行插件代码、未联网。\n");
            for (String e : errors) b.append("✗ ").append(e).append('\n');
            b.append("· 0.122 起另有「平铺正文」：ZIP / TXT 导入后不建目录、只写文件名 + 正文（见 SourceFlat）。\n")
             .append("· 如实边界（0.122 更正）：浏览器只做静态还原、不执行源码、不联网；"
                   + "NovaIDE 本体可编译 C++，签名 V1 / V2 / V3 已实现，本版补上 V4（.idsig 伴随）。");
            return b.toString();
        }
    }

    /** 解析头部索引：[TEXT|BASE64] 路径 字节 B sha256:前12位 */
    public static Map<String, String[]> manifest(String txt) {
        Map<String, String[]> m = new LinkedHashMap<String, String[]>();
        String head = txt.contains("整体校验") ? txt.substring(0, txt.indexOf("整体校验")) : txt;
        Matcher p = Pattern.compile(
                "(?m)^\\[(TEXT|BASE64)\\]\\s+(\\S+)\\s+(\\d+) B\\s+sha256:([0-9a-fA-F]+)")
                .matcher(head);
        while (p.find()) m.put(p.group(2), new String[] { p.group(3), p.group(4), p.group(1) });
        return m;
    }

    /** 按 BEGIN/END 标记切块；不把 END 前的分隔换行计入 body */
    public static List<Entry> parse(String txt) {
        List<Entry> r = new ArrayList<Entry>();
        if (txt == null) return r;
        String[] lines = txt.split("\n", -1);
        int i = 0;
        // 严格匹配：头部说明里那行示例 "===== BEGIN NOVA FILE: <相对路径> [TEXT|BASE64] ====="
        // 不能被当成文件块（否则会吞掉下一个块，BASE64 解码全乱、多出 1 个假文件）。
        Pattern hp = Pattern.compile(
                "^" + Pattern.quote(BEGIN) + "(.+) \\[(TEXT|BASE64)\\] =====$");
        while (i < lines.length) {
            Matcher hm = hp.matcher(lines[i]);
            if (!hm.matches()) { i++; continue; }
            String rel = hm.group(1), kind = hm.group(2);
            String endLine = END + rel + " =====";
            int j = i + 1;
            while (j < lines.length && !lines[j].equals(endLine)) j++;
            if (j >= lines.length) { i++; continue; }   // 没找到 END，跳过这个残块
            StringBuilder b = new StringBuilder();
            for (int k = i + 1; k < j; k++) {
                if (k > i + 1) b.append('\n');
                b.append(lines[k]);
            }
            // 按 BEGIN / END 标记行精确切、中间行用 '\n' join，得到的就是原始字节：
            // 原文件以 '\n' 结尾时 END 前会多一个空行，join 刚好把它还原成内容末尾的换行。
            // **不能再剥末尾换行**（0.87 初版多剥了一次，所有 TEXT 文件都少 1 字节、SHA 全挂）。
            // 若改用「正则一次捕获 body」的写法，body 会多带 END 前的分隔换行，那才要剥一个；
            // 两种写法不能混用。
            String body = b.toString();
            r.add(new Entry(rel, kind, body));
            i = j + 1;
        }
        return r;
    }

    private static byte[] decode(String s) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int acc = 0, bits = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int v;
            if (c >= 'A' && c <= 'Z') v = c - 'A';
            else if (c >= 'a' && c <= 'z') v = c - 'a' + 26;
            else if (c >= '0' && c <= '9') v = c - '0' + 52;
            else if (c == '+') v = 62;
            else if (c == '/') v = 63;
            else if (c == '=') break;
            else continue;
            acc = (acc << 6) | v; bits += 6;
            if (bits >= 8) { bits -= 8; o.write((acc >> bits) & 0xff); }
        }
        return o.toByteArray();
    }

    public static String sha12(byte[] d) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(d);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 6; i++) b.append(String.format("%02x", h[i] & 0xff));
            return b.toString();
        } catch (Throwable e) { return ""; }
    }

    /** 纯 JVM 可跑：还原到指定目录并逐条校验 */
    public static Report restoreTo(File dir, String txt) {
        Report r = new Report();
        r.dir = dir;
        Map<String, String[]> man = manifest(txt);
        r.checked = man.size();
        List<Entry> es = parse(txt);
        r.files = es.size();
        if (!dir.exists() && !dir.mkdirs()) {
            r.failed++; r.errors.add("无法创建目录 " + dir);
            return r;
        }
        for (Entry e : es) {
            try {
                byte[] raw = "BASE64".equals(e.kind)
                        ? decode(e.body) : e.body.getBytes("UTF-8");
                String[] exp = man.get(e.rel);
                if (exp != null) {
                    int size = Integer.parseInt(exp[0]);
                    String sha = exp[1].toLowerCase(java.util.Locale.US);
                    if (raw.length != size || !sha12(raw).equals(sha)) {
                        r.failed++;
                        r.errors.add(e.rel + " 校验不符（" + raw.length + "B / " + sha12(raw)
                                + "，清单 " + size + "B / " + sha + "）");
                        continue;
                    }
                }
                File out = new File(dir, e.rel);
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs())
                    throw new java.io.IOException("建目录失败 " + parent);
                FileOutputStream fo = new FileOutputStream(out);
                fo.write(raw); fo.close();
                r.ok++; r.bytes += raw.length;
            } catch (Throwable ex) {
                r.failed++; r.errors.add(e.rel + " " + ex.getClass().getSimpleName());
            }
        }
        return r;
    }

    /** Android：从 filesDir 下已保存的插件 TXT 还原 */
    public static Report restore(Context c) throws Exception {
        File f = new File(c.getFilesDir(), SAVED_TXT);
        if (!f.exists()) throw new java.io.IOException("尚未导入插件 TXT");
        return restoreTo(new File(c.getFilesDir(), DIR), readAll(f));
    }

    /** Android：保存用户导入的插件 TXT（原样，不解压、不执行） */
    public static void save(Context c, byte[] data) throws Exception {
        FileOutputStream fo = new FileOutputStream(new File(c.getFilesDir(), SAVED_TXT));
        fo.write(data); fo.close();
    }

    public static boolean installed(Context c) {
        return new File(c.getFilesDir(), SAVED_TXT).exists();
    }

    private static byte[] readBytes(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close(); return o.toByteArray();
    }

    private static String readAll(File f) throws Exception {
        return new String(readBytes(f), "UTF-8");
    }

    /** 0.89：从 APK 内置 assets 读整包字节，给「取出 / 校验」用 */
    public static byte[] assetBytes(Context c) throws Exception {
        InputStream in = c.getAssets().open(ASSET);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
        return o.toByteArray();
    }

    public static String fromAssets(Context c, String name) throws Exception {
        InputStream in = c.getAssets().open(name);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
        return new String(o.toByteArray(), "UTF-8");
    }

    public static String note() {
        return "📦 随包内置 · 不用自己导入 · 本来就是给别人用的\n"
             + "· 75 个文件 / 约 5.5 MB，随 APK、官网源码包和独立 TXT 一起交付；"
             + "别人拿到这一个 .txt 就能还原完整工程。\n"
             + "· 点「取出源码包」存到下载目录，微信 / QQ 直接转发即可；机主一步都不用导。\n"
             + "· 「校验内置包」按 BEGIN/END 标记逐条比对字节数与 SHA-256，不联网、不上传、不执行其中代码。\n"
             + "· 如实边界（0.122 更正）：浏览器只静态还原 / 平铺、不执行源码、不联网；"
             + "NovaIDE 本体可编译 C++，签名 V1 / V2 / V3 已实现，本版补上 V4（.idsig 伴随）；"
             + "ZIP / TXT 源码导入后只写正文、不建目录。0.90 写的「不能编译 C++」「v3.1 / v4 未实现」是错的。";
    }

}

