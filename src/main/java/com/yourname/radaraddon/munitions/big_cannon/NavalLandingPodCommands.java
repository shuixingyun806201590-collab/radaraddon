package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** {@code /landingpod ride} 空中刷仓并强制坐上。不改网络协议。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NavalLandingPodCommands {

	private NavalLandingPodCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("landingpod")
						.then(Commands.literal("ride").requires(s -> s.hasPermission(2)).executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String msg = NavalLandingPodOps.spawnRide(p);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						}))
						.then(Commands.literal("体验").requires(s -> s.hasPermission(2)).executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String msg = NavalLandingPodOps.spawnRide(p);
							ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
							return 1;
						}))
		);
	}
}
