package com.yourname.radaraddon.firecontrol;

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
public final class FireControlCommands {

    private FireControlCommands() {}

    @SubscribeEvent
    public static void onStart(ServerStartingEvent event) {
        FireControlDiagLog.ensureOpen(event.getServer());
        FireControlDiagLog.info("CTRL", "server starting; " + FireControlDiagLog.statusLine());
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        FireControlDiagLog.info("CTRL", "server stopping");
        FireControlDiagLog.close();
        FireControlWarmStart.clearAll();
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("fclog")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("on").executes(ctx -> {
                    FireControlDiagLog.ensureOpen(ctx.getSource().getServer());
                    FireControlDiagLog.setEnabled(true);
                    ctx.getSource().sendSuccess(() -> Component.literal(FireControlDiagLog.statusLine()), true);
                    return 1;
                }))
                .then(Commands.literal("off").executes(ctx -> {
                    FireControlDiagLog.setEnabled(false);
                    ctx.getSource().sendSuccess(() -> Component.literal(FireControlDiagLog.statusLine()), true);
                    return 1;
                }))
                .then(Commands.literal("status").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(FireControlDiagLog.statusLine()
                            + (FireControlDiagLog.currentFile() == null ? ""
                            : " path=" + FireControlDiagLog.currentFile().toAbsolutePath())), false);
                    return 1;
                }))
                .then(Commands.literal("flush").executes(ctx -> {
                    FireControlDiagLog.flush();
                    ctx.getSource().sendSuccess(() -> Component.literal("flushed " + FireControlDiagLog.statusLine()), true);
                    return 1;
                }))
                .then(Commands.literal("pred").executes(ctx -> {
                    String msg = FireControlPrediction.fresh(60_000)
                            ? String.format("pred #%d target=%.1f,%.1f,%.1f lead=%.1f,%.1f,%.1f aim=%.1f,%.1f,%.1f n=%.2f maxT=%d %s",
                            FireControlPrediction.targetId,
                            FireControlPrediction.targetPos.x, FireControlPrediction.targetPos.y, FireControlPrediction.targetPos.z,
                            FireControlPrediction.leadPos.x, FireControlPrediction.leadPos.y, FireControlPrediction.leadPos.z,
                            FireControlPrediction.aimPoint.x, FireControlPrediction.aimPoint.y, FireControlPrediction.aimPoint.z,
                            FireControlPrediction.charge, FireControlPrediction.maxTicks, FireControlPrediction.loadLabel)
                            : "no fresh prediction (open ballistic assist HUD or naval FC + lock first)";
                    FireControlDiagLog.info("PRED", msg);
                    FireControlDiagLog.flush();
                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                    return 1;
                }))
        );
    }
}
