import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.SiegeStrength;
import java.util.*;

public class FrontBattleCheck {
    public static void main(String[] args){
        int enabled=0,added=0,home=0,away=0,paths=0;
        for(int seed=0;seed<65536;seed++){
            var e=new FrontEdge(3,7,-512,0,512,seed%1025-512,seed%2==0?1:-1,seed);
            var s=FrontSector.at(e,-451);
            assert s!=null && s.strength(15)==15 && s.strength(50)==50;
            assert s.equals(FrontSector.at(e,-450));
            assert new HashSet<>(List.of(s,FrontSector.at(e,-450))).size()==1;
            int a=s.tanks(true,.125),b=s.tanks(false,.125);
            assert a+b<=3 && ((a==0)==(b==0));
            int[] seats=new int[2];
            for(int i=0;i<FrontArmor.CAP;i++){
                int side=FrontArmor.side(i,a,b);
                if(side>=0)seats[side]++;
                assert side<0 || side==FrontArmor.side(i,s.tanks(true,1),s.tanks(false,1));
            }
            assert seats[0]==a && seats[1]==b;
            if(a+b>0){enabled++; if(a==2)home++; if(b==2)away++;}
            if(s.tanks(false,.5)>b)added++;
            var p=new FrontPressure(seed);
            p.update(0);
            assert Math.abs(p.multiplier(false)-.2)<.04;
            assert p.rate(true)/p.rate(false)>.83 && p.rate(true)/p.rate(false)<1.18;
            if(seed<1024){
                for(int side:new int[]{-1,1}){
                    int k=s.exit(s.from()+8,side);
                    assert k>=s.from() && k<s.from()+32;
                    List<int[]> route=FrontPlan.relief(e,s.from()/32,side);
                    if(route.isEmpty())continue;
                    paths++;
                    assert route.size()>15;
                    for(int i=1;i<route.size();i++){
                        int[] u=route.get(i-1),v=route.get(i);
                        assert Math.abs(u[0]-v[0])+Math.abs(u[1]-v[1])==1;
                    }
                }
            }
        }
        assert enabled>7700 && enabled<8600 && added>23000 && home>1700 && away>1700;
        var armor=new FrontArmor();armor.destroyed(2,700);
        assert !armor.ready(2,6699) && armor.ready(2,6700) && armor.ready(1,701);
        armor.destroyed(0,900);armor.destroyed(1,1200);
        for(int n=0;n<20;n++){
            var next=new FrontArmor();next.restore(1250+n,armor.timers());armor=next;
            assert armor.ready(2,6700) && !armor.ready(0,6899) && !armor.ready(1,7199);
            assert armor.ready(0,6900) && armor.ready(1,7200);
        }
        assert FrontArmor.side(2,2,2)==0 && FrontArmor.side(3,2,2)==1 && FrontArmor.side(3,1,2)==-1;
        var roster=new FrontRoster();
        for(int i=0;i<50;i++)roster.lost(i,1000);
        assert Long.bitCount(roster.missing)==50 && !roster.ready(1399,15);
        for(int i=0;i<5;i++){
            assert roster.ready(1400+6*i,15);
            roster.joined(i,1400+6*i);
            assert !roster.ready(1405+6*i,15);
        }
        assert !roster.ready(1799,15) && roster.ready(1800,15);
        assert roster.sortie(20,20,true,0,-1,0)==8 && roster.sortie(50,50,true,700,1,0)==15;
        assert roster.sortie(20,20,true,0,1,0)==0 && roster.sortie(20,20,true,700,-1,0)==0;
        assert roster.sortie(8,6,true,0,-1,0)==0 && roster.sortie(20,45,true,0,-1,0)==0;
        assert roster.assault(15,10,true,0)==6 && roster.assault(15,12,true,0)==0;
        assert roster.assault(15,10,false,0)==0 && roster.assault(50,49,true,0)==0;
        roster.chargeAfter=500;
        assert roster.assault(15,9,true,499)==0;
        for(int i=1;i<100;i++){
            double d=i/100.;
            assert FrontPressure.pulse(d)>=0 && FrontPressure.pulse(d)<=1;
            assert (FrontPressure.pulse(d)>FrontPressure.pulse(d-.01))==(i<=12);
        }
        var fast=new FrontPressure(0);var slow=new FrontPressure(0);var baseline=new FrontPressure(0);
        for(int i=0;i<30;i++){fast.kill(72000-20*i);slow.kill(72000-1800*i);}
        for(var p:List.of(fast,slow,baseline))p.update(72000);
        assert fast.intensity()>slow.intensity() && fast.strength()==70;
        assert fast.rate(true)<baseline.rate(true) && fast.rate(false)>baseline.rate(false);
        assert fast.multiplier(true)<baseline.multiplier(true) && fast.multiplier(false)>baseline.multiplier(false);
        assert fast.tankChance()>slow.tankChance();
        fast.update(144000);
        assert fast.kills()==0;
        SiegeStrength wave=new SiegeStrength();
        assert wave.due(0,15,15,1200)==0 && wave.due(599,12,15,1200)==0;
        assert wave.due(600,12,15,2400)==0 && wave.due(1799,12,15,2400)==0;
        assert wave.due(1800,12,15,2400)==3;
        int pulses=0;
        for(int i=5;i<=900;i+=5)if(SiegeStrength.window(i,180))pulses++;
        assert pulses==100;
        System.out.println("PASS sectors=65536 tanks="+enabled+" high_extra="+added+" relief="+paths+" director="+pulses);
    }
}
