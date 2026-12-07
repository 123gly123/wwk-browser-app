import com.wanweiju.browser.*;
public class P { public static void main(String[] a){
  String[][] cases={
   {"github.com","/torvalds/linux","Linux · GitHub",
    "You can clone this repository to your local machine."},
   {"github.com","/facebook/react/issues","Issues · GitHub",
    "There are no open issues in this repository."},
   {"github.com","/facebook/react/pulls","Pull requests · GitHub",
    "Click New pull request to compare changes across branches."},
   {"github.com","/facebook/react","GitHub",
    "Please sign in to star this repository."},
   {"github.com","/facebook/react/blob/main/README.md","README",
    "This branch is 3 commits ahead of main."},
   {"github.com","/facebook/react","GitHub",
    "git clone https://github.com/facebook/react.git && cd react && npm install"},
   {"news.example.com","/world","News",
    "There are no open issues in this repository."},
   {"github.com","/facebook/react","GitHub",
    "No results found for your query."},
   {"github.com","/facebook/react","GitHub",
    "If you find a bug, please report an issue with a minimal reproduction."},
   {"github.com","/facebook/react","GitHub",
    "React is a JavaScript library for building user interfaces."},
  };
  for(String[] c:cases){
    Translator.Ctx x=new Translator.Ctx(c[0],c[1],c[2]);
    System.out.println("["+c[0]+c[1]+"]\n  EN: "+c[3]+"\n  ZH: "+Translator.translate(c[3],x));
  }
  System.out.println("\n词库 "+Lexicon.size()+" | 领域 "+Lexicon.GIT.size()+" | 短语 "+Lexicon.PHRASES.size());
}}
