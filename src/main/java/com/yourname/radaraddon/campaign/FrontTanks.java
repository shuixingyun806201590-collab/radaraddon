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
    private final BlockPos[] pads=new BlockPos[FrontArmor.CAP];
    private final int[] attempts=new int[FrontArmor.CAP];
    private final FrontApproach arrivals=new FrontApproach(FrontArmor.CAP);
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
        return row;
    }
    void markDrill(){
        for(var v:slots)if(v!=null)v.drill=true;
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
                slots[i]=null;
                retry=time+20;
            }
            if(entering && watching && slots[i]!=null && v.crossed && parties!=null){
                int side=v.home?0:1;
                parties[side].attack(l,parties[1-side],time);
            }
            if(slots[i]!=null || !plan.ready(i,time))keep=true;
        }
        if(!watching){
            observe(null,null);java.util.Arrays.fill(pads,null);
            for(int i=0;i<slots.length;i++)arrivals.reset(i);
        }
        return keep;
    }

    // One bounded site probe per budget grant. Check both opponents have room before starting either.
    // One candidate per construction slice, only over the already simulated terrain.
    private boolean advance(ServerLevel l,FrontSector area,FrontTank v,long time){
        if(v==null || !v.present(l) || v.goal!=null || v.crossed || time<v.searchAt)return false;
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
        if(k<edge.lo() || k>=edge.hi())return true;
        int start=area.line(k,side)+side*18,end=edge.at(k);
        var q=new BlockPos.MutableBlockPos();
        if(!FrontPass.clear(k,start,end,half,(major,minor)->{
            int x=edge.x(major,minor),z=edge.z(major,minor);
            if(!l.isPositionEntityTicking(q.set(x,0,z)) || !l.getWorldBorder().isWithinBounds(q))return FrontPass.UNKNOWN;
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)return FrontPass.UNKNOWN;
            int y=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x&15,z&15);
            if(y<=l.getMinBuildHeight() || y+bp.size.getY()>=l.getMaxBuildHeight())return FrontPass.UNKNOWN;
            var floor=chunk.getBlockState(q.set(x,y,z));
            return floor.getFluidState().isEmpty() && floor.isFaceSturdy(chunk,q,net.minecraft.core.Direction.UP)
                    ?y:FrontPass.UNKNOWN;
        }))return true;
        v.goal=new BlockPos(edge.x(k,start),0,edge.z(k,start));
        v.crossing=new BlockPos(edge.x(k,end),0,edge.z(k,end));
        return true;
    }
    boolean work(ServerLevel l,CampaignSavedData d,CampaignCityData cd,long time){
        if(observer==null || team==null || team.isBlank() || time<retry || !observer.isAlive()
                || observer.serverLevel()!=l || observer.isSpectator())return false;
        var section=parties[0].area;
        int ours=section.tanks(true,1),theirs=section.tanks(false,1);
        for(var v:slots)if(v!=null && v.build!=null)return false;
        // Rotate probes and reserve alternate grants for deployment and replacements.
        if((passTurn++&1)==0){
            int first=Math.floorMod(passTurn/2,slots.length);
            for(int j=0;j<slots.length;j++)
                if(advance(l,section,slots[(first+j)%slots.length],time))return true;
        }
        for(int n=0;n<slots.length;n++){
            int i=Math.floorMod(turn++,slots.length);
            int side=FrontArmor.side(i,ours,theirs);
            if(side<0 || slots[i]!=null || !plan.ready(i,time))continue;
            if(i==2 && (slots[0]==null && plan.ready(0,time) || slots[1]==null && plan.ready(1,time)))continue;
            if((d.enabled || !section.edge().drill()) && !CampaignRoadQuery.planningReady(l))return false;
            var bp=GroundTankSpawner.blueprint(l,"n54");
            if(bp==null || !bp.guardTank() || !FriendlyArmor.frontIndex(l)){retry=time+100;return true;}
            int opponent=1-side;
            BlockPos target=pads[opponent];
            var enemy=slots[opponent];
            if(enemy!=null){
                var ship=VsPhysics.loadedShipById(l,enemy.id);
                if(ship==null)return false;
                Vec3 pos=VsPhysics.worldPos(ship);
                if(!CampaignIntel.inWorld(pos) || !Double.isFinite(pos.y))return false;
                target=BlockPos.containing(pos);
            }
            if(pads[i]==null){
                var candidate=locate(l,d,cd,bp,parties[side],side,i,attempts[i]++,arrivals.distance(i,time,true));
                if(FrontTankPad.paired(target,candidate))pads[i]=candidate;
                if(i!=2 && pads[i]==null && attempts[i]%64==0)pads[opponent]=null;
                return true;
            }
            if(slots[opponent]==null && pads[opponent]==null && plan.ready(opponent,time))continue;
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
                int m=section.line(k,sign)+sign*18;
                v.goal=new BlockPos(section.edge().x(k,m),0,section.edge().z(k,m));
                arrivals.reset(i);
                slots[i]=v;
                v.build.streetCheck(()->observer!=null && observer.isAlive() && !observer.isSpectator()
                        && (v.drill || d.enabled && !d.paused && CampaignRoadQuery.planningReady(l)) && clear(l,d,cd,bp,section,sign,p));
            }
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
