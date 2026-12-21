package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** One side of one section. A completed survey may have skipped unsafe terrain,
 * so a seal alone never authorizes a spawn. Inspect actual floor, headroom and ownership. */
final class FrontParty {
    final FrontSector area;
    final FrontPlatoon troops;
    private final int side;
    private final FrontEdge e;
    private final Map<Long,Long> done;
    private final Map<Integer,List<int[]>> routes=new HashMap<>();
    private int turns,chargeLeft,chargeIndex,planned,chargeWork;
    private long chargeUntil,nextWatch,chargeAt;
    private final int[] search=new int[FrontSector.SLOTS];
    int limit;

    FrontParty(FrontSector area,int side,FrontPlatoon troops,Map<Long,Long> done){
        this.area=area;this.side=side;this.troops=troops;this.done=done;e=area.edge();
    }
    private boolean built(int k,int lane){
        long mask=done.getOrDefault(e.key(Math.floorDiv(k,32),side,lane),0L);
        if(lane!=0)return (mask&FrontStrip.seal(lane,FrontPlan.firstStage(lane)))!=0;
        int part=Math.floorMod(k,32)/8;
        return (mask&(17L<<part))!=0;
    }
    private BlockPos floor(ServerLevel l,int k,int m,boolean boards){
        int x=e.x(k,m),z=e.z(k,m);
        var c=CampaignVillages.chunk(l,x,z);
        if(c==null)return null;
        int y=CampaignVillages.surface(l,x,z);
        if(y<=l.getMinBuildHeight() || y+1>=l.getMaxBuildHeight())return null;
        BlockPos p=new BlockPos(x,y,z);
        var b=c.getBlockState(p.below());
        if(!b.getFluidState().isEmpty() || b.getCollisionShape(c,p.below()).isEmpty()
                || !FrontSurvey.grass(c.getBlockState(p)) || !FrontSurvey.grass(c.getBlockState(p.above())))return null;
        if(boards && !b.is(Blocks.SPRUCE_PLANKS) && !b.is(Blocks.DARK_OAK_PLANKS))return null;
        return p;
    }
    private boolean safe(ServerLevel l,CampaignSavedData d,CampaignCityData cd,BlockPos p){
        return safe(l,d,cd,p,side);
    }
    private boolean safe(ServerLevel l,CampaignSavedData d,CampaignCityData cd,BlockPos p,int district){
        if(p==null || !l.getWorldBorder().isWithinBounds(p)
                || !FrontSurvey.inDistrict(d,cd,e,district,p.getX(),p.getZ())
                || (e.drill()?CampaignTerrain.drillProtected(l,p.getX(),p.getZ()):CampaignTerrain.protectedArea(l,p.getX(),p.getZ())))return false;
        for(var player:l.players())if(!player.isSpectator() && player.distanceToSqr(p.getX()+.5,p.getY(),p.getZ()+.5)<36)return false;
        AABB box=new AABB(p.getX()+.15,p.getY(),p.getZ()+.15,p.getX()+.85,p.getY()+1.95,p.getZ()+.85);
        return l.noCollision(box) && l.getEntitiesOfClass(LivingEntity.class,box.inflate(.35)).isEmpty();
    }
    private BlockPos line(ServerLevel l,int k,int lane){
        return built(k,lane)?floor(l,k,FrontPlan.center(e,k,side,lane),true):null;
    }
    boolean trenchAt(ServerLevel l,int k){return line(l,k,0)!=null;}
    private boolean follow(ServerLevel l,List<BlockPos> path,int from,int to){
        int steps=Math.max(1,(Math.abs(to-from)+6)/7);
        for(int j=1;j<=steps;j++){
            int k=from+(to-from)*j/steps;
            if(!built(k,0))return false;
            BlockPos pos=floor(l,k,area.line(k,side),false);
            if(pos==null)return false;
            path.add(pos);
        }
        return true;
    }
    private BlockPos relief(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int k,List<BlockPos> path){
        int strip=Math.floorDiv(k,32);
        for(int offset:new int[]{0,1,-1}){
            int s=strip+offset;
            if(s*32<area.from() || s*32>=area.to() || !built(s*32,3))continue;
            var route=routes.computeIfAbsent(s,i->FrontPlan.relief(e,i,side));
            if(route.isEmpty())continue;
            int back=route.get(route.size()-1)[0],front=route.get(0)[0];
            BlockPos start=line(l,back,1);
            if(!safe(l,d,cd,start))continue;
            path.clear();
            for(int j=route.size()-1;j>=0;j-=5){
                var pt=route.get(j);
                var p=floor(l,pt[0],pt[1],false);
                if(p==null){path.clear();break;}
                path.add(p);
            }
            if(!path.isEmpty() && follow(l,path,front,front) && follow(l,path,front,k))return start;
        }
        // Discontinuous first-stage ditches have no communication trench.
        path.clear();
        for(int distance:new int[]{28,38,23}){
            int m=area.line(k,side)+side*distance;
            var p=floor(l,k,m,false);
            if(p==null || !FrontSurvey.soil(CampaignVillages.state(l,p.below())) || !safe(l,d,cd,p))continue;
            if(follow(l,path,k,k))return p;
        }
        return null;
    }

    private BlockPos arrive(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int k,int distance,List<BlockPos> path){
        if(distance<=28)return relief(l,d,cd,k,path);
        int origin=area.line(k,side);
        int m=origin+side*distance;
        if(!l.isPositionEntityTicking(new BlockPos(e.x(k,m),0,e.z(k,m))))return null;
        BlockPos start=floor(l,k,m,false);
        if(!safe(l,d,cd,start) || !FrontSurvey.soil(CampaignVillages.state(l,start.below())))return null;
        // Feed short goals to the existing path budget. Never request terrain beyond simulation.
        for(int remaining=distance-8;remaining>0;remaining-=8){
            var p=floor(l,k,origin+side*remaining,false);
            if(p==null || !l.isPositionEntityTicking(p) || !FrontSurvey.inDistrict(d,cd,e,side,p.getX(),p.getZ()))return null;
            path.add(p);
        }
        return follow(l,path,k,k)?start:null;
    }

    void update(ServerLevel l,long time,int target){
        limit=area.strength(target);
        if(nextWatch==0)nextWatch=time+100;
        troops.update(l.getGameTime(),time,limit);
    }
    void attack(ServerLevel l,FrontParty other,long time){
        // Simulation distance or incomplete construction can make the planned
        // complement unattainable. Base the wave on actual occupied posts.
        if(chargeLeft>0 || troops.count()<10)return;
        chargeLeft=troops.roster.sortie(troops.count(),other.troops.count(),
                troops.contact(l.getGameTime()) || other.troops.contact(l.getGameTime())
                || (troops.count()>=10 && other.troops.count()>=10),time,side,area.key());
        if(chargeLeft>0){
            // Plan one route at a time under CampaignBudget but leave together.
            chargeUntil=time+Math.min(240,Math.max(100,chargeLeft*16));
            chargeAt=time+Math.min(100,chargeLeft*7);
            chargeIndex=turns;planned=chargeLeft;chargeWork=0;
        }
    }
    private void charge(ServerLevel l,long time){
        if(time>chargeUntil){
            // An unloaded corridor must not monopolise the reinforcement scheduler.
            if(planned==chargeLeft)troops.roster.chargeAfter=time+200;
            chargeLeft=0;return;
        }
        int slot=Math.floorMod(chargeIndex++,limit);
        var s=troops.at(slot);
        if(s==null || !s.isAlive() || s.kind()!=SoldierKind.RIFLE)return;
        int here=e.major(s.getBlockX(),s.getBlockZ());
        if(here!=area.clamp(here) || Math.abs(e.minor(s.getBlockX(),s.getBlockZ())-area.line(here,side))>5)return;
        int k=area.exit(here,side),m=area.line(k,side),w=area.width(k,side);
        List<BlockPos> path=new ArrayList<>();
        if(!follow(l,path,here,k))return;
        // Pass the raised step, then fan out towards the opposing parapet.
        // Never submit a truncated route to the old 18–46 block turnaround.
        for(int r=w;r<=w+1;r++){
            var p=floor(l,k,m-side*r,false);
            if(p==null)return;
            path.add(p);
        }
        int lane=area.clamp(k+slot%7-3);
        int target=area.line(lane,-side);
        int travel=(m-target)*side-7;
        if(travel<12)return;
        int last=w+1;
        for(int r=5;r<travel;r+=7){
            int u=k+(lane-k)*Math.min(r,14)/14;
            var p=floor(l,u,m-side*r,false);
            if(p==null){
                if(r-last>9)return;
                continue;
            }
            if(!l.isPositionEntityTicking(p))return;
            path.add(p);last=r;
        }
        BlockPos finish=null;
        for(int j=0;j<5 && finish==null;j++)finish=floor(l,lane,target+side*(7+j),false);
        if(finish==null || !l.isPositionEntityTicking(finish))return;
        if((m-e.minor(finish.getX(),finish.getZ()))*side>last)path.add(finish);
        if(troops.rush(slot,path,l.getGameTime()+Math.max(0,chargeAt-time))){
            troops.roster.chargeAfter=time+FrontRoster.CHARGE_REST;
            chargeLeft--;
        }
    }
    private boolean resume(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int slot,float yaw){
        var watch=troops.roster.watch;
        if(!watch.known(slot))return false;
        int k=e.major(watch.x(slot),watch.z(slot)),m=e.minor(watch.x(slot),watch.z(slot));
        // Recreate a survivor only inside this battlefield, in a loaded,
        // unoccupied cell on roughly the same surface. Never revive a corpse.
        if(k!=area.clamp(k) || (m-area.line(k,side))*side>6 || (m-area.line(k,-side))*side<0)return false;
        var p=floor(l,k,m,false);
        if(p==null || Math.abs(p.getY()-watch.elevation(slot))>2 || !l.isPositionEntityTicking(p)
                || !safe(l,d,cd,p,m<e.at(k)?-1:1))return false;
        return troops.spawn(l,slot,p,p,yaw,List.of());
    }
    void work(ServerLevel l,CampaignSavedData d,CampaignCityData cd,long time){
        if(chargeLeft>0 && (troops.count()>=limit || (++chargeWork&3)!=0)){charge(l,time);return;}
        // One lookout at a time may approach the firing step even during a lull.
        // The ordinary sight and weapon checks still decide whether he can engage.
        if(time>=nextWatch && troops.count()>=Math.min(10,limit) && !troops.contact(l.getGameTime())){
            nextWatch=time+100;
            int first=Math.floorMod((int)(time/100),limit);
            for(int i=0;i<limit;i++){
                var s=troops.at((first+i)%limit);
                if(s==null || (s.kind()!=SoldierKind.SNIPER && s.kind()!=SoldierKind.LMG))continue;
                int here=e.major(s.getBlockX(),s.getBlockZ());
                if(area.clamp(here)!=here || Math.abs(e.minor(s.getBlockX(),s.getBlockZ())-area.line(here,side))>5)continue;
                int k=area.exit(here,side),m=area.line(k,side);
                List<BlockPos> path=new ArrayList<>();
                if(!follow(l,path,here,k))continue;
                for(int r=area.width(k,side);r<=area.width(k,side)+1;r++){
                    var p=floor(l,k,m-side*r,false);
                    if(p!=null)path.add(p);
                }
                if(path.size()>=3)troops.watch(s,path,l.getGameTime());
                break;
            }
            return;
        }
        if(troops.count()>=limit)return;
        boolean ready=troops.roster.ready(time,limit);
        for(int n=0;n<limit;n++){
            int i=Math.floorMod(turns++,limit);
            boolean replacement=troops.roster.replacement(i);
            if(troops.at(i)!=null || replacement && !ready)continue;
            float yaw=e.alongX()?(side>0?180:0):(side>0?90:-90);
            if(!replacement && resume(l,d,cd,i,yaw))return;
            // Initial guards and already-arrived virtual reinforcements belong
            // at the boards. Only a replacement starts another 250 m approach.
            int distance=replacement?troops.roster.watch.distance(i,time):0;
            int center=area.post(i,limit);
            for(int j=0;j<4;j++){
                // Sweep the entire section on subsequent turns, including real
                // districts with discontinuous boards and partly loaded flanks.
                int span=area.to()-area.from();
                int step=search[i]++%span;
                int shift=step%2==0?step/2:-(step+1)/2;
                int k=area.from()+Math.floorMod(center-area.from()+shift,span);
                var home=line(l,k,0);
                if(!safe(l,d,cd,home) || !l.isPositionEntityTicking(home))continue;
                List<BlockPos> path=new ArrayList<>();
                var start=distance==0?home:arrive(l,d,cd,k,distance,path);
                if(start==null || !l.isPositionEntityTicking(start))break;
                if(troops.spawn(l,i,start,home,yaw,path)){
                    troops.roster.joined(i,time);
                    search[i]=0;
                }
                else continue;
                break;
            }
            return;
        }
    }
}
