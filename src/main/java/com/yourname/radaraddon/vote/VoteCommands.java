package com.yourname.radaraddon.vote;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class VoteCommands {

    private VoteCommands() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        VoteOps.serverTick(event.getServer());
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("vote")
                        .then(Commands.literal("restart")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String msg = VoteOps.startVote(p, "restart");
                                    reply(ctx.getSource(), msg);
                                    return 1;
                                }))
                        .then(Commands.literal("killall")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String msg = VoteOps.startVote(p, "killall");
                                    reply(ctx.getSource(), msg);
                                    return 1;
                                }))
                        .then(Commands.literal("yes")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    reply(ctx.getSource(), VoteOps.voteYes(p));
                                    return 1;
                                }))
                        .then(Commands.literal("no")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    reply(ctx.getSource(), VoteOps.voteNo(p));
                                    return 1;
                                }))
                        .then(Commands.literal("tpa")
                                .then(Commands.argument("target", EntityArgument.player())
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
                                            reply(ctx.getSource(), VoteOps.startTpa(p, target));
                                            return 1;
                                        })))
                        .then(Commands.literal("tpaccept")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    reply(ctx.getSource(), VoteOps.acceptTpa(p));
                                    return 1;
                                }))
                        .then(Commands.literal("tpdeny")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    reply(ctx.getSource(), VoteOps.denyTpa(p));
                                    return 1;
                                }))
                        .then(Commands.literal("shiptp")
                                .then(Commands.argument("shipname", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String name = StringArgumentType.getString(ctx, "shipname");
                                            reply(ctx.getSource(), VoteOps.startShiptp(p, name));
                                            return 1;
                                        })))
        );
    }

    private static void reply(net.minecraft.commands.CommandSourceStack source, String msg) {
        if (msg == null) return;
        if (msg.startsWith("§c") || msg.startsWith("§4")) {
            source.sendFailure(Component.literal(msg));
        } else {
            source.sendSuccess(() -> Component.literal(msg), false);
        }
    }
}
