package com.yourname.radaraddon.dhground.client;

/**
 * FAR-MESH art (meshArt, user / Fable 11-24: "the far view has had no art, it looks generated, not like a horizon one can look
 * at"; War Thunder's far views the reference): one table of the mesh's ground colours, restrained (no pure blue, green or white),
 * instead of constants spread about. Off (meshArt false): the colours as before. Top-level (project rule); no state.
 */
final class DhGroundPalette {
	private DhGroundPalette() {
	}

	/** Round 1 (Fable's starting values), round 2 seas a little bluer, snow brighter and not dimmed; the rest times BRIGHT. */
	static final int DEEP_SEA = rgb(30, 62, 110), SHALLOW_SEA = rgb(56, 104, 150), GRASS = rgb(96, 112, 72), FOREST = rgb(62, 82, 58),
		SAND = rgb(186, 172, 138), SNOW = rgb(236, 240, 246), STONE = rgb(120, 116, 110);
	static final int BRIGHT = 92;
	/** How much of a biome's own ground colour is kept under the table's grass / forest (its hue still tells deserts, swamps). */
	static final double BIOME_KEPT = 0.35;

	static int rgb(int r, int g, int b) {
		return r << 16 | g << 8 | b;
	}

	static int sand() {
		return DhGroundLook.scale(SAND, BRIGHT);
	}

	static int snow() {
		return SNOW; // (round 2: not dimmed, it went grey-green under the haze)
	}

	static int stone() {
		return DhGroundLook.scale(STONE, BRIGHT);
	}

	/** The ground of a biome: the table's grass or forest (woods), with a little of the biome's own colour. */
	static int ground(DhGroundLook look) {
		int to = look.lift > 0 ? FOREST : GRASS;
		return DhGroundLook.scale(mix(to, look.rgb, BIOME_KEPT), BRIGHT);
	}

	/** The water by depth band (0 shallow to 3 deep): steel blue, darker with depth. */
	static int water(int band) {
		return DhGroundLook.scale(mix(SHALLOW_SEA, DEEP_SEA, Math.max(0, Math.min(3, band)) / 3.0), BRIGHT);
	}

	static int mix(int a, int b, double t) {
		int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
		int g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
		int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | g << 8 | bl;
	}
}
