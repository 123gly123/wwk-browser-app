import com.wanweiju.browser.*;
public class ProbePlan {
  public static void main(String[] a) {
    String html = "<html><head><style>.nav a{color:#1976d2;font-size:17px} .hide{display:none}</style>"
      + "<title>哔哩哔哩</title></head><body>"
      + "<div class=nav><a href='/v/1'>首页</a><a href='/v/2'>番剧</a><a href='/v/3'>直播</a></div>"
      + "<div class=hide>广告位</div><h1>欢迎</h1><p>这是一个真 UI 测试</p>"
      + "<img src='https://x.com/a.jpg'>"
      + "<script>document.body.appendChild(document.createElement('div'))</script></body></html>";
    long t=System.currentTimeMillis();
    WwkViewRenderer.Plan p = WwkViewRenderer.plan(html, null, "https://www.bilibili.com/");
    System.out.println("plan "+(System.currentTimeMillis()-t)+" ms | nodes="+p.nodes
      +" | scripts="+p.scripts+" | domWrites="+p.domWrites+" | spa="+p.spa
      +" | title="+p.title+" | kids="+p.root.kids.size());
    StringBuilder all=new StringBuilder(); int links=0;
    java.util.ArrayDeque<WwkViewRenderer.VNode> q=new java.util.ArrayDeque<WwkViewRenderer.VNode>();
    q.add(p.root);
    while(!q.isEmpty()){ WwkViewRenderer.VNode v=q.poll(); all.append(v.text).append(' '); links+=v.links.size(); for(WwkViewRenderer.VNode k:v.kids) q.add(k); }
    System.out.println("文本="+all.toString().trim());
    System.out.println("可点链接="+links+" | 隐藏广告位出现? "+all.toString().contains("广告位"));
  }
}
