import com.yourname.radaraddon.campaign.LandingRules;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;

public class LandingChecks {
    static void check(boolean cond){if(!cond)throw new AssertionError();}
    public static void main(String[] args){
        byte[] cells=new byte[81];
        check(LandingRules.shore(cells,9)==-1);
        for(int i=0;i<81;i++)if(i%9<3)cells[i]=1;
        check(LandingRules.shore(cells,9)==39);
        cells[21]=5;
        check(LandingRules.shore(cells,9)==21);
        check(LandingRules.near(196,0,100)&&!LandingRules.near(196,1,100));
        check(LandingRules.remaining(0)==15&&LandingRules.remaining(3)==12&&LandingRules.remaining(15)==0);
        for(int town=0;town<2;town++)for(boolean motor:new boolean[]{true,false}){
            int count=0;
            for(int i=0;i<5;i++){
                var t=SquadTemplate.landing(motor,town,i);
                if(t==null)break;
                if(i==2)check(t==(town==0?SquadTemplate.ANTI_AIR:SquadTemplate.ANTI_TANK));
                count+=t.roster(count).length;
            }
            // The current motor group has 13 seats and the mechanized group has six.
            check(count==(motor?23:21));
        }
        System.out.println("PASS shore, pier, range, party, garrison variants");
    }
}
