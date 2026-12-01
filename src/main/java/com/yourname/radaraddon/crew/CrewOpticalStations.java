package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

/** Exact selected-weapon sessions. No world/ship scan, remote mount address or synthetic sensor lock. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CrewOpticalStations {
    private static final Map<ServerLevel,Map<BlockPos,CrewOpticalDevice>> WORLDS=new IdentityHashMap<>();
    private static final String LAUNCH="CrewOpticalLaunch",ANNOUNCED="CrewOpticalAnnounced";
    private CrewOpticalStations() {}
    public static CrewOpticalDevice get(ServerLevel level,BlockPos rack) {
        if(level==null || !VsPhysics.isLiveLevel(level))return null;
        var map=WORLDS.get(level);var d=map==null?null:map.get(rack);
        if(d==null || d.getUser()==null || level.getGameTime()<d.lastIntent || level.getGameTime()-d.lastIntent>40)return null;
        return d.eoCanUse(level.getServer().getPlayerList().getPlayer(d.operator))?d:null;
    }
    public static void open(ServerPlayer player,long vehicle,long epoch,CrewGunBackend backend,com.yourname.radaraddon.crew.backend.CrewRackTarget mount) {
        if(mount==null || !mount.optical() || mount.opticalFrame()==null || !CrewGun.opticalAccess(player,vehicle,epoch,mount.position()))return;
        var level=player.serverLevel();var old=EoRackStations.get(level,mount.position());
        if(old!=null&&old.getUser()!=null&&!player.getUUID().equals(old.getUser()))return;
        var devices=WORLDS.computeIfAbsent(level,k->new HashMap<>());
        var occupied=devices.get(mount.position());if(occupied!=null&&!occupied.operator.equals(player.getUUID()))return;
        for(var iterator=devices.values().iterator();iterator.hasNext();) {
            var d=iterator.next();if(d.operator.equals(player.getUUID())) { close(d);iterator.remove(); }
        }
        if(old!=null)old.setUser(null);
        var device=new CrewOpticalDevice(player,vehicle,epoch,backend,mount);devices.put(mount.position(),device);
        CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->player),new CrewOpticalEnterPacket(vehicle,epoch,mount.position(),mount.entity()==null?0:mount.entity().getId(),mount.local()));
    }
    public static boolean handle(ServerPlayer player,EoIntentPacket packet) {
        if(packet.action()==EoAction.ENTER)return false;
        var all=WORLDS.get(player.serverLevel());var d=all==null?null:all.get(packet.pos());if(d==null)return false;
        if(!d.eoCanUse(player)||!player.getUUID().equals(d.getUser()))return true;
        var session=d.eo().session();var before=session.id();long sequence=session.sequence();
        if(packet.action()==EoAction.BEGIN) d.eo().begin(player,packet.session());
        else {
            if(d.backend.firePending(d.server,d.ship()) && (packet.action()==EoAction.CONFIG||packet.action()==EoAction.DESIGNATE_GPS))return true;
            d.eo().intent(player,packet);
        }
        if(packet.session().equals(session.id()) && (!before.equals(session.id()) || session.sequence()>sequence)
            && Float.isFinite(packet.yaw()) && Float.isFinite(packet.pitch()) && Float.isFinite(packet.zoom()))d.lastIntent=d.server.getGameTime();
        return true;
    }
    public static boolean controls(ServerPlayer player,long ship,long epoch) {
        var all=WORLDS.get(player.serverLevel());if(all==null)return false;
        return all.values().stream().anyMatch(d->d.vehicle==ship&&d.epoch==epoch&&d.operator.equals(player.getUUID())&&d.getUser()!=null&&d.eoCanUse(player));
    }
    /** A different physical pod must not rewrite a crew-held weapon's preset. */
    public static boolean configurationAllowed(ServerLevel level,BlockPos rack,Object device,ServerPlayer player) {
        if(!CrewGun.crewOwnsMount(level,rack))return true;
        var current=get(level,rack);
        return current!=null && current==device && current.eoCanUse(player) && !current.backend.firePending(level,current.ship());
    }
    public static void mark(ServerLevel level,BlockPos rack,Entity entity) {
        var d=get(level,rack);var c=OpticalWeaponService.flightContext(entity);
        if(d==null || c==null || !d.operator.equals(c.operator()) || !rack.equals(c.station()))return;
        var tag=new net.minecraft.nbt.CompoundTag();tag.putLong("rack",rack.asLong());tag.putString("dimension",level.dimension().location().toString());
        entity.getPersistentData().put(LAUNCH,tag);
    }
    /** Called only after a real synchronous receipt or Fleet's committed pending cell. */
    public static boolean launched(ServerLevel level,BlockPos rack,Entity entity) {
        if(entity==null || entity.level()!=level)return false;
        var n=entity.getPersistentData();if(!n.contains(LAUNCH,10))return false;
        var tag=n.getCompound(LAUNCH);var c=OpticalWeaponService.flightContext(entity);
        if(rack==null || tag.getLong("rack")!=rack.asLong() || !tag.getString("dimension").equals(level.dimension().location().toString())
            || c==null || c.operator()==null || !rack.equals(c.station()))return false;
        if(n.getBoolean(ANNOUNCED))return true;
        if(level.getEntity(entity.getUUID())!=entity && com.yourname.radaraddon.munition.runtime.MunitionRuntime.live(entity)==null)return false;
        n.putBoolean(ANNOUNCED,true);var p=level.getServer().getPlayerList().getPlayer(c.operator());if(p==null)return true;
        EoNetwork.send(p,new EoFlightPacket(entity.getUUID(),c.mode().ordinal()));
        RadarAddonNetwork.sendToClient(p,new LaserPodMunitionSpawnPacket(entity.getId(),entity.getUUID()));
        return true;
    }
    private static void close(CrewOpticalDevice d) {
        var player=d.server.getServer().getPlayerList().getPlayer(d.operator);
        if(player!=null)RadarAddonNetwork.sendToClient(player,new ExitLaserPodPacket(d.getBlockPos()));
        d.eo().remove(d.server);d.setUser(null);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel level)||!VsPhysics.isLiveLevel(level))return;
        var map=WORLDS.get(level);if(map==null)return;
        for(var it=map.values().iterator();it.hasNext();) {
            var d=it.next();var player=level.getServer().getPlayerList().getPlayer(d.operator);long now=level.getGameTime();
            if(d.getUser()==null||!d.eoCanUse(player)||now<d.lastIntent||now-d.lastIntent>40) { close(d);it.remove(); }
            else d.eo().tick(level);
        }
        if(map.isEmpty())WORLDS.remove(level);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel level) { var all=WORLDS.remove(level);if(all!=null)all.values().forEach(CrewOpticalStations::close); }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { WORLDS.clear(); }
}
