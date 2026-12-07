import java.util.*;
public class Warm {
    public static void main(String[] args) {
        String html = Bench.bigHtml(200);
        Map<String,byte[]> r = Bench.res();
        for (int round=0; round<4; round++) {
            long t=System.nanoTime();
            OptKernel.Kernel k = new OptKernel.Kernel(html, r, 60);
            long construct=System.nanoTime()-t;
            long t2=System.nanoTime();
            String f=k.frame();
            long render=System.nanoTime()-t2;
            System.out.println("第"+(round+1)+"次 构造="+(construct/1000000)+" ms | 首帧="+(render/1000000)
                +" ms | 帧行数="+f.split("\n").length+" | 全量校验="+k.verifyAll());
        }
    }
}
