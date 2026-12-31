package com.yourname.radaraddon.testflight.craft;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CraftSpeedLimitCommands {
    private CraftSpeedLimitCommands() {}

    @SubscribeEvent public static void start(ServerStartingEvent event) { CraftSpeedLimit.start(event.getServer()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { CraftSpeedLimit.stop(); }

    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("craftlimit").requires(s -> s.hasPermission(2))
                .executes(ctx -> report(ctx.getSource(), false))
                .then(Commands.argument("speed", DoubleArgumentType.doubleArg(
                        CraftSpeedLimit.MIN_SPEED, CraftSpeedLimit.DEFAULT_MAX_SPEED)).executes(ctx -> {
                    CraftSpeedLimit.setMaxSpeed(ctx.getSource().getServer(), DoubleArgumentType.getDouble(ctx,"speed"));
                    return report(ctx.getSource(), true);
                }))
                .then(Commands.literal("reset").executes(ctx -> reset(ctx.getSource())))
                .then(Commands.literal("off").executes(ctx -> reset(ctx.getSource()))));
    }

    private static int reset(CommandSourceStack src) {
        CraftSpeedLimit.reset(src.getServer());
        return report(src, true);
    }

    private static int report(CommandSourceStack src, boolean changed) {
        String value = CraftSpeedLimit.format(CraftSpeedLimit.maxSpeed());
        String text = changed ? "全服战斗机座椅飞控限速已设为 " + value + " m/s。"
                : "当前战斗机座椅飞控限速为 " + value + " m/s（默认 1000 m/s）。用法 /craftlimit <10~1000> | reset | off";
        src.sendSuccess(() -> Component.literal(text), changed);
        return 1;
    }
}
