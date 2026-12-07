import java.util.*;
public class WwkScriptTest {
  public static void main(String[] a) {
    String html = "<!DOCTYPE html><html><head><title>测试</title><style>.hide{display:none} #hero{text-align:center}</style></head><body>"
      + "<div id='hero'><h1>原标题</h1></div><p id='keep'>保留段落 &amp; 实体</p><ul id='list'></ul>"
      + "<p class='hide'>这行应被隐藏</p><script>"
      + "var h=document.getElementById('hero'); h.innerHTML='<h1>脚本改过的标题</h1>';"
      + "var ul=document.querySelector('#list');"
      + "for(var i=0;i<3;i++){ var li=document.createElement('li'); li.textContent='脚本条目 '+i; ul.appendChild(li); }"
      + "console.log('JS 跑完了', Math.floor(3.7), JSON.stringify({ok:true}));"
      + "</script></body></html>";
    OptKernel.Kernel k = new OptKernel.Kernel(html, new TreeMap<String,byte[]>(), 60, "https://example.com/");
    String f = k.frame();
    System.out.println(f.substring(0, Math.min(f.length(), 700)));
    System.out.println("--- JS ---");
    if (k.js != null) {
      for (String l : k.js.logs) System.out.println("  > " + l);
      for (String e : k.js.errors) System.out.println("  ! " + e);
      System.out.println("  语句=" + k.js.statements + " DOM改写=" + k.js.domWrites + " 耗时=" + (k.js.nanos/1000) + " us");
    }
    System.out.println("校验: 脚本标题=" + f.contains("脚本改过的标题")
        + " 脚本条目=" + f.contains("脚本条目 2")
        + " 隐藏生效=" + !f.contains("这行应被隐藏")
        + " 实体=" + f.contains("& 实体"));
  }
}
