package com.yourname.radaraddon.observer;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Observe actual radar publications, damage receipts and explicit destruction callbacks. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class ReplayCombatHooks {
    private static final int MAX_BLASTS=2048;
    private static final Map<ServerLevel,ReplayRadarSweep> SWEEPS=new HashMap<>();
    private static final Map<ServerLevel,LinkedHashMap<UUID,UUID>> BLASTS=new HashMap<>();
    private ReplayCombatHooks() {}

    @SubscribeEvent public static void sample(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.START||!(event.level instanceof ServerLevel level)
                ||!VsPhysics.isLiveLevel(level)||(level.getGameTime()&3)!=0)return;
        if(!ReplayCombatEvents.observing(level)){
            SWEEPS.remove(level);
            BLASTS.remove(level);
            return;
        }
        // Only the published lock table, including TWS secondary locks and locks acquired before recording.
        SWEEPS.computeIfAbsent(level,l->new ReplayRadarSweep()).sample(level);
    }

    public static String radarKey(BlockPos pos,long target) {return "r"+pos.asLong()+"/"+target;}

    public static void virtualTrack(ServerLevel level,long source,long target,Vec3 from,Vec3 to) {
        if(source>0&&target>0&&from!=null&&to!=null&&ReplayCombatEvents.observing(level))
            ReplayCombatEvents.lock(level,"acm"+source,source,target,from,to,7);
    }
    /** Assembled wingmen are entities, not their station's VS hull. Use their actual radar and position. */
    public static void wingman(ServerLevel level,UUID wingman,Vec3 from,com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity radar,
                              java.util.List<com.yourname.radaraddon.block.entity.AirborneRadarTarget> returns) {
        if(!ReplayCombatEvents.observing(level))return;
        for(var echo:returns){
            if(echo.shipId<=0||echo.pos==null||echo.memoryAge!=0||!radar.hasSettledRadarLock(echo.shipId))continue;
            ReplayCombatEvents.lock(level,"w"+wingman+"/"+echo.shipId,0,echo.shipId,from,echo.pos,22);
        }
    }

    /** Delayed destruction batches may outlive the projectile. Remember its actual identity at submission. */
    public static void blast(ServerLevel level,UUID request,Entity source) {
        if(!ReplayCombatEvents.observing(level)||!munition(source))return;
        var entries=BLASTS.computeIfAbsent(level,l->new LinkedHashMap<>());
        if(entries.size()>=MAX_BLASTS)entries.remove(entries.keySet().iterator().next());
        entries.put(request,source.getUUID());
    }

    public static void blocks(ServerLevel level,UUID request,long source,long target,int applied,Vec3 worldPoint) {
        if(applied<=0||target<=0)return;
        var entries=BLASTS.get(level);
        UUID munition=entries==null?null:entries.get(request);
        if(munition!=null&&ReplayCombatEvents.observing(level))
            ReplayCombatEvents.hit(level,source,target,munition,worldPoint);
    }

    public static void contact(ServerLevel level,Entity round,long target,Vec3 point) {
        if(target<=0||!ReplayCombatEvents.observing(level)||!munition(round))return;
        if(point==null)point=VsShipCache.get(level,target).map(VsShipCache.CachedShip::pos).orElse(null);
        if(point!=null)ReplayCombatEvents.hit(level,ShipDamageEvents.launchShipOf(round),target,round.getUUID(),point);
    }

    /** An exact runtime sweep resolved this voxel in this ship, before any delayed blast commits. */
    public static void hull(ServerLevel level, Entity round, WorldShipRayHit hit) {
        if(hit!=null&&hit.kind()==WorldShipRayKind.SHIP&&hit.blockPos()!=null)
            contact(level,round,hit.shipId(),hit.location());
    }

    /** The plain projectile callback has a segment-confirmed face in ship-local coordinates. */
    public static void hull(ServerLevel level,Entity round,BlockHitResult block,Vec3 localFace){
        if(!ReplayCombatEvents.observing(level)||!munition(round))return;
        Object ship=VsPhysics.shipAt(level,block.getBlockPos());
        if(ship==null||BreadMissileVsSafety.isOwnShipHit(round,block))return;
        Vec3 point=VsPhysics.pointToWorld(ship,localFace,false);
        if(point!=null)contact(level,round,VsPhysics.shipId(ship),point);
    }
    private static boolean munition(Entity e){
        // A guided artillery shell has no "missile" in its class name. Only weapon projectiles
        // from this mod extend the classifier, never ordinary source entities or countermeasures.
        if(e==null||BreadMissileVsSafety.isDecoyProjectile(e)||BreadMissileVsSafety.isFlameProjectile(e))return false;
        return e instanceof Projectile && BreadMissileVsSafety.isRadaraddonEntity(e) || BreadMissileVsSafety.isMunition(e);
    }

    public static void taov(ServerLevel level,long target,BlockPos reported,Object reason) {
        String name=reason instanceof Enum<?> type?type.name():String.valueOf(reason);
        if("NO_MASS".equals(name))destroyed(level,target,reported);
    }
    private static void destroyed(ServerLevel level,long target,BlockPos reported) {
        if(!ReplayCombatEvents.observing(level)||target<=0)return;
        Vec3 p=VsShipCache.get(level,target).map(VsShipCache.CachedShip::pos).orElse(null);
        if(p==null&&reported!=null){
            p=Vec3.atCenterOf(reported);
            Object ship=VsPhysics.shipAt(level,reported);
            if(ship!=null)p=VsPhysics.shipId(ship)==target?VsPhysics.pointToWorld(ship,p,false):null;
            else if(VsPhysics.isShipyardBlock(level,reported))p=null;
        }
        if(p!=null)ReplayCombatEvents.destroyed(level,0,target,null,p);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel level){SWEEPS.remove(level);BLASTS.remove(level);}
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){SWEEPS.clear();BLASTS.clear();}
}
