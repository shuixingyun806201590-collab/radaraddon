import com.yourname.radaraddon.client.RadioSelection;
import java.util.*;

public final class RadioSelectionChecks {
    static int n;
    static void expect(boolean ok) {
        if(!ok)throw new AssertionError("case "+(n+1));
        n++;
    }
    public static void main(String[] args) {
        RadioSelection s=new RadioSelection();
        var all=Set.of("F1","F2","T3");
        expect("*".equals(s.encode(all)));
        expect(s.pick(List.of("F1"),false,true));
        expect(s.pick(List.of("T3"),true,true));
        expect("F1,T3".equals(s.encode(all)));
        s.cycle(3);expect(s.includes("F1",1) && !s.includes("T3",2));
        s.cycle(3);expect(!s.includes("F1",1) && s.includes("T3",2));
        s.cycle(3);expect(s.includes("F1",1) && s.includes("T3",2));
        expect(s.shortcut(1,true));
        expect(s.pick(List.of("F1","F2"),true,false) && s.size()==3);
        expect(s.pick(List.of("F1"),true,true) && !s.contains("F1"));
        expect(s.shortcut(1,false) && s.size()==2);
        expect(s.encode(Set.of("F1"))==null);
        expect(!s.pick(List.of("1","2","3","4","5","6","7","8","9"),false,false));
        expect("F1,T3".equals(s.encode(all)));
        expect(!s.shortcut(2,false));
        s.restore(List.of(),true);
        expect(s.encode(all)==null);
        s.clear();
        expect(s.automatic() && "*".equals(s.encode(all)));
        List<String> foot=List.of("F1","F2");
        s.pick(foot,false,false);
        s.cycle(1,foot);expect(s.includes("F1",1) && !s.includes("F2",1));
        s.cycle(1,foot);expect(!s.includes("F1",1) && s.includes("F2",1));
        s.cycle(1,foot);expect(s.includes("F1",1) && s.includes("F2",1));
        expect(s.shortcut(2,true) && s.matches(2));
        s.pick(List.of("T3"),false,false);
        expect(!s.recall(2,true,Set.of("F1","T3")) && "T3".equals(s.encode(all)));
        expect(s.recall(2,true,all) && s.size()==3 && !s.matches(2));
        s.cycle(3,foot);expect(s.focus()==1 && s.includes("F1",1) && s.includes("F2",1));
        expect(s.recall(2,false,all) && s.focus()==0 && s.matches(2));
        List<int[]> placed=new ArrayList<>();
        for(int i=0;i<8;i++) {
            int[] p=RadioSelection.position(100,100,placed);
            expect(placed.stream().noneMatch(q->Math.abs(p[0]-q[0])<19 && Math.abs(p[1]-q[1])<19));
            placed.add(p);
        }
        System.out.println("PASS radio selection: "+n+" checks");
    }
}
