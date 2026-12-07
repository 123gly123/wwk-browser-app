
package com.wanweiju.browser;

import android.content.Context;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * 1.00：导出数据 / 导入数据（整份备份还原）。
 *
 * 做法：把 App 自己 shared_prefs/ 下的 XML **原始字节**逐份 Base64 收进一个纯文本
 * .wwjbackup，导入时逐份原样写回 —— 不用理解每个 key，所以「整份还原跟原来一模一样」。
 * 头部带真实 epoch 毫秒、Asia/Shanghai 时间、份数与数据段 SHA-256；改一个字节就拒绝导入。
 *
 * 写盘走 ContentResolver（SAF 返回的 content://），不直接写公共目录，避开 Android 10+
 * 分区存储的 EACCES。导入前把当前设置全读进内存，任何一步失败原样回滚。
 *
 * 0.109：按用户要求「顺带把各个网站的登录也导出」，新增登录段（@login 行），
 * 由 LoginBackup 用公开 CookieManager API 逐域收集 / 回写。登录段同样计入 SHA-256，
 * 改一个字节整份拒导；导入时目录级实现跳过它，由 App 层写回 CookieManager。
 *
 * 仍然不导出：明文账号密码、HttpOnly / 分区 Cookie、localStorage 里的 token、
 * 已下载的文件本体（只在记录里留路径）、私钥与凭据文件名、系统通知渠道状态。
 * 备份里含用户填过的表单内容**和登录凭据**，拿到文件等于拿到这些站的登录态，请自己保管好。
 */
public final class Backup {
    private Backup() {}

    public static final String MAGIC = "WWJBACKUP/2";
    /** 旧备份仍可导入：头部以 WWJBACKUP/ 开头都认，登录段按有没有 @login 行判断 */
    private static final String MAGIC_PREFIX = "WWJBACKUP/";
    private static final String MARKER = "\n---DATA---\n";
    private static final byte[] MARKER_BYTES;
    static {
        byte[] b;
        try { b = MARKER.getBytes("UTF-8"); } catch (Exception e) { b = new byte[0]; }
        MARKER_BYTES = b;
    }

    private static File spDir(Context c) {
        File base = c.getFilesDir().getParentFile();
        return new File(base, "shared_prefs");
    }

    /** 白名单：只允许普通 XML 名，排除任何疑似密钥/凭据文件名 */
    private static boolean safeName(String n) {
        if (n == null || !n.matches("[A-Za-z0-9_.-]+\\.xml")) return false;
        String l = n.toLowerCase(Locale.US);
        return !(l.contains("key") || l.contains("credential") || l.contains("token")
                || l.contains("secret") || l.contains("keystore") || l.contains("private"));
    }

    static byte[] readAll(File f) throws Exception {
        byte[] b = new byte[(int) f.length()];
        FileInputStream in = new FileInputStream(f);
        try {
            int o = 0;
            while (o < b.length) {
                int n = in.read(b, o, b.length - o);
                if (n <= 0) break;
                o += n;
            }
            return Arrays.copyOf(b, o);
        } finally { in.close(); }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[32768];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    // 纯 Java Base64：不依赖 android.util.Base64（编译 SDK 是 stub），也方便 JVM 真跑验证
    private static final char[] TBL =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    static String b64e(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < b.length; i += 3) {
            int n = (b[i] & 0xff) << 16
                    | (i + 1 < b.length ? (b[i + 1] & 0xff) << 8 : 0)
                    | (i + 2 < b.length ? (b[i + 2] & 0xff) : 0);
            int pad = i + 2 < b.length ? 0 : (i + 1 < b.length ? 1 : 2);
            s.append(TBL[(n >>> 18) & 63]).append(TBL[(n >>> 12) & 63]);
            s.append(pad >= 2 ? '=' : TBL[(n >>> 6) & 63]);
            s.append(pad >= 1 ? '=' : TBL[n & 63]);
        }
        return s.toString();
    }

    private static int b64val(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+') return 62;
        if (c == '/') return 63;
        return -1;
    }

    static byte[] b64d(String s) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        int acc = 0, bits = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (Character.isWhitespace(ch)) continue;
            if (ch == '=') break;
            int v = b64val(ch);
            if (v < 0) throw new Exception("非法 Base64 字符");
            acc = (acc << 6) | v;
            bits += 6;
            if (bits >= 8) { bits -= 8; bo.write((acc >>> bits) & 0xff); }
        }
        return bo.toByteArray();
    }

    private static byte[] sha256(byte[] b) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(b);
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < b.length; i++) {
            String h = Integer.toHexString(b[i] & 0xff);
            if (h.length() == 1) s.append('0');
            s.append(h);
        }
        return s.toString();
    }

    private static int indexOf(byte[] hay, byte[] needle) {
        if (needle.length == 0 || hay.length < needle.length) return -1;
        outer:
        for (int i = 0; i <= hay.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++)
                if (hay[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }

    private static String stamp() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        // 如实写毫秒精度，不把 epoch 毫秒伪装成微秒采样
        return f.format(new Date()) + "，Asia/Shanghai";
    }

    private static String field(String head, String k) {
        for (String l : head.split("\n")) {
            int i = l.indexOf('=');
            if (i > 0 && l.substring(0, i).trim().equals(k)) return l.substring(i + 1).trim();
        }
        return null;
    }

    private static int countOf(byte[] all) {
        int idx = indexOf(all, MARKER_BYTES);
        if (idx < 0) return 0;
        String v = field(new String(all, 0, idx, java.nio.charset.Charset.forName("UTF-8")), "count");
        try { return v == null ? 0 : Integer.parseInt(v); } catch (Exception e) { return 0; }
    }

    /** 生成完整备份字节；withLogin=false 时只导设置（用户可在导出框里取消勾选） */
    public static byte[] exportBytes(Context c, boolean withLogin) throws Exception {
        java.util.List<LoginBackup.Row> login = withLogin ? LoginBackup.exportLogin(c)
                : new java.util.ArrayList<LoginBackup.Row>();
        return exportFromDir(spDir(c), login);
    }
    public static byte[] exportBytes(Context c) throws Exception { return exportBytes(c, true); }

    public static byte[] exportFromDir(File d) throws Exception { return exportFromDir(d, null); }

    /** 目录级实现：JVM 无 Android Context 也能真跑验证；login 为 null / 空即旧格式行为 */
    public static byte[] exportFromDir(File d, java.util.List<LoginBackup.Row> login) throws Exception {
        File[] fs = d.listFiles();
        List<File> list = new ArrayList<File>();
        if (fs != null)
            for (File f : fs) if (f.isFile() && safeName(f.getName())) list.add(f);
        Collections.sort(list, new Comparator<File>() {
            public int compare(File a, File b) { return a.getName().compareTo(b.getName()); }
        });
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int count = 0;
        for (File f : list) {
            byte[] raw = readAll(f);
            String line = f.getName() + "\t" + b64e(raw) + "\n";
            data.write(line.getBytes("UTF-8"));
            count++;
        }
        if (login != null)
            for (LoginBackup.Row r : login)
                data.write((LoginBackup.encodeRow(r) + "\n").getBytes("UTF-8"));
        byte[] payload = data.toByteArray();
        int lc = login == null ? 0 : login.size();
        String head = MAGIC + "\n"
                + "epoch_ms=" + System.currentTimeMillis() + "\n"
                + "time=" + stamp() + "\n"
                + "count=" + count + "\n"
                + "login_count=" + lc + "\n"
                + "login_hosts=" + (login == null ? "" : LoginBackup.hostsField(login)) + "\n"
                + "sha256=" + hex(sha256(payload)) + "\n"
                + "---DATA---\n";
        byte[] hb = head.getBytes("UTF-8");
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(hb);
        all.write(payload);
        return all.toByteArray();
    }

    /** 校验并整份还原；withLogin 控制是否把登录段写回 CookieManager */
    public static String importBytes(Context c, byte[] all, boolean withLogin) throws Exception {
        java.util.List<LoginBackup.Row> login = LoginBackup.parsePayload(payloadOf(all));
        String rep = importToDir(spDir(c), all);
        if (!login.isEmpty()) {
            if (withLogin) rep += "\n" + LoginBackup.restoreLogin(c, login);
            else rep += "\n（这份备份含 " + login.size()
                    + " 条登录会话，按作者的选择没有还原；设置已正常整份还原）";
        }
        return rep;
    }
    public static String importBytes(Context c, byte[] all) throws Exception {
        return importBytes(c, all, true);
    }

    private static byte[] payloadOf(byte[] all) throws Exception {
        int idx = indexOf(all, MARKER_BYTES);
        if (idx < 0) throw new Exception("这不是备份文件（缺 ---DATA--- 段）");
        return Arrays.copyOfRange(all, idx + MARKER_BYTES.length, all.length);
    }

    /** 导入前给用户看：备份里有哪些站点的登录（只有域名，绝不含 Cookie 值） */
    public static String loginHosts(byte[] all) {
        int idx = indexOf(all, MARKER_BYTES);
        if (idx < 0) return "";
        try {
            String v = field(new String(all, 0, idx, "UTF-8"), "login_hosts");
            return v == null ? "" : v;
        } catch (Throwable e) { return ""; }
    }
    public static int loginCountOf(byte[] all) {
        int idx = indexOf(all, MARKER_BYTES);
        if (idx < 0) return 0;
        try {
            String v = field(new String(all, 0, idx, "UTF-8"), "login_count");
            return v == null ? 0 : Integer.parseInt(v);
        } catch (Throwable e) { return 0; }
    }

    /** 目录级实现：校验 → 留回滚副本 → 逐份写回，任一步失败原样回滚 */
    public static String importToDir(File d, byte[] all) throws Exception {
        int idx = indexOf(all, MARKER_BYTES);
        if (idx < 0) throw new Exception("这不是备份文件（缺 ---DATA--- 段）");
        String head = new String(all, 0, idx, "UTF-8");
        if (!head.startsWith(MAGIC_PREFIX))
            throw new Exception("备份格式不对（缺 " + MAGIC_PREFIX + " 头）");
        String want = field(head, "sha256");
        if (want == null || want.length() != 64) throw new Exception("备份缺 SHA-256，拒绝导入");
        byte[] payload = Arrays.copyOfRange(all, idx + MARKER_BYTES.length, all.length);
        String got = hex(sha256(payload));
        if (!want.equalsIgnoreCase(got))
            throw new Exception("校验不通过：备份被改过或没传完整，拒绝导入");

        List<String[]> rows = new ArrayList<String[]>();
        int loginLines = 0;
        for (String line : new String(payload, "UTF-8").split("\n")) {
            if (line.length() == 0) continue;
            // 0.109：登录段不写进 shared_prefs，交给 App 层 CookieManager 回写。
            // 它已经计入整个 payload 的 SHA-256，跳过不等于放过篡改。
            if (LoginBackup.isLoginLine(line)) { loginLines++; continue; }
            int tab = line.indexOf('\t');
            if (tab <= 0) throw new Exception("备份里有一行格式坏了");
            String n = line.substring(0, tab);
            if (!safeName(n)) throw new Exception("备份里有不允许的文件名：" + n);
            // 登录段格式在 App 层解码时还会严格校验一次；这里先查编码可解，坏行直接拒导
            rows.add(new String[] { n, line.substring(tab + 1) });
        }
        if (rows.size() == 0 && loginLines == 0)
            throw new Exception("备份里没有任何设置，没东西可还原");

        Map<String, byte[]> before = new HashMap<String, byte[]>();
        File[] fs = d.listFiles();
        if (fs != null)
            for (File f : fs)
                if (f.isFile() && safeName(f.getName())) before.put(f.getName(), readAll(f));
        try {
            if (!d.exists() && !d.mkdirs()) throw new Exception("建不了 shared_prefs 目录");
            for (String[] r : rows) {
                byte[] raw;
                try { raw = b64d(r[1]); }
                catch (Exception e) { throw new Exception("Base64 坏了：" + r[0]); }
                FileOutputStream fo = new FileOutputStream(new File(d, r[0]));
                try { fo.write(raw); fo.flush(); } finally { fo.close(); }
            }
        } catch (Exception e) {
            // 回滚到导入前的状态，不留半份
            for (Map.Entry<String, byte[]> en : before.entrySet()) {
                try {
                    FileOutputStream fo = new FileOutputStream(new File(d, en.getKey()));
                    try { fo.write(en.getValue()); fo.flush(); } finally { fo.close(); }
                } catch (Throwable ignore) {}
            }
            throw e;
        }
        String when = field(head, "time");
        return "已整份还原 " + rows.size() + " 份设置"
                + (when == null ? "" : "（备份时间 " + when + "）")
                + (loginLines > 0 ? "\n备份另含 " + loginLines + " 条登录会话，由 App 层写回 CookieManager。" : "")
                + "\n覆盖安装与已有下载文件本体不受影响；"
                + "\n明文账号密码、已下载文件本体、WebView 私有数据库仍不在备份里。";
    }

    /** 导出到 SAF 选中的 content://，返回份数 */
    public static int exportTo(Context c, Uri u, boolean withLogin) throws Exception {
        byte[] b = exportBytes(c, withLogin);
        OutputStream os = c.getContentResolver().openOutputStream(u);
        if (os == null) throw new Exception("系统不给写这个位置，换个目录再试");
        try { os.write(b); os.flush(); } finally { os.close(); }
        return countOf(b);
    }
    public static int exportTo(Context c, Uri u) throws Exception { return exportTo(c, u, true); }

    /** 从 SAF 选中的 content:// 导入 */
    public static String importFrom(Context c, Uri u, boolean withLogin) throws Exception {
        InputStream in = c.getContentResolver().openInputStream(u);
        if (in == null) throw new Exception("读不到这个文件");
        byte[] b;
        try { b = readAll(in); } finally { in.close(); }
        return importBytes(c, b, withLogin);
    }
    public static String importFrom(Context c, Uri u) throws Exception { return importFrom(c, u, true); }

    /** 导入二次确认前读一次文件内容（不落盘、不打印），只取头部域名清单 */
    public static byte[] readBackupBytes(Context c, Uri u) throws Exception {
        InputStream in = c.getContentResolver().openInputStream(u);
        if (in == null) throw new Exception("读不到这个文件");
        try { return readAll(in); } finally { in.close(); }
    }

    public static int localCount(Context c) {
        File[] fs = spDir(c).listFiles();
        int n = 0;
        if (fs != null) for (File f : fs) if (f.isFile() && safeName(f.getName())) n++;
        return n;
    }

    public static int localLoginCount(Context c) { return LoginBackup.localLoginCount(c); }

    public static String excludedNote() {
        return "导出的是本机设置与下载记录（shared_prefs 原始 XML，逐份 Base64 + SHA-256）；"
             + "0.109 起可勾选一并导出各网站登录会话（Cookie），逐域取值、整段计入校验。"
             + "不含明文账号密码、HttpOnly / 分区 Cookie、localStorage 里的 token、"
             + "已下载文件本体、私钥与凭据文件名、系统通知渠道状态。"
             + "备份里含作者填过的表单内容与登录凭据，拿到文件等于拿到这些站的登录态，"
             + "请自己保管好，别传到公开地方。";
    }

    /** 导出框里的红字警告：单独给，不混进设置说明 */
    public static String loginWarning() {
        return LoginBackup.note();
    }
}

