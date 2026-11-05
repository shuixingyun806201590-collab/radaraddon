package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 态势增量的服务器节拍与清理（PL-014 R2）。只调 {@link RadioNetFeed}，顶层类。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadioNetFeedEvents {

    private RadioNetFeedEvents() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
        if (event.getServer().getTickCount() % RadioNetFeed.FLUSH_EVERY != 0 || RadioNetFeed.size() == 0) return;
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
            RadioNetFeed.flush(p);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) RadioNetFeed.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        RadioNetFeed.clear();
    }
}
