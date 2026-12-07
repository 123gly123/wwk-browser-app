import com.wanweiju.browser.*;
import java.util.*;
public class Show {
  public static void main(String[] x) {
    List<OwnSearch.Site> l = OwnSearch.pickSites(12);
    for (int i=0;i<l.size();i++) System.out.println((i+1)+" "+OwnSearch.kindName(l.get(i).kind)+" / "+l.get(i).name);
  }
}
