
package com.wanweiju.browser;

/**
 * 0.82：取消「超过 200 KB 就不能编辑」的硬限制，同时不丢文件尾部。
 *
 * 0.55 那个拒绝是有原因的：旧版 Util.all 只读前 2 MB 塞进 EditText，保存时
 * getText() 覆盖原文件会**静默丢掉尾部**，所以干脆 >200 KB 拒绝编辑。
 * 但用户要的是「能编辑」，不是「被拦住」。
 *
 * 这里改成**按字符分页编辑**：
 *   · 整份字节一次读入（后台线程），TextCodec 探测真实编码，不猜、不生僻字乱码；
 *   · 每页只放 CHUNK 个字符进 EditText，百万字也不会把输入框撑到 ANR；
 *   · 翻页时把当前页收进 pages[]，保存时把「所有页」拼回全文 —— 尾部一字符不丢；
 *   · 写回按**原字符集 + 原 BOM 状态**编码，GBK 文件仍写 GBK，不再固化乱码。
 *
 * 纯 Java、无 Android 依赖，JVM 可真跑（Test89）。
 */
public final class TextEdit {
    private TextEdit() {}

    /** 单页字符数：约 60 KB 中文，EditText 渲染无压力 */
    public static final int CHUNK = 60000;

    public static final class Session {
        private final TextCodec.Decoded dec;
        private final String[] pages;
        private int cur = 0;

        private Session(byte[] raw) {
            dec = TextCodec.decode(raw);
            String s = dec.text;
            int n = Math.max(1, (s.length() + CHUNK - 1) / CHUNK);
            pages = new String[n];
            for (int i = 0; i < n; i++) {
                int from = i * CHUNK, to = Math.min(s.length(), from + CHUNK);
                pages[i] = from >= to ? "" : s.substring(from, to);
            }
        }

        public static Session open(byte[] raw) { return new Session(raw); }

        public int pageCount() { return pages.length; }
        public int current() { return cur; }
        public String charsetLabel() { return dec.label(); }
        public int chars() { return dec.text.length(); }

        /** 切换页之前必须把当前 EditText 内容收回来 */
        public void keep(int idx, String text) {
            if (idx >= 0 && idx < pages.length) pages[idx] = text == null ? "" : text;
        }

        public String page(int idx) {
            if (idx < 0 || idx >= pages.length) return "";
            cur = idx;
            return pages[idx];
        }

        /** 拼回全文：一页不漏，尾部不丢 */
        public String all() {
            StringBuilder b = new StringBuilder();
            for (String p : pages) b.append(p);
            return b.toString();
        }

        /** 按原字符集写回的字节；调用方用 Store.writeBytes / replaceWith 落盘 */
        public byte[] saveBytes() { return TextCodec.encode(all(), dec); }

        public String note() {
            return "共 " + chars() + " 字符 · " + charsetLabel() + " · 分 " + pages.length + " 页"
                 + (pages.length > 1 ? "（只渲染当前页，大文件不卡；保存时整份拼回，不丢尾部）" : "");
        }
    }
}

