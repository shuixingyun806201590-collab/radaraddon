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
    private final FrontEscort escort=new FrontEscort();
    private final int aheadX,aheadZ;
    private int turns,chargeLeft,chargeIndex,planned,chargeWork;
    private long chargeUntil,nextWatch,chargeAt;
    private final int[] search=new int[FrontSector.SLOTS];
    int limit;

    FrontParty(FrontSector area,int side,FrontPlatoon troops,Map<Long,Long> done){
        this.area=area;this.side=side;this.troops=troops;this.done=done;e=area.edge();
        int u=FrontApproach.rearMajor(e,area.from(),side)-area.from();
        int v=FrontApproach.rearMinor(area,area.from(),side)-area.line(area.from(),side);
        aheadX=-e.x(u,v)/15;aheadZ=-e.z(u,v)/15;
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
    // First arrivals, physical replacements and re-materialised survivors all
    // enter through the same rear line. Preserve the slot's HP, not a spawn
    // permission at the last casualty, the firing step or no man's land.
    private BlockPos arrive(ServerLevel l,CampaignSavedData d,CampaignCityData cd,int k,BlockPos home,List<BlockPos> path){
        int u=FrontApproach.rearMajor(e,k,side),m=FrontApproach.rearMinor(area,k,side);
        int x=e.x(u,m),z=e.z(u,m);
        BlockPos rear=new BlockPos(x,0,z);
        if(!l.getWorldBorder().isWithinBounds(rear) || !FrontSurvey.inDistrict(d,cd,e,side,x,z))return null;
        if(!l.isPositionEntityTicking(rear)){
            escort.request(l,x,z,l.getGameTime());
            return null;
        }
        BlockPos start=floor(l,u,m,false);
        if(!safe(l,d,cd,start) || !FrontSurvey.soil(CampaignVillages.state(l,start.below())))return null;
        // Keep only XZ waypoints. FrontMarch looks up the current surface
        // immediately before walking a leg, inside its rolling window.
        int goal=e.minor(home.getX(),home.getZ());
        for(int i=1;i<30;i++){
            int a=u+(k-u)*i/30,b=m+(goal-m)*i/30;
            int px=e.x(a,b),pz=e.z(a,b);
            if(!FrontSurvey.inDistrict(d,cd,e,side,px,pz))return null;
            path.add(new BlockPos(px,home.getY(),pz));
        }
        path.add(home);
        return start;
    }
    void close(ServerLevel l){
        troops.close();
        escort.close(l);
    }
    private void escort(ServerLevel l,long now){
        for(int i=0;i<limit;i++){
            var s=troops.at(i);
            if(s==null || !s.isAlive())continue;
            int x=s.getBlockX(),z=s.getBlockZ(),k=e.major(x,z),m=e.minor(x,z);
            // A post at the firing step already uses the normal local simulation.
            if((m-area.line(area.clamp(k),side))*side<=10)continue;
            escort.request(l,x,z,now);
            escort.request(l,x+aheadX,z+aheadZ,now);
        }
    }

    void update(ServerLevel l,long time,int target){
        limit=area.strength(target);
        if(nextWatch==0)nextWatch=time+100;
        troops.update(l.getGameTime(),time,limit);
        escort(l,l.getGameTime());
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
            float yaw=(float)Math.toDegrees(Math.atan2(-aheadX,aheadZ));
            int center=area.post(i,limit);
            for(int j=0;j<4;j++){
                // Sweep the entire section on subsequent turns, including real
                // districts with discontinuous boards and partly loaded flanks.
                int span=area.to()-area.from();
                int step=search[i]++%span;
                int shift=step%2==0?step/2:-(step+1)/2;
                int k=area.from()+Math.floorMod(center-area.from()+shift,span);
                // A player standing at the rear may have no firing step simulated.
                if(built(k,0)){
                    int m=area.line(k,side),x=e.x(k,m),z=e.z(k,m);
                    if(!l.isPositionEntityTicking(new BlockPos(x,0,z))){
                        escort.request(l,x,z,l.getGameTime());
                        continue;
                    }
                }
                var home=line(l,k,0);
                if(!safe(l,d,cd,home) || !l.isPositionEntityTicking(home))continue;
                List<BlockPos> path=new ArrayList<>();
                var start=arrive(l,d,cd,k,home,path);
                if(start==null || !l.isPositionEntityTicking(start))continue;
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
