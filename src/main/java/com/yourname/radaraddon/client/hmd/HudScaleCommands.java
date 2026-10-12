package com.yourname.radaraddon.client.hmd;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.yourname.radaraddon.client.screen.HudScaleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class HudScaleCommands {

    private HudScaleCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> open = Commands.literal("hmdhud")
                .executes(ctx -> openGui())
                .then(Commands.literal("reset").executes(ctx -> {
                    HudLayoutPrefs.reset();
                    HudLayoutPrefs.save();
                    ctx.getSource().sendSuccess(() -> Component.translatable("gui.radaraddon.hmdhud.reset_ok"), false);
                    return 1;
                }));
        event.getDispatcher().register(open);
    }

    private static int openGui() {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new HudScaleScreen()));
        return 1;
    }
}
