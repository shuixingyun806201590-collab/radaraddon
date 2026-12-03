package com.yourname.radaraddon.client.display;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.hmd.HudRadarScope;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Reports only the local cached picture. No world target lookup and no server message. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class AirborneContactCommands {
    private AirborneContactCommands() {}

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_contact")
                .then(Commands.argument("x", IntegerArgumentType.integer())
                        .then(Commands.argument("y", IntegerArgumentType.integer())
                                .then(Commands.argument("z", IntegerArgumentType.integer())
                                        .then(Commands.argument("targetId", LongArgumentType.longArg())
                                                .executes(context -> {
                                                    BlockPos pos = new BlockPos(IntegerArgumentType.getInteger(context, "x"),
                                                            IntegerArgumentType.getInteger(context, "y"),
                                                            IntegerArgumentType.getInteger(context, "z"));
                                                    String text = HudRadarScope.contactDiagnostic(pos,
                                                            LongArgumentType.getLong(context, "targetId"));
                                                    context.getSource().sendSuccess(() -> Component.literal("[RADAR CLIENT] " + text), false);
                                                    return 1;
                                                }))))));
    }
}
