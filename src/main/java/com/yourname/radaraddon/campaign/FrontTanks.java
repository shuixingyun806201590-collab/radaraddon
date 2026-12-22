package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import net.minecraft.world.level.ChunkPos;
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
            parked[i]=null;plan.destroyed(i,now);pads[i]=null;
        }
    }
    private final BlockPos[] pads=new BlockPos[FrontArmor.CAP];
    private final int[] attempts=new int[FrontArmor.CAP];
    private final UUID[] preparing=new UUID[FrontArmor.CAP];
    private final long[] waitingSince=new long[FrontArmor.CAP];
    private final int[] posts=new int[FrontArmor.CAP];
    private final long[] padAt=new long[FrontArmor.CAP];
    private String waiting="";
    FrontTanks(){
        java.util.Arrays.setAll(preparing,i->UUID.randomUUID());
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
            else if(waitingSince[i]!=0)text.append("等待后方250米区块");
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
        // Older march80 entries represented a virtual offset. Never apply it to a new hull.
        t.putLongArray("due",due);
        t.put("hulls",hulls);
        return t;
    }
    static FrontTanks load(CompoundTag t,long now){
        var row=new FrontTanks();
        row.plan.restore(now,t.getLongArray("due"));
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
            row.parked[i]=v;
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
                AmmoChunkLeases.release(l,v.token);
                if(v.lost)plan.destroyed(i,v.death>=0?v.death:time);
                if(v.lost || retiring){
                    parked[i]=null;
                }else if(v.parked!=null){
                    parked[i]=v.parked;attempts[i]=0;
                }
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
            if(!watching || slots[i]!=null){
                if(waitingSince[i]!=0 || pads[i]!=null)AmmoChunkLeases.release(l,preparing[i]);
                waitingSince[i]=0;
            }else if(pads[i]!=null){
                AmmoChunkLeases.request(l,preparing[i],new ChunkPos(pads[i]),LeasePurpose.OBSERVATION,3);
            }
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
                var party=parties[side];
                var edge=section.edge();
                int sign=side==0?edge.home():-edge.home();
                int r=radius(bp);
                // A bad column must not cost an entire scheduling turn, but
                // never open several async windows or queue two hulls at once.
                long start=System.nanoTime();
                for(int probe=0;probe<FrontTankPad.BATCH;probe++){
                    if(probe>0 && System.nanoTime()-start>=300_000L)break;
                    int attempt=attempts[i];
                    int k=FrontTankPad.column(section,i,attempt);
                    int distance=FrontTankPad.depth(section,attempt);
                    int u=FrontApproach.rearMajor(edge,k,sign,distance);
                    int m=FrontApproach.rearMinor(section,k,sign,distance);
                    int x=edge.x(u,m),z=edge.z(u,m);
                    // No post, no ticket. Never shift the spawn to the trench.
                    if(!(party.trenchAt(l,k) || party.trenchAt(l,section.clamp(k-7))
                            || party.trenchAt(l,section.clamp(k+7)))
                            || !FrontSurvey.inDistrict(d,cd,edge,sign,x,z)
                            || !l.getWorldBorder().isWithinBounds(new BlockPos(x,0,z))){
                        attempts[i]++;waitingSince[i]=0;continue;
                    }
                    if(!ready(l,x,z,r)){
                        AmmoChunkLeases.request(l,preparing[i],new ChunkPos(x>>4,z>>4),LeasePurpose.OBSERVATION,3);
                        if(waitingSince[i]==0)waitingSince[i]=time+1;
                        if(time+1-waitingSince[i]>=100){attempts[i]++;waitingSince[i]=0;}
                        return true;
                    }
                    waitingSince[i]=0;
                    attempts[i]++;
                    var candidate=locate(l,d,cd,bp,party,side,i,attempt);
                    if(candidate!=null && FrontTankPad.paired(target,candidate)){
                        AmmoChunkLeases.request(l,preparing[i],new ChunkPos(candidate),LeasePurpose.OBSERVATION,3);
                        pads[i]=candidate;padAt[i]=time;posts[i]=k;
                        break;
                    }
                }
                return true;
            }
            if(!FrontTankMarch.canDeploy(enemy!=null || pads[opponent]!=null || !plan.ready(opponent,time),
                    padAt[i],time))continue;
            var p=pads[i];pads[i]=null;
            int sign=side==0?section.edge().home():-section.edge().home();
            if(!FrontTankPad.paired(target,p) || !clear(l,d,cd,bp,section,sign,p))return true;
            int k=posts[i],m=section.line(k,sign)+sign*18;
            var goal=new BlockPos(section.edge().x(k,m),0,section.edge().z(k,m));
            // A straight march from the new rear pads runs into the second
            // and third trenches before the old crossing search even starts.
            var bend=FrontTankMarch.flank(section,i,sign,204);
            var end=FrontTankMarch.flank(section,i,sign,56);
            boolean detour=l.getWorldBorder().isWithinBounds(bend) && l.getWorldBorder().isWithinBounds(end)
                    && (section.edge().drill() || (FrontSurvey.inDistrict(d,cd,section.edge(),sign,bend.getX(),bend.getZ())
                    && FrontSurvey.inDistrict(d,cd,section.edge(),sign,end.getX(),end.getZ())));
            if(detour)goal=bend;
            double yaw=Math.toDegrees(Math.atan2(p.getX()-goal.getX(),goal.getZ()-p.getZ()));
            var v=new FrontTank(UUID.randomUUID(),side==0,observer.getUUID(),team);
            v.drill=section.edge().drill();
            var at=new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5);
            v.build=GroundTankSpawner.front(l,at,yaw,v.home?team:null,v.token);
            if(v.build!=null){
                v.goal=goal;
                v.flankEnd=detour?end:null;
                v.assembly=p;
                AmmoChunkLeases.request(l,v.token,new ChunkPos(p),LeasePurpose.OBSERVATION,3);
                AmmoChunkLeases.release(l,preparing[i]);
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

    private static boolean ready(ServerLevel l,int x,int z,int r){
        for(int i=(x-r)>>4;i<=(x+r)>>4;i++)for(int j=(z-r)>>4;j<=(z+r)>>4;j++)
            if(!l.isPositionEntityTicking(new BlockPos(i<<4,0,j<<4)) || l.getChunkSource().getChunkNow(i,j)==null)return false;
        return true;
    }
    private static BlockPos locate(ServerLevel l,CampaignSavedData d,CampaignCityData cd,GroundBlueprint bp,
                                   FrontParty party,int which,int slot,int attempt){
        int r=radius(bp),w=width(bp);
        var p=FrontTankPad.locate(l,d,cd,party,which,slot,attempt,r,w,bp.size.getY()+3);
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
