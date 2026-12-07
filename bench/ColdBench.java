import com.wanweiju.browser.Lexicon;
/** 独立冷进程基准：同步初始化 vs 后台线程初始化的「主线程耗时」。 */
public class ColdBench {
    public static void main(String[] a) throws Exception {
        String mode = a.length > 0 ? a[0] : "sync";
        long t = System.nanoTime();
        if ("sync".equals(mode)) {
            int n = Lexicon.size();
            System.out.println("sync  主线程耗时 " + (System.nanoTime()-t)/1000000 + " ms / " + n + " 条");
        } else {
            Thread th = new Thread(new Runnable() { public void run() {
                long s = System.nanoTime();
                int n = Lexicon.size();
                System.out.println("       后台词库加载 " + (System.nanoTime()-s)/1000000 + " ms / " + n + " 条");
            }}, "lex-init");
            th.setDaemon(true); th.start();
            long ui = (System.nanoTime()-t)/1000000;
            System.out.println("async 主线程耗时 " + ui + " ms");
            th.join(3000);
        }
    }
}
