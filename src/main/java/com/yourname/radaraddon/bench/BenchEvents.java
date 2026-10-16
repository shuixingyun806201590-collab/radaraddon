package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipLostEvent;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BenchEvents {
    private BenchEvents() {}

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        BenchCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        BenchRunner.tick(sl);
    }

    @SubscribeEvent
    public static void damage(ShipDamageEvent event) {
        BenchRunner.onDamage(event);
    }

    @SubscribeEvent
    public static void lost(ShipLostEvent event) {
        BenchRunner.onLost(event);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel && BenchRunner.running()) {
            BenchRunner.stop("level unload");
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        BenchRunner.onServerStop();
    }
}
