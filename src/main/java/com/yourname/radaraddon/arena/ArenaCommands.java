package com.yourname.radaraddon.arena;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ArenaCommands {

    private ArenaCommands() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ArenaOps.serverTick(event.getServer());
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            ArenaOps.onPlayerDeath(sp);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            ArenaOps.onRespawn(sp);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        // 断线计时在 tick 中处理；此处不强制结束
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("arena")
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ArenaOps.openGui(p);
                            return 1;
                        })
                        .then(Commands.literal("join")
                                .then(Commands.argument("side", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String side = StringArgumentType.getString(ctx, "side").toLowerCase();
                                            ArenaSide s = switch (side) {
                                                case "blue", "b", "蓝" -> ArenaSide.BLUE;
                                                case "red", "r", "红" -> ArenaSide.RED;
                                                case "spec", "s", "观战" -> ArenaSide.SPEC;
                                                default -> ArenaSide.NONE;
                                            };
                                            if (s == ArenaSide.NONE) {
                                                ctx.getSource().sendFailure(Component.literal("§c用法: /arena join blue|red|spec"));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() ->
                                                    Component.literal(ArenaOps.join(p, s)), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("leave").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal(ArenaOps.leave(p)), false);
                            return 1;
                        }))
                        .then(Commands.literal("pve")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    boolean on = ArenaRoom.get().pveMode;
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            on ? "§aPVE: 开启 · 玩家仅 BLUE/观战 · RED 用 AI"
                                                    : "§ePVE: 关闭 · 用法 /arena pve on|off"), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.setPveMode(p, true)), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.setPveMode(p, false)), false);
                                    return 1;
                                })))
                        .then(Commands.literal("reset")
                                .requires(s -> s.hasPermission(3))
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.adminForceReset(p)), false);
                                    return 1;
                                }))
                        .then(Commands.literal("devmode")
                                .requires(s -> s.hasPermission(3))
                                .executes(ctx -> {
                                    boolean on = ArenaRoom.get().devToolsEnabled;
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            on ? "§a开发者模式: 开启" : "§e开发者模式: 关闭"
                                                    + " · 用法 /arena devmode on|off"), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.setDevToolsEnabled(p, true)), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.setDevToolsEnabled(p, false)), false);
                                    return 1;
                                })))
                        .then(Commands.literal("ready").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal(ArenaOps.ready(p, true)), false);
                            return 1;
                        }))
                        .then(Commands.literal("unready").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal(ArenaOps.ready(p, false)), false);
                            return 1;
                        }))
                        .then(Commands.literal("start").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal(ArenaOps.start(p)), false);
                            return 1;
                        }))
                        .then(Commands.literal("hud").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ArenaOps.openMatchHud(p);
                            return 1;
                        }))
                        .then(Commands.literal("surrender").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            ctx.getSource().sendSuccess(() ->
                                    Component.literal(ArenaOps.surrender(p)), false);
                            return 1;
                        }))
                        .then(Commands.literal("dev")
                                .requires(s -> s.hasPermission(3))
                                .then(Commands.literal("solo").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(ArenaOps.devSolo(p)), false);
                                    return 1;
                                }))
                                .then(Commands.literal("reset").executes(ctx -> {
                                    if (!ArenaOps.canUseDevTools(ctx.getSource().getPlayerOrException())) {
                                        ctx.getSource().sendFailure(Component.literal(
                                                "§c需先 /arena devmode on"));
                                        return 0;
                                    }
                                    ArenaRoom.get().hardReset();
                                    ArenaOps.syncAll(ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal("§e[DEV] 大厅已硬重置"), false);
                                    return 1;
                                })))
        );
    }
}
