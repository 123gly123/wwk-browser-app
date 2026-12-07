import com.wanweiju.browser.*;
public class Probe {
  public static void main(String[] a) {
    for (int kb : new int[]{40, 120, 200}) {
      String h = FastRender.heavySample(kb);
      // 预热
      for (int i=0;i<3;i++){ FastRender.benchOld(h,62); FastRender.benchNew(h,62); }
      long o=0,n=0; int R=9;
      for(int i=0;i<R;i++){ o+=FastRender.benchOld(h,62); n+=FastRender.benchNew(h,62); }
      double om=o/(double)R, nm=n/(double)R;
      System.out.printf("%3dKB  HTML=%6dB  light=%6dB | 旧 %6.2f ms  新 %6.2f ms  提速 %5.1f%%%n",
        kb, h.length(), FastRender.stripHeavy(h).length(), om, nm, (1-nm/om)*100);
    }
    System.out.println("策略 Windy: "+SiteProfile.profileName("https://www.windy.com/")+" | "+SiteProfile.strategy("https://www.windy.com/"));
    System.out.println("策略 GitHub: "+SiteProfile.profileName("https://github.com/a/b"));
    System.out.println("策略 百度: "+SiteProfile.profileName("https://www.baidu.com/s?wd=x"));
    System.out.println("策略 Google: "+SiteProfile.profileName("https://www.google.com/search?q=x"));
  }
}
