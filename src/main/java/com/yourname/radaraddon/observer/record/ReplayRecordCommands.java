package com.yourname.radaraddon.observer.record;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * OBS-07 operator commands (permission 2): {@code /radar_replay record start [名字]}, {@code /radar_replay record stop},
 * {@code /radar_replay record status}. The recording is the server's (ReplayRecordServer): it goes on when the operator logs out and
 * does not need an observer session. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ReplayRecordCommands {
    static final int PERMISSION = 2;

    private ReplayRecordCommands() {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_replay")
                .requires(s -> s.hasPermission(PERMISSION))
                .then(Commands.literal("record")
                        .then(Commands.literal("start")
                                .executes(ctx -> start(ctx, ""))
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(ctx -> start(ctx, StringArgumentType.getString(ctx, "name")))))
                        .then(Commands.literal("stop").executes(ReplayRecordCommands::stop))
                        .then(Commands.literal("status").executes(ReplayRecordCommands::status))));
    }

    private static int start(CommandContext<CommandSourceStack> ctx, String name) {
        CommandSourceStack src = ctx.getSource();
        if (ReplayRecordServer.recording()) {
            src.sendFailure(Component.literal(ReplayRecordServer.start(src.getServer(), name, src.getTextName())));
            return 0;
        }
        String text = ReplayRecordServer.start(src.getServer(), name, src.getTextName());
        src.sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!ReplayRecordServer.recording()) {
            src.sendFailure(Component.literal("当前没有服务器录制。"));
            return 0;
        }
        String text = ReplayRecordServer.stop(src.getServer(), "管理员 " + src.getTextName() + " 停止");
        src.sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        String text = ReplayRecordServer.status(src.getServer());
        src.sendSuccess(() -> Component.literal(text), false);
        return ReplayRecordServer.recording() ? 1 : 0;
    }
}
