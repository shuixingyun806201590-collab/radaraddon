package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.radar.OwnAirframe;

/** Loaded device directory: seat entry does not require a radar block or active radar session. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class EoStations {
    private static final Map<ServerLevel,Map<BlockPos,LaserTargetingPodBlockEntity>> WORLDS=new WeakHashMap<>();
    // One confirmed optical lease per pilot. Capture is explicit and never discovers a target from a rack list.
    private static final Map<UUID,EoTurretLease> TURRET_LOCKS = new HashMap<>();
    private EoStations(){}
    public static boolean viewing(ServerPlayer p,long ship){
        if(EoRackStations.viewing(p,ship))return true;
        var devices=WORLDS.get(p.serverLevel());
        if(devices!=null)for(var pod:devices.values())
            if(!pod.isRemoved()&&p.getUUID().equals(pod.getUser())&&pod.eo().hasSession()&&OwnAirframe.isOwn(p.serverLevel(),ship,pod.eoOwnShipId()))return true;
        return false;
    }

    static void acquired(ServerLevel level, LaserTargetingPodBlockEntity pod) {
        UUID user = pod.eo().session().operator();
        if (user == null || !user.equals(pod.getUser())) return;
        ServerPlayer pilot = level.getServer().getPlayerList().getPlayer(user);
        Object craft = VsPhysics.seatedShip(pilot);
        long id = VsPhysics.shipId(craft);
        if (pilot == null || id <= 0 || !OwnAirframe.isOwn(level,id,pod.eoOwnShipId()) || CraftSessions.cannonHeading(pilot, craft) == null) return;
        TURRET_LOCKS.put(user, new EoTurretLease(pod, pod.eo().session().id(), pilot.getVehicle().getUUID(), id));
    }

    static void released(LaserTargetingPodBlockEntity pod) {
        UUID user = pod.eo().session().operator();
        var lock = TURRET_LOCKS.get(user);
        if (lock != null && lock.device() == pod) TURRET_LOCKS.remove(user);
    }

    /** Only the pilot's accepted TRACK and a current observation may override manual aim. */
    public static TurretLock turretLock(ServerLevel level, ServerPlayer pilot, long shipId) {
        if (pilot == null || pilot.serverLevel() != level || shipId <= 0) return null;
        UUID user = pilot.getUUID();
        var lease = TURRET_LOCKS.get(user);
        if (lease == null || lease.ship() != shipId) return null;
        var pod = lease.device();
        var craft = VsPhysics.seatedShip(pilot);
        if (!pilot.isAlive() || pilot.isSpectator() || pilot.getVehicle() == null
                || !lease.seat().equals(pilot.getVehicle().getUUID()) || VsPhysics.shipId(craft) != shipId
                || CraftSessions.cannonHeading(pilot, craft) == null || pod.isRemoved() || pod.getLevel() != level
                || !level.hasChunkAt(pod.getBlockPos()) || !lease.nonce().equals(pod.eo().session().id())
                || !user.equals(pod.getUser()) || !user.equals(pod.eo().session().operator())
                || !(pod instanceof EoTurretDevice) && level.getExistingBlockEntity(pod.getBlockPos()) != pod
                   && EoRackStations.get(level, pod.getBlockPos()) != pod
                || !OwnAirframe.isOwn(level,shipId,pod.eoOwnShipId()) || !pod.eoCanUse(pilot)) {
            TURRET_LOCKS.remove(user);
            return null;
        }
        var track = pod.eo().track();
        if (!TurretLock.measured(track, level.getGameTime(), shipId)) return null;
        if (OwnAirframe.isOwn(level,shipId,track.target().shipId())) return null;
        var ref = track.target();
        if (ref.kind() == OpticalTargetKind.ENTITY) {
            var entity = level.getEntity(ref.entityId());
            if (entity == null || entity.getRootVehicle() == pilot.getRootVehicle() || pilot.isAlliedTo(entity)
                    || OwnAirframe.isOwn(level,shipId,VsPhysics.shipId(VsPhysics.seatedShip(entity)))) return null;
        }
        boolean area = ref.kind() == OpticalTargetKind.WORLD_POINT;
        Vec3 point = area ? ref.point() : OpticalTargets.bodyCenter(level, ref);
        Vec3 eye = pod.eoOrigin();
        if (!OpticalTargetRef.finite(point) || !OpticalTargetRef.finite(eye) || point.distanceToSqr(eye) > 650 * 650)
            return null;
        Vec3 velocity = area ? Vec3.ZERO : OpticalTargets.velocity(level, ref);
        return OpticalTargetRef.finite(velocity) ? new TurretLock(ref, point, velocity) : null;
    }
    public static void touch(ServerLevel level,LaserTargetingPodBlockEntity pod){
        WORLDS.computeIfAbsent(level,l->new HashMap<>()).put(pod.getBlockPos(),pod);
    }
    public static void remove(ServerLevel level,LaserTargetingPodBlockEntity pod){
        Map<BlockPos,LaserTargetingPodBlockEntity> devices=WORLDS.get(level);if(devices!=null)devices.remove(pod.getBlockPos(),pod);
        pod.eo().remove(level);
    }
    /** Flight control authority comes from the current seat, not proximity to a different aircraft. */
    static boolean sameFlightCraft(ServerLevel level,ServerPlayer player,EoRackDevice rack){
        if(player==null||player.serverLevel()!=level||rack.getLevel()!=level||!rack.eoCanUse(player))return false;
        long ship=rack.eoOwnShipId();
        return OwnAirframe.isOwn(level,VsPhysics.shipId(VsPhysics.seatedShip(player)),ship);
    }
    /** Exact loaded BE identity: adapters, stale directory entries and a replacement at the same block do not qualify. */
    static boolean flightDesignatorAvailable(ServerLevel level,ServerPlayer player,EoRackDevice rack,LaserTargetingPodBlockEntity pod){
        if(!sameFlightCraft(level,player,rack)||pod==null||pod==rack
                ||!EoFlightPlatform.installed(level,rack.eoOwnShipId(),pod)
                ||!EoFlightPlatform.available(level,player,pod))return false;
        UUID actor=player.getUUID();EoStationRuntime runtime=pod.eo();
        if(pod.getUser()!=null&&!actor.equals(pod.getUser())||runtime.hasSession())return false;
        return runtime.taskOwner()==null||actor.equals(runtime.taskOwner())||!runtime.laserEnabled()&&runtime.laserHoldPoint()==null;
    }
    /** Only distinguish a busy emitter from missing hardware on an explicit command, never load a chunk. */
    static String unavailable(ServerLevel level,ServerPlayer player,EoRackDevice rack){
        if(sameFlightCraft(level,player,rack))for(var pod:WORLDS.getOrDefault(level,Map.of()).values()){
            if(pod!=rack&&!pod.isRemoved()&&pod.getLevel()==level&&pod.eoCanIlluminate()
                    &&OwnAirframe.isOwn(level,rack.eoOwnShipId(),pod.eoOwnShipId())&&level.hasChunkAt(pod.getBlockPos())
                    &&level.getExistingBlockEntity(pod.getBlockPos())==pod)return "BUSY";
        }
        return "NO POD";
    }
    /** Only called on explicit L / a new flight-view session; never searches blocks or creates chunk tickets. */
    static LaserTargetingPodBlockEntity flightDesignator(ServerLevel level,ServerPlayer player,EoRackDevice rack,boolean heldOnly){
        if(!sameFlightCraft(level,player,rack))return null;
        return WORLDS.getOrDefault(level,Map.of()).values().stream()
                .filter(pod->flightDesignatorAvailable(level,player,rack,pod))
                .filter(pod->!heldOnly||player.getUUID().equals(pod.eo().taskOwner())&&pod.eo().laserEnabled()&&pod.eo().laserHoldPoint()!=null)
                .min(Comparator.<LaserTargetingPodBlockEntity>comparingInt(pod->player.getUUID().equals(pod.eo().taskOwner())&&pod.eo().laserEnabled()?0:1)
                        .thenComparingDouble(pod->rack.eoOrigin().distanceToSqr(pod.eoOrigin()))
                        .thenComparingLong(pod->pod.getBlockPos().asLong())).orElse(null);
    }
    static boolean confirmedRail(ServerLevel level, BlockPos rack, WeaponLaunchContext cue) {
        if (cue.station() == null || cue.operator() == null) return false;
        var pod = rack.equals(cue.station()) ? EoRackStations.get(level, rack)
                : WORLDS.getOrDefault(level, Map.of()).get(cue.station());
        return pod != null && !pod.isRemoved() && cue.operator().equals(pod.getUser())
                && rack.equals(pod.eoSelectedRack()) && pod.eo().launchContext(level.getGameTime()) == cue;
    }

    /** An alternate trigger may only use its operator's current T view and the exact selected rack. */
    static EoStationRuntime activeForRack(ServerPlayer player, BlockPos rack) {
        ServerLevel level = player.serverLevel();
        var head = EoRackStations.get(level, rack);
        if (head != null && player.getUUID().equals(head.getUser()) && head.eo().hasSession() && head.eoCanUse(player))
            return head.eo();
        for (var pod : WORLDS.getOrDefault(level, Map.of()).values()) {
            if (!pod.isRemoved() && player.getUUID().equals(pod.getUser()) && pod.eo().hasSession()
                    && rack.equals(pod.eoSelectedRack()) && pod.eoCanUse(player)) return pod.eo();
        }
        return null;
    }

    public static void handle(ServerPlayer player,EoIntentPacket p){
        ServerLevel level=player.serverLevel();if(!VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
        if(com.yourname.radaraddon.crew.CrewOpticalStations.handle(player,p))return;
        if(p.action()==EoAction.ENTER){
            Map<BlockPos,LaserTargetingPodBlockEntity> devices=WORLDS.getOrDefault(level,Map.of());
            boolean flight = p.mode()==EoIntentPacket.ENTER_FLIGHT_SUBVIEW;
            long own = flight ? VsPhysics.shipId(VsPhysics.seatedShip(player)) : 0;
            LaserTargetingPodBlockEntity selected=null;
            boolean installed=false;
            double nearest=Double.POSITIVE_INFINITY;
            Vec3 eye=VsPhysics.viewerPosition(player);
            for (var pod:devices.values()) {
                if (flight) {
                    if (!EoFlightPlatform.installed(level,own,pod)) continue;
                    installed=true;
                    if (!EoFlightPlatform.available(level,player,pod)) continue;
                } else if (pod.isRemoved() || !pod.eoCanUse(player)
                        || pod.getUser()!=null && !player.getUUID().equals(pod.getUser())) continue;
                double distance=eye.distanceToSqr(pod.eoOrigin());
                if(distance<nearest){nearest=distance; selected=pod;}
            }
            if(selected==null || !selected.setUser(player.getUUID())){
                if(flight) RadarAddonNetwork.sendToClient(player,new ExitLaserPodPacket(BlockPos.ZERO));
                String text=flight ? (installed?"本机激光吊舱已被占用或超出操作距离":"本机未找到已加载的激光吊舱")
                        :"附近或本载具没有可用光电设备";
                player.displayClientMessage(net.minecraft.network.chat.Component.literal(text),true);
                return;
            }
            Direction face=selected.getBlockState().getValue(LaserTargetingPodBlock.FACING);
            RadarAddonNetwork.sendToClient(player,new EnterLaserPodPacket(selected.getBlockPos(),face.getStepX(),face.getStepZ(),
                    selected.getZoom(),selected.getYawOffset(),selected.getPitchOffset(),selected.getLockedShipId(),selected.isLasing()));return;
        }
        if(EoTurretDevice.route(player,p))return;
        if(EoWingmanStations.handle(player,p))return;
        if(EoRackStations.handle(player,p))return;
        if(!level.hasChunkAt(p.pos()))return;
        if(!(level.getBlockEntity(p.pos()) instanceof LaserTargetingPodBlockEntity pod)||!pod.eoCanUse(player))return;
        if(!player.getUUID().equals(pod.getUser()))return;
        if(p.action()==EoAction.BEGIN)pod.eo().begin(player,p.session());else pod.eo().intent(player,p);
    }
    public static String diagnostics(ServerLevel level){
        var devices=WORLDS.get(level);if(devices==null)return "设备0";
        long queries=0,unknown=0,packets=0;int active=0;
        for(var p:devices.values()){var m=p.eo().metrics;queries+=m.measurements;unknown+=m.unknown;packets+=m.packets;if(p.eo().hasSession()||p.isLasing()||p.eo().track().target()!=null)active++;}
        OpticalRayBudget b=OpticalRayBudget.of(level);
        return "活动设备="+active+" 查询="+queries+" 未知="+unknown+" 单播状态="+packets+" 射线累计="+b.totalRays+" 推迟="+b.deferred+" 共享="+b.reused;
    }
    @SubscribeEvent public static void tick(net.minecraftforge.event.TickEvent.LevelTickEvent e) {
        if (e.phase == net.minecraftforge.event.TickEvent.Phase.END && e.level instanceof ServerLevel level)
            EoTurretDevice.tick(level);
    }
    @SubscribeEvent public static void dismount(net.minecraftforge.event.entity.EntityMountEvent e) {
        if (e.isDismounting() && e.getEntityMounting() instanceof ServerPlayer pilot) {
            TURRET_LOCKS.remove(pilot.getUUID());
            EoTurretDevice.release(pilot.getUUID());
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        if (e.getEntity() instanceof ServerPlayer pilot) {
            TURRET_LOCKS.remove(pilot.getUUID());
            EoTurretDevice.release(pilot.getUUID());
        }
        EoTvSessions.logout(e.getEntity().getUUID());
        UUID player=e.getEntity().getUUID();
        for(var world:WORLDS.entrySet())for(var pod:world.getValue().values()){
            if(player.equals(pod.eo().taskOwner())&&(pod.getUser()==null||player.equals(pod.getUser())))pod.eo().remove(world.getKey());
            if(player.equals(pod.getUser()))pod.setUser(null);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel level){
        EoTurretDevice.clear(level);
        TURRET_LOCKS.values().removeIf(lease -> lease.device().getLevel() == level);
        WORLDS.remove(level);OpticalLaserSources.clear(level);EoTvSessions.clear(level);OpticalRayBudget.clear(level);}}
    @SubscribeEvent public static void stop(ServerStoppedEvent e){
        TURRET_LOCKS.clear();EoTurretDevice.clearAll();WORLDS.clear();OpticalRayBudget.clearAll();
    }
}

record EoTurretLease(LaserTargetingPodBlockEntity device, UUID nonce, UUID seat, long ship) {}
