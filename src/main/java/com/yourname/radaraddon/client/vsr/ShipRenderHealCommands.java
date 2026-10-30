package com.yourname.radaraddon.client.vsr;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * VSR-1 client commands (no OP). {@code /radar_client ship_redraw [radius]}: re-marks nearby ships' sections dirty
 * (Embeddium: recreates missing sections / readiness) and, when the server advertises {@code /radar_vsr}, asks it to
 * re-send those ships' chunks to this player via a vanilla command packet (no mod channel). {@code /radar_client
 * ship_probe [radius]}: read-only diagnosis, see {@link ShipRenderProbeClient}. Default radius 128 blocks.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ShipRenderHealCommands {
    public static final int DEFAULT_RADIUS = 128;
    public static final int MAX_RADIUS = 2048;
    /** Matches {@code ShipChunkResendCommands.MAX_RADIUS} on the server. */
    static final int SERVER_MAX_RADIUS = 512;

    private ShipRenderHealCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_client")
                .then(Commands.literal("ship_redraw")
                        .executes(ctx -> run(ctx, DEFAULT_RADIUS))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                                .executes(ctx -> run(ctx, IntegerArgumentType.getInteger(ctx, "radius")))))
                .then(Commands.literal("ship_probe")
                        .executes(ctx -> probe(ctx, DEFAULT_RADIUS))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                                .executes(ctx -> probe(ctx, IntegerArgumentType.getInteger(ctx, "radius"))))));
    }

    private static int run(CommandContext<CommandSourceStack> ctx, int radius) {
        int[] r = ShipRenderHealClient.redrawNear(radius);
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.radaraddon.ship_redraw", r[0], r[1], radius), false);
        boolean asked = requestServerResend(Math.min(radius, SERVER_MAX_RADIUS));
        ctx.getSource().sendSuccess(() -> Component.translatable(asked
                ? "commands.radaraddon.ship_redraw.resend" : "commands.radaraddon.ship_redraw.no_server"), false);
        return Math.max(1, r[0]);
    }

    /** Sends {@code /radar_vsr resend <radius>} as a normal command packet when the server lists that command. */
    static boolean requestServerResend(int radius) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || connection.getCommands().getRoot().getChild("radar_vsr") == null) return false;
        connection.sendCommand("radar_vsr resend " + radius);
        return true;
    }

    private static int probe(CommandContext<CommandSourceStack> ctx, int radius) {
        List<String> lines = ShipRenderProbeClient.probe(radius);
        for (String line : lines) ctx.getSource().sendSuccess(() -> Component.literal(line), false);
        return lines.size();
    }
}
