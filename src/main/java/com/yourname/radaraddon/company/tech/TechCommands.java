package com.yourname.radaraddon.company.tech;

import com.yourname.radaraddon.RadarAddonMod;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 大厅 GUI 换包前的临时入口。不改网络协议。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TechCommands {

    private TechCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("radartech")
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ctx.getSource().sendSuccess(() -> Component.literal(WorldTechOps.status(p)), false);
                            return 1;
                        })
                        .then(Commands.literal("fund")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String id = StringArgumentType.getString(ctx, "id");
                                            String msg = WorldTechOps.fundHeld(p, id);
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("rp")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String id = StringArgumentType.getString(ctx, "id");
                                            String msg = WorldTechOps.fundRp(p, id);
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("deliver").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            String msg = WorldTechOps.deliver(p);
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("make")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String id = StringArgumentType.getString(ctx, "id");
                                            String msg = WorldTechOps.startLine(p, id);
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("take").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            String msg = WorldTechOps.collect(p);
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
        );
    }
}
