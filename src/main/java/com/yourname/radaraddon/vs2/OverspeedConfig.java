package com.yourname.radaraddon.vs2;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * VSPEED-1 (card 3.2): config/radaraddon-overspeed.toml, read by the server. Off by default (user 11-18: installed but not in
 * effect, today's behaviour, until the server owner switches it on). Unreadable (not loaded yet): off.
 */
public final class OverspeedConfig {
	public static final String FILE = "radaraddon-overspeed.toml";
	public static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.BooleanValue ENABLED, LANE, LIMIT, NOTICE;
	private static final ForgeConfigSpec.DoubleValue ON_SPEED, OFF_SPEED, LANE_SECONDS, LANE_MAX_AHEAD, MSPT_SOFT, MSPT_HARD, DECEL, A_MAX, MARGIN;
	private static final ForgeConfigSpec.IntValue OFF_TICKS, LANE_PER_SHIP, INFLIGHT_PER_SHIP, INFLIGHT_GLOBAL, BAKE_TICKS;

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("overspeed");
		ENABLED = b.comment("Fast crewed VS ships: load the chunks ahead of them first (lane) and/or keep them from running into terrain VS has not taken into physics yet (limit). Off: nothing of this runs.").define("enabled", false);
		LANE = b.comment("With enabled: one radius-1 ticket on every chunk the hull will sweep in the next laneSeconds, a few at a time (inflight caps). VS only takes ticking chunks with a ticket into physics.").define("lane", true);
		LIMIT = b.comment("With enabled: slow a fast crewed ship down smoothly (at most `decel`) so that it can stop before the first chunk not yet in physics, instead of hitting it as a wall.").define("limit", true);
		NOTICE = b.comment("Tell the crew on the action bar while their ship is held back.").define("notice", true);
		ON_SPEED = b.comment("Horizontal speed (m/s) from which a crewed ship counts as fast.").defineInRange("onSpeed", 40.0, 1.0, 10_000.0);
		OFF_SPEED = b.comment("A fast ship stops counting as fast only below this speed (m/s) for offTicks in a row.").defineInRange("offSpeed", 15.0, 0.0, 10_000.0);
		OFF_TICKS = b.comment("Ticks below offSpeed before a fast ship stops counting as fast.").defineInRange("offTicks", 60, 1, 72_000);
		LANE_SECONDS = b.comment("Seconds of travel the lane reaches ahead.").defineInRange("laneSeconds", 3.0, 0.5, 30.0);
		LANE_MAX_AHEAD = b.comment("The lane reaches at most this far ahead (metres).").defineInRange("laneMaxAhead", 1024.0, 64.0, 8192.0);
		LANE_PER_SHIP = b.comment("At most this many chunks in one ship's lane.").defineInRange("lanePerShipMax", 320, 16, 4096);
		INFLIGHT_PER_SHIP = b.comment("At most this many lane chunks of one ship with a ticket but not ticking yet (being loaded or generated).").defineInRange("inflightPerShip", 12, 1, 1024);
		INFLIGHT_GLOBAL = b.comment("At most this many of them for all ships of a world together; 0 = twice the worker threads (cores - 1).").defineInRange("inflightGlobal", 0, 0, 65_536);
		MSPT_SOFT = b.comment("Average tick time (ms, last 20 ticks) from which fewer new lane tickets are added...").defineInRange("msptSoft", 40.0, 1.0, 10_000.0);
		MSPT_HARD = b.comment("...and from which none are.").defineInRange("msptHard", 55.0, 1.0, 10_000.0);
		DECEL = b.comment("Deceleration (m/s^2) the limit plans with: the crew never feel more than this from it.").defineInRange("decel", 50.0, 1.0, 1_000.0);
		A_MAX = b.comment("Most deceleration (m/s^2) the limit may push with, to also hold back the ship's own thrust.").defineInRange("aMax", 80.0, 1.0, 10_000.0);
		MARGIN = b.comment("Metres kept between the hull and the first chunk not in physics.").defineInRange("margin", 4.0, 0.0, 256.0);
		BAKE_TICKS = b.comment("Ticks a chunk has to be ticking with a ticket before it counts as in physics (VS converts and bakes it on its own threads).").defineInRange("bakeTicks", 10, 0, 1200);
		b.pop();
		SPEC = b.build();
	}

	private OverspeedConfig() {
	}

	private static boolean b(ForgeConfigSpec.BooleanValue v, boolean dflt) {
		try {
			return v.get();
		} catch (IllegalStateException e) {
			return dflt;
		}
	}

	private static double d(ForgeConfigSpec.DoubleValue v, double dflt) {
		try {
			return v.get();
		} catch (IllegalStateException e) {
			return dflt;
		}
	}

	private static int i(ForgeConfigSpec.IntValue v, int dflt) {
		try {
			return v.get();
		} catch (IllegalStateException e) {
			return dflt;
		}
	}

	public static boolean enabled() { return b(ENABLED, false); }
	public static boolean lane() { return b(LANE, true); }
	public static boolean limit() { return b(LIMIT, true); }
	public static boolean notice() { return b(NOTICE, true); }
	public static double onSpeed() { return d(ON_SPEED, 40.0); }
	public static double offSpeed() { return d(OFF_SPEED, 15.0); }
	public static int offTicks() { return i(OFF_TICKS, 60); }
	public static double laneSeconds() { return d(LANE_SECONDS, 3.0); }
	public static double laneMaxAhead() { return d(LANE_MAX_AHEAD, 1024.0); }
	public static int lanePerShip() { return i(LANE_PER_SHIP, 320); }
	public static int inflightPerShip() { return i(INFLIGHT_PER_SHIP, 12); }

	public static int inflightGlobal() {
		int g = i(INFLIGHT_GLOBAL, 0);
		return g > 0 ? g : 2 * Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
	}

	public static double msptSoft() { return d(MSPT_SOFT, 40.0); }
	public static double msptHard() { return d(MSPT_HARD, 55.0); }
	public static double decel() { return d(DECEL, 50.0); }
	public static double aMax() { return Math.max(d(A_MAX, 80.0), decel()); }
	public static double margin() { return d(MARGIN, 4.0); }
	public static int bakeTicks() { return i(BAKE_TICKS, 10); }
}
