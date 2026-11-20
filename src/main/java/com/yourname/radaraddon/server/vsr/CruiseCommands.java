package com.yourname.radaraddon.server.vsr;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsCarried;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * VS speed test (user 11-20): {@code /radar_cruise <m/s>} - the ship the player rides (or stands on) loses gravity and
 * holds that horizontal speed along the player's horizontal look; {@code /radar_cruise stop} ends it. OP 2.
 * <p>A/B for the VSPEED-2 chunk measures: {@code /radar_cruise opt off|on} switches them (not saved);
 * {@code /radar_cruise stats} prints, and every 5 s while a cruise runs the log gets, one {@code [cruise]} line:
 * server MSPT (avg / max of the last 100 ticks), TPS, this ship's physics steps per second, its real speed, loaded
 * chunks, and whether the measures are on. Fly the same route with them on and off and compare those lines.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CruiseCommands {
	/** Players whose ship cruises (for the 5 s log line). Server thread. */
	private static final java.util.Set<java.util.UUID> RIDERS = new java.util.HashSet<>();
	private static int tick;

	private CruiseCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_cruise")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("stop").executes(CruiseCommands::stop))
				.then(Commands.literal("stats").executes(CruiseCommands::stats))
				.then(Commands.literal("opt")
						.then(Commands.literal("on").executes(c -> opt(c, false)))
						.then(Commands.literal("off").executes(c -> opt(c, true))))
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
		RIDERS.add(p.getUUID());
		c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
				"Cruise on ship %d: %.0f m/s heading %.0f deg, zero gravity (/radar_cruise stop to end)",
				com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship), speed, (p.getYRot() % 360 + 360) % 360)), true);
		return 1;
	}

	private static int stop(CommandContext<CommandSourceStack> c) {
		ServerPlayer p = c.getSource().getPlayer();
		Object ship = p == null ? null : VsCarried.ship(p);
		boolean was = ship != null && VsPhysics.cruiseStop(ship);
		if (p != null) RIDERS.remove(p.getUUID());
		c.getSource().sendSuccess(() -> Component.literal(was ? "Cruise stopped" : "No cruise on this ship"), false);
		return was ? 1 : 0;
	}

	private static int opt(CommandContext<CommandSourceStack> c, boolean off) {
		VsAheadConfig.setForcedOff(off);
		c.getSource().sendSuccess(() -> Component.literal("VSPEED-2 chunk measures " + (off ? "OFF (until restart or 'opt on')" : "ON (as in the config file)")), true);
		return 1;
	}

	private static int stats(CommandContext<CommandSourceStack> c) {
		ServerPlayer p = c.getSource().getPlayer();
		String line = p == null ? null : line(p);
		if (line == null) {
			c.getSource().sendFailure(Component.literal("Not on a VS ship"));
			return 0;
		}
		c.getSource().sendSuccess(() -> Component.literal(line), false);
		return 1;
	}

	/** One measurement line for the ship this player is on; null if none. */
	static String line(ServerPlayer p) {
		Object ship = VsCarried.ship(p);
		if (ship == null) return null;
		MinecraftServer server = p.getServer();
		long[] times = server == null ? null : server.tickTimes;
		double avg = 0, max = 0;
		int n = 0;
		if (times != null) {
			for (long t : times) {
				if (t <= 0) continue;
				double ms = t / 1.0e6;
				avg += ms;
				max = Math.max(max, ms);
				n++;
			}
		}
		avg = n > 0 ? avg / n : 0;
		double tps = avg > 0 ? Math.min(20.0, 1000.0 / avg) : 20.0;
		Vec3 v = VsPhysics.linearVelocity(ship);
		double speed = v == null ? 0 : Math.sqrt(v.x * v.x + v.z * v.z);
		int steps = VsPhysics.cruiseStepsPerSecond(ship);
		int chunks = p.serverLevel().getChunkSource().getLoadedChunksCount();
		return String.format(Locale.ROOT, "[cruise] opt=%s mspt=%.1f max=%.1f tps=%.1f physHz=%s speed=%.0f m/s y=%.0f chunks=%d",
				VsAheadConfig.forcedOff() ? "off" : "on", avg, max, tps, steps < 0 ? "-" : Integer.toString(steps), speed, p.getY(), chunks);
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END || RIDERS.isEmpty() || ++tick % 100 != 0) return;
		MinecraftServer server = e.getServer();
		if (server == null) return;
		RIDERS.removeIf(id -> {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null) return true;
			Object ship = VsCarried.ship(p);
			if (ship == null || VsPhysics.cruiseStepsPerSecond(ship) < 0) return true;
			String line = line(p);
			if (line != null) RadarAddonMod.LOGGER.info(line);
			return false;
		});
	}
}
