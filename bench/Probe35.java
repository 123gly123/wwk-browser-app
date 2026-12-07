import com.wanweiju.browser.*;
public class Probe35 {
  static void p(String s){ System.out.println("  "+s); }
  public static void main(String[] a){
    Translator.Ctx c=new Translator.Ctx("github.com","/login","Sign in to GitHub · GitHub");
    String[] en={"Sign in to GitHub","Username or email address","Password","Forgot password?",
      "Sign in","New to GitHub?","Create an account","Sign up","Remember me","Show more",
      "There are no open issues in this repository.","You can clone this repository to your local machine.",
      "Click New pull request to compare changes across branches."};
    p("UI 表 "+Bilingual.uiSize()+" 条 / 中文词表 "+Bilingual.zhWordSize()+" 条");
    p("--- EN -> ZH ---");
    for(String s:en) p(s+"  =>  "+Bilingual.translate(s,Bilingual.EN2ZH,c));
    p("--- ZH -> EN ---");
    String[] zh={"登录 GitHub","用户名或邮箱地址","忘记密码？","创建账户","刚接触 GitHub？",
      "你可以克隆此仓库到你的本地机器。","此仓库中没有待处理议题。"};
    for(String s:zh) p(s+"  =>  "+Bilingual.translate(s,Bilingual.ZH2EN,c));
    p("--- 保护（两方向原样）---");
    String[] keep={"ghp_1234567890abcdefgh","@octocat","README.md","a1b2c3d4e5f6","******","v1.2.3"};
    for(String s:keep) p(s+" => en2zh:"+Bilingual.translate(s,Bilingual.EN2ZH,c)+" | zh2en:"+Bilingual.translate(s,Bilingual.ZH2EN,c));
    p("--- 严格模式 ---");
    p("Forgot password? strict => "+Bilingual.translate("Forgot password?",Bilingual.EN2ZH,c,true));
    p("--- 导入开源词库 ---");
    Bilingual.clearUser();
    p("导入 "+Bilingual.importTxt("# c\n中文词=custom term\nrepository=我的仓库\n")+" 条");
    p("repository => "+Bilingual.translate("repository",Bilingual.EN2ZH,c));
    p("中文词 => "+Bilingual.translate("中文词",Bilingual.ZH2EN,c));
    Bilingual.clearUser();
    p("--- OpenTranslate.buildUrl ---");
    try { p(OpenTranslate.buildUrl("https://x/translate?q={q}&source={from}&target={to}","Hello world",Bilingual.EN2ZH,c)); }
    catch(Exception e){ p("ERR "+e); }
    p("firstString: "+OpenTranslate.firstString("{\"translatedText\":\"你好 \\\"世界\\\"\"}"));
  }
}
