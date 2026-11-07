package com.yourname.radaraddon.gps;

import com.yourname.radaraddon.debug.WorldTelemetryId;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon")
public final class GpsWorldLogin {
    private GpsWorldLogin() {}

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.connection == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(player.serverLevel())) return;
        var connection = player.connection.connection;
        if (connection.isMemoryConnection() || !GpsMapNetwork.present(connection)) return;
        var id = WorldTelemetryId.get(player.serverLevel().getServer()).id();
        GpsMapNetwork.send(player, new GpsWorldHelloPacket(id));
    }
}
