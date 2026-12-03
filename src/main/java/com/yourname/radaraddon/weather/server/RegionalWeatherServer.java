package com.yourname.radaraddon.weather.server;

import com.yourname.radaraddon.weather.net.WeatherNetwork;
import com.yourname.radaraddon.weather.net.WeatherSnapshotPacket;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/** O(players + 8) every five seconds, and one coalesced snapshot per explosion tick. No chunk access. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class RegionalWeatherServer {
    private static final WeakHashMap<ServerLevel,WeatherServerState> STATES=new WeakHashMap<>();
    private RegionalWeatherServer(){}
    private static WeatherServerState state(ServerLevel level){return STATES.computeIfAbsent(level,l->new WeatherServerState());}
    public static void nuclear(ServerLevel level,double x,double y,double z,float power){
        if(level.dimension()!=Level.OVERWORLD || !Float.isFinite(power)
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || Math.abs(x)>30000000 || Math.abs(z)>30000000 || Math.abs(y)>20000000)return;
        var state=state(level);state.timeline.add(level.getGameTime(),x,y,z,power);state.dirty=true;
    }
    private static WeatherSnapshotPacket snapshot(ServerLevel level,WeatherServerState state){
        state.timeline.expire(level.getGameTime());
        return new WeatherSnapshotPacket(level.dimension().location(),level.getGameTime(),com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(level),state.timeline.snapshot());
    }
    private static void send(ServerPlayer player,WeatherSnapshotPacket packet){
        if(WeatherNetwork.CHANNEL.isRemotePresent(player.connection.connection))
            WeatherNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->player),packet);
    }
    private static void joined(ServerPlayer player){send(player,snapshot(player.serverLevel(),state(player.serverLevel())));}
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){if(event.getEntity() instanceof ServerPlayer p)joined(p);}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event){if(event.getEntity() instanceof ServerPlayer p)joined(p);}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event){if(event.getEntity() instanceof ServerPlayer p)joined(p);}
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || level.players().isEmpty())return;
        var state=state(level);long tick=level.getGameTime();
        if(!state.dirty && state.lastSync!=Long.MIN_VALUE && tick>=state.lastSync && tick-state.lastSync<100)return;
        WeatherSnapshotPacket packet=snapshot(level,state);
        for(ServerPlayer player:level.players())send(player,packet);
        state.lastSync=tick;state.dirty=false;
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel() instanceof ServerLevel l)STATES.remove(l);}
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){STATES.clear();}
}
