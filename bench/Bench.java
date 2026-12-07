import java.util.*;

/** 大页面基准：同一份 HTML 同时喂给原版与优化版，测构造 + 逐帧渲染 */
public class Bench {
    static String bigHtml(int blocks) {
        StringBuilder b = new StringBuilder();
        b.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>大页基准</title>\n");
        b.append("<style> p{margin:1} .hide{display:none} li{text-align:left} #hero{text-align:center} div{color:black} </style>\n");
        b.append("</head><body><div id=\"hero\"><h1>大页面渲染基准</h1></div>\n");
        for (int i = 0; i < blocks; i++) {
            b.append("<div class=\"card\">\n");
            b.append("<h2>小节标题 ").append(i).append("</h2>\n");
            b.append("<p>这是第 ").append(i).append(" 段正文，用于检验分词、折行与 CSS 级联匹配在较大 DOM 上的开销。中文与 &amp; 实体混排。</p>\n");
            b.append("<ul><li>条目 A-").append(i).append("</li><li>条目 B-").append(i).append("</li></ul>\n");
            b.append("<p><span>内联 span ").append(i).append("</span><a href=\"/x").append(i).append("\">链接</a></p>\n");
            if (i % 20 == 0) b.append("<script>var q").append(i).append("=1;</script>\n");
            b.append("</div>\n");
        }
        b.append("<p class=\"hide\">这行应当被 display:none 吃掉</p>\n");
        b.append("</body></html>");
        return b.toString();
    }
    static Map<String,byte[]> res() {
        Map<String,byte[]> m = new TreeMap<String,byte[]>();
        m.put("/static/css/main.css", "h1{text-align:center} p{text-align:left} li{color:blue}".getBytes(java.nio.charset.Charset.forName("UTF-8")));
        m.put("/static/js/app.js", "/* no js engine */".getBytes(java.nio.charset.Charset.forName("UTF-8")));
        StringBuilder png = new StringBuilder(); Random r = new Random(7);
        for (int i=0;i<512;i++) png.append((char)(32+r.nextInt(95)));
        m.put("/static/img/logo.bin", png.toString().getBytes(java.nio.charset.Charset.forName("UTF-8")));
        return m;
    }
    static long ms(long n) { return n / 1000000L; }

    public static void main(String[] args) {
        int blocks = args.length > 0 ? Integer.parseInt(args[0]) : 200;
        int frames = args.length > 1 ? Integer.parseInt(args[1]) : 5;
        String html = bigHtml(blocks);
        Map<String,byte[]> r = res();
        System.out.println("HTML " + (html.length()/1024) + " KB / " + blocks + " 个 div 块 / " + frames + " 帧 / 宽60");

        long t = System.nanoTime();
        OrigKernel.Kernel ok = new OrigKernel.Kernel(html, r, 60);
        long oConstruct = System.nanoTime() - t;
        String of = null;
        long oFrames = 0;
        for (int i=0;i<frames;i++) { long a=System.nanoTime(); of = ok.frame(); oFrames += System.nanoTime()-a; }

        long t2 = System.nanoTime();
        OptKernel.Kernel nk = new OptKernel.Kernel(html, r, 60);
        long nConstruct = System.nanoTime() - t2;
        String nf = null;
        long nFrames = 0;
        for (int i=0;i<frames;i++) { long a=System.nanoTime(); nf = nk.frame(); nFrames += System.nanoTime()-a; }

        System.out.println("原版   构造=" + ms(oConstruct) + " ms | " + frames + "帧=" + ms(oFrames)
            + " ms（均 " + ms(oFrames/frames) + " ms/帧）| DOM=" + ok.dom.total + " 节点");
        System.out.println("优化版 构造=" + ms(nConstruct) + " ms | " + frames + "帧=" + ms(nFrames)
            + " ms（均 " + ms(nFrames/frames) + " ms/帧）| DOM=" + nk.domNodes() + " 节点");
        System.out.println("构造提速=" + String.format("%.1f", (double)oConstruct/Math.max(1,nConstruct))
            + "x | 渲染提速=" + String.format("%.1f", (double)oFrames/Math.max(1,nFrames)) + "x");
        System.out.println("内容一致=" + (of != null && nf != null
            && of.contains("大页面渲染基准") && nf.contains("大页面渲染基准")
            && !of.contains("这行应当被") && !nf.contains("这行应当被")));
    }
}
