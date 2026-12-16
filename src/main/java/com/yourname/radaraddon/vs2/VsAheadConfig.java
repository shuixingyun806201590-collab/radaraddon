package com.yourname.radaraddon.vs2;

import net.minecraftforge.common.ForgeConfigSpec;

/** VSPEED-2: the switches of "terrain ahead of a fast ship" and of "no waiting for chunks that are not there" (config/radaraddon-vsahead.toml). */
public final class VsAheadConfig {
	public static final String FILE = "radaraddon-vsahead.toml";
	public static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.BooleanValue TERRAIN, RIDERS, NO_NEW, COARSE, SPREAD, AHEAD;
	private static final ForgeConfigSpec.BooleanValue WEAPONS_FREE, WEAPONS_TICKET_UNEXPLORED, AUTO_TUNE;
	private static final ForgeConfigSpec.DoubleValue ON_SPEED, SECONDS, MAX_AHEAD, RIDER_SPEED, NO_NEW_SPEED;
	private static final ForgeConfigSpec.DoubleValue PLAYER_VIEW_SPEED;
	private static final ForgeConfigSpec.IntValue PER_TICK, THREADS, KEEP_TICKS, MARGIN, SEND_PER_TICK, AHEAD_RADIUS, AHEAD_PER_TICK;
	private static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> YIELD_TO;
    private static final ForgeConfigSpec.BooleanValue ADAPTIVE;
    private static final ForgeConfigSpec.IntValue RADIUS_HIGH, RADIUS_LOW, EXPAND_TICKS, RESTORE_TICKS;
    private static final ForgeConfigSpec.DoubleValue HEIGHT_HIGH, HEIGHT_BAND, FLIGHT_SLOW, SPEED_BAND;

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("vsahead");
		PLAYER_VIEW_SPEED = b.comment("Extra hold for new player view chunks at this horizontal speed (m/s).",
				"-1 uses 50 with the standard speed settings and respects custom thresholds. 0 disables only the extra hold.",
				"Values below the physics or rider threshold cannot enable the extra hold. Existing high-speed rules remain active.")
				.defineInRange("playerViewProtectionSpeed", -1.0, -1.0, 1000.0);
		TERRAIN = b.comment("A fast ship's physics is given the ground ahead of it without waiting for the chunks: asked of the world's generator, no chunk is made or loaded. (Valkyrien Skies takes every part of the world it has not been given for solid, and is given a chunk only once that chunk ticks: a ship faster than chunks load runs into that.)").define("terrainAhead", true);
		ON_SPEED = b.comment("Ships at least this fast over the ground (m/s) get terrain ahead.").defineInRange("onSpeed", 24.0, 1.0, 1000.0);
		SECONDS = b.comment("How far ahead, in seconds of the ship's flight.").defineInRange("aheadSeconds", 4.0, 0.5, 30.0);
		MAX_AHEAD = b.comment("How far ahead at the most, in metres.").defineInRange("aheadMost", 1600.0, 64.0, 8000.0);
		MARGIN = b.comment("Blocks left over the generator's own ground before the air above it is taken for empty (trees and buildings stand on the ground).").defineInRange("groundMargin", 16, 0, 128);
		PER_TICK = b.comment("At most this many columns are asked for in a tick, all ships together.").defineInRange("columnsPerTick", 96, 1, 4096);
		THREADS = b.comment("Threads that work the ground out (they never touch the world). 0: by the machine, a third of its cores, at least 2 and at most 6.").defineInRange("threads", 0, 0, 16);
		KEEP_TICKS = b.comment("Ticks a column that no fast ship needs any more is kept before it is taken out of the physics again.").defineInRange("keepTicks", 200, 20, 6000);
		RIDERS = b.comment("Whatever is carried fast (a player on a ship, in a plane) does not make the server's thread load or generate the chunk it is in and wait for it: until that chunk is there it reads as air, as it does on a client.").define("ridersDoNotWait", true);
		RIDER_SPEED = b.comment("Carried about this fast over the ground (m/s) counts for the above: a player from four fifths of it on (its speed is measured over two fifths of a second, and wavers about the true one), a ship from it on. A player that a ship in motion carries does not wait for chunks in its own reads at any speed.").defineInRange("riderSpeed", 30.0, 5.0, 1000.0);
		NO_NEW = b.comment("A player carried too fast for the world to be made about it does not have new chunks generated for its view: only chunks that are already saved are loaded while it is that fast; what was left out is asked for as soon as it slows down. (At 200 m/s a view is left behind before one chunk of it is made, yet every chunk once asked for is made to the end all the same: the work piles up for as long as the flight lasts.) Needs terrainAhead and ridersDoNotWait.").define("noNewChunksWhileFast", true);
		NO_NEW_SPEED = b.comment("Carried about this fast over the ground (m/s) counts for the above (a player from four fifths of it on: see riderSpeed); AI aircraft of this mod at least this fast ask for no new chunks either.").defineInRange("noNewChunksSpeed", 100.0, 30.0, 1000.0);
		COARSE = b.comment("A player that fast is told to the game's chunk bookkeeping every few chunks instead of at every chunk border (the game works its player distances out anew over 65 x 65 chunks each time; with a dozen such players that alone took most of a tick). Its view is centred up to 2 chunks before or behind it meanwhile. Needs noNewChunksWhileFast.").define("fastPlayersPlacedCoarsely", true);
		SPREAD = b.comment("VSPEED-3: chunks that come into the view of a player too fast for new chunks (and for 5 s after it slows down) are sent a few a tick, nearest first, instead of all at once (flying into a base, hundreds arrived in a second or two and the client's frames dropped to single digits). The chunks next to the player are always sent at once; which chunks one sees does not change, only when they are sent.").define("spreadChunkSends", true);
		SEND_PER_TICK = b.comment("Chunks sent a tick to each such player at the most (the ones about it not counted).").defineInRange("chunksSentPerTick", 6, 1, 256);
		AHEAD = b.comment("VSPEED-3b: a player too fast for new chunks (and for 5 s after) is sent the chunks the server has loaded already ahead of its view, so that its client has them before they come into its render distance; vanilla's own send of them is then spared. Only chunks already loaded; render distance and view distance stay as they are.").define("sendChunksAhead", true);
		AHEAD_RADIUS = b.comment("The client of such a player keeps chunks this far (its cache radius, in chunks); at least vanilla's view distance + 2.").defineInRange("aheadRadius", 24, 4, 64);
		AHEAD_PER_TICK = b.comment("Chunks sent ahead to each such player a tick at the most.").defineInRange("aheadPerTick", 8, 1, 64);
        ADAPTIVE = b.comment("CHUNK-R1: per-player terrain radius during flight; entity tracking, server view distance and tickets stay unchanged. FAR-MESH fills the outer terrain. Yields to yieldToMods and opt off.").define("adaptiveFlightRadius", true);
        RADIUS_HIGH = b.defineInRange("radiusHigh", 5, 2, 32);
        RADIUS_LOW = b.defineInRange("radiusLow", 7, 2, 32);
        EXPAND_TICKS = b.defineInRange("expandEveryTicks", 10, 1, 200);
        RESTORE_TICKS = b.defineInRange("restoreAfterSlowTicks", 60, 1, 1200);
        HEIGHT_HIGH = b.defineInRange("flightHighAboveGround", 600.0, 32.0, 16000.0);
        HEIGHT_BAND = b.defineInRange("flightHeightHysteresis", 50.0, 0.0, 500.0);
        FLIGHT_SLOW = b.defineInRange("flightSlowSpeed", 10.0, 1.0, 100.0);
        SPEED_BAND = b.defineInRange("flightSpeedHysteresis", 2.0, 0.0, 20.0);
		YIELD_TO = b.comment("Mod ids of mods that pace chunk sending themselves (\"chunksending\" is the mod Chunk Sending, read from its mods.toml). With one of them loaded, spreadChunkSends stands aside wholly.").defineList("yieldToMods", java.util.List.of("chunksending"), o -> o instanceof String);
		WEAPONS_FREE = b.comment("HSE-FLY-1: first-party tagged game entities may tick without loaded chunks. Restart to apply; requires complete Mixin hook audit.").define("weaponsFlyWithoutChunks", true);
		WEAPONS_TICKET_UNEXPLORED = b.comment("Keep legacy asynchronous weapon tickets for unexplored launch chunks. Restart to apply.").define("weaponsTicketUnexplored", true);
		AUTO_TUNE = b.comment("Single player only: when a world starts, leave the render thread CPU room by itself: C2ME world-generation workers at most half the logical cores minus one (never more than C2ME chose), and the render thread one step above normal priority. Nothing is written to other mods' configs; false: untouched.").define("autoTuneSinglePlayerThreads", true);
		b.pop();
		SPEC = b.build();
	}

	private VsAheadConfig() {
	}

	/**
	 * A/B switch for the speed test (user 11-20, {@code /radar_cruise opt off|on}): off turns all four VSPEED-2 measures
	 * off until the server stops or it is turned on again; on goes back to the config file. Not saved.
	 */
	private static volatile boolean forcedOff;

	public static void setForcedOff(boolean off) {
		forcedOff = off;
	}

	public static boolean forcedOff() {
		return forcedOff;
	}

    public static boolean adaptiveFlightRadius() {
        if (forcedOff) return false;
        try { return ADAPTIVE.get(); } catch (IllegalStateException e) { return true; }
    }
    public static int radiusHigh() { try { return RADIUS_HIGH.get(); } catch (IllegalStateException e) { return 5; } }
    public static int radiusLow() { try { return RADIUS_LOW.get(); } catch (IllegalStateException e) { return 7; } }
    public static int expandEveryTicks() { try { return EXPAND_TICKS.get(); } catch (IllegalStateException e) { return 10; } }
    public static int restoreAfterSlowTicks() { try { return RESTORE_TICKS.get(); } catch (IllegalStateException e) { return 60; } }
    public static double flightHighAboveGround() { try { return HEIGHT_HIGH.get(); } catch (IllegalStateException e) { return 600; } }
    public static double flightHeightHysteresis() { try { return HEIGHT_BAND.get(); } catch (IllegalStateException e) { return 50; } }
    public static double flightSlowSpeed() { try { return FLIGHT_SLOW.get(); } catch (IllegalStateException e) { return 10; } }
    public static double flightSpeedHysteresis() { try { return SPEED_BAND.get(); } catch (IllegalStateException e) { return 2; } }

	/** VSPEED-3: chunks to fast players a few a tick (ChunkSendSpread). Off with the A/B switch too. */
	public static boolean spreadSends() {
		if (forcedOff) return false;
		try {
			return SPREAD.get();
		} catch (IllegalStateException e) {
			return true;
		}
	}

	public static java.util.List<? extends String> yieldToMods() {
		try {
			return YIELD_TO.get();
		} catch (IllegalStateException e) {
			return java.util.List.of("chunksending");
		}
	}

	public static boolean sendAhead() {
		if (forcedOff) return false;
		try {
			return AHEAD.get();
		} catch (IllegalStateException e) {
			return true;
		}
	}

	public static int aheadRadius() {
		try {
			return AHEAD_RADIUS.get();
		} catch (IllegalStateException e) {
			return 24;
		}
	}

	public static int aheadPerTick() {
		try {
			return AHEAD_PER_TICK.get();
		} catch (IllegalStateException e) {
			return 8;
		}
	}

	public static int sendPerTick() {
		try {
			return SEND_PER_TICK.get();
		} catch (IllegalStateException e) {
			return 6;
		}
	}

	public static boolean noNewChunks() {
		if (forcedOff) return false;
		try {
			// (without the ground ahead, a ship whose chunks are held back would have nothing under it but "solid"; without the
			// gate, what it carries would wait for those chunks)
			return NO_NEW.get() && RIDERS.get() && TERRAIN.get();
		} catch (IllegalStateException e) {
			return true;
		}
	}

	public static boolean coarsePlace() {
		if (forcedOff) return false;
		try {
			return COARSE.get() && noNewChunks();
		} catch (IllegalStateException e) {
			return true;
		}
	}

	public static double noNewSpeed() {
		try {
			return NO_NEW_SPEED.get();
		} catch (IllegalStateException e) {
			return 100.0;
		}
	}

	/** Direct XZ speed. Never lower the shared 3D threshold or outrun the physics and no-wait gates. */
	public static double playerViewSpeed() {
		if (!noNewChunks()) return 0;
		try {
			double early = PLAYER_VIEW_SPEED.get();
			double terrain = ON_SPEED.get(), rider = RIDER_SPEED.get(), legacy = NO_NEW_SPEED.get();
			if (early < 0) return terrain == 24 && rider == 30 && legacy == 100 ? 50 : 0;
			return early >= Math.max(terrain, rider) && early < legacy ? early : 0;
		} catch (IllegalStateException e) {
			return 0;
		}
	}

	public static boolean terrain() {
		if (forcedOff) return false;
		try {
			return TERRAIN.get();
		} catch (IllegalStateException e) {
			return true;
		}
	}

	public static boolean riders() {
		if (forcedOff) return false;
		try {
			return RIDERS.get();
		} catch (IllegalStateException e) {
			return true;
		}
	}

	public static double onSpeed() {
		try {
			return ON_SPEED.get();
		} catch (IllegalStateException e) {
			return 24.0;
		}
	}

	public static double seconds() {
		try {
			return SECONDS.get();
		} catch (IllegalStateException e) {
			return 4.0;
		}
	}

	public static double maxAhead() {
		try {
			return MAX_AHEAD.get();
		} catch (IllegalStateException e) {
			return 1600.0;
		}
	}

	public static int margin() {
		try {
			return MARGIN.get();
		} catch (IllegalStateException e) {
			return 16;
		}
	}

	public static int perTick() {
		try {
			return PER_TICK.get();
		} catch (IllegalStateException e) {
			return 96;
		}
	}

	public static int threads() {
		try {
			int n = THREADS.get();
			return n > 0 ? n : Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() / 3));
		} catch (IllegalStateException e) {
			return 2;
		}
	}

	public static int keepTicks() {
		try {
			return KEEP_TICKS.get();
		} catch (IllegalStateException e) {
			return 200;
		}
	}

	public static boolean weaponsFlyWithoutChunks() {
		try { return WEAPONS_FREE.get(); } catch (IllegalStateException e) { return true; }
	}

	public static boolean autoTuneSinglePlayerThreads() {
		try { return AUTO_TUNE.get(); } catch (IllegalStateException e) { return true; }
	}

	public static boolean weaponsTicketUnexplored() {
		try { return WEAPONS_TICKET_UNEXPLORED.get(); } catch (IllegalStateException e) { return true; }
	}

	public static double riderSpeed() {
		try {
			return RIDER_SPEED.get();
		} catch (IllegalStateException e) {
			return 30.0;
		}
	}
}
