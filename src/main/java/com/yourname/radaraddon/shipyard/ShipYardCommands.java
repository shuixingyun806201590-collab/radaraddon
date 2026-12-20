package com.yourname.radaraddon.shipyard;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.ShipYardActionPacket;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipYardCommands {

    private ShipYardCommands() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ShipYardOps.serverTick(event.getServer());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            ShipYardOps.touchOnline(sp);
        }
    }

    private static boolean blockedMyship(CommandSourceStack src) {
        try {
            ServerPlayer p = src.getPlayerOrException();
            if (ShipYardPlayerAccess.mayUse(p)) return false;
            src.sendFailure(Component.literal(ShipYardPlayerAccess.DENY));
            return true;
        } catch (Exception e) {
            return true;
        }
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("myship")
                        .then(YardFactory.commands())
                        .executes(ctx -> {
                            if (blockedMyship(ctx.getSource())) return 0;
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(p)) {
                                ctx.getSource().sendFailure(Component.literal("§c对战中禁用 /myship"));
                                return 0;
                            }
                            ShipYardActionPacket.open(p);
                            ctx.getSource().sendSuccess(() -> Component.literal("§a已打开船只管理"), false);
                            return 1;
                        })
                        .then(Commands.literal("unbind").executes(ctx -> {
                            if (blockedMyship(ctx.getSource())) return 0;
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(p)) {
                                ctx.getSource().sendFailure(Component.literal("§c对战中禁用"));
                                return 0;
                            }
                            String msg = ShipYardOps.unbind(p, false);
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("claim").executes(ctx -> {
                            if (blockedMyship(ctx.getSource())) return 0;
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(p)) {
                                ctx.getSource().sendFailure(Component.literal("§c对战中禁用"));
                                return 0;
                            }
                            String msg = ShipYardOps.claimNearest(p);
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("deposit").executes(ctx -> {
                            if (blockedMyship(ctx.getSource())) return 0;
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            String msg = ShipYardOps.deposit(p);
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("withdraw").executes(ctx -> {
                            if (blockedMyship(ctx.getSource())) return 0;
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            String msg = ShipYardOps.withdraw(p);
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("store").executes(ctx -> {
                            if (blockedMyship(ctx.getSource())) return 0;
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(p)) {
                                ctx.getSource().sendFailure(Component.literal("§c对战中禁用"));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal(ShipYardOps.store(p)), false);
                            return 1;
                        }))
                        .then(Commands.literal("share")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .executes(ctx -> {
                                            if (blockedMyship(ctx.getSource())) return 0;
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String msg = ShipYardOps.addPartner(p,
                                                    StringArgumentType.getString(ctx, "player"));
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("unshare")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .executes(ctx -> {
                                            if (blockedMyship(ctx.getSource())) return 0;
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String msg = ShipYardOps.removePartner(p,
                                                    StringArgumentType.getString(ctx, "player"));
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("leave")
                                .then(Commands.argument("owner", StringArgumentType.word())
                                        .executes(ctx -> {
                                            if (blockedMyship(ctx.getSource())) return 0;
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String msg = ShipYardOps.leaveShare(p,
                                                    StringArgumentType.getString(ctx, "owner"));
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })))
        );

        event.getDispatcher().register(
                Commands.literal("shipbin")
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(p)) {
                                ctx.getSource().sendFailure(Component.literal("§c对战中禁用回收站"));
                                return 0;
                            }
                            com.yourname.radaraddon.network.RecycleBinActionPacket.open(p);
                            ctx.getSource().sendSuccess(() -> Component.literal("§a已打开船只回收站"), false);
                            return 1;
                        })
        );
    }
}
