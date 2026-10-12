package com.yourname.radaraddon.activity;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** {@code /activity} 进出活动维；OP 可用 save/reset/list/kick/on/off。不改网络协议。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ActivityCommands {

	private ActivityCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("activity")
						.executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String msg = ActivityOps.toggle(p);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						})
						.then(Commands.literal("status").executes(ctx -> {
							String msg = ActivityOps.status(ctx.getSource().getServer());
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						}))
						.then(Commands.literal("on").requires(s -> s.hasPermission(2)).executes(ctx -> {
							String msg = ActivityOps.setEnabled(ctx.getSource().getServer(), true);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
							return 1;
						}))
						.then(Commands.literal("off").requires(s -> s.hasPermission(2)).executes(ctx -> {
							String msg = ActivityOps.setEnabled(ctx.getSource().getServer(), false);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
							return 1;
						}))
						.then(Commands.literal("开").requires(s -> s.hasPermission(2)).executes(ctx -> {
							String msg = ActivityOps.setEnabled(ctx.getSource().getServer(), true);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
							return 1;
						}))
						.then(Commands.literal("关").requires(s -> s.hasPermission(2)).executes(ctx -> {
							String msg = ActivityOps.setEnabled(ctx.getSource().getServer(), false);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
							return 1;
						}))
						.then(Commands.literal("enter").executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String msg = ActivityOps.enter(p);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						}))
						.then(Commands.literal("leave").executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String msg = ActivityOps.leave(p);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						}))
						.then(Commands.literal("kick")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> {
									int n = ActivityOps.kickAll(ctx.getSource().getServer());
									ctx.getSource().sendSuccess(
											() -> Component.literal("§a已移出活动维 " + n + " 人"), true);
									return n;
								})
								.then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
									ServerPlayer t = EntityArgument.getPlayer(ctx, "player");
									String msg = ActivityOps.kick(t);
									ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
									return 1;
								})))
						.then(Commands.literal("save")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> {
									String msg = ActivityOps.save(ctx.getSource().getServer(),
											ActivitySnapFiles.DEFAULT_SLOT);
									ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
									return 1;
								})
								.then(Commands.argument("name", StringArgumentType.word()).executes(ctx -> {
									String msg = ActivityOps.save(ctx.getSource().getServer(),
											StringArgumentType.getString(ctx, "name"));
									ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
									return 1;
								})))
						.then(Commands.literal("reset")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> {
									var src = ctx.getSource();
									var player = src.getPlayer();
									String msg = ActivityOps.reset(src.getServer(),
											ActivitySnapFiles.DEFAULT_SLOT,
											player == null ? null : player.getUUID());
									src.sendSuccess(() -> Component.literal(msg), true);
									return 1;
								})
								.then(Commands.argument("name", StringArgumentType.word()).executes(ctx -> {
									var src = ctx.getSource();
									var player = src.getPlayer();
									String msg = ActivityOps.reset(src.getServer(),
											StringArgumentType.getString(ctx, "name"),
											player == null ? null : player.getUUID());
									src.sendSuccess(() -> Component.literal(msg), true);
									return 1;
								})))
						.then(Commands.literal("list")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> {
									String msg = ActivityOps.list(ctx.getSource().getServer());
									ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
									return 1;
								}))
		);
	}
}
