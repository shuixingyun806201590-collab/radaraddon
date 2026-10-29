package com.yourname.radaraddon.client.vsr;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * VSR-1 manual fallback: {@code /radar_client ship_redraw [radius]} re-marks every nearby VS ship's shipyard
 * sections dirty. Client command (no OP, nothing sent to the server). Default radius 128 blocks.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ShipRenderHealCommands {
    public static final int DEFAULT_RADIUS = 128;
    public static final int MAX_RADIUS = 2048;

    private ShipRenderHealCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_client")
                .then(Commands.literal("ship_redraw")
                        .executes(ctx -> run(ctx, DEFAULT_RADIUS))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                                .executes(ctx -> run(ctx, IntegerArgumentType.getInteger(ctx, "radius"))))));
    }

    private static int run(CommandContext<CommandSourceStack> ctx, int radius) {
        int[] r = ShipRenderHealClient.redrawNear(radius);
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.radaraddon.ship_redraw", r[0], r[1], radius), false);
        return Math.max(1, r[0]);
    }
}
