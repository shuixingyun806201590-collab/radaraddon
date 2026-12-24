import java.util.*;
import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.*;

public final class FrontlineChecks {
    private static RemoteBattle row(boolean local, boolean allied, int kit, double x) {
        var r=new RemoteBattle("slot",null,kit<0?RemoteBattle.TANK:RemoteBattle.FOOT,local,x,0,0,
                kit>=0,0,new int[]{SoldierKind.RPG},new int[]{kit});
        if(allied)r.friendlyPost();
        return r;
    }
    static void encounter(boolean side,int kit,boolean local,boolean visible,double range,boolean ready,double damage){
        int[] count={0};
        var shooter=row(local,side,kit,0).magazines(i->ready,i->count[0]++);
        var vehicle=row(local,!side,-1,range);
        var ally=row(false,side,-1,20);
        RemoteBattle.resolve(List.of(shooter,vehicle,ally),(a,b)->{},(a,b)->!visible);
        assert Math.abs(vehicle.loss-damage)<.001 && count[0]==(damage>0?1:0);
        assert ally.loss==0 && shooter.loss==0 && vehicle.credit.isEmpty();
    }
    public static void main(String[] args){
        assert FrontAge.stage(10,10)==1 && FrontAge.stage(10+10*FrontAge.HOUR,10)==2;
        assert FrontSector.SLOTS==70 && FrontArmor.CAP==4;
        int local=0,remote=0,enemySweep=0,mirror=0;
        for(long key=0;key<10000;key++){
            int foes=0;
            for(int n=0;n<4;n++){
                foes+=FrontArmor.grant(key,n,1,60,10,true);
                remote+=FrontArmor.grant(key,n,1,60,10,false);
                mirror+=FrontArmor.grant(key,n,1,10,60,true);
            }
            local+=foes;
            if(foes==4)enemySweep++;
        }
        assert local>remote && remote>20000 && mirror<5000 && enemySweep>0;
        var armor=new FrontArmor();armor.destroyed(3,850);
        var again=new FrontArmor();again.restore(950,armor.timers());
        assert !again.ready(3,6849) && again.ready(3,6850) && again.ready(0,1000);
        var r=new FrontRoster();var saved=new FrontRoster();
        for(int i=0;i<70;i++)r.watch.position(i,23*i,80+i,-i);
        assert r.alive()==70 && r.manned();
        var high=new FrontRoster();high.watch.elevation(69,77);
        assert high.manned();
        high.lost(69,10);
        assert !high.manned();
        r.watch.health(68,7.25f);r.watch.pressure(13,77.5);
        r.lost(64,80);r.lost(69,80);
        saved.restoreLoss(r.missing,r.missingHigh);saved.watch.load(r.watch.save(1000),2000);
        assert saved.alive()==68 && saved.replacement(64) && saved.replacement(69);
        assert !saved.replacement(0) && !saved.replacement(5);
        assert saved.watch.known(69) && saved.watch.z(68)==-68 && saved.watch.health(68)==7.25;
        assert saved.watch.pressure(13)==77.5;
        saved.watch.blast(saved,68,7.5,2001);
        saved.watch.blast(saved,68,200,2001);
        saved.watch.blast(saved,67,2.5,2001);
        assert saved.alive()==67 && saved.replacement(68) && saved.watch.health(67)==17.5;
        assert saved.watch.health(66)==20 && !saved.replacement(66);
        long[] old=new long[162];old[0]=1;old[1]=-1;old[161]=1550;
        var legacy=new FrontWatch();legacy.load(old,1000);
        assert legacy.known(49) && !legacy.known(50) && !legacy.known(69) && legacy.pressure(9)==15.5;
        r.searched=7;
        for(int i=0;i<30;i++)assert !r.consolidate(15,true,false);
        r.searched=15;
        assert !r.consolidate(15,true,true) && !r.consolidate(15,false,false);
        for(int i=0;i<3;i++)assert !r.consolidate(15,true,false);
        assert r.consolidate(15,true,false) && r.secured && !r.consolidate(15,true,false);
        for(boolean side:new boolean[]{true,false})for(int kit:new int[]{0,4}){
            double d=SoldierRocket.reach(kit);
            encounter(side,kit,false,true,d,true,kit==4?33.6:24);
            encounter(side,kit,false,true,d+1,true,0);
            encounter(side,kit,false,true,9,true,0);
            encounter(side,kit,true,true,d,true,0);
            encounter(side,kit,false,false,d,true,0);
            encounter(side,kit,false,true,d,false,0);
        }
        assert SoldierRocket.reload(4)>SoldierRocket.reload(0);
        double[] p=SoldierRocket.intercept(new double[3],new double[]{60,0,0},new double[]{0,0,.3},6);
        assert p[0]==60 && p[2]>3 && Math.abs(p[2]-.3*Math.hypot(p[0],p[2])/6)<1e-6;
        System.out.println("PASS seats=40000 weakerNear="+local+" weakerFar="+remote+" allFour="+enemySweep+" mirror="+mirror+" roster=70 old=50 remote=24");
    }
}
