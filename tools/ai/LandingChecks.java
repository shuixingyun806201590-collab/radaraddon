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
        check(LandingRules.near(300,0,100)&&!LandingRules.near(300,1,100));
        check(LandingRules.standing(true,false,false,false));
        check(!LandingRules.standing(false,false,false,false));
        check(!LandingRules.standing(true,true,false,false));
        check(!LandingRules.standing(true,false,true,false));
        check(!LandingRules.standing(true,false,false,true));
        int[] made={0};
        LandingRules.search(.5,64,.5,0,1,2,(x,y,z)->{
            check(Math.abs(y-64)<=2 && z>=4 && z<=14);
            if(x!=0 || !(z==4 && y==66 || z==14 && y==62))return false;
            made[0]++;
            return true;
        });
        check(made[0]==2);
        int[] calls={0};
        LandingRules.search(-.5,64,-.5,-1,0,1,(x,y,z)->{
            check(x!=-1 || z!=-1);
            if(x<=-5){ calls[0]++;return false; }
            check(calls[0]>0 && Math.abs(x+1)<=2 && Math.abs(z+1)<=2);
            if(x==0 && y==64 && z==-1){made[0]++;return true;}
            return false;
        });
        check(made[0]==3);
        LandingRules.search(.5,64,.5,1,0,0,(x,y,z)->{throw new AssertionError();});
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
        System.out.println("PASS shore, pier, 200-block buffer, wading, 4-14 search, +/-2 relief, fallback, party, garrison variants");
    }
}
