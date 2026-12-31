package com.yourname.radaraddon.sfx.hit;

import java.util.Locale;
import java.util.Set;

/**
 * SFX-HIT-1 pure rules (no Minecraft types; tools/ai/test_hit_sfx.py compiles this class as it is).
 * Card: docs/ai/tasks/2026-11-17-sfx-hit1-impact-audio.md section 3.1.
 */
public final class HitSfxRules {
	private HitSfxRules() {}

	/** Two high bits of the hit origin. The material still describes the actual block for visuals. */
	public static final int NONE = 0, GROUND = 1, AIRFRAME = 2;

	public static boolean armor(int domain) {
		return domain == GROUND || domain == AIRFRAME;
	}

	public static String armorEvent(int domain, HitSfxKind kind, HitSfxCaliber caliber, HitSfxLayer layer) {
		if (!armor(domain) || kind == null || kind.flyby() || kind == HitSfxKind.SURFACE || layer == HitSfxLayer.NONE) return null;
		return "armor_hit_" + (domain == AIRFRAME ? "air_" : "ground_") + kind.name().toLowerCase(Locale.ROOT)
				+ "_" + caliber.id() + "_" + layer.id();
	}

	/** Clips have matched attack levels. Use one continuous curve across the three timbre layers. */
	public static float armorGain(HitSfxCaliber caliber, double distance, int count) {
		double range = maxRange(HitSfxKind.NONPEN, caliber);
		if (!(distance >= 0 && distance < range)) return 0;
		double ratio = distance / range;
		double merged = 1 + .025 * Math.min(6, Math.max(0, count - 1));
		double strength = caliber == HitSfxCaliber.SMALL ? .49 : caliber == HitSfxCaliber.MEDIUM ? .57 : .65;
		return (float)(strength * merged * (1 - ratio) / (1 + .72 * ratio));
	}

	/** TK-008 game-scale speed of sound (100 m/s = 5 blocks/tick): at or above it a pass cracks. */
	public static final double SPEED_OF_SOUND_BPT = 5.0;
	/** Distance delay, same as the naval guns (NavalGunFxKinds: 17 blocks/tick); intentionally not TK-008 (card 3.1 L6). */
	public static final double DELAY_BLOCKS_PER_TICK = 17.0;

	private static final Set<String> STEEL = Set.of("METAL", "ANVIL", "NETHERITE_BLOCK", "COPPER", "CHAIN", "LANTERN", "LODESTONE");
	private static final Set<String> WOOD = Set.of("WOOD", "BAMBOO_WOOD", "CHERRY_WOOD", "NETHER_WOOD", "STEM", "SCAFFOLDING", "BAMBOO",
			"HANGING_SIGN", "NETHER_WOOD_HANGING_SIGN", "BAMBOO_WOOD_HANGING_SIGN", "CHERRY_WOOD_HANGING_SIGN", "LADDER");
	private static final Set<String> EARTH = Set.of("GRASS", "GRAVEL", "SAND", "ROOTED_DIRT", "MUD", "MUDDY_MANGROVE_ROOTS", "SNOW",
			"POWDER_SNOW", "MOSS", "MOSS_CARPET", "WET_GRASS", "SOUL_SAND", "SOUL_SOIL", "SUSPICIOUS_SAND", "SUSPICIOUS_GRAVEL",
			"AZALEA", "FLOWERING_AZALEA", "HARD_CROP", "CROP", "SWEET_BERRY_BUSH", "VINE", "CAVE_VINES", "MANGROVE_ROOTS", "PACKED_MUD");

	/**
	 * @param soundTypeKey name of the block's vanilla {@code SoundType} constant ("METAL", "GRAVEL" ...; "OTHER" if none)
	 * @param fluidWater   the hit is a water surface
	 * @param sparkTag     CBC tag {@code createbigcannons:spark_effect_on_impact} (metal for CBC)
	 * @param logOrPlanks  block is in {@code minecraft:logs} or {@code minecraft:planks}
	 */
	public static HitSfxMaterial material(String soundTypeKey, boolean fluidWater, boolean sparkTag, boolean logOrPlanks) {
		if (fluidWater) return HitSfxMaterial.WATER;
		String k = soundTypeKey == null ? "" : soundTypeKey.toUpperCase(Locale.ROOT);
		if (sparkTag || STEEL.contains(k)) return HitSfxMaterial.STEEL;
		if (logOrPlanks || WOOD.contains(k)) return HitSfxMaterial.WOOD;
		if (EARTH.contains(k)) return HitSfxMaterial.EARTH;
		return HitSfxMaterial.CONCRETE;
	}

	/** Outcome x material -> kind. Non-steel is always SURFACE; BOUNCE is RICOCHET even when CBC also broke the block (card 2.6). */
	public static HitSfxKind kind(HitSfxOutcome outcome, HitSfxMaterial material) {
		if (material != HitSfxMaterial.STEEL) return HitSfxKind.SURFACE;
		switch (outcome) {
			case BOUNCE: return HitSfxKind.RICOCHET;
			case PENETRATE: return HitSfxKind.PENETRATE;
			default: return HitSfxKind.NONPEN;
		}
	}

	/**
	 * CBC autocannon never returns PENETRATE: STOP + the block turned to air = penetration (card 2.6), but only for kinetic
	 * rounds (AP autocannon, machine gun); fuzed rounds (flak) detonate in the same call and may blow the block away (review N1).
	 */
	public static HitSfxOutcome autocannonOutcome(HitSfxOutcome cbc, boolean kineticRound, boolean blockWasSolid, boolean blockNowAir) {
		if (kineticRound && cbc == HitSfxOutcome.STOP && blockWasSolid && blockNowAir) return HitSfxOutcome.PENETRATE;
		return cbc;
	}

	public static HitSfxCaliber cbcCaliber(boolean bigCannon, boolean machineGunAmmo) {
		if (bigCannon) return HitSfxCaliber.LARGE;
		return machineGunAmmo ? HitSfxCaliber.SMALL : HitSfxCaliber.MEDIUM;
	}

	/** Impact earshot bounds [near, mid, far] in blocks. */
	public static double[] impactBounds(HitSfxCaliber c) {
		switch (c) {
			case SMALL: return new double[] {24, 64, 128};
			case MEDIUM: return new double[] {48, 160, 320};
			default: return new double[] {96, 320, 640};
		}
	}

	/** Flyby closest-approach bounds [near, mid, far] in blocks. */
	public static double[] flybyBounds(HitSfxCaliber c) {
		switch (c) {
			case SMALL: return new double[] {3, 8, 16};
			case MEDIUM: return new double[] {4, 12, 24};
			default: return new double[] {6, 20, 48};
		}
	}

	public static double maxRange(HitSfxKind kind, HitSfxCaliber c) {
		double[] b = kind.flyby() ? flybyBounds(c) : impactBounds(c);
		return b[2];
	}

	public static HitSfxLayer layer(HitSfxKind kind, HitSfxCaliber c, double distance) {
		double[] b = kind.flyby() ? flybyBounds(c) : impactBounds(c);
		if (!(distance >= 0)) return HitSfxLayer.NONE;
		if (distance < b[0]) return HitSfxLayer.NEAR;
		if (distance < b[1]) return HitSfxLayer.MID;
		if (distance < b[2]) return HitSfxLayer.FAR;
		return HitSfxLayer.NONE;
	}

	/** Groups whose files are 3 dB quieter (card 3.3 r4, transient-heavy) get their 3 dB back here. */
	public static boolean transientGroup(HitSfxKind kind, HitSfxCaliber c) {
		if (kind == HitSfxKind.FLYBY_SUPER) return c != HitSfxCaliber.LARGE;
		if (kind == HitSfxKind.SURFACE) return c != HitSfxCaliber.LARGE;
		return kind == HitSfxKind.NONPEN && c == HitSfxCaliber.SMALL;
	}

	/**
	 * Listener volume, 0..1, never increasing with distance: layer level x linear falloff to the far bound,
	 * x a small boost for merged hits (count). Played without vanilla attenuation (the falloff is here).
	 */
	public static float gain(HitSfxKind kind, HitSfxCaliber c, double distance, int count) {
		HitSfxLayer l = layer(kind, c, distance);
		if (l == HitSfxLayer.NONE) return 0f;
		double level = l == HitSfxLayer.NEAR ? 1.0 : l == HitSfxLayer.MID ? 0.85 : 0.7;
		double base = transientGroup(kind, c) ? 1.0 : 0.71;
		double fall = 1.0 - distance / maxRange(kind, c);
		double merged = count > 1 ? Math.min(1.3, 1.0 + 0.1 * (Math.log(count) / Math.log(2))) : 1.0;
		double g = level * base * (0.35 + 0.65 * fall) * merged;
		return (float) Math.max(0.0, Math.min(1.0, g));
	}

	public static int delayTicks(double distance) {
		if (!(distance > 0)) return 0;
		return (int) Math.round(distance / DELAY_BLOCKS_PER_TICK);
	}

	public static HitSfxKind flybyKind(double speedBlocksPerTick) {
		return speedBlocksPerTick >= SPEED_OF_SOUND_BPT ? HitSfxKind.FLYBY_SUPER : HitSfxKind.FLYBY_SUB;
	}

	/**
	 * Closest approach of this tick's segment a->b to the listener p. Returns the distance, or -1 when the
	 * foot of the perpendicular is not on this tick's segment (not passing now, or already past) or the segment is empty.
	 */
	public static double passDistance(double px, double py, double pz, double ax, double ay, double az, double bx, double by, double bz) {
		double dx = bx - ax, dy = by - ay, dz = bz - az;
		double len2 = dx * dx + dy * dy + dz * dz;
		if (!(len2 > 1.0e-8)) return -1;
		double t = ((px - ax) * dx + (py - ay) * dy + (pz - az) * dz) / len2;
		if (!(t > 0.0) || t > 1.0) return -1;
		double cx = ax + dx * t - px, cy = ay + dy * t - py, cz = az + dz * t - pz;
		return Math.sqrt(cx * cx + cy * cy + cz * cz);
	}

	/** Flyby layer for one tick's segment (NONE = no sound this tick). */
	public static HitSfxLayer flyby(double px, double py, double pz, double ax, double ay, double az, double bx, double by, double bz,
	                                double speedBlocksPerTick, HitSfxCaliber c) {
		double d = passDistance(px, py, pz, ax, ay, az, bx, by, bz);
		if (d < 0) return HitSfxLayer.NONE;
		return layer(flybyKind(speedBlocksPerTick), c, d);
	}

	/** Sound event path without namespace, e.g. {@code hit_ricochet_large_near}, {@code hit_surface_small_wood_far}, {@code flyby_medium_super_mid}. */
	public static String eventName(HitSfxKind kind, HitSfxCaliber c, HitSfxMaterial m, HitSfxLayer l) {
		if (l == HitSfxLayer.NONE) return null;
		switch (kind) {
			case RICOCHET: return "hit_ricochet_" + c.id() + "_" + l.id();
			case PENETRATE: return "hit_penetrate_" + c.id() + "_" + l.id();
			case NONPEN: return "hit_nonpen_" + c.id() + "_" + l.id();
			case SURFACE: return "hit_surface_" + c.id() + "_" + (m == HitSfxMaterial.STEEL ? HitSfxMaterial.CONCRETE : m).id() + "_" + l.id();
			case FLYBY_SUB: return "flyby_" + c.id() + "_sub_" + l.id();
			default: return "flyby_" + c.id() + "_super_" + l.id();
		}
	}
}
