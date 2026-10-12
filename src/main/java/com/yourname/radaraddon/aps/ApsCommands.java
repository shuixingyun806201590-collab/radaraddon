package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.RadarAddonMod;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ApsCommands {

    private ApsCommands() {}

    @SubscribeEvent
    public static void onStart(ServerStartingEvent event) {
        ApsDiagLog.ensureOpen(event.getServer());
        ApsDiagLog.info("CTRL", "server starting; " + ApsDiagLog.statusLine());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        ApsDiagLog.info("CTRL", "server stopping");
        ApsDiagLog.close();
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("apslog")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("on").executes(ctx -> {
                    ApsDiagLog.ensureOpen(ctx.getSource().getServer());
                    ApsDiagLog.setEnabled(true);
                    ctx.getSource().sendSuccess(() -> Component.literal(ApsDiagLog.statusLine()), true);
                    return 1;
                }))
                .then(Commands.literal("off").executes(ctx -> {
                    ApsDiagLog.setEnabled(false);
                    ctx.getSource().sendSuccess(() -> Component.literal(ApsDiagLog.statusLine()), true);
                    return 1;
                }))
                .then(Commands.literal("status").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(ApsDiagLog.statusLine()
                            + (ApsDiagLog.currentFile() == null ? ""
                            : " path=" + ApsDiagLog.currentFile().toAbsolutePath())), false);
                    return 1;
                }))
                .then(Commands.literal("flush").executes(ctx -> {
                    ApsDiagLog.flush();
                    ctx.getSource().sendSuccess(() -> Component.literal("flushed " + ApsDiagLog.statusLine()), true);
                    return 1;
                }))
        );
    }
}
