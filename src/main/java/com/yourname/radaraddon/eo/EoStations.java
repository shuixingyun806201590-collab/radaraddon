package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/** Loaded device directory: seat entry does not require a radar block or active radar session. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class EoStations {
    private static final Map<ServerLevel,Map<BlockPos,LaserTargetingPodBlockEntity>> WORLDS=new WeakHashMap<>();
    private EoStations(){}
    public static boolean viewing(ServerPlayer p,long ship){
        if(EoRackStations.viewing(p,ship))return true;
        var devices=WORLDS.get(p.serverLevel());
        if(devices!=null)for(var pod:devices.values())
            if(!pod.isRemoved()&&p.getUUID().equals(pod.getUser())&&pod.eo().hasSession()&&pod.eoOwnShipId()==ship)return true;
        return false;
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
        return ship!=0&&ship==VsPhysics.shipId(VsPhysics.seatedShip(player));
    }
    /** Exact loaded BE identity: adapters, stale directory entries and a replacement at the same block do not qualify. */
    static boolean flightDesignatorAvailable(ServerLevel level,ServerPlayer player,EoRackDevice rack,LaserTargetingPodBlockEntity pod){
        if(!sameFlightCraft(level,player,rack)||pod==null||pod==rack||pod.isRemoved()||pod.getLevel()!=level
                ||!level.hasChunkAt(pod.getBlockPos())||level.getExistingBlockEntity(pod.getBlockPos())!=pod
                ||!pod.eoCanIlluminate()||pod.eoOwnShipId()!=rack.eoOwnShipId()||!pod.eoCanUse(player))return false;
        UUID actor=player.getUUID();EoStationRuntime runtime=pod.eo();
        if(pod.getUser()!=null&&!actor.equals(pod.getUser())||runtime.hasSession())return false;
        return runtime.taskOwner()==null||actor.equals(runtime.taskOwner())||!runtime.laserEnabled()&&runtime.laserHoldPoint()==null;
    }
    /** Only distinguish a busy emitter from missing hardware on an explicit command, never load a chunk. */
    static String unavailable(ServerLevel level,ServerPlayer player,EoRackDevice rack){
        if(sameFlightCraft(level,player,rack))for(var pod:WORLDS.getOrDefault(level,Map.of()).values()){
            if(pod!=rack&&!pod.isRemoved()&&pod.getLevel()==level&&pod.eoCanIlluminate()
                    &&pod.eoOwnShipId()==rack.eoOwnShipId()&&level.hasChunkAt(pod.getBlockPos())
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
            LaserTargetingPodBlockEntity selected=devices.values().stream().filter(d->!d.isRemoved()&&d.eoCanUse(player)
                    &&(d.getUser()==null||player.getUUID().equals(d.getUser())))
                    .min(Comparator.comparingDouble(d->player.position().distanceToSqr(d.eoOrigin()))).orElse(null);
            if(selected==null){player.displayClientMessage(net.minecraft.network.chat.Component.literal("附近或本载具没有可用光电设备"),true);return;}
            if(!selected.setUser(player.getUUID()))return;
            Direction face=selected.getBlockState().getValue(LaserTargetingPodBlock.FACING);
            RadarAddonNetwork.sendToClient(player,new EnterLaserPodPacket(selected.getBlockPos(),face.getStepX(),face.getStepZ(),
                    selected.getZoom(),selected.getYawOffset(),selected.getPitchOffset(),selected.getLockedShipId(),selected.isLasing()));return;
        }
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
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        EoTvSessions.logout(e.getEntity().getUUID());
        UUID player=e.getEntity().getUUID();
        for(var world:WORLDS.entrySet())for(var pod:world.getValue().values()){
            if(player.equals(pod.eo().taskOwner())&&(pod.getUser()==null||player.equals(pod.getUser())))pod.eo().remove(world.getKey());
            if(player.equals(pod.getUser()))pod.setUser(null);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel level){WORLDS.remove(level);OpticalLaserSources.clear(level);EoTvSessions.clear(level);OpticalRayBudget.clear(level);}}
    @SubscribeEvent public static void stop(ServerStoppedEvent e){WORLDS.clear();OpticalRayBudget.clearAll();}
}
