package com.yourname.radaraddon.airc.game;

import net.minecraftforge.common.ForgeConfigSpec;

/** AIRC-3: the switches of the air chambers (config/radaraddon-airc.toml, read on both sides). */
public final class AircConfig {
	public static final String FILE = "radaraddon-airc.toml";
	public static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.BooleanValue ENABLED, MASK;
	private static final ForgeConfigSpec.IntValue MAX_CELLS, SCAN_BLOCKS, MAX_SHIPS;

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("airc");
		ENABLED = b.comment("Sealed cabins of ships stay dry under water (entities in them are not in water).").define("enabled", true);
		MASK = b.comment("Client: do not draw the sea's surface inside dry cabins.").define("maskSeaSurface", true);
		MAX_CELLS = b.comment("Ships whose hull box (with a margin of 3) has more cells than this get no air chambers.").defineInRange("maxCells", 4_000_000, 10_000, 16_000_000);
		SCAN_BLOCKS = b.comment("Blocks of ships read per tick and world while a hull is being (re)read.").defineInRange("scanBlocksPerTick", 150_000, 4_096, 4_000_000);
		MAX_SHIPS = b.comment("At most this many ships per world have air chambers (the nearest to players first come).").defineInRange("maxShips", 64, 1, 1024);
		b.pop();
		SPEC = b.build();
	}

	private AircConfig() {
	}

	public static boolean enabled() {
		try {
			return ENABLED.get();
		} catch (IllegalStateException e) {
			return false;
		}
	}

	public static boolean mask() {
		try {
			return MASK.get();
		} catch (IllegalStateException e) {
			return false;
		}
	}

	public static int maxCells() {
		try {
			return MAX_CELLS.get();
		} catch (IllegalStateException e) {
			return 4_000_000;
		}
	}

	public static int scanBlocks() {
		try {
			return SCAN_BLOCKS.get();
		} catch (IllegalStateException e) {
			return 150_000;
		}
	}

	public static int maxShips() {
		try {
			return MAX_SHIPS.get();
		} catch (IllegalStateException e) {
			return 64;
		}
	}
}
