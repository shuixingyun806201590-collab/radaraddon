package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PL-010 活动载具 Forge 事件：开服重建索引、每秒超距判定、每 10 s 清理、登录同步。
 * 用户 11-03 定：死亡事件不触发任何事；不拦拆块/掉落。EventBus 顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EventVehEvents {

    private static final int LEASH_TICKS = 20;
    private static final int SWEEP_TICKS = 200;
    private static int tick;

    private EventVehEvents() {}

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        EventVehSavedData.get(event.getServer()).reindex();
        tick = 0;
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        EventVehOps.onServerStopped();
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tick++;
        if (tick % LEASH_TICKS == 0) EventVehOps.checkLeash(event.getServer());
        if (tick >= SWEEP_TICKS) {
            tick = 0;
            EventVehOps.sweep(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) EventVehOps.sendState(sp, 0);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        EventVehOps.forget(event.getEntity().getUUID());
    }
}
