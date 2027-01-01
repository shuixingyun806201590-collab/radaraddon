package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.vs2.ShipPresence;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** Only confirmed airframe losses. Per dimension, with no live VS references in saved state. */
final class CrashLedger extends SavedData {
    private final Map<Long,Wreck> wrecks=new LinkedHashMap<>();
    private static final Set<Long> POOLED=ConcurrentHashMap.newKeySet();
    private static final Map<ServerLevel,CrashLedger> OPEN=new IdentityHashMap<>();
    private static CrashLedger get(ServerLevel level){
        return OPEN.computeIfAbsent(level,l->l.getDataStorage().computeIfAbsent(
                CrashLedger::load,CrashLedger::new,"radaraddon_abandoned_airframes"));
    }
    static void clear(){OPEN.clear();POOLED.clear();}
    static void pooled(long id){POOLED.add(id);}
    static boolean tracked(ServerLevel level,long id){
        return id>0 && VsPhysics.isLiveLevel(level) && !POOLED.contains(id) && get(level).wrecks.containsKey(id);
    }
    static void repaired(ServerLevel level,long id) {
        var ledger=get(level);
        if(ledger.wrecks.remove(id)!=null)ledger.setDirty();
    }

    static CrashLedger load(CompoundTag tag){
        var data=new CrashLedger();
        var list=tag.getList("wrecks",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++){
            var n=list.getCompound(i);
            if(!n.hasUUID("pilot") || !n.contains("seat") || !n.contains("start") || n.getLong("id")<=0)continue;
            var pos=new Vec3(n.getDouble("x"),n.getDouble("y"),n.getDouble("z"));
            if(!Double.isFinite(pos.lengthSqr()))continue;
            var w=new Wreck(n.getLong("id"),n.getUUID("pilot"),BlockPos.of(n.getLong("seat")),
                    n.getLong("start"),pos,n.getBoolean("confirmedExit"));
            w.protectedHull=n.getBoolean("protectedHull");
            if(n.contains("impact"))w.impact=n.getLong("impact");
            data.wrecks.put(w.id,w);
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag){
        var list=new ListTag();
        for(Wreck w:wrecks.values()){
            var n=new CompoundTag();
            n.putLong("id",w.id);n.putUUID("pilot",w.pilot);n.putLong("seat",w.seat.asLong());
            n.putLong("start",w.start);
            if(w.protectedHull)n.putBoolean("protectedHull",true);
            if(w.confirmedExit)n.putBoolean("confirmedExit",true);
            n.putDouble("x",w.pos.x);n.putDouble("y",w.pos.y);n.putDouble("z",w.pos.z);
            if(w.impact>=0)n.putLong("impact",w.impact);
            list.add(n);
        }
        tag.put("wrecks",list);
        return tag;
    }

    static boolean record(ServerPlayer p,CraftLease lease){
        var level=lease.origin;
        long id=lease.shipId;
        if(!lease.health.crashed() || !lease.flightSeat || lease.plane==null || id<=0
                || p.serverLevel()!=level || !lease.player.equals(p.getUUID())
                || p.getVehicle()!=null && lease.seat.equals(p.getVehicle().getUUID())
                || POOLED.contains(id) || !VsPhysics.isLiveLevel(level))return false;
        var data=get(level);
        if(data.wrecks.containsKey(id))return true;
        var at=lease.lastSeatPoint;
        var loaded=VsPhysics.loadedShipById(level,id);
        if(loaded!=null){
            if(loaded!=lease.ship)return false;
            var bounds=VsPhysics.worldBounds(loaded);
            if(bounds!=null)at=bounds.getCenter();
        }
        if(at==null || !Double.isFinite(at.lengthSqr()) || VsPhysics.isShipyardBlock(level,BlockPos.containing(at)))return false;
        var loss=new Wreck(id,lease.player,lease.plane.seat.immutable(),level.getGameTime(),at,true);
        loss.protectedHull=lease.protectedHull;
        data.wrecks.put(id,loss);
        data.setDirty();
        RadarAddonMod.LOGGER.info("[CrashRide] ship={} queued after airframe loss and pilot exit",id);
        return true;
    }

    static void confirmContact(ServerLevel level,long id,Vec3 at){
        var data=OPEN.get(level);
        var w=data==null?null:data.wrecks.get(id);
        if(w!=null && w.start==level.getGameTime() && w.impact<0 && w.contact==null && at!=null
                && Double.isFinite(at.lengthSqr()) && w.pos.distanceToSqr(at)<128*128)w.contact=at;
    }

    static void tick(MinecraftServer server){
        for(ServerLevel l:server.getAllLevels()){
            if(!VsPhysics.isLiveLevel(l))continue;
            var data=get(l);
            if(!data.wrecks.isEmpty())data.advance(l);
        }
        // Pool callbacks can arrive during the iteration, including after a level was visited.
        POOLED.removeIf(id->{
            for(var data:OPEN.values())if(data.wrecks.containsKey(id))return false;
            return true;
        });
    }
    private void advance(ServerLevel level){
        long now=level.getGameTime();
        for(var w:new ArrayList<>(wrecks.values())){
            try {
                if(POOLED.contains(w.id) || w.step(level,now)){
                    wrecks.remove(w.id);
                    setDirty();
                }else if(w.impact==now || now%20==0 && w.impact<0)setDirty();
            }catch(RuntimeException failure){
                w.retryAt=now+40;
                RadarAddonMod.LOGGER.warn("[CrashRide] ship={} retained after failed update",w.id,failure);
            }
        }
    }
}

final class Wreck {
    final long id,start;
    final UUID pilot;
    final BlockPos seat;
    final boolean confirmedExit;
    boolean protectedHull;
    Vec3 pos;
    Vec3 contact; // optional, transient. Reload falls back to the original terrain test.
    long impact=-1,retryAt;
    int absent;
    Wreck(long id,UUID pilot,BlockPos seat,long start,Vec3 pos,boolean confirmedExit){
        this.id=id;this.pilot=pilot;this.seat=seat;this.start=start;this.pos=pos;
        this.confirmedExit=confirmedExit;
    }
    private boolean authorized(ServerLevel level){
        // Old saves did not distinguish an airborne loss from damage on the apron.
        // Do not extend multiplayer deletion rights to these entries retroactively.
        var p=confirmedExit?null:level.getServer().getPlayerList().getPlayer(pilot);
        return CrashFlight.authorized(level,id,pilot,confirmedExit || p!=null && level.getServer().isSingleplayerOwner(p.getGameProfile()));
    }
    private boolean matches(ServerLevel level,Object ship){
        return VsPhysics.shipId(ship)==id && VsPhysics.isShipInDimension(level,ship)
                && VsPhysics.inChunkClaim(ship,seat.getX()>>4,seat.getZ()>>4);
    }
    private boolean available(ServerLevel level,Object loaded){
        return loaded!=null && !VsPhysics.isStaticHeld(id) && !VsPhysics.testFlightActive(id)
                && VsPhysics.cruiseStepsPerSecond(loaded)<0 && CrashFlight.vacant(level,id);
    }
    Vec3 impactPoint(long now,double bottom,double floor,boolean descending){
        if(impact>=0)return null;
        if(contact!=null && now-start<=2)return contact;
        if(CrashRules.contact(bottom,floor,descending))return new Vec3(pos.x,floor+.6,pos.z);
        return now-start>=400?pos:null;
    }
    boolean step(ServerLevel level,long now){
        if(now<retryAt)return false;
        if(impact>=0 && now-impact<54)return false; // 53 ticks of primary blast animation
        Object loaded=VsPhysics.loadedShipById(level,id);
        Object ship=loaded!=null?loaded:VsPhysics.shipById(level,id);
        // A final mass loss may remove the VS object before the first tick. Keep
        // playing from the last known position through contact or timeout.
        if(ship==null && impact>=0){
            retryAt=now+20;
            if(VS2ShipOps.shipPresence(level.getServer(),id)==ShipPresence.ABSENT){
                if(++absent>=3){
                    RadarAddonMod.LOGGER.info("[CrashRide] ship={} already removed",id);
                    return true;
                }
            }else absent=0;
            return false;
        }
        absent=0;
        if(ship!=null && !matches(level,ship)){
            retryAt=now+10;
            return false;
        }
        if(impact>=0){
            // Core ownership can only be checked on a loaded hull. A passenger taking
            // longer to dismount must delay deletion without silencing the effects.
            if(protectedHull)return true;
            if(!available(level,loaded)){
                retryAt=now+10;
                return false;
            }
            if(!authorized(level))return true;
            retryAt=now+20;
            boolean deleted=VS2ShipOps.deleteShipConfirmed(level,ship,ShipLostReason.DISCARDED);
            if(deleted && VS2ShipOps.shipPresence(level.getServer(),id)==ShipPresence.ABSENT){
                RadarAddonMod.LOGGER.info("[CrashRide] ship={} deleted after effect",id);
                return true;
            }
            RadarAddonMod.LOGGER.warn("[CrashRide] ship={} removal unconfirmed, retrying",id);
            return false;
        }
        var bounds=ship==null?null:VsPhysics.worldBounds(ship);
        var next=bounds==null?pos:bounds.getCenter();
        if(!Double.isFinite(next.lengthSqr()) || VsPhysics.isShipyardBlock(level,BlockPos.containing(next)))next=pos;
        var prev=pos;
        pos=next;
        FlightEffect.send(level,FlightEffect.FALL,prev.distanceToSqr(pos)<128*128?prev:pos,pos);
        double floor=bounds==null?Double.NaN:CrashFlight.surface(level,pos);
        if(bounds!=null && !Double.isFinite(floor))floor=VsPhysics.groundAhead(level,pos.x,pos.z);
        Vec3 at=impactPoint(now,bounds==null?Double.NaN:bounds.minY,floor,pos.y<=prev.y+.15);
        if(at!=null){
            String reason=at==pos?"timeout":at==contact?"contact":"terrain";
            FlightEffect.send(level,FlightEffect.IMPACT,at,at);
            impact=now;
            RadarAddonMod.LOGGER.info("[CrashRide] ship={} impact={} age={}",id,reason,now-start);
        }else if(available(level,loaded) && !VsPhysics.isStaticNow(loaded)){
            var v=VsPhysics.linearVelocity(loaded);
            double kg=VsPhysics.inertiaMassOrNaN(loaded);
            if(kg>0 && Double.isFinite(kg) && Double.isFinite(v.lengthSqr()))CrashFlight.slow(loaded,v,kg);
        }
        return false;
    }
}
