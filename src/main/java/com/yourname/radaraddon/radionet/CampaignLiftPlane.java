package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.tac.GaDriver;
import com.yourname.radaraddon.ai.tac.GaDropRun;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.combat.ShipDamageLedger;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** A real, shootable IL-76. This never goes into paid SORTIES or the player order ledger. */
public final class CampaignLiftPlane {
    private final AirdropSortie flight;
    private final Object original;
    private long missing=-1;
    private CampaignLiftPlane(AirdropSortie flight,Object original){this.flight=flight;this.original=original;}

    public static CampaignLiftPlane stage(ServerLevel l,UUID key,Vec3 position,Vec3 target,Vec3 dir,
                                           boolean friendly,String team,int iff) {
        ChunkPos chunk=new ChunkPos(BlockPos.containing(position));
        if(!AmmoChunkLeases.request(l,key,chunk,LeasePurpose.REPRESENTATION,3)
                || !AirSupportSpawn.chunksReady(l,position) || !AirSupportSpawn.clear(l,position))return null;
        long[] out=new long[1];
        if(AirSupportSpawn.spawn(l,"default:"+AirdropCatalog.BLUEPRINT,position,team,friendly,out)!=null)return null;
        long ship=out[0];
        GaDriver.reserveDrop(ship);
        AirSupportHulls.add(ship);
        IffRegistry.setTransient(l,ship,iff);
        var s=new AirdropSortie(ship,key,"",l.dimension(),iff,team,target,
                Math.toDegrees(Math.atan2(dir.x,dir.z)),0,null,l.getGameTime(),-1);
        s.shipId=ship;s.routeHeight=position.y;s.lastMotion=s.startTick;
        return new CampaignLiftPlane(s,VsPhysics.shipById(l,ship));
    }

    public static double routeHeight(ServerLevel l,Vec3 start,Vec3 dir,Vec3 target){
        return ArmorFlight.routeHeight(l,start,dir,target);
    }
    public boolean onRun(){
        var order=GaDriver.dropOf(id());
        return order!=null && order.phase==GaDropRun.RUN;
    }
    public long id(){return flight.shipId;}
    public Vec3 pos(){return flight.motionAnchor;}
    public boolean flying(){return flight.phase==AirdropSortie.FLY;}

    // Missing orders, leases and pooled hulls are not in themselves evidence of a kill.
    private int missingResult(ServerLevel level,long now) {
        return ShipDamageLedger.sunkSince(level.dimension().location().toString(),id(),flight.startTick,now) ? -1 : 2;
    }

    /** -1 = shot down, 0 = active, 1 = exited, 2 = staging/control problem. */
    public int tick(ServerLevel l,boolean aboard) {
        long now=l.getGameTime(),age=now-flight.startTick;
        if(age>20 && ((TaovAiBridge.pooled(id()) && TaovAiBridge.availableNow().contains(id()))
                || AiCombatMass.confirmedAbsent(id())))return missingResult(l,now);
        Object ship=VsPhysics.shipById(l,id());
        if(ship==null){
            if(missing<0)missing=now;
            return now-missing>20?missingResult(l,now):0;
        }
        missing=-1;
        if(!flying()){
            if(age>180)return 2;
            boolean ready=ArmorFlight.prepare(l,flight,ship,now);
            if(!ready || age<AirdropCatalog.SEAT_HOLD_TICKS)return 0;
            if(GaDriver.drop(l,id(),flight.point,flight.headingDeg)!=null)return 2;
            var o=GaDriver.dropOf(id());
            if(o==null)return 2;
            o.heavyCargo=true;o.terrainFloor=flight.routeHeight;
            Vec3 dir=new Vec3(Math.sin(o.heading),0,Math.cos(o.heading));
            Vec3 origin=VsPhysics.worldPos(ship);
            if(origin==null || !Double.isFinite(origin.lengthSqr()))return missingResult(l,now);
            if(flight.point.subtract(origin).dot(dir)<AirdropCatalog.IP_DIST)
                o.phase=GaDropRun.RUN;
            flight.phase=AirdropSortie.FLY;
        }
        var order=GaDriver.dropOf(id());
        if(order==null)return missingResult(l,now);
        order.anyAboard=aboard;
        if(order.phase==GaDropRun.GONE)return 1;
        Vec3 at=VsPhysics.worldPos(ship);
        if(at==null || !Double.isFinite(at.lengthSqr()) || at.y<l.getMinBuildHeight())return missingResult(l,now);
        if(flight.motionAnchor==null || flight.motionAnchor.distanceToSqr(at)>0.01)flight.lastMotion=now;
        flight.motionAnchor=at;
        if(now-flight.lastMotion>600 || age>7200)return 2;
        return 0;
    }

    /** release only this transient order, never a subsequently reused pooled vehicle */
    public void remove(ServerLevel l){
        if(!AirSupportHulls.contains(id()))return;
        AirSupportHulls.remove(id());
        GaDriver.endDrop(l,id(),"战役空运结束");
        Object ship=VsPhysics.shipById(l,id());
        if(ship==null || (original!=null && ship!=original) || TaovAiBridge.availableNow().contains(id()))return;
        // Discard hands the VS hull back to TAOV. Deleting it too leaves an invalid
        // pool entry, which can be selected for the cargo in the very next tick.
        if(!AiCombatMass.discardAi(l,id()) && !TaovAiBridge.availableNow().contains(id()))
            VS2ShipOps.deleteShipById(l,id());
    }
}
