import com.wanweiju.browser.*;
public class ProbeSpeed {
  public static void main(String[] a) {
    String h="<html><head><style>.n a{color:red}</style><title>T</title></head><body>"
      +"<div class=n><a href='/1'>A</a><a href='/2'>B</a></div><h1>Hi</h1><p>正文</p>"
      +"<script>var x=1;</script></body></html>";
    for(int i=0;i<5;i++){
      long t=System.currentTimeMillis();
      WwkViewRenderer.Plan p=WwkViewRenderer.plan(h,null,"https://x.com/");
      System.out.println("第"+(i+1)+"次 "+(System.currentTimeMillis()-t)+" ms nodes="+p.nodes+" scripts="+p.scripts);
    }
    // 大页面
    StringBuilder b=new StringBuilder("<html><body>");
    for(int i=0;i<600;i++) b.append("<div class=n><a href='/x").append(i).append("'>链接").append(i).append("</a></div>");
    b.append("</body></html>");
    for(int i=0;i<3;i++){
      long t=System.currentTimeMillis();
      WwkViewRenderer.Plan p=WwkViewRenderer.plan(b.toString(),null,"https://www.bilibili.com/");
      System.out.println("600节点 第"+(i+1)+"次 "+(System.currentTimeMillis()-t)+" ms nodes="+p.nodes);
    }
  }
}
