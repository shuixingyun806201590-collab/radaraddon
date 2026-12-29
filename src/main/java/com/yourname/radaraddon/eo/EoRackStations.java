package com.yourname.radaraddon.eo;

import java.util.*;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.eo.net.EoIntentPacket;
import com.yourname.radaraddon.network.EnterLaserPodPacket;
import com.yourname.radaraddon.network.ExitLaserPodPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only active viewers own an in-memory rack station; no world scans, phantom blocks or chunk tickets. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class EoRackStations {
    private static final Map<ServerLevel,Map<BlockPos,EoRackDevice>> WORLDS=new IdentityHashMap<>();
    private EoRackStations() {}
    /** Called before EoStations' real-pod routing. False means this packet is not for a rack adapter. */
    public static boolean handle(ServerPlayer player,EoIntentPacket packet) {
        ServerLevel level=player.serverLevel();
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level)||!level.hasChunkAt(packet.pos()))return false;
        if(level.getExistingBlockEntity(packet.pos()) instanceof com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity)return false;
        if(packet.action()==EoAction.BEGIN&&EoRackSessionHistory.retired(level,player.getUUID(),packet.session()))return true;
        Map<BlockPos,EoRackDevice> devices=WORLDS.computeIfAbsent(level,l->new HashMap<>());
        EoRackDevice device=devices.get(packet.pos());
        if(device!=null&&device.getUser()==null){
            device.eo().remove(level);devices.remove(packet.pos());device=null;
        }
        if(device==null){
            if(packet.action()!=EoAction.BEGIN)return false;
            EoRackDevice candidate=new EoRackDevice(level,packet.pos());
            if(!candidate.eoCanUse(player))return false;
            // A player can operate only one rack head; releasing does not mutate another player's view.
            for(var entry:devices.values())if(player.getUUID().equals(entry.getUser()))entry.setUser(null);
            candidate.setUser(player.getUUID());devices.put(packet.pos().immutable(),candidate);
            if(packet.mode()==EoIntentPacket.BEGIN_SUBVIEW||packet.mode()==EoIntentPacket.BEGIN_FLIGHT_SUBVIEW){
                // Corner seeker tile: open the session at once and leave the player's own view alone.
                candidate.beginView(player,packet);
                return true;
            }
            Direction face=RackVsLaunch.facing(level.getBlockState(packet.pos()));
            RadarAddonNetwork.sendToClient(player,new EnterLaserPodPacket(packet.pos(),face.getStepX(),face.getStepZ(),candidate.getZoom(),0,0,0,false));
            return true;
        }
        if(!device.eoCanUse(player)||!player.getUUID().equals(device.getUser()))return true;
        if(packet.action()==EoAction.BEGIN)device.beginView(player,packet);
        else device.eo().intent(player,packet);
        return true;
    }
    static boolean viewing(ServerPlayer p,long ship){
        var devices=WORLDS.get(p.serverLevel());
        if(devices!=null)for(var head:devices.values())
            if(p.getUUID().equals(head.getUser())&&head.eo().hasSession()&&head.eoOwnShipId()==ship)return true;
        return false;
    }
    public static EoRackDevice get(ServerLevel level,BlockPos rack) {
        var devices=WORLDS.get(level);return devices==null?null:devices.get(rack);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel level))return;
        var devices=WORLDS.get(level);if(devices==null)return;
        var iterator=devices.values().iterator();
        while(iterator.hasNext()){
            EoRackDevice device=iterator.next();UUID user=device.getUser();
            ServerPlayer viewer=user==null?null:level.getServer().getPlayerList().getPlayer(user);
            if(viewer==null||!device.eoCanUse(viewer)){
                if(viewer!=null)RadarAddonNetwork.sendToClient(viewer,new ExitLaserPodPacket(device.getBlockPos()));
                device.setUser(null);device.eo().remove(level);iterator.remove();continue;
            }
            device.eo().tick(level);
        }
        if(devices.isEmpty())WORLDS.remove(level);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel() instanceof ServerLevel level){WORLDS.remove(level);EoRackSessionHistory.clear(level);}}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){WORLDS.clear();EoRackSessionHistory.clearAll();}
}
