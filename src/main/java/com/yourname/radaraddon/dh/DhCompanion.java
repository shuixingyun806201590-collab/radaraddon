package com.yourname.radaraddon.dh;

import com.mojang.brigadier.CommandDispatcher;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * PL-024 A: on a dedicated server that has Distant Horizons installed, this mod looks after it so that nobody has to
 * touch DH's settings.
 * <p>
 * (1) When the server has started: DH's own limits on what it sends and generates for players are set to cautious
 * values (DH's defaults are 500 KB/s a player with no limit for all together, and generation on request out to 4096
 * chunks). (2) Every two seconds the server's average tick is looked at: slow, and DH's threads and request rate are
 * halved, and halved again; easy again for a while, and they are given back a step at a time. (3) With nobody online
 * and the server idle, DH is told to make its far terrain about the spawn, ring by ring ("dh pregen", a command DH has
 * on dedicated servers only), and told to stop the moment somebody joins or the ticks slow down.
 * <p>
 * Nothing here is built against DH: its settings are reached by name ({@link DhSettings}), its command through the
 * server's own command dispatcher. What is not found is left alone and said in the log and in /radar_dh. In single
 * player and on a server without DH nothing happens at all.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhCompanion {
	private static final int[] RINGS = {32, 64, 96, 128, 192, 256, 384, 512, 768, 1024, 1536, 2048, 3072, 4096};
	private static DhSettings settings;
	private static boolean active;
	private static String state = "not looked yet";
	/** What DH had when the server started: the governor's full strength. */
	private static int baseThreads = -1, baseRequests = -1;
	private static double baseRatio = 1.0;
	private static int level, easyChecks;
	/** Pre-generation: the ring being made (index into RINGS), whether DH is at it, ticks without a player. */
	private static int ring, quietTicks;
	private static boolean pregenRunning, pregenDone;
	private static long pregenStartedMs;
	private static String pregenSaid = "", pregenHeard = "";

	private DhCompanion() {
	}

	@SubscribeEvent
	public static void onServerStarted(ServerStartedEvent e) {
		MinecraftServer server = e.getServer();
		active = false;
		settings = null;
		level = easyChecks = quietTicks = 0;
		pregenRunning = false;
		if (!ModList.get().isLoaded("distanthorizons")) {
			state = "Distant Horizons is not installed on this server";
			return;
		}
		if (!server.isDedicatedServer()) {
			state = "single player: Distant Horizons is left to its own settings";
			return;
		}
		if (!DhConfig.manage()) {
			state = "switched off (manage = false)";
			return;
		}
		settings = DhSettings.find();
		if (settings == null) {
			state = "Distant Horizons' settings were not found: it is left alone";
			RadarAddonMod.LOGGER.warn("[DhCompanion] {}", state);
			return;
		}
		// (the user's own: what "given back" means)
		baseThreads = (int) settings.ownNumber(DhSettings.THREADS, -1);
		baseRatio = settings.ownNumber(DhSettings.RUN_RATIO, 1.0);
		baseRequests = Math.min(settings.number(DhSettings.REQUESTS, DhConfig.requests()), DhConfig.requests());
		int player = settings.number(DhSettings.PLAYER_KB, 0), global = settings.number(DhSettings.GLOBAL_KB, 0), far = settings.number(DhSettings.DISTANCE, 0);
		// (0 means "no limit" to DH: whatever the user has, never more than this mod's)
		settings.set(DhSettings.PLAYER_KB, player <= 0 ? DhConfig.playerKb() : Math.min(player, DhConfig.playerKb()));
		settings.set(DhSettings.GLOBAL_KB, global <= 0 ? DhConfig.globalKb() : Math.min(global, DhConfig.globalKb()));
		settings.set(DhSettings.DISTANCE, far <= 0 ? DhConfig.distance() : Math.min(far, DhConfig.distance()));
		settings.set(DhSettings.REQUESTS, baseRequests);
		settings.set(DhSettings.ADAPTIVE, Boolean.TRUE);
		active = true;
		ring = readRing(server);
		pregenDone = ring >= RINGS.length || ring > 0 && RINGS[ring - 1] >= DhConfig.radius();
		state = "looking after Distant Horizons" + (settings.missing.isEmpty() ? "" : " (not found in this DH: " + settings.missing + ")");
		RadarAddonMod.LOGGER.info("[DhCompanion] {}: {}", state, describe());
		RadarAddonMod.LOGGER.info("[DhCompanion] {}", settings.how());
	}

	@SubscribeEvent
	public static void onServerStopping(ServerStoppingEvent e) {
		if (active && pregenRunning) dh(e.getServer(), "dh pregen stop");
		// (nothing of this mod's is left on DH's settings when it shuts down and saves whatever it saves)
		if (settings != null) settings.release();
		pregenRunning = false;
		active = false;
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (!active || e.phase != TickEvent.Phase.END) return;
		MinecraftServer server = e.getServer();
		int players = server.getPlayerCount();
		quietTicks = players == 0 ? quietTicks + 1 : 0;
		// (the first half minute the server's average says nothing yet: it starts from a made-up 50 ms)
		if (server.getTickCount() % 40 != 0 || server.getTickCount() < 600) return;
		double tick = server.getAverageTickTime();
		govern(tick);
		pregen(server, tick, players);
	}

	/** Slow ticks: DH's threads and request rate down a step; easy for three looks running: up a step. */
	private static void govern(double tick) {
		int was = level;
		if (tick > DhConfig.busyMs()) {
			level = Math.min(2, level + 1);
			easyChecks = 0;
		} else if (tick < DhConfig.easyMs()) {
			if (++easyChecks >= 3) {
				level = Math.max(0, level - 1);
				easyChecks = 0;
			}
		} else easyChecks = 0;
		if (level == was) return;
		// (given back all the way: this mod's value is taken off, and the user's own is in force, whatever it is)
		if (baseThreads > 0) settings.set(DhSettings.THREADS, level == 0 ? null : (Object) Math.max(1, baseThreads >> level));
		settings.set(DhSettings.RUN_RATIO, level == 0 ? null : (Object) (baseRatio * (level == 1 ? 0.5 : 0.25)));
		if (baseRequests > 0) settings.set(DhSettings.REQUESTS, Math.max(1, baseRequests >> level));
		RadarAddonMod.LOGGER.info("[DhCompanion] the server's tick averages {} ms: Distant Horizons {} ({})", String.format(Locale.ROOT, "%.1f", tick),
				level > was ? "turned down" : "given back", describe());
	}

	private static void pregen(MinecraftServer server, double tick, int players) {
		if (!DhConfig.pregen() || pregenDone) {
			if (pregenRunning) {
				dh(server, "dh pregen stop");
				pregenRunning = false;
			}
			return;
		}
		if (pregenRunning) {
			// (somebody has joined, or the ticks are slow: at once)
			if (players > 0 || tick > DhConfig.busyMs()) {
				dh(server, "dh pregen stop");
				pregenRunning = false;
				// (not at once again when the ticks ease because it has stopped: a minute first)
				quietTicks = 0;
				pregenSaid = "stopped at ring " + RINGS[ring] + " (" + (players > 0 ? "a player joined" : "slow ticks") + "); it is taken up again when the server is idle";
				RadarAddonMod.LOGGER.info("[DhCompanion] pre-generation {}", pregenSaid);
				return;
			}
			String said = dh(server, "dh pregen status");
			pregenHeard = said.trim();
			if (said.contains("not running")) {
				pregenRunning = false;
				long seconds = (System.currentTimeMillis() - pregenStartedMs) / 1000;
				RadarAddonMod.LOGGER.info("[DhCompanion] pre-generation: ring of {} chunks about the spawn done in {} s; DH's database is {} MB", RINGS[ring], seconds, databaseMb(server));
				ring++;
				writeRing(server, ring);
				if (ring >= RINGS.length || RINGS[ring - 1] >= DhConfig.radius()) {
					pregenDone = true;
					pregenSaid = "done out to " + RINGS[ring - 1] + " chunks";
				}
			} else if (!said.isEmpty()) pregenSaid = "ring " + RINGS[ring] + ": " + said.trim();
			return;
		}
		// idle: nobody for a minute, and the ticks easy
		if (quietTicks < 1200 || tick > DhConfig.idleMs()) return;
		long mb = databaseMb(server);
		if (mb > DhConfig.diskMb()) {
			pregenDone = true;
			pregenSaid = "stopped for good: DH's database is " + mb + " MB, over the limit of " + DhConfig.diskMb();
			RadarAddonMod.LOGGER.info("[DhCompanion] pre-generation {}", pregenSaid);
			return;
		}
		BlockPos spawn = server.overworld().getSharedSpawnPos();
		int radius = Math.min(RINGS[ring], DhConfig.radius());
		String said = dh(server, "dh pregen start minecraft:overworld " + spawn.getX() + " " + spawn.getZ() + " " + radius);
		pregenRunning = !said.toLowerCase(Locale.ROOT).contains("unknown") && !said.toLowerCase(Locale.ROOT).contains("incorrect");
		pregenStartedMs = System.currentTimeMillis();
		pregenSaid = pregenRunning ? "ring " + radius + " started" : "DH did not take the command: " + said.trim();
		RadarAddonMod.LOGGER.info("[DhCompanion] pre-generation: {}", pregenSaid);
		if (!pregenRunning) pregenDone = true;
	}

	/** One of DH's commands, as the server itself; what it answered. */
	private static String dh(MinecraftServer server, String command) {
		DhCommandEar ear = new DhCommandEar();
		try {
			ServerLevel overworld = server.overworld();
			CommandSourceStack source = new CommandSourceStack(ear, Vec3.atLowerCornerOf(overworld.getSharedSpawnPos()), Vec2.ZERO, overworld, 4, "radaraddon-dh", Component.literal("radaraddon-dh"), server, null);
			server.getCommands().performPrefixedCommand(source, command);
		} catch (RuntimeException e) {
			return "failed: " + e;
		}
		return ear.heard.toString();
	}

	private static Path ringFile(MinecraftServer server) {
		return server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data").resolve("radaraddon_dh_pregen.txt");
	}

	private static int readRing(MinecraftServer server) {
		try {
			Path p = ringFile(server);
			return Files.exists(p) ? Math.max(0, Integer.parseInt(Files.readString(p, StandardCharsets.UTF_8).trim())) : 0;
		} catch (Exception e) {
			return 0;
		}
	}

	private static void writeRing(MinecraftServer server, int ring) {
		try {
			Path p = ringFile(server);
			Files.createDirectories(p.getParent());
			Files.writeString(p, Integer.toString(ring), StandardCharsets.UTF_8);
		} catch (Exception e) {
			RadarAddonMod.LOGGER.warn("[DhCompanion] could not note how far pre-generation has come (it starts over after a restart): {}", e.toString());
		}
	}

	/** DH's database of the overworld, megabytes (its file in the world's data folder). */
	private static long databaseMb(MinecraftServer server) {
		File f = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data").resolve("DistantHorizons.sqlite").toFile();
		return f.isFile() ? f.length() >> 20 : 0;
	}

	private static String describe() {
		if (settings == null) return "";
		return "a player " + settings.get(DhSettings.PLAYER_KB) + " KB/s, all " + settings.get(DhSettings.GLOBAL_KB) + " KB/s, requests " + settings.get(DhSettings.REQUESTS) + "/s out to "
				+ settings.get(DhSettings.DISTANCE) + " chunks, adaptive " + settings.get(DhSettings.ADAPTIVE) + ", threads " + settings.get(DhSettings.THREADS) + " at " + settings.get(DhSettings.RUN_RATIO);
	}

	@SubscribeEvent
	public static void onCommands(RegisterCommandsEvent e) {
		CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
		d.register(Commands.literal("radar_dh").requires(s -> s.hasPermission(2)).executes(c -> {
			c.getSource().sendSuccess(() -> Component.literal("[DhCompanion] " + state), false);
			if (active) {
				c.getSource().sendSuccess(() -> Component.literal("[DhCompanion] now: " + describe() + "; turned down " + level + " of 2 steps"), false);
				c.getSource().sendSuccess(() -> Component.literal("[DhCompanion] pre-generation: " + (!DhConfig.pregen() ? "switched off" : pregenSaid.isEmpty() ? "waiting for the server to be idle" : pregenSaid)
						+ "; DH's database " + databaseMb(c.getSource().getServer()) + " MB" + (pregenHeard.isEmpty() ? "" : "; DH last said: \"" + (pregenHeard.length() > 200 ? pregenHeard.substring(0, 200) : pregenHeard) + "\"")), false);
				c.getSource().sendSuccess(() -> Component.literal("[DhCompanion] " + settings.how()), false);
			}
			return 1;
		}));
	}
}
