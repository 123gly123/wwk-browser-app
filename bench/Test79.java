import com.wanweiju.browser.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 0.72：TXT 编码专项 —— 复现乱码根因 + 两版都能读。JVM 真跑。 */
public class Test79 {
    static int pass = 0, fail = 0;
    static void ok(String n, boolean v) {
        System.out.println((v ? "  ✓ " : "  ✗ ") + n);
        if (v) pass++; else fail++;
    }
    static byte[] rb(String p) throws Exception { return Files.readAllBytes(Paths.get(p)); }
    static String utf8(byte[] b) { return new String(b, StandardCharsets.UTF_8); }
    static String stripBom(String s) { return s.length() > 0 && s.charAt(0) == '\uFEFF' ? s.substring(1) : s; }

    public static void main(String[] a) throws Exception {
        System.out.println("=== 1. 版本 / 日志 ===");
        String mf = utf8(rb("app/AndroidManifest.xml"));
        ok("Manifest 72 / 0.72", mf.contains("versionCode=\"72\"") && mf.contains("versionName=\"0.72\""));
        String log = Changelog.text();
        ok("日志 72 版 / ㊷ / 写真因", Changelog.size() == 72 && log.contains("v0.72")
             && log.contains("㊷") && log.contains("缈昏瘧鎻掍欢") && log.contains("EF BB BF")
             && log.contains("decodeSmart"));
        ok("日志不收录对话原文", !log.contains("这都啥呀") && !log.contains("不对吧"));

        System.out.println("\n=== 2. 复现截图根因：UTF-8 无 BOM 被按 GBK 读 ===");
        byte[] main = rb("翻译插件_英汉词典.txt");
        ok("主版带 UTF-8 BOM", main[0] == (byte)0xEF && main[1] == (byte)0xBB && main[2] == (byte)0xBF);
        String noBom = utf8(java.util.Arrays.copyOfRange(main, 3, main.length));
        String misread = new String(noBom.getBytes(StandardCharsets.UTF_8), "GBK");
        ok("去掉 BOM 按 GBK 读确实变成「缈昏瘧鎻掍欢」", misread.contains("缈昏瘧鎻掍欢")
             && misread.contains("鑻辨眽璇嶅吀"));
        ok("但按 UTF-8 读是正常中文（文件没坏）", noBom.contains("翻译插件")
             && noBom.contains("数据来源") && noBom.contains("13,633"));
        ok("头部写明 BOM 与备用版切换方法", noBom.contains("UTF-8 带 BOM")
             && noBom.contains("翻译插件_英汉词典_GBK.txt"));

        System.out.println("\n=== 3. 两份词典都能用 ===");
        byte[] gbk = rb("翻译插件_英汉词典_GBK.txt");
        ok("备用版无 BOM / 是 GB18030", !(gbk[0] == (byte)0xEF && gbk[1] == (byte)0xBB)
             && new String(gbk, "GB18030").contains("翻译插件"));
        String gbkText = LibraryImport.decodeSmart(gbk).text;
        ok("decodeSmart 把 GBK 版识别成中文", gbkText.contains("翻译插件")
             && gbkText.contains("ECDICT") && LibraryImport.decodeSmart(gbk).charset.startsWith("GB"));
        ReadPlugin.Dict dUtf = ReadPlugin.parse(noBom);
        ReadPlugin.Dict dBom = ReadPlugin.parse(utf8(main));
        ReadPlugin.Dict dGbk = ReadPlugin.parse(gbkText);
        ok("UTF-8 版 13,633 条", dUtf.size() == 13633);
        ok("带 BOM 直接 parse 也是 13,633 条（剥 BOM 生效）", dBom.size() == 13633);
        ok("GBK 版也是 13,633 条", dGbk.size() == 13633);
        ok("三版查词结果一致", dUtf.lookup("About").equals(dBom.lookup("About"))
             && dUtf.lookup("About").equals(dGbk.lookup("About"))
             && dUtf.lookup("About").contains("大约"));
        ok("三版英文注释 / 中文不翻译一致", dUtf.gloss("The world is about to change", 8).contains("world")
             && dBom.gloss("滚滚长江东逝水", 8).length() == 0
             && dGbk.gloss("滚滚长江东逝水", 8).length() == 0);

        System.out.println("\n=== 4. 四大名著合集也补 BOM ===");
        byte[] books = rb("四大名著_全文合集.txt");
        ok("合集带 BOM", books[0] == (byte)0xEF && books[1] == (byte)0xBB && books[2] == (byte)0xBF);
        String bs = LibraryImport.decodeSmart(books).text;
        ok("decodeSmart 识别为 UTF-8 BOM", LibraryImport.decodeSmart(books).charset.equals("UTF-8 BOM"));
        ok("剥 BOM 后开头仍是分册目录", bs.startsWith("四大名著") && bs.contains("带 BOM"));
        ok("四部书名回目仍在", bs.contains("《西游记》第一回") && bs.contains("《红楼梦》第一回")
             && bs.contains("《三国演义》第一回") && bs.contains("《水浒传》第一回"));
        java.util.List<LibraryImport.Chapter> cs = LibraryImport.split(bs);
        ok("仍切出 463 章且都带书名", cs.size() == 463
             && java.util.Arrays.stream(cs.toArray()).allMatch(x -> ((LibraryImport.Chapter)x).title.contains("《")));

        System.out.println("\n=== 5. App 侧源码 ===");
        String rp = utf8(rb("app/java/com/wanweiju/browser/ReadPlugin.java"));
        ok("active / install 都用 decodeSmart", rp.contains("LibraryImport.decodeSmart(Util.all(f, MAX_BYTES))")
             && rp.contains("parse(LibraryImport.decodeSmart(data).text)"));
        ok("parse 显式剥 BOM", rp.contains("charAt(0) == '\\uFEFF'") && rp.contains("text.substring(1)"));
        ok("源码注释写明双版本", rp.contains("GB18030 备用版"));

        System.out.println("\n=== 6. 不回归 ===");
        String la = utf8(rb("app/java/com/wanweiju/browser/LibraryActivity.java"));
        ok("0.71 沉浸式阅读 / GitHub 拉取在", la.contains("githubDictDialog()") && la.contains("percentDialog()"));
        ok("0.70 相册 / 0.69 解码 / 0.68 后台 / 0.67 链式", utf8(rb("app/java/com/wanweiju/browser/MusicFiles.java")).contains("extForMime")
             && uf8Has("app/java/com/wanweiju/browser/LibraryImport.java", "decodeSmart")
             && mf.contains("MusicPlayService") && AccClick.FLOW_ADD_FILE_STEPS.length == 4);

        System.out.println("\n=== 结果: " + pass + " 通过 / " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
    static boolean uf8Has(String p, String s) {
        try { return utf8(rb(p)).contains(s); } catch (Exception e) { return false; }
    }
}
