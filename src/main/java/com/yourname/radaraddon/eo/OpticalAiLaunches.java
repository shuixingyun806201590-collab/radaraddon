package com.yourname.radaraddon.eo;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** AI uses the missile's real imaging head. A radar cue only starts a six-tick optical capture. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class OpticalAiLaunches {
    private static final int CAPACITY=64, REQUEST_TTL=60;
    private static final Map<ServerLevel,Map<BlockPos,OpticalAiPending>> WORLDS=new IdentityHashMap<>();
    private OpticalAiLaunches() {}

    /**
     * Reuse a currently published friendly laser (same rule as every other consumer: default code + group) on the
     * AI's own target. Friendly = designator carried by the AI's ship or a ship with the same IFF; world/handheld
     * designators count only when their IFF bridge already matched (ownerShip 0 is never assumed friendly).
     */
    public static WeaponLaunchContext requestLaser(ServerLevel level, BlockPos rack, Vec3 origin, Vec3 axis,
            long host, long target) {
        if (level == null || rack == null || host <= 0 || target <= 0
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !OpticalTargetRef.finite(origin) || !OpticalTargetRef.finite(axis)) return null;
        int iff = com.yourname.radaraddon.IffRegistry.get(level, host);
        double range2 = OpticalTuning.ACQUIRE_RANGE * OpticalTuning.ACQUIRE_RANGE;
        for (var spot : OpticalLaserSources.available(level, OpticalTuning.DEFAULT_LASER_CODE, OpticalTuning.DEFAULT_LASER_GROUP)) {
            if (spot.origin() == null || spot.point() == null || spot.target() == null
                    || spot.target().kind() != OpticalTargetKind.SHIP || spot.target().shipId() != target) continue;
            if (spot.point().distanceToSqr(origin) > range2 && spot.origin().distanceToSqr(origin) > range2) continue;
            boolean friendly = spot.ownerShip() == host
                    || (spot.ownerShip() != 0L && iff > 0 && com.yourname.radaraddon.IffRegistry.get(level, spot.ownerShip()) == iff);
            if (!friendly || !inCone(origin, axis, spot.point())) continue;
            return new WeaponLaunchContext(null, rack, WeaponSeekerMode.LASER, spot.target(), spot.point(),
                    null, spot.tick(), spot.sourceId(), spot.code(), 1);
        }
        return null;
    }

    public static WeaponLaunchContext request(ServerLevel level,BlockPos rack,Vec3 origin,Vec3 axis,long targetShip) {
        if(level==null||rack==null||!VS2ReflectionHelper.isLiveMinecraftLevel(level)||!level.hasChunkAt(rack)
                ||!OpticalTargetRef.finite(origin)||!OpticalTargetRef.finite(axis)||axis.lengthSqr()<1e-10||targetShip<=0)return null;
        Map<BlockPos,OpticalAiPending> world=WORLDS.computeIfAbsent(level,k->new LinkedHashMap<>());
        long now=level.getGameTime();world.values().removeIf(p->now-p.lastRequest>REQUEST_TTL);
        OpticalAiPending pending=world.get(rack);
        if(pending==null){if(world.size()>=CAPACITY)return null;pending=new OpticalAiPending(rack);world.put(rack.immutable(),pending);}
        if(pending.targetShip!=targetShip){pending.track.clear();pending.targetShip=targetShip;}
        Object launcher=VsPhysics.shipAt(level,rack);pending.launchShip=VsPhysics.shipId(launcher);
        Vec3 localOrigin=launcher==null?null:VsPhysics.pointToLocal(launcher,origin,false);
        Vec3 localAxis=launcher==null?null:VsPhysics.directionToLocal(launcher,axis,false);
        pending.local=localOrigin!=null&&localAxis!=null;
        pending.origin=pending.local?localOrigin:origin;pending.axis=pending.local?localAxis:axis;pending.lastRequest=now;
        pending.infrared=com.yourname.radaraddon.LaserPodRackScan.kindOf(level.getBlockState(rack))==com.yourname.radaraddon.LaserPodRackScan.KIND_KH38MT;
        if(!pending.track.valid(now))return null;
        OpticalObservation observed=pending.track.observation();
        return new WeaponLaunchContext(null,rack,pending.infrared?WeaponSeekerMode.INFRARED:WeaponSeekerMode.VISIBLE,observed.target(),observed.position(),
                observed.velocity(),observed.tick(),null,OpticalTuning.DEFAULT_LASER_CODE,1);
    }
    public static void consumed(ServerLevel level,BlockPos rack){var map=WORLDS.get(level);if(map!=null)map.remove(rack);}
    public static int pendingCount(ServerLevel level){var map=WORLDS.get(level);return map==null?0:map.size();}
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel level))return;
        Map<BlockPos,OpticalAiPending> world=WORLDS.get(level);if(world==null)return;
        long now=level.getGameTime();var iterator=world.values().iterator();
        while(iterator.hasNext()){
            OpticalAiPending p=iterator.next();
            if(now-p.lastRequest>REQUEST_TTL||!level.hasChunkAt(p.rack)){iterator.remove();continue;}
            if(((now+p.rack.asLong())&1L)!=0)continue;
            // Background work under the shared EO ray budget: a busy tick just delays the prelaunch look.
            if(!OpticalRayBudget.of(level).tryCharge(1))continue;
            observe(level,p,now);
        }
        if(world.isEmpty())WORLDS.remove(level);
    }
    private static void observe(ServerLevel level,OpticalAiPending p,long now) {
        Vec3 origin=p.origin,axis=p.axis;
        if(p.local){Object ship=VsPhysics.shipById(level,p.launchShip);origin=VsPhysics.pointToWorld(ship,p.origin,false);axis=VsPhysics.directionToWorld(ship,p.axis,false);}
        if(!OpticalTargetRef.finite(origin)||!OpticalTargetRef.finite(axis)){p.track.clear();return;}
        OpticalObservation observation;
        OpticalChannel channel=p.infrared?OpticalChannel.THERMAL:OpticalChannel.TV;
        if(p.track.target()!=null) observation=OpticalVisibilityService.observe(level,origin,p.track.target(),channel,p.launchShip);
        else {
            // The cue may aim the search ray but is never accepted as a visible surface/lock itself.
            Vec3 cue=VsPhysics.worldPos(VsPhysics.shipById(level,p.targetShip));
            if(cue==null||!inCone(origin,axis,cue)){p.track.clear();return;}
            observation=OpticalVisibilityService.acquire(level,origin,cue.subtract(origin),OpticalTuning.ACQUIRE_RANGE,channel,p.launchShip);
        }
        if(!OpticalTrack.usable(observation,now)||observation.target().kind()!=OpticalTargetKind.SHIP
                ||observation.target().shipId()!=p.targetShip||!inCone(origin,axis,observation.position())) {p.track.clear();return;}
        if(p.track.target()==null)p.track.acquire(observation,now);else p.track.update(observation,now);
    }
    private static boolean inCone(Vec3 origin,Vec3 axis,Vec3 target){
        Vec3 line=target.subtract(origin);return line.lengthSqr()>1e-10&&axis.normalize().dot(line.normalize())>=Math.cos(Math.toRadians(OpticalTuning.RACK_FIELD_DEGREES));
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel() instanceof ServerLevel level)WORLDS.remove(level);}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){WORLDS.clear();}
}
