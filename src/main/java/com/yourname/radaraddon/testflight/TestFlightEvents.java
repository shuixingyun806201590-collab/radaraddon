package com.yourname.radaraddon.testflight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Dedicated-server-safe registration; no client event or packet is needed for world-space look. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TestFlightEvents {
    private TestFlightEvents() {}

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        TestFlightCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) TestFlightSessions.tick(event.getServer());
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) TestFlightSessions.disable(player, "", false);
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TestFlightSessions.disable(player, "已切换维度，测试飞行已解除。", true);
        }
    }

    @SubscribeEvent
    public static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TestFlightSessions.disable(player, "玩家死亡，测试飞行已解除。", true);
        }
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        TestFlightSessions.shutdown(event.getServer());
    }
}
