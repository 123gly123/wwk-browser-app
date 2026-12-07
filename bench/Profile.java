import java.util.*;

/** 分段计时：找出构造阶段的真正大头 */
public class Profile {
    public static void main(String[] args) {
        int blocks = args.length > 0 ? Integer.parseInt(args[0]) : 200;
        String html = Bench.bigHtml(blocks);
        Map<String,byte[]> r = Bench.res();
        java.nio.charset.Charset UTF = java.nio.charset.Charset.forName("UTF-8");

        long t0 = System.nanoTime();
        List<OptKernel.Tok> toks = OptKernel.tokenize(html);
        long tTok = System.nanoTime() - t0;

        long t1 = System.nanoTime();
        OptKernel.Node root = OptKernel.buildDom(toks);
        long tDom = System.nanoTime() - t1;

        long t2 = System.nanoTime();
        OptKernel.Dom d = new OptKernel.Dom(root);
        long tTable = System.nanoTime() - t2;

        long t3 = System.nanoTime();
        OptKernel.Css c = new OptKernel.Css("p{margin:1} .hide{display:none} li{text-align:left}");
        long tCss = System.nanoTime() - t3;

        long t4 = System.nanoTime();
        OptKernel.WwkIndex res = new OptKernel.WwkIndex(r);
        long tRes = System.nanoTime() - t4;

        // 单独测 cps 对「节点表规模」文本的耗时
        StringBuilder big = new StringBuilder();
        for (int i=0;i<4000;i++) big.append(i).append("\tdiv\t\tcard\t\n");
        byte[] raw = big.toString().getBytes(UTF);
        long t5 = System.nanoTime();
        byte[] packed = OptKernel.WwkIndex.cps(raw);
        long tCps = System.nanoTime() - t5;
        long t6 = System.nanoTime();
        OptKernel.WwkIndex.mix64(packed, 0, packed.length);
        long tMix = System.nanoTime() - t6;

        System.out.println("HTML "+(html.length()/1024)+" KB / tokens="+toks.size()+" / DOM="+d.total+" 节点");
        System.out.println("tokenize      = "+(tTok/1000000)+" ms");
        System.out.println("buildDom      = "+(tDom/1000000)+" ms");
        System.out.println("Dom节点表构造 = "+(tTable/1000000)+" ms  (CPS包="+d.store.pack.length+"B)");
        System.out.println("Css构造       = "+(tCss/1000000)+" ms");
        System.out.println("WwkIndex(资源)= "+(tRes/1000000)+" ms");
        System.out.println("--- 单独测 ---");
        System.out.println("cps("+raw.length+"B)  = "+(tCps/1000000)+" ms -> "+packed.length+"B");
        System.out.println("mix64         = "+(tMix/1000000)+" ms");
    }
}
