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

/** Loaded device directory: seat entry does not require a radar block or active radar session. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class EoStations {
    private static final Map<ServerLevel,Map<BlockPos,LaserTargetingPodBlockEntity>> WORLDS=new WeakHashMap<>();
    private EoStations(){}
    public static void touch(ServerLevel level,LaserTargetingPodBlockEntity pod){
        WORLDS.computeIfAbsent(level,l->new HashMap<>()).put(pod.getBlockPos(),pod);
    }
    public static void remove(ServerLevel level,LaserTargetingPodBlockEntity pod){
        Map<BlockPos,LaserTargetingPodBlockEntity> devices=WORLDS.get(level);if(devices!=null)devices.remove(pod.getBlockPos(),pod);
        pod.eo().remove(level);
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
        for(var devices:WORLDS.values())for(var pod:devices.values())if(e.getEntity().getUUID().equals(pod.getUser()))pod.setUser(null);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel level){WORLDS.remove(level);OpticalLaserSources.clear(level);EoTvSessions.clear(level);OpticalRayBudget.clear(level);}}
    @SubscribeEvent public static void stop(ServerStoppedEvent e){WORLDS.clear();OpticalRayBudget.clearAll();}
}
