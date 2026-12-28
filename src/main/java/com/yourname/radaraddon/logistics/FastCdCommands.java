package com.yourname.radaraddon.logistics;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon")
public final class FastCdCommands {
    private FastCdCommands() {}

    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radaraddon").then(command()));
        event.getDispatcher().register(Commands.literal("campaign")
                .then(Commands.literal("logistics").then(command())));
    }
    private static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("fastcd").requires(source -> source.hasPermission(2))
                .then(Commands.literal("on").executes(c -> run(c.getSource(), true)))
                .then(Commands.literal("off").executes(c -> run(c.getSource(), false)))
                .then(Commands.literal("status").executes(c -> run(c.getSource(), null)));
    }
    private static int run(CommandSourceStack source, Boolean on) {
        var level = source.getServer().overworld();
        FastCd clock = FastCd.get(level);
        if (on != null) clock.set(on, level.getGameTime(), System.currentTimeMillis());
        source.sendSuccess(() -> Component.literal(clock.enabled()
                ? "fastcd on · 生产、科研、整备及后勤冷却已缩短至 5 秒，正常扣料"
                : "fastcd off · 使用正式耗时和冷却"), on != null);
        return 1;
    }
}
