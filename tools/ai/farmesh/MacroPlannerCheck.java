import com.yourname.radaraddon.dhground.DhGroundMacroData;
import com.yourname.radaraddon.dhground.DhGroundMacroPlanner;
import java.util.HashSet;

public class MacroPlannerCheck {
    static int n;
    static void check(boolean v){n++;if(!v)throw new AssertionError("case "+n);}
    public static void main(String[] args){
        var p=new DhGroundMacroPlanner();
        var seen=new HashSet<Long>();
        long prev=0;
        // The outer annulus includes candidates rejected by exact camera bounds.
        for(int i=0;i<p.candidateCount();i++){
            var c=p.next(0,0,0,0,0,seen::contains);
            if(c==null)break;
            check(DhGroundMacroPlanner.eligible(c.x(),c.z(),0,0));
            long d2=(long)c.x()*c.x()+(long)c.z()*c.z();
            check(d2>=81&&d2<=2401&&d2>=prev);prev=d2;
            check(seen.add(DhGroundMacroData.key(c.x(),c.z())));
        }
        check(p.next(0,0,0,0,0,seen::contains)==null);
        for(int x=-55;x<=55;x++)for(int z=-55;z<=55;z++)for(int cx:new int[]{-32000,0,31999})for(int cz:new int[]{-32000,0,31999}){
            boolean valid=true;
            long x0=(long)x*16000-cx,z0=(long)z*16000-cz;
            double near=Math.hypot(Math.max(0,Math.max(x0,-x0-16000)),Math.max(0,Math.max(z0,-z0-16000)));
            if(near<128000)valid=false;
            for(int dx:new int[]{0,16000})for(int dz:new int[]{0,16000})if(Math.hypot(x0+dx,z0+dz)>800000)valid=false;
            check(DhGroundMacroPlanner.eligible(x,z,cx,cz)==valid);
        }
        p.clear();
        var first=p.next(0,0,0,0,0,k->false);
        p.miss(first,0);p.reanchor();
        check(!first.equals(p.next(0,0,0,0,1,k->false)));
        p.reanchor();check(first.equals(p.next(0,0,0,0,300_000_000_000L,k->false)));
        for(int i=0;i<10000;i++)p.miss(new DhGroundMacroPlanner.Cell(i,-i),0);
        check(p.missedCount()==8192);
        p.clear();check(p.missedCount()==0);
        for(int i=0;i<10000;i++){
            var c=p.next(1873,-1873,1873*16000,-1873*16000,0,k->false);
            if(c!=null){
                long x=(long)c.x()*DhGroundMacroData.CELL,z=(long)c.z()*DhGroundMacroData.CELL;
                check(x>=-29980000L&&x+16000<=29980000L&&z>=-29980000L&&z+16000<=29980000L);
            }
        }
        System.out.println("MacroPlannerCheck passed "+n+" assertions");
    }
}
