package com.yourname.radaraddon.vehicle.wheel;

import net.minecraftforge.common.ForgeConfigSpec;

/** Read only on the server. The common file is also available to an integrated server. */
public final class AircraftImpactConfig {
	public static final String FILE = "radaraddon-aircraft-impact.toml";
	public static final ForgeConfigSpec SPEC;
	static final ForgeConfigSpec.BooleanValue ENABLED, CRASH_ENABLED;
	static final ForgeConfigSpec.DoubleValue MAX_SPAN, MASS, SPIKE, NORMAL, CRASH, BELLY, BANK, UPSET;
	private AircraftImpactConfig() {}

	static {
		var b = new ForgeConfigSpec.Builder();
		var d = ImpactLimits.DEFAULT;
		b.push("landing");
		ENABLED = b.comment("Enable gear damage, belly drag and crash handling.").define("enabled", true);
		MASS = b.comment("Exempt hulls above this mass (kg).").defineInRange("maxMassKg", d.maxMass(), 1, 1e9);
		MAX_SPAN = b.comment("Exempt hulls longer, wider or taller than this many metres in local coordinates.")
				.defineInRange("maxSpanMeters", 100.0, 1, 1024);
		SPIKE = b.comment("Airborne velocity jump without contact that cancels arming (m/s).").defineInRange("spikeDelta", d.spike(), 1, 200);
		NORMAL = b.comment("Normal landing maximum sink speed (m/s).").defineInRange("normalSink", d.normal(), 0.1, 30);
		CRASH = b.comment("Crash above this normal speed with gear down (m/s).").defineInRange("crashSink", d.crash(), 1, 100);
		BELLY = b.comment("Crash above this normal speed with gear up (m/s).").defineInRange("bellyCrashSink", d.bellyCrash(), 1, 100);
		BANK = b.comment("Hard landing threshold at excessive bank (m/s).").defineInRange("bankSink", d.bankSink(), 0.1, 30);
		UPSET = b.comment("Total speed gate for inverted or steep impact (m/s).").defineInRange("upsetSpeed", d.upsetSpeed(), 1, 150);
		CRASH_ENABLED = b.comment("Allow ground crashes to enter the existing lostHull pipeline. No additional blast.")
				.define("crashEnabled", true);
		b.pop();
		SPEC = b.build();
	}

	static ImpactLimits limits() {
		var d = ImpactLimits.DEFAULT;
		double normal = NORMAL.get();
		return new ImpactLimits(MASS.get(), SPIKE.get(), normal, Math.max(normal, CRASH.get()),
				Math.max(normal, BELLY.get()), BANK.get(), UPSET.get(), d.pitch(), d.roll(), d.bellyPitch(),
				d.bellyRoll(), d.upsetPitch(), d.upsetRoll());
	}
}
