package com.yourname.radaraddon.airc.game;

import net.minecraftforge.common.ForgeConfigSpec;

/** AIRC-3: the switches of the air chambers (config/radaraddon-airc.toml, read on both sides). */
public final class AircConfig {
	public static final String FILE = "radaraddon-airc.toml";
	public static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.BooleanValue ENABLED, MASK, DRAW, EFFECTS, BUOYANCY;
	private static final ForgeConfigSpec.DoubleValue LEAK, WEIGHT, PUMP, PUMP_STRESS, LIFT, LIFT_MOST;
	private static final ForgeConfigSpec.IntValue MAX_CELLS, SCAN_BLOCKS, MAX_SHIPS;
	private static final ForgeConfigSpec.ConfigValue<String> MASK_SHADERS;
	/** AIRC-VIS-1: set for this run of the client by /radar_airc mask (null: the file's value). */
	private static volatile String maskShadersNow;

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("airc");
		ENABLED = b.comment("Ships have air chambers: sealed cabins stay dry under water, holed ones flood through their openings. (The server decides: a client only follows what the server sends.)").define("enabled", true);
		LEAK = b.comment("Seconds in which the pressure of air trapped by water falls to about a third (it seeps out: a flooded cabin's air pocket does not last for ever).").defineInRange("airLeakSeconds", 60.0, 1.0, 1.0e6);
		PUMP = b.comment("Cubic metres of water a second a bilge pump turning at 64 RPM takes out of the chambers it touches (in proportion at other speeds).").defineInRange("pumpRate", 1.0, 0.0, 1000.0);
		PUMP_STRESS = b.comment("The bilge pump's load on its Create network, in stress units for every RPM.").defineInRange("pumpStress", 4.0, 0.0, 4096.0);
		BUOYANCY = b.comment("The dry room of a ship's chambers that lies under the sea pushes the ship up (flooded, it no longer does).").define("chamberBuoyancy", true);
		LIFT = b.comment("Tonnes of lift for every cubic metre of dry chamber under the sea. 0 = by the ship: enough to bear the whole ship with half its chambers' room under water.").defineInRange("chamberLift", 0.0, 0.0, 1000.0);
		LIFT_MOST = b.comment("The most chamberLift = 0 may come to, in tonnes per cubic metre (a small cabin does not float a huge ship).").defineInRange("chamberLiftMost", 20.0, 1.0, 1000.0);
		WEIGHT = b.comment("How much of the weight of the water inside a ship is put on the ship (1 = 1000 kg per m3; 0 = none).").defineInRange("waterWeight", 1.0, 0.0, 10.0);
		DRAW = b.comment("Client: draw the water standing in flooded cabins.").define("drawWater", true);
		EFFECTS = b.comment("Client: water pouring through openings, spray, bubbles and their sound.").define("leakEffects", true);
		MASK = b.comment("Client: do not draw the sea's surface inside dry cabins.").define("maskSeaSurface", true);
		MASK_SHADERS = b.comment("Client, AIRC-VIS-1 trial: how the sea's surface is kept out of dry cabins while a shader pack is on. off = not at all (as before); depth = the same depth-only pass as without shaders (may leave a band of fog or shade on the waterline under some packs). /radar_airc mask <off|depth> changes it until the game restarts.").defineInList("maskWithShaders", "off", java.util.Arrays.asList("off", "depth"));
		MAX_CELLS = b.comment("Ships whose hull box (with a margin of 3) has more cells than this get no air chambers.").defineInRange("maxCells", 4_000_000, 10_000, 16_000_000);
		SCAN_BLOCKS = b.comment("Blocks of ships read per tick and world while a hull is being (re)read.").defineInRange("scanBlocksPerTick", 150_000, 4_096, 4_000_000);
		MAX_SHIPS = b.comment("At most this many loaded ships per world have air chambers; when there are more, those nearest a player have them.").defineInRange("maxShips", 256, 1, 1024);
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

	/** AIRC-VIS-1: "off" or "depth" (what /radar_airc mask set, else the file's value). */
	public static String maskWithShadersMode() {
		String now = maskShadersNow;
		if (now != null) return now;
		try {
			return "depth".equals(MASK_SHADERS.get()) ? "depth" : "off";
		} catch (IllegalStateException e) {
			return "off";
		}
	}

	/** AIRC-VIS-1: whether the sea is masked in dry cabins while a shader pack is on. */
	public static boolean maskWithShaders() {
		return "depth".equals(maskWithShadersMode());
	}

	/** AIRC-VIS-1: /radar_airc mask on this client, until it restarts (null: back to the file's value). */
	public static void setMaskWithShaders(String mode) {
		maskShadersNow = mode;
	}

	public static boolean drawWater() {
		try {
			return DRAW.get();
		} catch (IllegalStateException e) {
			return false;
		}
	}

	public static boolean effects() {
		try {
			return EFFECTS.get();
		} catch (IllegalStateException e) {
			return false;
		}
	}

	public static double airLeakSeconds() {
		try {
			return LEAK.get();
		} catch (IllegalStateException e) {
			return 60.0;
		}
	}

	public static boolean chamberBuoyancy() {
		try {
			return BUOYANCY.get();
		} catch (IllegalStateException e) {
			return true;
		}
	}

	public static double chamberLift() {
		try {
			return LIFT.get();
		} catch (IllegalStateException e) {
			return 0.0;
		}
	}

	public static double chamberLiftMost() {
		try {
			return LIFT_MOST.get();
		} catch (IllegalStateException e) {
			return 20.0;
		}
	}

	public static double pumpStress() {
		try {
			return PUMP_STRESS.get();
		} catch (IllegalStateException e) {
			return 4.0;
		}
	}

	public static double pumpRate() {
		try {
			return PUMP.get();
		} catch (IllegalStateException e) {
			return 1.0;
		}
	}

	public static double waterWeight() {
		try {
			return WEIGHT.get();
		} catch (IllegalStateException e) {
			return 1.0;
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
			return 256;
		}
	}
}
