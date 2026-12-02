package com.yourname.radaraddon.client.vapor;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * VAPOR-1 client switches ({@code radaraddon-vapor-client.toml}). Spec only, no Minecraft types; registered from the
 * client-only branch of {@code RadarAddonMod}.
 */
public final class VaporConfig {
	public static final String FILE = "radaraddon-vapor-client.toml";
	public static final ForgeConfigSpec SPEC;
	public static final ForgeConfigSpec.BooleanValue ENABLED;
	public static final ForgeConfigSpec.BooleanValue ALTITUDE_FADE;
	public static final ForgeConfigSpec.DoubleValue SPEED_ON;
	public static final ForgeConfigSpec.IntValue MAX_AIRCRAFT;
	public static final ForgeConfigSpec.DoubleValue INTENSITY;
	public static final ForgeConfigSpec.ConfigValue<String> RENDER_MODE;

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("vapor");
		ENABLED = b.comment("Wing vapour on VS aircraft (VAPOR-1): an aircraft is a VS ship with extractable wings flying 6+ blocks over"
				+ " the ground or water. Off = no scanning, no drawing.").define("enabled", true);
		ALTITUDE_FADE = b.comment("Fade the vapour out from 120 to 260 blocks above sea level ('low-altitude moisture'). Off = same at every height.")
				.define("altitudeFade", true);
		SPEED_ON = b.comment("Air speed (blocks/s) where the vapour starts; full at 1.3x this.").defineInRange("speedOn", 40.0, 5.0, 400.0);
		MAX_AIRCRAFT = b.comment("At most this many aircraft (nearest to the camera) are judged and drawn.").defineInRange("maxAircraft", 12, 1, 64);
		INTENSITY = b.comment("Vapour opacity multiplier.").defineInRange("intensity", 1.0, 0.0, 2.0);
		RENDER_MODE = b.comment("'puffs' (saved-name compatibility) or 'cloud' = continuous 3-D condensation cloud across the wings and fuselage, with the existing tip ribbons (default)."
				+ " 'particles' = previous individual puff renderer for comparison. All three use the shader-pack-compatible world buffer."
				+ " 'mesh' = old aero iso-surfaces; 'volume' = old ray-marched cold field (slices under a pack);"
				+ " 'flat' = old textured sheet; 'hybrid' = old volume/slices with erosion and flicker.")
				.define("renderMode", "puffs", v -> "puffs".equals(v) || "cloud".equals(v) || "particles".equals(v)
						|| "mesh".equals(v) || "volume".equals(v) || "flat".equals(v) || "hybrid".equals(v));
		b.pop();
		SPEC = b.build();
	}

	private VaporConfig() {}

	static boolean enabled() { return get(ENABLED, true); }
	static boolean altitudeFade() { return get(ALTITUDE_FADE, true); }
	static double speedOn() { return SPEC.isLoaded() ? SPEED_ON.get() : 40.0; }
	static int maxAircraft() { return SPEC.isLoaded() ? MAX_AIRCRAFT.get() : 12; }
	static double intensity() { return SPEC.isLoaded() ? INTENSITY.get() : 1.0; }
	static String renderMode() { return SPEC.isLoaded() ? RENDER_MODE.get() : "puffs"; }

	private static boolean get(ForgeConfigSpec.BooleanValue v, boolean fallback) {
		return SPEC.isLoaded() ? v.get() : fallback;
	}
}
