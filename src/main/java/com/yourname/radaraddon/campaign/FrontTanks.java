package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One engagement per physical section, including its independent destroyed-vehicle clocks. */
final class FrontTanks {
    final FrontArmor plan=new FrontArmor();
    private final FrontTank[] slots=new FrontTank[FrontArmor.CAP];
    final FrontHull[] parked=new FrontHull[FrontArmor.CAP];
    private boolean retiring;
    void retire(){retiring=true;java.util.Arrays.fill(parked,null);observe(null,null);}
    FrontHull remote(int i){return slots[i]==null && observer==null?parked[i]:null;}
    void damage(int i,double hit,long now){
        var v=remote(i);
        if(v==null || !(hit>0))return;
        v.loss+=hit;
        if(v.loss>=FrontHull.MAX){
            parked[i]=null;plan.destroyed(i,now);arrivals[i].restore(0);pads[i]=null;
        }
    }
    private final BlockPos[] pads=new BlockPos[FrontArmor.CAP];
    private final int[] attempts=new int[FrontArmor.CAP];
    private final FrontTankMarch[] arrivals=new FrontTankMarch[FrontArmor.CAP];
    private final long[] padAt=new long[FrontArmor.CAP];
    private String waiting="";
    FrontTanks(){
        java.util.Arrays.setAll(arrivals,i->new FrontTankMarch());
    }
    String status(ServerLevel l){
        StringBuilder text=new StringBuilder();
        for(int i=0;i<2;i++){
            var v=slots[i];
            if(v!=null && v.present(l))continue;
            if(text.length()>0)text.append("，");
            text.append(i==0?"我":"敌");
            if(v!=null)text.append(v.build==null?"等车体加载":"装配中");
            else if(!plan.ready(i,l.getGameTime()))text.append("战损补车中");
            else if(pads[i]!=null)text.append("落点就绪");
            else if(parked[i]!=null)text.append("恢复原车，寻找安全地面");
            else if(!waiting.isEmpty())text.append(waiting);
            else if(arrivals[i].remaining()>16)text.append("行军余").append(arrivals[i].remaining()).append("米");
            else text.append("查找安全地面 ").append(attempts[i]);
        }
        return text.length()==0?"":"（"+text+"）";
    }
    private long retry;
    private int turn,passTurn;
    private ServerPlayer observer;
    private String team;
    private FrontParty[] parties;

    CompoundTag save(long key){
        CompoundTag t=new CompoundTag();
        t.putLong("section",key);
        long[] due=plan.timers();
        ListTag hulls=new ListTag();
        for(int i=0;i<slots.length;i++)if(slots[i]!=null){
            if(slots[i].death>=0)due[i]=slots[i].death+FrontArmor.RESPAWN;
            else hulls.add(slots[i].save(i));
        }
        ListTag remote=new ListTag();
        for(int i=0;i<slots.length;i++)if(parked[i]!=null)remote.add(parked[i].save(i));
        t.put("parked80",remote);
        int[] approach=new int[slots.length];
        for(int i=0;i<slots.length;i++)approach[i]=arrivals[i].elapsed();
        t.putIntArray("march80",approach);
        t.putLongArray("due",due);
        t.put("hulls",hulls);
        return t;
    }
    static FrontTanks load(CompoundTag t,long now){
        var row=new FrontTanks();
        row.plan.restore(now,t.getLongArray("due"));
        int[] approach=t.getIntArray("march80");
        for(int i=0;i<Math.min(approach.length,row.slots.length);i++)row.arrivals[i].restore(approach[i]);
        for(Tag raw:t.getList("hulls",Tag.TAG_COMPOUND)){
            var h=(CompoundTag)raw;
            int i=h.getInt("slot");
            if(i>=0 && i<row.slots.length)row.slots[i]=FrontTank.load(h);
        }
        for(Tag raw:t.getList("parked80",Tag.TAG_COMPOUND)){
            var saved=(CompoundTag)raw;
            int i=saved.getInt("slot");
            if(i<0 || i>=row.slots.length || !row.plan.ready(i,now))continue;
            var v=FrontHull.load(saved);
            if(v==null || i<2 && v.home!=(i==0))continue;
            row.parked[i]=v;row.arrivals[i].restore(Integer.MAX_VALUE);
        }
        return row;
    }
    void markDrill(){
        for(var v:slots)if(v!=null)v.drill=true;
    }
    String remoteStatus(){
        int home=0,away=0;
        for(var v:parked)if(v!=null){if(v.home)home++;else away++;}
        return home+away==0?"":" · 远距 N-54 我 "+home+" 敌 "+away;
    }
    boolean occupied(){
        for(var tank:slots)if(tank!=null)return true;
        return false;
    }
    int count(ServerLevel l,boolean home){
        int count=0;
        for(var v:slots)if(v!=null && v.home==home && v.present(l))count++;
        return count;
    }
    void observe(ServerPlayer viewer,FrontParty[] pair){
        if(viewer!=null)retiring=false;
        observer=viewer;parties=pair;
        team=viewer==null?null:TaovFactionBridge.teamKey(viewer);
    }
    boolean maintain(ServerLevel l,long time){
        boolean watching=observer!=null && observer.isAlive() && !observer.isSpectator() && observer.serverLevel()==l;
        boolean keep=watching;
        for(int i=0;i<slots.length;i++){
            var v=slots[i];
            boolean entering=v!=null && !v.crossed;
            if(v!=null && v.finished(l,watching,watching?observer.getUUID():null,team)){
                if(v.drill)com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.release(l,v.token);
                if(v.lost)plan.destroyed(i,v.death>=0?v.death:time);
                if(v.lost || retiring){
                    parked[i]=null;arrivals[i].restore(0);
                }else if(v.parked!=null){
                    parked[i]=v.parked;arrivals[i].restore(Integer.MAX_VALUE);attempts[i]=0;
                }else if(v.fielded && !v.restoring)arrivals[i].restore(0);
                slots[i]=null;
                retry=time+20;
            }
            if(slots[i]!=null && slots[i].fielded && slots[i].present(l) && parked[i]!=null){
                parked[i].restore(l,slots[i]);
                parked[i]=null;
            }
            if(parked[i]!=null)keep=true;
            if(entering && watching && slots[i]!=null && v.crossed && parties!=null){
                int side=v.home?0:1;
                parties[side].attack(l,parties[1-side],time);
            }
            if(slots[i]!=null || !plan.ready(i,time))keep=true;
            if(watching && slots[i]==null && plan.ready(i,time))arrivals[i].update(time);
            else arrivals[i].pause();
        }
        if(!watching){
            observe(null,null);java.util.Arrays.fill(pads,null);
            waiting="";
        }
        return keep;
    }

    // One candidate per construction slice, only over the already simulated terrain.
    private boolean advance(ServerLevel l,FrontSector area,FrontTank v){
        // FrontTank.nextOrder and searchAt are world ticks, unlike the front's
        // paused reinforcement clock. Mixing clocks stranded old saves after a retry.
        long time=l.getGameTime();
        if(v==null || !v.present(l) || v.goal!=null || time<v.searchAt)return false;
        var ship=VsPhysics.loadedShipById(l,v.id);
        var bp=GroundTankSpawner.blueprint(l,"n54");
        if(ship==null || bp==null)return false;
        var p=VsPhysics.worldPos(ship);
        if(!CampaignIntel.inWorld(p))return false;
        var edge=area.edge();
        int side=v.home?edge.home():-edge.home();
        int base=edge.major((int)Math.floor(p.x),(int)Math.floor(p.z));
        int half=width(bp)+1;
        int k=FrontPass.candidate(base,v.attempt++,area.from(),area.to(),half);
        v.searchAt=time+5;
        if(v.attempt>18){v.attempt=0;v.searchAt=time+120;}
        // A flank can be just outside a short edge. Anchor its depth inside the actual boundary.
        int anchor=Math.max(edge.lo(),Math.min(edge.hi()-1,k));
        int start=area.line(anchor,side)+side*18,end=edge.at(anchor);
        int minor=edge.minor((int)Math.floor(p.x),(int)Math.floor(p.z));
        if(v.crossed){
            // Probe towards the opposing lip, not back towards the rally point.
            start=minor;
            end=area.line(anchor,-side)+side*16;
            if((minor-end)*side>28)end=minor-side*28;
            if((minor-end)*side<8){
                v.searchAt=time+120;
                return true;
            }
        }
        var q=new BlockPos.MutableBlockPos();
        FrontPass.Floor surface=(major,m)->{
            int x=edge.x(major,m),z=edge.z(major,m);
            if(!l.isPositionEntityTicking(q.set(x,0,z)) || !l.getWorldBorder().isWithinBounds(q))return FrontPass.UNKNOWN;
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)return FrontPass.UNKNOWN;
            int y=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x&15,z&15);
            if(y<=l.getMinBuildHeight() || y+bp.size.getY()>=l.getMaxBuildHeight())return FrontPass.UNKNOWN;
            var floor=chunk.getBlockState(q.set(x,y,z));
            return floor.getFluidState().isEmpty() && floor.isFaceSturdy(chunk,q,net.minecraft.core.Direction.UP)
                    ?y:FrontPass.UNKNOWN;
        };
        if(FrontPass.clear(k,start,end,half,surface)){
            var dest=new BlockPos(edge.x(k,end),0,edge.z(k,end));
            v.goal=v.crossed?dest:new BlockPos(edge.x(k,start),0,edge.z(k,start));
            v.crossing=v.crossed?null:dest;
        }else if(v.attempt==0){
            // No straight lane. Try a short, loaded lateral move and search again from there.
            int sign=((time/120+v.id)&1)==0?1:-1;
            for(int dir: new int[]{sign,-sign}){
                int flank=base+dir*16;
                if(Math.abs(area.clamp(flank)-flank)>half+1)continue;
                if(!FrontPass.clear(minor,base,flank,half,(m,j)->surface.height(j,m)))continue;
                v.goal=new BlockPos(edge.x(flank,minor),0,edge.z(flank,minor));
                break;
            }
        }
        return true;
    }
    boolean work(ServerLevel l,CampaignSavedData d,CampaignCityData cd,long time){
        if(observer==null || time<retry || !observer.isAlive()
                || observer.serverLevel()!=l || observer.isSpectator())return false;
        if(team==null || team.isBlank()){waiting="等待阵营";return false;}
        waiting="";
        var section=parties[0].area;
        int ours=section.tanks(true,1),theirs=section.tanks(false,1);
        for(var v:slots)if(v!=null && v.build!=null && !GroundTankSpawner.done(v.build))return false;
        // Rotate probes and reserve alternate grants for deployment and replacements.
        if((passTurn++&1)==0){
            int first=Math.floorMod(passTurn/2,slots.length);
            for(int j=0;j<slots.length;j++)
                if(advance(l,section,slots[(first+j)%slots.length]))return true;
        }
        for(int n=0;n<slots.length;n++){
            int i=Math.floorMod(turn++,slots.length);
            int side=FrontArmor.side(i,ours,theirs);
            if(side<0 || slots[i]!=null || !plan.ready(i,time))continue;
            if(i==2 && (slots[0]==null && plan.ready(0,time) || slots[1]==null && plan.ready(1,time)))continue;
            if((d.enabled || !section.edge().drill()) && !CampaignRoadQuery.planningReady(l)){
                waiting="等路网";return false;
            }
            var bp=GroundTankSpawner.blueprint(l,"n54");
            if(bp==null || !bp.guardTank() || !FriendlyArmor.frontIndex(l)){
                waiting="等蓝图或阵营索引";retry=time+100;return true;
            }
            int opponent=1-side;
            BlockPos target=pads[opponent];
            var enemy=slots[opponent];
            if(enemy!=null){
                // An unloaded hull in the other sector is not a blocker. Its
                // last world box still participates in the collision check.
                var ship=VsPhysics.shipById(l,enemy.id);
                if(ship!=null){
                    Vec3 pos=VsPhysics.worldPos(ship);
                    if(CampaignIntel.inWorld(pos) && Double.isFinite(pos.y))target=BlockPos.containing(pos);
                }
            }
            if(pads[i]==null){
                int attempt=attempts[i]++;
                var survivor=parked[i];
                BlockPos candidate=null;
                if(survivor!=null && attempt==0 && survivor.home==(side==0)){
                    var p=survivor.pos;
                    var e=section.edge();
                    int k=e.major(p.getX(),p.getZ());
                    int sign=side==0?e.home():-e.home();
                    if(k==section.clamp(k) && Math.abs(e.minor(p.getX(),p.getZ())-e.at(k))<=180
                            && !GroundTankSpawner.reserved(l,bp,p.getX()+.5,p.getZ()+.5))
                        candidate=FrontTankPad.check(l,d,cd,section,sign,p.below(),radius(bp),width(bp),bp.size.getY()+3);
                }
                if(candidate==null)candidate=locate(l,d,cd,bp,parties[side],side,i,attempt,arrivals[i].offset(attempt));
                if(candidate!=null && FrontTankPad.paired(target,candidate)){
                    pads[i]=candidate;padAt[i]=time;
                }
                return true;
            }
            if(!FrontTankMarch.canDeploy(enemy!=null || pads[opponent]!=null || !plan.ready(opponent,time),
                    padAt[i],time))continue;
            var p=pads[i];pads[i]=null;
            int sign=side==0?section.edge().home():-section.edge().home();
            if(!FrontTankPad.paired(target,p) || !clear(l,d,cd,bp,section,sign,p))return true;
            double yaw=section.edge().alongX()?(sign>0?180:0):(sign>0?90:-90);
            var v=new FrontTank(UUID.randomUUID(),side==0,observer.getUUID(),team);
            v.drill=section.edge().drill();
            var at=new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5);
            v.build=GroundTankSpawner.front(l,at,yaw,v.home?team:null,v.token);
            if(v.build!=null){
                int k=section.edge().major(p.getX(),p.getZ());
                // Never send a virtually advanced hull back across its own trench.
                int line=section.line(k,sign);
                int depth=(section.edge().minor(p.getX(),p.getZ())-line)*sign;
                v.crossed=depth<0;
                int m=v.crossed?section.edge().at(k):line+sign*Math.min(18,depth);
                v.goal=new BlockPos(section.edge().x(k,m),0,section.edge().z(k,m));
                attempts[i]=0;
                slots[i]=v;
                v.build.streetCheck(()->observer!=null && observer.isAlive() && !observer.isSpectator()
                        && (v.drill || d.enabled && !d.paused && CampaignRoadQuery.planningReady(l)) && clear(l,d,cd,bp,section,sign,p));
            }else waiting="等装配队列";
            retry=time+10;
            return true;
        }
        return false;
    }

    private static BlockPos locate(ServerLevel l,CampaignSavedData d,CampaignCityData cd,GroundBlueprint bp,
                                   FrontParty party,int which,int slot,int attempt,int distance){
        int r=radius(bp),w=width(bp);
        var p=FrontTankPad.locate(l,d,cd,party,which,slot,attempt,r,w,bp.size.getY()+3,distance);
        return p!=null && !GroundTankSpawner.reserved(l,bp,p.getX()+.5,p.getZ()+.5)
                && free(l,p,r,bp.size.getY()+3)?p:null;
    }
    private static int radius(GroundBlueprint bp){
        return Math.max(Math.max(bp.tel.getX(),bp.size.getX()-1-bp.tel.getX()),
                       Math.max(bp.tel.getZ(),bp.size.getZ()-1-bp.tel.getZ()))+1;
    }
    private static int width(GroundBlueprint bp){
        return Math.min(Math.max(bp.tel.getX(),bp.size.getX()-1-bp.tel.getX()),
                       Math.max(bp.tel.getZ(),bp.size.getZ()-1-bp.tel.getZ()))+1;
    }
    private static boolean clear(ServerLevel l,CampaignSavedData d,CampaignCityData cd,GroundBlueprint bp,
                                 FrontSector area,int sign,BlockPos p){
        int r=radius(bp),h=bp.size.getY()+3;
        return free(l,p,r,h) && p.equals(FrontTankPad.check(l,d,cd,area,sign,p,r,width(bp),h));
    }
    private static boolean free(ServerLevel l,BlockPos p,int r,int h){
        for(var player:l.players()){
            if(!player.isAlive() || player.isSpectator())continue;
            var at=CampaignIntel.playerPos(player);
            if(at!=null && Math.hypot(at.x-p.getX()-.5,at.z-p.getZ()-.5)<32)return false;
        }
        AABB box=new AABB(p).inflate(r,0,r).expandTowards(0,h,0);
        if(!l.getEntitiesOfClass(LivingEntity.class,box.inflate(2),v->v.isAlive() && !v.isSpectator()).isEmpty())return false;
        AABB expanded=box.inflate(1);
        for(Object ship:VsPhysics.allShips(l)){
            AABB bounds=VsPhysics.worldBounds(ship);
            if(bounds!=null && bounds.intersects(expanded))return false;
        }
        return true;
    }
}
