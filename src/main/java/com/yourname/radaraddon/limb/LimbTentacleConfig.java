package com.yourname.radaraddon.limb;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * LIMB-IK2 (plan 2026-11-23 §6): the tentacles' motion, {@code tentacleMotion = "ik2"} (default: the second-order IK with
 * candidate solutions and a steady change-over, LimbTentacleIK2; the joints' acceleration / jerk limit, LimbJointProfile)
 * or {@code "legacy"} (LIMB-14c as it was: LimbTentacleIK#solveTick, LimbJointSmooth) - config/radaraddon-limb.toml, both
 * sides (both run the joints' follower on the server's targets: keep the client's the same as the server's). The JVM
 * property {@code -Dradaraddon.tentacleMotion=legacy|ik2} wins (A/B runs). Nothing saved, nothing sent. Top-level class.
 */
public final class LimbTentacleConfig {
	public static final String FILE = "radaraddon-limb.toml";
	public static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.ConfigValue<String> MOTION;
	private static final String PROP = System.getProperty("radaraddon.tentacleMotion");

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("tentacle");
		MOTION = b.comment("How tentacles move: \"ik2\" - the whole arm bends naturally (second-order posture goals, the best of several solutions taken over smoothly), joints accelerate and brake; \"legacy\" - as before 11-23. Keep the same on the server and the clients.")
				.define("tentacleMotion", "ik2", o -> "ik2".equals(o) || "legacy".equals(o));
		b.pop();
		SPEC = b.build();
	}

	private static final boolean P1_OFF = "false".equalsIgnoreCase(System.getProperty("radaraddon.tentacleP1", "true"));

	private LimbTentacleConfig() {}

	/** LIMB-IK2 P1/P2 parts on (with ik2): the arms off themselves and each other, stand-by solve, stuck watch, approach from above, load, the order's choice of arm. {@code -Dradaraddon.tentacleP1=false}: only P0 (A/B runs). */
	public static boolean p1() {
		return ik2() && !P1_OFF;
	}

	/** The new motion (ik2) is on. */
	public static boolean ik2() {
		if (PROP != null) {
			return !"legacy".equalsIgnoreCase(PROP.trim());
		}
		try {
			return !"legacy".equals(MOTION.get());
		} catch (IllegalStateException notLoaded) {
			return true;   // before the config loads (or a test without it): the default
		}
	}
}
