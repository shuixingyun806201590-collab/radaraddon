package com.yourname.radaraddon.limb;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Select the server IK solver. Normal claws synchronize the validated pose, while lances
 * retain their joint follower on both sides. The JVM property overrides the config for A/B runs.
 */
public final class LimbTentacleConfig {
	public static final String FILE = "radaraddon-limb.toml";
	public static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.ConfigValue<String> MOTION;
	private static final ForgeConfigSpec.DoubleValue STIFFNESS, DAMPING;
	private static final String PROP = System.getProperty("radaraddon.tentacleMotion");

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("tentacle");
		MOTION = b.comment("IK solver: ik2 or legacy. Keep both sides consistent for lances.")
				.define("tentacleMotion", "ik2", o -> "ik2".equals(o) || "legacy".equals(o));
		STIFFNESS=b.comment("Server spring stiffness multiplier for mechanical claws.")
                .defineInRange("springStiffness",1.0,.35,1.5);
        DAMPING=b.comment("Damping ratio. 1 is critical damping.")
                .defineInRange("springDamping",1.0,.75,1.2);
        b.pop();
		SPEC = b.build();
	}

	private static final boolean P1_OFF = "false".equalsIgnoreCase(System.getProperty("radaraddon.tentacleP1", "true"));

	private LimbTentacleConfig() {}

    static double stiffness() { return STIFFNESS.get(); }
    static double damping() { return DAMPING.get(); }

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
