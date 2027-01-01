package com.yourname.radaraddon.dhground.client;

/**
 * FAR-MESH art (meshArt, user / Fable 11-24: "the far view has had no art, it looks generated, not like a horizon one can look
 * at"; War Thunder's far views the reference): one table of the mesh's ground colours, restrained (no pure blue, green or white),
 * instead of constants spread about. Off (meshArt false): the colours as before. Top-level (project rule); no state.
 */
final class DhGroundPalette {
	// IDs 8..51 are baked into the existing RGB plane before upload. Alpha remains hill shading.
	private static final int[] MATERIAL = {
		0x827e78, 0x352e3a, 0x484756, 0x514e59, // ANDESITE, BLACKSTONE, BASALT, SLATE
		0x5f5e60, 0x737569, 0xd9d7d0, 0xb8b5ae, // ASH, TUFF, CALCITE, CHALK
		0x9abbda, 0x7ca7cd, 0xe7ebee, 0xae5d31, // ICE, BLUE_ICE, SNOWFIELD, RUST
		0x9c5230, 0x975540, 0xb38139, 0xccb7a4, // OCHRE, DANXIA, GOLD, SALT
		0x61453a, 0xc8b889, 0x926852, 0x984b2b, // CLAY, SANDSTONE, GRANITE, MAGMA
		0x637448, 0x737864, 0x749451, 0x84644f, // MOSS, LICHEN, GRASS, ROOTS
		0x51494a, 0x614b39, 0x536d3d, 0x344e33, // MUD, BARK, LEAF, CANOPY
		0x3c5b4c, 0x937575, 0x8368a6, 0x497a73, // NEEDLES, AZALEA, AMETHYST, PRISMARINE
		0xb5c8bf, 0x292338, 0x965456, 0x778385, // PEARL, OBSIDIAN, ROSE, KARST
		0x888680, 0x3d414a, 0x716951, 0x697c76, // MORAINE, CAPE, DELTA, BLUE_FLOWERS
		0x928644, 0x817163, 0x393c40, 0x6e655e, // YELLOW_FLOWERS, HEATHER, ASPHALT, BALLAST
	};

	static int material(int id) {
		return id >= 8 && id - 8 < MATERIAL.length ? MATERIAL[id - 8] : STONE;
	}

	private DhGroundPalette() {
	}

	/** r16 (Fable on r14t): woods 15% darker, grass toward yellow-green. Round 1 (Fable's starting values), round 2 seas a little bluer, snow brighter and not dimmed; the rest times BRIGHT. */
	static final int DEEP_SEA = rgb(30, 62, 110), SHALLOW_SEA = rgb(56, 104, 150), GRASS = rgb(112, 118, 70), FOREST = rgb(53, 70, 49),
		SAND = rgb(186, 172, 138), SNOW = rgb(236, 240, 246), STONE = rgb(120, 116, 110);
	static final int BRIGHT = 92;
	/** Sea ice (frozen ocean / river), a little under the snow. */
	static final int ICE = rgb(206, 222, 236);

	/**
	 * A frozen sea (r13: one even grey sheet; r14: soft dark blots with rings, like stains): ice with open water in thin winding
	 * leads (where a noise of some 90 blocks crosses its middle) and a few pools, sharp edged, the water one colour (no depth
	 * rings).
	 */
	static int ice(int open, double wx, double wz) {
		double lead = Math.abs(noise(wx, wz, 90, 21)), pool = noise(wx, wz, 140, 23);
		// (r16: the pools' term was the wrong way about, water nearly everywhere)
		double f = Math.min(smooth(0.035, 0.06, lead), smooth(-0.62, -0.56, pool));
		// (water 11-24: the leads the biome's own water, vanilla's, as the open sea next to it; was a fixed steel blue)
		return mix(open, ICE, f);
	}

	private static int scale(int rgb) {
		return DhGroundLook.scale(rgb, BRIGHT);
	}

	static double smooth(double a, double b, double x) {
		double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}
	/** How much of a biome's own ground colour is kept under the table's grass / forest (its hue still tells deserts, swamps). */
	static final double BIOME_KEPT = 0.35;

	static int rgb(int r, int g, int b) {
		return r << 16 | g << 8 | b;
	}

	static int sand() {
		return DhGroundLook.scale(SAND, BRIGHT);
	}

	static int snow() {
		return DhGroundLook.scale(SNOW, 86); // (r10, Fable: albedo about 0.86; the brightest thing far off)
	}

	static int stone() {
		return DhGroundLook.scale(STONE, BRIGHT);
	}

	/**
	 * The ground of a biome: the table's grass or forest (woods), with a little of the biome's own colour; a snowy, sandy or stony
	 * biome its own table colour (round 3, Fable: the snow islands of round 1 were the grass of the table, not grey).
	 */
	/**
	 * r16 (Fable on r14t: "one green"): woods and grass by the world's place, not the biome's edge: clearings in woods, copses
	 * in grassland, in clumps of some 400 blocks; the rest as ground(look).
	 */
	static int ground(DhGroundLook look, double wx, double wz) {
		return ground(look, wx, wz, false);
	}

	static int ground(DhGroundLook look, double wx, double wz, boolean polish) {
		if (!"GRASS".equals(look.material) && !"LEAVES".equals(look.material)) return ground(look);
		double n = noise(wx, wz, 400, 16);
		if (polish) {
			// Keep the 400 m landscape seed, but ease the dark binary edge into the meadow.
			double t = Math.max(0, Math.min(1, (n - (look.lift > 0 ? -0.45 : 0.55) + 0.23) / 0.46));
			int cover = mix(GRASS, FOREST, t*t*(3-2*t) * (look.lift > 0 ? 0.92 : 0.77));
			return DhGroundLook.scale(mix(cover, look.rgb, BIOME_KEPT), BRIGHT);
		}
		boolean woods = look.lift > 0 ? n > -0.45 : n > 0.55;
		return DhGroundLook.scale(mix(woods ? FOREST : GRASS, look.rgb, BIOME_KEPT), BRIGHT);
	}

	static int ground(DhGroundLook look) {
		switch (look.material) {
			case "SNOW": return SNOW;
			case "SAND": return sand();
			case "STONE": return stone();
			default: break;
		}
		int to = look.lift > 0 ? FOREST : GRASS;
		return DhGroundLook.scale(mix(to, look.rgb, BIOME_KEPT), BRIGHT);
	}

	/** The water by depth (0 shallow to 3 deep, fractional: no steps between bands, round 3): steel blue, darker with depth. */
	static int water(double band) {
		return DhGroundLook.scale(mix(SHALLOW_SEA, DEEP_SEA, Math.max(0, Math.min(3, band)) / 3.0), BRIGHT);
	}

	/**
	 * FAR-MESH water (user 11-24: "the border line must go"; the mesh's steel blue against vanilla's cyan water was a hard line at
	 * the real chunks): vanilla's water as seen from above at noon in clear weather, the colour the real chunks show next to the
	 * mesh. Vanilla draws the water's top face with its texture (1.20.1 water_still: grey 0.694, alpha 0.706 on average) tinted
	 * by the biome's water colour, full light, blended over the bed below it, which is lit by the sky light left after the water
	 * (one level less a block of it) as the light map has it. So: A T tint + (1 - A) bed light(depth). `tint` and `bed` 0xRRGGBB,
	 * `depth` blocks of water over the bed. Only the biome's own colour and the texture: no art (no warmth, no darkening), so it
	 * keeps the biome's hue, never purple unless the biome's water is.
	 */
	static int vanillaWater(int tint, double depth, int bed) {
		double a = WATER_ALPHA, k = a * WATER_GREY, b = (1 - a) * skyLight(15 - (int) Math.ceil(Math.max(0, depth)));
		int r = (int) Math.round(Math.min(255, k * (tint >> 16 & 255) + b * (bed >> 16 & 255)));
		int g = (int) Math.round(Math.min(255, k * (tint >> 8 & 255) + b * (bed >> 8 & 255)));
		int bl = (int) Math.round(Math.min(255, k * (tint & 255) + b * (bed & 255)));
		return r << 16 | g << 8 | bl;
	}

	/** Vanilla's water texture (block/water_still.png, 1.20.1): its mean alpha and mean grey, measured from the game's own file. */
	static final double WATER_ALPHA = 0.706, WATER_GREY = 0.694;

	/**
	 * The light map's brightness for sky light `level` at noon (LightTexture, 1.20.1, overworld): l / (4 - 3 l), half way to its
	 * gamma-lifted 1 - (1 - x)^4 (the default brightness 0.5), 4% toward 0.75.
	 */
	static double skyLight(int level) {
		double l = Math.max(0, Math.min(15, level)) / 15.0, f = l / (4 - 3 * l), lifted = 1 - Math.pow(1 - f, 4);
		return 0.96 * (f + 0.5 * (lifted - f)) + 0.04 * 0.75;
	}

	/** Lightness and warmth by place (round 3, Fable: mottled at middle distance): lightness +-LIGHT, warm / cool +-WARM. */
	static final double LIGHT = 0.12, WARM = 0.06, WOODS_DARK = 0.22;

	/** A land colour varied by its place in the world (blocks): soft patches, woods with darker clumps; snow half as much. */
	static int varied(int rgb, double wx, double wz, boolean woods, boolean snow) {
		double k = snow ? 0.5 : 1;
		double l = 1 + k * LIGHT * noise(wx, wz, 600, 11);
		if (woods) l *= 1 - WOODS_DARK * Math.max(0, noise(wx, wz, 300, 12));
		double w = k * WARM * noise(wx, wz, 1500, 13);
		// (r16: dry and wet ground over 1-2 km: lightness +-10%, the hue between yellow-green and olive)
		l *= 1 + k * 0.10 * noise(wx, wz, 900, 17);
		// (r16: no warmth on snow: it stayed beige)
		double dry = snow ? 0 : noise(wx, wz, 1300, 18);
		if (snow) w = 0;
		w += 0.05 * dry;
		int r = (int) Math.round(Math.min(255, (rgb >> 16 & 255) * l * (1 + w)));
		int g = (int) Math.round(Math.min(255, (rgb >> 8 & 255) * l));
		int b = (int) Math.round(Math.min(255, (rgb & 255) * l * (1 - w - 0.04 * dry)));
		return r << 16 | g << 8 | b;
	}

	/** Smooth value noise, -1 to 1, of about `scale` blocks (two octaves). */
	static double noise(double x, double z, double scale, int seed) {
		return 0.65 * value(x / scale, z / scale, seed) + 0.35 * value(x / scale * 2.3, z / scale * 2.3, seed + 101);
	}

	private static double value(double x, double z, int seed) {
		int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
		double fx = x - ix, fz = z - iz;
		fx = fx * fx * (3 - 2 * fx);
		fz = fz * fz * (3 - 2 * fz);
		double a = com.yourname.radaraddon.dhground.DhGroundMeshMath.hash(ix + seed * 7919, iz);
		double b = com.yourname.radaraddon.dhground.DhGroundMeshMath.hash(ix + 1 + seed * 7919, iz);
		double c = com.yourname.radaraddon.dhground.DhGroundMeshMath.hash(ix + seed * 7919, iz + 1);
		double d = com.yourname.radaraddon.dhground.DhGroundMeshMath.hash(ix + 1 + seed * 7919, iz + 1);
		return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
	}

	/** Woods where the world has leaves (truth): the table's forest with a little of the biome's own colour. */
	static int woods(DhGroundLook look) {
		return DhGroundLook.scale(mix(FOREST, look.rgb, BIOME_KEPT), BRIGHT);
	}

	/**
	 * A map colour the world has on top (truth, 11-24) in the table's terms: snow, ice, stone and sand as the table has them (a
	 * map colour is brighter and purer than the far view wants), anything else (built, terracotta, ...) a little toned down.
	 */
	static int truth(int rgb) {
		int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
		if (lo > 200) return snow();
		if (b > r && lo > 140) return ICE;
		if (hi - lo < 16) return DhGroundLook.scale(mix(STONE, rgb, 0.3), BRIGHT);
		return DhGroundLook.scale(mix(rgb, rgb(128, 128, 128), 0.2), BRIGHT);
	}

	/** Snowy woods' crowns (Fable 11-24): spruce with snow on top (truth7: seen from above the real crowns are mostly snow; 45%). */
	static final int SPRUCE = rgb(46, 66, 52);

	/** Snow in snowy woods: crowns in clumps of some 30 blocks over about half of it, the rest snow between. */
	static int snowyWoods(int snow, double wx, double wz) {
		double n = noise(wx, wz, 30, 31), f = Math.max(0, Math.min(1, (n + 0.05) / 0.1));
		return mix(snow, DhGroundLook.scale(mix(SPRUCE, SNOW, 0.45), BRIGHT), f * f * (3 - 2 * f));
	}

	static int mix(int a, int b, double t) {
		int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
		int g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
		int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | g << 8 | bl;
	}
}
