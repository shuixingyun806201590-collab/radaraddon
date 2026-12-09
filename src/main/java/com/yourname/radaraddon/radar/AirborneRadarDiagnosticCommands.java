package com.yourname.radaraddon.radar;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-only command/event path: no client renderer classes are referenced. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AirborneRadarDiagnosticCommands {
    private AirborneRadarDiagnosticCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_airborne")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("ir")
                        .executes(context -> IrRackProbe.start(context.getSource(), 0L))
                        .then(Commands.argument("shipId", LongArgumentType.longArg(1L))
                                .executes(context -> IrRackProbe.start(context.getSource(),
                                        LongArgumentType.getLong(context, "shipId"))))
                        .then(Commands.literal("off").executes(context -> IrRackProbe.stop(context.getSource()))))
                .then(Commands.literal("trace")
                        .then(Commands.argument("targetId", LongArgumentType.longArg())
                                .executes(context -> AirborneRadarDiagnostics.start(context.getSource(),
                                        LongArgumentType.getLong(context, "targetId")))))
                .then(Commands.literal("status").executes(context -> AirborneRadarDiagnostics.status(context.getSource())))
                .then(Commands.literal("off").executes(context -> AirborneRadarDiagnostics.stop(context.getSource()))));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            AirborneRadarDiagnostics.tick();
            IrRackProbe.tick();
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        IrRackProbe.logout(event.getEntity().getUUID());
        AirborneRadarDiagnostics.logout(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        IrRackProbe.clear();
        AirborneRadarDiagnostics.clear();
    }
}
