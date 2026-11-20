package com.yourname.radaraddon.server.vsr;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsCarried;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * VS speed test (user 11-20): {@code /radar_cruise <m/s>} - the ship the player rides (or stands on) loses gravity and
 * holds that horizontal speed along the player's horizontal look; {@code /radar_cruise stop} ends it. OP 2.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CruiseCommands {
	private CruiseCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_cruise")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("stop").executes(CruiseCommands::stop))
				.then(Commands.argument("speed", DoubleArgumentType.doubleArg(0.0, 1000.0))
						.executes(c -> start(c, DoubleArgumentType.getDouble(c, "speed")))));
	}

	private static int start(CommandContext<CommandSourceStack> c, double speed) {
		ServerPlayer p = c.getSource().getPlayer();
		Object ship = p == null ? null : VsCarried.ship(p);
		if (ship == null) {
			c.getSource().sendFailure(Component.literal("Not on a VS ship (ride a seat on it or stand on it)"));
			return 0;
		}
		double yaw = Math.toRadians(p.getYRot());
		double vx = -Math.sin(yaw) * speed, vz = Math.cos(yaw) * speed;
		if (!VsPhysics.cruise(ship, vx, vz)) {
			c.getSource().sendFailure(Component.literal("Ship not loaded"));
			return 0;
		}
		c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
				"Cruise on ship %d: %.0f m/s heading %.0f deg, zero gravity (/radar_cruise stop to end)",
				com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship), speed, (p.getYRot() % 360 + 360) % 360)), true);
		return 1;
	}

	private static int stop(CommandContext<CommandSourceStack> c) {
		ServerPlayer p = c.getSource().getPlayer();
		Object ship = p == null ? null : VsCarried.ship(p);
		boolean was = ship != null && VsPhysics.cruiseStop(ship);
		c.getSource().sendSuccess(() -> Component.literal(was ? "Cruise stopped" : "No cruise on this ship"), false);
		return was ? 1 : 0;
	}
}
