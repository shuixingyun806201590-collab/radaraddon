package com.yourname.radaraddon.diag;

import com.mojang.brigadier.CommandDispatcher;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadarDiagCommands {

    private RadarDiagCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("radardiag")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("pack").executes(ctx -> pack(ctx.getSource(), false)))
                .then(Commands.literal("profile").executes(ctx -> pack(ctx.getSource(), true))));
    }

    private static int pack(CommandSourceStack source, boolean profile) {
        ServerPlayer player = source.getEntity() instanceof ServerPlayer sp ? sp : null;
        if (profile && !RadarDiagGate.on()) {
            source.sendSuccess(() -> Component.literal("§e诊断记录是关的。打开 /vsphys gui 的开关页后再采样。"), false);
            return 0;
        }
        if (profile) {
            source.sendSuccess(() -> Component.literal("§e正在采样，大约 20 秒，服务端会短暂停顿。"), false);
        } else if (RadarDiagPack.wantsBuild()) {
            source.sendSuccess(() -> Component.literal("§e正在打包。"), false);
            return 0;
        } else {
            source.sendSuccess(() -> Component.literal("§a正在打包，完成后送到本机 radaraddon/inbox。"), false);
        }
        RadarDiagPack.request(player, source.getServer(), profile);
        return 1;
    }
}
