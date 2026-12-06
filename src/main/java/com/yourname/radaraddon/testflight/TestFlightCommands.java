package com.yourname.radaraddon.testflight;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/** OP-only, server-side test flight; the root command prints the complete short usage. */
public final class TestFlightCommands {
    public static final double DEFAULT_SPEED = 60.0;
    public static final double MAX_SPEED = 1000.0;

    private TestFlightCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("radar_fly")
                .requires(source -> source.hasPermission(2))
                .then(com.yourname.radaraddon.testflight.craft.CraftCommands.tree())
                .executes(context -> help(context.getSource()))
                .then(Commands.literal("on")
                        .executes(context -> enable(context.getSource(), DEFAULT_SPEED))
                        .then(Commands.argument("speed", DoubleArgumentType.doubleArg(0.0, MAX_SPEED))
                                .executes(context -> enable(context.getSource(), DoubleArgumentType.getDouble(context, "speed")))))
                .then(Commands.argument("velocity", DoubleArgumentType.doubleArg(0.0, MAX_SPEED))
                        .executes(context -> enable(context.getSource(), DoubleArgumentType.getDouble(context, "velocity"))))
                .then(Commands.literal("speed")
                        .then(Commands.argument("speed", DoubleArgumentType.doubleArg(0.0, MAX_SPEED))
                                .executes(context -> speed(context.getSource(), DoubleArgumentType.getDouble(context, "speed")))))
                .then(Commands.literal("hover").executes(context -> hover(context.getSource())))
                .then(Commands.literal("stop").executes(context -> hover(context.getSource())))
                .then(Commands.literal("off").executes(context -> off(context.getSource())))
                .then(Commands.literal("status").executes(context -> status(context.getSource()))));
    }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal(
                "坐上 VS 飞机坐垫后：/radar_fly on [速度]（默认 60 m/s）；"
                        + "/radar_fly speed <0–1000>；hover 或 stop 减速悬停；off 解除辅助；status 查看状态。"
                        + "机身保持启用时姿态，沿当前准星方向移动。控制学实体飞行：/radar_fly craft mouse [速度] 或 craft manual。"), false);
        return 1;
    }

    private static ServerPlayer player(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) source.sendFailure(Component.literal("请由已乘坐 VS 坐垫的玩家执行此指令。"));
        return player;
    }

    private static int enable(CommandSourceStack source, double speed) {
        ServerPlayer player = player(source);
        if (player == null) return 0;
        String error = TestFlightSessions.enable(player, speed);
        if (error != null) return failed(source, error);
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "测试飞行已启用：%.1f m/s，沿准星移动并保持机身姿态。"
                        + " /radar_fly hover 减速悬停；/radar_fly off 解除；离座自动解除。", speed)), false);
        return 1;
    }

    private static int speed(CommandSourceStack source, double speed) {
        ServerPlayer player = player(source);
        if (player == null) return 0;
        String error = TestFlightSessions.changeSpeed(player, speed);
        if (error != null) return failed(source, error);
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                speed == 0.0 ? "目标速度 0 m/s：正在减速悬停。" : "目标速度已设为 %.1f m/s，继续沿准星移动。", speed)), false);
        return 1;
    }

    private static int hover(CommandSourceStack source) {
        ServerPlayer player = player(source);
        if (player == null) return 0;
        String error = TestFlightSessions.hover(player);
        if (error != null) return failed(source, error);
        source.sendSuccess(() -> Component.literal(
                "正在减速悬停，减速后保持位置。用 /radar_fly speed <速度> 继续飞行。"), false);
        return 1;
    }

    private static int off(CommandSourceStack source) {
        ServerPlayer player = player(source);
        if (player == null) return 0;
        boolean craft = com.yourname.radaraddon.testflight.craft.CraftSessions.stop(player);
        boolean stopped = TestFlightSessions.disable(player, "", false) || craft;
        source.sendSuccess(() -> Component.literal(stopped
                ? "测试飞行已解除，飞机恢复正常重力和原有控制。"
                : "你当前没有启用测试飞行。"), false);
        return stopped ? 1 : 0;
    }

    private static int status(CommandSourceStack source) {
        ServerPlayer player = player(source);
        if (player == null) return 0;
        String status = com.yourname.radaraddon.testflight.craft.CraftSessions.active(player)
                ? com.yourname.radaraddon.testflight.craft.CraftSessions.status(player) : TestFlightSessions.status(player);
        source.sendSuccess(() -> Component.literal(status), false);
        return 1;
    }

    private static int failed(CommandSourceStack source, String error) {
        source.sendFailure(Component.literal(error));
        return 0;
    }
}
