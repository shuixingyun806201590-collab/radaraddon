package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.RemoteBattle;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** Plain JVM on the development classpath. No world, ship or chunk provider. */
public final class FrontLayerChecks {
    private static int checks;
    private static void check(boolean ok){
        if(!ok)throw new AssertionError("front layer check "+checks);
        checks++;
    }
    public static void main(String[] args){
        var config=new CampaignConfig();
        check(config.get("ground_armor_cap")==3 && config.get("live_limit")==8);
        var obs=new FrontObservation();
        obs.sample(20,config,1,200,40,true,false,false);
        check(obs.ground && FrontLayer.admits(obs.ground,obs.cas,false,220*220));
        check(!FrontLayer.admits(true,false,false,220.01*220.01));
        check(FrontLayer.admits(true,false,true,350*350));
        check(!FrontLayer.admits(true,false,true,350.01*350.01));
        obs.sample(40,config,1,649,500,true,true,false);
        check(obs.cas && !obs.ground && FrontLayer.admits(obs.ground,obs.cas,true,650*650));
        check(!FrontLayer.admits(false,true,true,651*651));
        obs.sample(60,config,1,650,650,true,true,false);
        check(obs.cas);
        obs.sample(80,config,1,650,651,true,true,false);
        check(!obs.cas);
        int pass=0;
        for(int t=0;t<=60;t+=20){
            var direct=t==0?new FrontObservation():obs;
            direct.sample(200+t,config,2,230,450,true,true,false);
            if(direct.cas)pass++;
            check(direct.cas==(t>=60));
            obs=direct;
        }
        check(pass==1);
        obs.sample(300,config,2,230,450,true,true,true);
        check(obs.cas && !obs.ground);
        obs.sample(320,config,2,230,450,true,false,false);
        check(obs.cas);
        obs.sample(340,config,2,651,40,true,false,false);
        check(!obs.ground&&!obs.cas);
        check(!FrontLayer.admits(false,false,true,0));
        check(FrontLayer.FLAK==450);
        for(int sectors=1;sectors<=18;sectors++)for(int room=0;room<=24;room++){
            int total=0;
            for(int rank=0;rank<sectors;rank++){
                int n=FrontArmor.seats(rank,sectors,room);
                check(n>=0 && n<=2 && (n>=1)==(rank<room));
                if(room<=sectors)check(n<=1);
                total+=n;
            }
            check(total==Math.min(sectors*2,room));
        }
        check(FrontArmor.seats(0,2,3)==2 && FrontArmor.seats(1,2,3)==1);
        check(FrontArmor.seats(0,1,0)==0 && FrontArmor.seats(1,1,3)==0);
        var models=new HashSet<String>();
        for(int rank=0;rank<8;rank++){
            int served=0;
            for(int cycle=0;cycle<8;cycle++){
                int n=FrontArmor.allocation(rank,8,3,cycle*FrontArmor.RESPAWN);
                check(n==FrontArmor.allocation(rank,8,3,(cycle+1)*FrontArmor.RESPAWN-1));
                served+=n;
            }
            check(served==3);
            models.add(FrontArmor.standard(123L+rank,rank%4));
        }
        check(models.equals(Set.of("n54","ifv8")));
        var line=new FrontTanks();
        var hull=new FrontHull(true,new BlockPos(-120,77,16),30);
        hull.model="ifv8";line.parked[1]=hull;
        line.parked[2]=new FrontHull(false,new BlockPos(-121,77,16),1);
        var stored=FrontTanks.load(line.save(13),45);
        check(stored.physical()==0 && !stored.allocated());
        check(stored.parked[1].token.equals(hull.token) && stored.parked[1].model.equals("ifv8"));
        check(Math.abs(stored.parked[1].loss-30)<1e-4 && stored.parked[2].model.equals("n54"));
        var legacy=hull.save(0);legacy.putString("armorModel","invalid");
        check(FrontHull.load(legacy).model.equals("n54"));
        var plan=new FrontArmor();
        plan.destroyed(0,150);
        var restored=new FrontArmor();
        restored.restore(620,plan.timers());
        check(!restored.ready(0,1349) && restored.ready(0,1350) && restored.ready(1,620));
        restored.restore(620,new long[]{6150,810});
        check(!restored.ready(0,1819) && restored.ready(0,1820) && restored.ready(1,810));
        int lo=1201,hi=0;
        for(long t=0;t<6000;t++){
            int cadence=FrontLayer.interval(52,t);
            check(cadence>=600 && cadence<=1200);
            lo=Math.min(lo,cadence);hi=Math.max(hi,cadence);
        }
        check(lo==600 && hi==1200);
        for(var edge:new FrontEdge[]{new FrontEdge(0,1,-768,0,768,0,1,3,true),
                new FrontEdge(0,1,-256,-256,256,256,-1,14,true),
                new FrontEdge(0,1,10,-512,10,512,-1,15,true)}){
            var area=FrontSector.at(edge,10);
            int k=area.clamp(10);
            int n=area.line(k,edge.home());
            double x=edge.x(k,n)+.5,z=edge.z(k,n)+.5;
            check(FrontLayer.project(area,k,x,z,0).distanceSq==0);
            var sectors=new CampaignFronts();
            var at=new Vec3(x,620,z);
            check(FrontBattle.nearest(at,sectors,List.of(edge),650)==null);
            sectors.capture(edge.held());
            check(FrontBattle.nearest(at,sectors,List.of(edge),650)!=null);
            var low=FrontBattle.nearest(new Vec3(x,60,z),sectors,List.of(edge),650);
            check(low.distanceSq==FrontBattle.nearest(at,sectors,List.of(edge),650).distanceSq);
            check(sectors.physicalInfantry()==0 && sectors.physicalArmor()==0);
            // A redraw must keep both halves of a held edge, not retire all but its first sector.
            var bounds=FrontSector.window(edge);
            var saves=new ListTag();
            saves.add(line.save(FrontSector.at(edge,bounds.from()).key()));
            saves.add(line.save(FrontSector.at(edge,bounds.to()-1).key()));
            var tag=new CompoundTag();
            tag.put("armor",saves);
            sectors.battle.load(tag,60);
            sectors.battle.reconcile(List.of(edge));
            sectors.battle.save(tag,80);
            var kept=tag.getList("armor",Tag.TAG_COMPOUND);
            check(kept.size()==2);
            for(int i=0;i<kept.size();i++)check(kept.getCompound(i).getList("parked80",Tag.TAG_COMPOUND).size()==2);
            check(FrontLayer.project(area,k,x+edge.x(700,0),z+edge.z(700,0),650)==null);
            for(int range:new int[]{220,350,650}){
                int side=edge.home();
                check(FrontLayer.project(area,k,x+edge.x(0,side*range),z+edge.z(0,side*range),range)!=null);
                check(FrontLayer.project(area,k,x+edge.x(0,side*(range+1)),z+edge.z(0,side*(range+1)),range)==null);
            }
            var rosters=new HashMap<Long,FrontRoster>();
            for(int sign:new int[]{edge.home(),-edge.home()}){
                var team=new FrontRoster();
                for(int i=0;i<5;i++)team.watch.position(i,edge.x(k,n),60,edge.z(k,n));
                if(sign==edge.home())for(int i=0;i<5;i++)team.lost(i,0);
                rosters.put(edge.key(Math.floorDiv(area.from(),32),sign,71),team);
            }
            var standby=new FrontReserve();
            standby.section(area,rosters);
            var frames=new ArrayList<RemoteBattle>();
            standby.sample(frames);
            check(frames.size()==1 && standby.remoteSectors().contains(area));
        }
        System.out.println("FrontLayerChecks passed "+checks);
    }
}
