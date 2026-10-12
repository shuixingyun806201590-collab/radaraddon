package com.yourname.radaraddon.industry;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** {@code /industry} 进出公共工业维；OP 可用 {@code /industry kick}。不改网络协议。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class IndustryCommands {

	private IndustryCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("industry")
						.executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String msg = IndustryOps.toggle(p);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						})
						.then(Commands.literal("enter").executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String msg = IndustryOps.enter(p);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						}))
						.then(Commands.literal("leave").executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String msg = IndustryOps.leave(p);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						}))
						.then(Commands.literal("kick")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> {
									int n = IndustryOps.kickAll(ctx.getSource().getServer());
									ctx.getSource().sendSuccess(
											() -> Component.literal("§a已移出工业维 " + n + " 人"), true);
									return n;
								})
								.then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
									ServerPlayer t = EntityArgument.getPlayer(ctx, "player");
									String msg = IndustryOps.kick(t);
									ctx.getSource().sendSuccess(() -> Component.literal(msg), true);
									return 1;
								})))
		);
	}
}
