import com.wanweiju.browser.*;
import java.util.*;
public class Probe27 {
  public static void main(String[] a) {
    String bili = "<html><head><title>哔哩哔哩 (゜-゜)つロ 干杯~</title>"
      + "<meta property=og:image content='https://i0.hdslb.com/bfs/logo.png'>"
      + "<style>.nav{display:flex;gap:8px} .grid{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}"
      + ".card{background:linear-gradient(#ffffff,#f2f6ff);border-radius:10px;box-shadow:0 1px 3px #ddd;padding:8px}</style>"
      + "</head><body><div class=nav><a href='/'>首页</a><a href='/v/1'>番剧</a><a href='/v/2'>直播</a></div>"
      + "<div class=grid>"
      + "<a class=card href='https://www.bilibili.com/video/BV1xx411c7mD'><img data-src='https://i0.hdslb.com/cover1.jpg'><span>【4K】绝美风光延时摄影</span></a>"
      + "<a class=card href='https://www.bilibili.com/video/BV2yy411c7mE'><img src='https://i0.hdslb.com/cover2.jpg'><span>一期讲透 DNS 原理</span></a>"
      + "<a class=card href='https://www.bilibili.com/video/BV3zz411c7mF'><img src='https://i0.hdslb.com/cover3.jpg'><span>浏览器内核是怎么工作的</span></a>"
      + "</div><div class=hide style='display:none'>广告</div>"
      + "<script>window.__INITIAL_STATE__={\"video\":[{\"bvid\":\"BV9zz411c7mZ\",\"title\":\"初始状态里的视频\",\"pic\":\"https://i0.hdslb.com/cover4.jpg\"}]};</script>"
      + "<script src='/a.js'></script><script src='/b.js'></script><script src='/c.js'></script>"
      + "<a href='/video/BV4aa411c7mG'>下一页</a></body></html>";
    WwkViewRenderer.Plan p = WwkViewRenderer.plan(bili, null, "https://www.bilibili.com/");
    System.out.println("Plan: nodes="+p.nodes+" spa="+p.spa+" cards="+p.cards+" title="+p.title+" topKids="+p.root.kids.size());
    int cards=0, rows=0, grids=0, imgs=0, links=0, hidden=0;
    ArrayDeque<WwkViewRenderer.VNode> q=new ArrayDeque<WwkViewRenderer.VNode>(); q.add(p.root);
    while(!q.isEmpty()){
      WwkViewRenderer.VNode v=q.poll();
      if(v.tag.equals("cards")) cards+=v.cards.size();
      if(v.row) rows++;
      if(v.columns>1) grids++;
      if(v.tag.equals("img") && v.img.startsWith("http")) imgs++;
      links+=v.links.size();
      if(v.text.contains("广告")) hidden++;
      for(WwkViewRenderer.VNode k:v.kids) q.add(k);
    }
    System.out.println("卡片="+cards+" 横排容器="+rows+" 网格容器="+grids+" 图片="+imgs+" 可点链接="+links+" 隐藏广告出现="+hidden);
    System.out.println("SpaCards 直接抽="+SpaCards.count(bili,"https://www.bilibili.com/"));
    for(SpaCards.Card c: SpaCards.extract(bili,"https://www.bilibili.com/"))
      System.out.println("  · "+c.title+" | "+c.cover+" | "+c.href);
    System.out.println("预取同域链接="+Arrays.toString(Prefetch.sameHostLinks(bili,"https://www.bilibili.com/",4)));
    // 递归树真的有嵌套（0.26 只画顶层的bug）
    int depth=0; for(WwkViewRenderer.VNode v:p.root.kids){ int d=dep(v); if(d>depth) depth=d; }
    System.out.println("VNode 树最大深度="+depth);
    // 速度
    for(int i=0;i<3;i++) WwkViewRenderer.plan(bili,null,"https://x.com/");
    long t=System.currentTimeMillis(); for(int i=0;i<5;i++) WwkViewRenderer.plan(bili,null,"https://x.com/");
    System.out.println("稳态 plan "+(System.currentTimeMillis()-t)/5+" ms/次");
  }
  static int dep(WwkViewRenderer.VNode v){ int m=0; for(WwkViewRenderer.VNode k:v.kids) m=Math.max(m,1+dep(k)); return m; }
}
