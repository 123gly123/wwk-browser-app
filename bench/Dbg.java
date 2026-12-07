import com.wanweiju.browser.*;
public class Dbg {
  public static void main(String[] a){
    String s="请先启用脚本，然后打开文档查看内容。";
    System.out.println("整句: "+Bilingual.translate(s,Bilingual.ZH2EN,new Translator.Ctx("x","/","")));
    for(String w:new String[]{"请","先","启用","脚本","，","然后","然","后","打开","打","开","文档","查看","内容","。"}){
      try{
        java.lang.reflect.Field f=Bilingual.class.getDeclaredField("ZH_WORDS");
        f.setAccessible(true);
        @SuppressWarnings("unchecked") java.util.Map<String,String> m=(java.util.Map<String,String>)f.get(null);
        System.out.println("  "+w+" => "+m.get(w));
      }catch(Exception e){System.out.println(e);}
    }
  }
}
