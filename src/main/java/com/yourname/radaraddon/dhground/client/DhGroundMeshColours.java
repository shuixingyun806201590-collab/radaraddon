package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundMaterial;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

/**
 * FAR-MESH colour textures (PL-025 §8): one a tier, TEX x TEX colour samples in blocks of 32 x 32, a tile's block written and
 * uploaded when it comes. The bordered atlas uses LINEAR even on near tiers when the visual upgrade is active. Render thread
 * (the slots are read by the filling thread too).
 * <p>
 * Which block (user 11-23, sea colour up a mountain side): by the tile's place modulo the texture (a clipmap's toroidal
 * texture) two tiles had at once could share one: the wanted ones never do, but the finer ones kept from a merge and the
 * stand-ins reach further, and the later one painted its colours over the other's. Now (meshTextureSlots, default) each tile
 * had takes a block of its own and gives it back when it goes; the old way is kept for the bench, counting such overwrites.
 */
public final class DhGroundMeshColours {
	public static final int TEX = 1024;
	private static final int PER = TEX / DhGroundColours.SIDE;
	/**
	 * Slots on (11-24, bench seam runs: a brightness step along every tile edge, 97% of the rows at z = 32768, none with slots
	 * off): each block has a border of B texels about it holding the next tile's edge samples (its own, repeated, while there is
	 * none), so LINEAR goes over a tile's edge into its neighbour as it did with the toroidal texture. PITCH a block with its
	 * border, STEX the texture's side then.
	 */
	static final int B = 2, PITCH = DhGroundColours.SIDE + 2 * B, STEX = PER * PITCH;

	static int size() {
		return slots() ? STEX : TEX;
	}
	private static final DynamicTexture[] TEXTURES = new DynamicTexture[DhGroundTile.TIERS];
	/** The water's colour, a tier, the same blocks (Fable 11-23: the ground's texture is ground colour everywhere; the water's face takes its colour from here). */
	private static final DynamicTexture[] WATER = new DynamicTexture[DhGroundTile.TIERS];
	/** The sea bed's colour by depth band: sand, sandy gravel, gravel, mud. */
	private static final int[] BED = {0xD2C590, 0xAE9F78, 0x8A8478, 0x6E6658};
	/** Tile key -> its block (slots on); free blocks a tier. */
	private static final DhGroundAtlasSlots SLOT = new DhGroundAtlasSlots();
	@SuppressWarnings("unchecked")
	private static final java.util.ArrayDeque<Integer>[] FREE_SLOTS = new java.util.ArrayDeque[DhGroundTile.TIERS];
	/** Slots off: block -> the tile written there last, a tier; overwrites of a tile still had (the bench's evidence). */
	private static final Map<Integer, Long> OWNER = new java.util.HashMap<>();
	static long overwrites, slotsFull;

	private DhGroundMeshColours() {
	}

	static boolean slots() {
		return com.yourname.radaraddon.dhground.DhGroundConfig.meshTextureSlots();
	}

	/** Tile t's place in its tier's texture, `samples` into it along x (alongX) or z, 0 to 1 and on. */
	public static float uv(DhGroundTile t, boolean alongX, double samples) {
		if (slots()) {
			int b = SLOT.uvSlot(t.key());
			return (float) (((alongX ? b % PER : b / PER) * PITCH + B + samples) / STEX);
		}
		return DhGroundColours.uv(alongX ? t.tx : t.tz, samples, TEX);
	}

	/** FM2-0 §2: bytes one tile's put() sends to the GPU: both textures' blocks with their borders and the four neighbours' strips plus diagonal corners (slots), or the bare blocks. */
	static long uploadBytes() {
		return slots() ? (2L * PITCH * PITCH + 2L * 4 * B * (DhGroundColours.SIDE + (DhGroundConfig.meshVisualUpgrade() ? B : 0))) * 4 : 2L * DhGroundColours.SIDE * DhGroundColours.SIDE * 4;
	}

	/** Tile key's block given back (it is no longer had). */
	static void release(long key) {
		Integer s = SLOT.remove(key);
		if (s != null) slotsOf(DhGroundTile.keyTier(key)).add(s);
	}

	private static java.util.ArrayDeque<Integer> slotsOf(int tier) {
		if (FREE_SLOTS[tier] == null) {
			FREE_SLOTS[tier] = new java.util.ArrayDeque<>();
			for (int i = 0; i < PER * PER; i++) FREE_SLOTS[tier].add(i);
		}
		return FREE_SLOTS[tier];
	}

	public static int textureId(int t) {
		return TEXTURES[t] == null ? 0 : TEXTURES[t].getId();
	}

	/** In place of the rgb: the ground's own colour by place (DhGroundPalette.ground(look, x, z)), worked out a point at a time in area(). */
	static final int AREA_GROUND = -1;

	/** Points a side a texel `sample` blocks wide is averaged over (seamless LOD (c)): one up to 16 blocks, then one every 16 or so, at most 6. */
	static int areaPoints(double sample) {
		return Math.max(1, Math.min(6, (int) Math.ceil(sample / 16.0)));
	}

	/**
	 * A texel's land colour (x0, z0 its corner, `sample` wide): rgb (or, AREA_GROUND, the ground's by place from `ground`) with
	 * flecks, snowy woods and mottling as asked, the mean over areaPoints^2 points (one point: its corner, as before).
	 */
	static int area(int rgb, DhGroundLook ground, boolean art, boolean snowyWoods, boolean varied, boolean woods, boolean snow, double x0, double z0, double sample) {
		return area(rgb, ground, art, snowyWoods, varied, woods, snow, x0, z0, sample, false);
	}

	private static int area(int rgb, DhGroundLook ground, boolean art, boolean snowyWoods, boolean varied, boolean woods, boolean snow, double x0, double z0, double sample, boolean polish) {
		int k = art ? areaPoints(sample) : 1;
		double r = 0, g = 0, b = 0;
		for (int a = 0; a < k; a++) for (int c = 0; c < k; c++) {
			double px = k == 1 ? x0 : x0 + (a + 0.5) * sample / k, pz = k == 1 ? z0 : z0 + (c + 0.5) * sample / k;
			int wx = (int) Math.floor(px), wz = (int) Math.floor(pz);
			int v = rgb == AREA_GROUND ? DhGroundPalette.ground(ground, k == 1 ? x0 + 0.5 * sample : px, k == 1 ? z0 + 0.5 * sample : pz, polish) : rgb;
			v = DhGroundLook.scale(v, (int) Math.round(100 + 6 * DhGroundMeshMath.hash(wx, wz)));
			if (snowyWoods) v = DhGroundPalette.snowyWoods(v, wx, wz);
			if (varied) v = DhGroundPalette.varied(v, wx, wz, woods, snow);
			r += v >> 16 & 255;
			g += v >> 8 & 255;
			b += v & 255;
		}
		int n = k * k;
		return (int) Math.round(r / n) << 16 | (int) Math.round(g / n) << 8 | (int) Math.round(b / n);
	}

	/**
	 * A water texel: vanilla's water seen from above (DhGroundPalette.vanillaWater) for the biome, `depth8` (depth / 8 blocks, as
	 * depth[] holds it) over the sea bed of depth band `band`, divided by the water face's own light (DhGroundMeshMath.WATER_LIGHT,
	 * which the shader multiplies it by), so that the face drawn is vanilla's colour.
	 */
	static int seenWater(DhGroundLook look, double depth8, int band) {
		int v = DhGroundPalette.vanillaWater(look.waterTint, depth8 * 8, BED[Math.max(0, Math.min(3, band))]);
		return compensateWaterLight(v);
	}

	// The water already has a continuous depth in the CPU colour pass. Do not quantise it
	// back into 8 m bed bands or integer sky light levels. Keep the biome tint at the shore
	// and in elevated rivers. Deep open water tends towards the common ocean tint so a
	// coarser biome sample cannot turn an entire distant tile into a different sea.
	private static final double DEEP_START = 8, DEEP_END = 20, DEEP_BLEND = 0.68;

	static int continuousWater(DhGroundLook look, double depth, boolean seaLevel) {
		int tint = look.waterTint;
		if (seaLevel && depth > DEEP_START) {
			double f = Math.min(1, (depth - DEEP_START) / (DEEP_END - DEEP_START));
			tint = DhGroundPalette.mix(tint, DhGroundLook.UNKNOWN.waterTint, DEEP_BLEND * f * f * (3 - 2 * f));
		}
		double q = Math.max(0, Math.min(BED.length - 1, depth / 8 - 0.5));
		int b = (int) q, bed = b == BED.length - 1 ? BED[b] : DhGroundPalette.mix(BED[b], BED[b + 1], q - b);
		double low = Math.floor(depth);
		int water = DhGroundPalette.vanillaWater(tint, low, bed);
		if (low < 15 && depth > low)
			water = DhGroundPalette.mix(water, DhGroundPalette.vanillaWater(tint, low + 1, bed), depth - low);
		return compensateWaterLight(water);
	}

	private static int compensateWaterLight(int v) {
		double k = 255.0 / DhGroundMeshMath.WATER_LIGHT;
		return (int) Math.min(255, Math.round((v >> 16 & 255) * k)) << 16 | (int) Math.min(255, Math.round((v >> 8 & 255) * k)) << 8 | (int) Math.min(255, Math.round((v & 255) * k));
	}

	/** The ice over a texel (x0, z0 its corner): the mean of DhGroundPalette.ice over its area as area(). */
	static int iceArea(int open, double x0, double z0, double sample) {
		int k = areaPoints(sample);
		double r = 0, g = 0, b = 0;
		for (int a = 0; a < k; a++) for (int c = 0; c < k; c++) {
			int v = DhGroundPalette.ice(open, x0 + (a + 0.5) * sample / k, z0 + (c + 0.5) * sample / k);
			r += v >> 16 & 255;
			g += v >> 8 & 255;
			b += v & 255;
		}
		int n = k * k;
		return (int) Math.round(r / n) << 16 | (int) Math.round(g / n) << 8 | (int) Math.round(b / n);
	}

	/** Writes tile t's samples into its tier's texture and uploads that block. */
	/** The light the hill shade is baked by: from the north-west, 45 degrees up (fixed, not the sun's; Fable 11-23). */
	private static final double SUN_X = -0.5, SUN_Y = Math.sqrt(0.5), SUN_Z = -0.5;

	/**
	 * PL-025 §8 ⑦: a sample's hill shade, 0.5 to 1, from the slope of the ground as the mesh draws it (DhGroundColours.height)
	 * half a sample either side: what the smooth tiers are lit by instead of their own (coarse) slopes.
	 */
	static double shade(DhGroundTile t, double fx, double fz) {
		double d = 0.5 / DhGroundColours.SUB, blocks = 2 * d * t.cell();
		double gx = (DhGroundColours.height(t, fx + d, fz) - DhGroundColours.height(t, fx - d, fz)) / blocks;
		double gz = (DhGroundColours.height(t, fx, fz + d) - DhGroundColours.height(t, fx, fz - d)) / blocks;
		double len = Math.sqrt(gx * gx + 1 + gz * gz), dot = (-gx * SUN_X + SUN_Y - gz * SUN_Z) / len;
		return 0.5 + 0.5 * Math.max(0, Math.min(1, dot / SUN_Y));
	}

	/** Near land's colour varied by world place (x, z, blocks): the same at a place in every tile and tier that has it. */
	static int varied(int rgb, int kind, DhGroundLook look, double x, double z) {
		double n = DhGroundMeshMath.noise(x, z, 12);
		// three steps of light, 92 / 100 / 108 per cent
		int step = n < -0.33 ? 92 : n > 0.33 ? 108 : 100;
		rgb = DhGroundLook.scale(rgb, step);
		double hue = DhGroundMeshMath.noise(x + 311, z - 173, 40);
		int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
		// a touch toward yellow (dry) or blue-green (lush), a few per cent
		if (hue > 0.3) {
			r = Math.min(255, r + 10);
			g = Math.min(255, g + 6);
		} else if (hue < -0.3) {
			g = Math.min(255, g + 4);
			b = Math.min(255, b + 8);
		}
		rgb = r << 16 | g << 8 | b;
		if (kind == DhGroundColours.GROUND && look.lift > 0 && DhGroundMeshMath.noise(x - 59, z + 97, 24) > 0.15) rgb = DhGroundLook.scale(rgb, 72);
		return rgb;
	}

	static void put(DhGroundTile t, Registry<Biome> biomes, Map<Integer, DhGroundLook> looks, boolean sharp, java.util.function.LongPredicate had) {
		put(t, pixels(t, biomes, looks), sharp, had);
	}

	/** Are tier t's two textures there (at the side slots on/off asks for)? Render thread. */
	static boolean ready(int tier) {
		int size = size();
		return valid(TEXTURES[tier], size) && valid(WATER[tier], size);
	}

	private static boolean valid(DynamicTexture texture,int size) {
		NativeImage image=texture==null?null:texture.getPixels();
		return image!=null && image.getWidth()==size && image.getHeight()==size;
	}

	/**
	 * WATER-1 (FM-WATER, 11-25): a water texel's alpha, its depth for the sea bed's light in the ground pass (far_mesh.fsh, the
	 * bed seen through vanilla's water where its own bed is not loaded: lit by sky light 15 - depth as vanilla lights it).
	 * DEPTH_STEP to a block, fractional (AIRC 11-25: no steps on a shallow slope; vanilla's smooth light is not stepped either),
	 * DEPTH_STEP to DEPTH_MAX blocks (past 15 sky light 0 anyway); 0 depth not known, never written once pixels() has filled
	 * it (depthKnown). At most 96, under 0.4: land stays 255, water under 0.5.
	 */
	static final int DEPTH_STEP = 6;
	static final double DEPTH_MAX = 16;

	static int depthAlpha(double depth) {
		return (int) Math.round(DEPTH_STEP * Math.max(1.0 / DEPTH_STEP, Math.min(DEPTH_MAX, depth)));
	}

	/**
	 * A water texel's depth not known: its 3 x 3 ground and its own over the sea's level (t.sea), so water up high (a river, a
	 * lake, a swamp over the sea's level; the tile has the sea's level only, not each water's own; a shore texel at the sea's
	 * level is taken as shallow before). Filled (AIRC 11-25: not a fixed guess, which was too light over a deep sea) with the median of the tile's known
	 * water depths within RING texels, wider until one is found; none in the whole tile: DEPTH_UNKNOWN blocks (as the shader's
	 * own fallback). Counted a tier for status (UNKNOWN_*: water texels, those not known, those not filled from near ones).
	 */
	static final double DEPTH_UNKNOWN = 3;
	static final int RING = 2;
	static final java.util.concurrent.atomic.AtomicLongArray WATER_TEXELS = new java.util.concurrent.atomic.AtomicLongArray(DhGroundTile.TIERS),
		UNKNOWN_TEXELS = new java.util.concurrent.atomic.AtomicLongArray(DhGroundTile.TIERS), GUESSED_TEXELS = new java.util.concurrent.atomic.AtomicLongArray(DhGroundTile.TIERS);

	/** `depth` (blocks, 0 not known) at the water texels (`isWater`) of a side x side tile, the unknown ones filled. */
	static void depthKnown(double[] depth, boolean[] isWater, int side, int tier) {
		depthKnown(depth, isWater, side, tier, new double[side * side]);
	}

	private static void depthKnown(double[] depth, boolean[] isWater, int side, int tier, double[] near) {
		int waterN = 0, unknownN = 0, guessed = 0;
		for (int k = 0; k < side * side; k++) {
			if (!isWater[k]) continue;
			waterN++;
			if (depth[k] > 0) continue;
			unknownN++;
			int a = k / side, b = k % side;
			double got = -1;
			for (int r = RING; r <= side && got < 0; r *= 2) {
				int n = 0;
				for (int da = -r; da <= r; da++) for (int db = -r; db <= r; db++) {
					int x = a + da, z = b + db;
					if (x < 0 || z < 0 || x >= side || z >= side) continue;
					int q = x * side + z;
					if (isWater[q] && depth[q] > 0) near[n++] = depth[q];
				}
				if (n > 0) {
					java.util.Arrays.sort(near, 0, n);
					got = near[(n - 1) / 2];
				}
			}
			if (got < 0) {
				got = DEPTH_UNKNOWN;
				guessed++;
			}
			// (written as negative so later texels see only the tile's own known depths)
			depth[k] = -got;
		}
		for (int k = 0; k < side * side; k++) if (depth[k] < 0) depth[k] = -depth[k];
		WATER_TEXELS.addAndGet(tier, waterN);
		UNKNOWN_TEXELS.addAndGet(tier, unknownN);
		GUESSED_TEXELS.addAndGet(tier, guessed);
	}

	/** For status: a tier's water texels whose depth was not known, and those filled by DEPTH_UNKNOWN (no known one in the tile). */
	static String depthStatus() {
		StringBuilder b = new StringBuilder("water texels' depth not known (filled from near / guessed), a tier:");
		for (int t = 0; t < DhGroundTile.TIERS; t++) {
			long w = WATER_TEXELS.get(t);
			if (w == 0) continue;
			b.append(String.format(java.util.Locale.ROOT, " t%d %.1f%% (%.1f%%)", t, 100.0 * UNKNOWN_TEXELS.get(t) / w, 100.0 * GUESSED_TEXELS.get(t) / w));
		}
		return b.toString();
	}

	/**
	 * Tile t's samples worked out (stutter 11-24: done in put() on the client thread, a coarse tile 6-7 ms and up to 19, up to 200
	 * tiles a second): SIDE x SIDE ground texels (ABGR, alpha its baked hill shade) then as many water texels. No game state but
	 * the biomes (read only) and `looks` (concurrent): any thread.
	 */
	static int[] pixels(DhGroundTile t, Registry<Biome> biomes, Map<Integer, DhGroundLook> looks) {
		int side = DhGroundColours.SIDE;
		boolean localWater = com.yourname.radaraddon.dhground.DhGroundWater.local(t);
		// Source corrections can change only the water (including known dry) without changing a ground height. Keep the
		// server's biome/snow choice, but refresh its water classification from exactly the geometry now being drawn.
		int[] correctedKinds = t.cornerFrom != null || t.heightFrom != null ? DhGroundColours.kinds(t) : null;
		int[] out = new int[2 * side * side];
		// (meshArt, Fable 11-24: the restrained palette, DhGroundPalette)
		boolean art = DhGroundConfig.meshArt(), upgrade = DhGroundConfig.meshVisualUpgrade(), polish = DhGroundConfig.meshPolish();
		double sample = (double) t.cell() / DhGroundColours.SUB, wx0 = (double) t.tx * t.size(), wz0 = (double) t.tz * t.size();
		// (r10, Fable: r3's average within the tile broke at tile edges, squares on the sea: the depth now from the ground's
		// height as the mesh draws it (its corners shared with the tiles about), 3 x 3 a sample, by 8 blocks a band, fractional)
		// (water 11-24: the depth is the vanilla water's too (its bed's light), with art or without)
		DhGroundColourScratch scratch = DhGroundColourScratch.get();
		double[] depth = scratch.depth;
		{
			for (int a = 0; a < side; a++) for (int b = 0; b < side; b++) {
				double sum = 0;
				for (int da = -1; da <= 1; da++) for (int db = -1; db <= 1; db++) {
					double fx = (a + 0.5 + da) / DhGroundColours.SUB, fz = (b + 0.5 + db) / DhGroundColours.SUB;
					sum += localWater ? com.yourname.radaraddon.dhground.DhGroundWater.depth(t, fx, fz) : t.sea - DhGroundColours.height(t, fx, fz);
				}
				depth[a * side + b] = Math.max(0, sum / 9) / 8.0;
			}
		}
		// (WATER-1: the bed's depth in blocks at the water texels, unknown ones filled from the tile's known ones)
		double[] bedDepth = scratch.bedDepth;
		{
			boolean[] isWater = scratch.isWater;
			for (int k = 0; k < side * side; k++) {
				isWater[k] = DhGroundColours.wet(correctedKinds != null ? correctedKinds[k] : t.colours != null ? DhGroundColours.kind(t.colours, k) : DhGroundColours.GROUND);
				bedDepth[k] = depth[k] * 8;
				// (a shore texel: its 3 x 3 about it higher, itself at the sea's level or under: shallow, known, not filled)
				if (isWater[k] && !(bedDepth[k] > 0)) {
					double h = DhGroundColours.height(t, (k / side + 0.5) / DhGroundColours.SUB, (k % side + 0.5) / DhGroundColours.SUB);
					if (localWater) bedDepth[k] = com.yourname.radaraddon.dhground.DhGroundWater.depth(t, (k / side + 0.5) / DhGroundColours.SUB, (k % side + 0.5) / DhGroundColours.SUB);
					else if (h < t.sea + 1) bedDepth[k] = Math.max(0.5, t.sea - h);
				}
			}
			depthKnown(bedDepth, isWater, side, t.tier, scratch.near);
		}
		for (int si = 0; si < side; si++) {
			for (int sj = 0; sj < side; sj++) {
				int rgb;
				int id;
				int kind;
				if (t.colours != null) {
					int code = si * side + sj;
					int p = DhGroundColours.palette(t.colours, code);
					id = p < t.palette.length ? t.palette[p] : -1;
					kind = DhGroundColours.kind(t.colours, code);
				} else {
					// (a server without colours: the cell's biome, its ground)
					id = t.biome(si / DhGroundColours.SUB, sj / DhGroundColours.SUB);
					kind = DhGroundColours.GROUND;
				}
				if (correctedKinds != null && (correctedKinds[si * side + sj] >= DhGroundColours.WATER || DhGroundColours.wet(kind))) kind = correctedKinds[si * side + sj];
				DhGroundLook look = looks.computeIfAbsent(id, k -> DhGroundLook.of(biomes, k));
				// ground colour everywhere (under water the sea bed by depth), water colour everywhere (on land the shallows'): what
				// is ground and what is water is the shape's alone, the shader takes one or the other (Fable 11-23)
				int band = DhGroundColours.wet(kind) ? kind - DhGroundColours.WATER : 0;
				switch (kind) {
					case DhGroundColours.SAND -> rgb = art ? DhGroundPalette.sand() : 0xDBD3A0;
					case DhGroundColours.SNOW -> rgb = art ? DhGroundPalette.snow() : 0xF0F5F5;
					// (r13, Fable: rock in snow low in contrast, snow-grey, not dark specks)
					case DhGroundColours.STONE -> rgb = art ? (DhGroundColours.height(t, (si + 0.5) / DhGroundColours.SUB, (sj + 0.5) / DhGroundColours.SUB) >= look.snowFrom ? DhGroundPalette.mix(DhGroundPalette.stone(), DhGroundPalette.snow(), 0.5) : DhGroundPalette.stone()) : 0x7A7A7A;
					case DhGroundColours.GROUND -> rgb = art ? AREA_GROUND : look.lift > 0 ? DhGroundLook.scale(look.rgb, 85) : look.rgb;
					default -> {
						if (DhGroundMaterial.rural(kind)) {
							int map = net.minecraft.world.level.material.MapColor.byId(kind - DhGroundMaterial.RURAL_BASE).col;
							rgb = art ? DhGroundPalette.truth(map) : map;
						} else rgb = DhGroundColours.wet(kind) ? BED[band] : DhGroundPalette.material(kind);
					}
				}
				// (11-24 truth check: frozen seas and rivers are ice in the world, drawn as open water: where the biome snows at the sea, ice)
				// (water 11-24, user: "the border line must go": the water as vanilla's real chunks show it from above (the biome's
				// water colour through the water texture over the lit bed, DhGroundPalette.vanillaWater), not the art's own steel
				// blue; the air over it in the shader as before. Ice where the biome freezes at the sea, its leads this water)
				double waterY = localWater ? com.yourname.radaraddon.dhground.DhGroundWater.surface(t, (si + 0.5) / DhGroundColours.SUB, (sj + 0.5) / DhGroundColours.SUB) : t.sea;
				int open = upgrade && DhGroundColours.wet(kind)
						? continuousWater(look, bedDepth[si * side + sj], Math.abs(waterY - t.sea) < 0.5)
						: seenWater(look, depth[si * side + sj], band);
				int water = art && look.snowFrom <= waterY + 1 ? iceArea(open, wx0 + si * sample, wz0 + sj * sample, sample) : open;
				// (truth, Fable 11-24: the world's own top where the server read it; ground only, the water's face as before but ice)
				int truth = t.truth == null ? 0 : t.truth[si * side + sj];
				boolean openWater = (truth & 0xFFFFFF) == net.minecraft.world.level.material.MapColor.WATER.col && (truth & 0xFF000000) == DhGroundTile.TRUTH_RGB;
				if (openWater) {
					// (the world's open water there: no floe; the land colour left to the rules)
					water = open;
				} else if (truth != 0 && !DhGroundColours.wet(kind)) rgb = truth == DhGroundTile.TRUTH_LEAVES ? (art ? DhGroundPalette.woods(look) : DhGroundLook.scale(look.rgb, 85)) : art ? DhGroundPalette.truth(truth & 0xFFFFFF) : truth & 0xFFFFFF;
				else if (truth != 0 && (truth & 0xFF000000) == DhGroundTile.TRUTH_RGB) water = art ? DhGroundPalette.truth(truth & 0xFFFFFF) : truth & 0xFFFFFF;
				// (flecks, a few per cent lighter or darker by the sample's place in the world; seamless LOD (c), Fable 11-24: with
				// art the place-made parts (woods or grass, flecks, snowy woods, mottling) the mean over the texel's area, so a coarser
				// tier's texel is about the mean of the finer ones it stands for, not one point of them)
				// (rgb AREA_GROUND whenever it is still the ground's by place, the world's open water there too (46d: null look, NPE))
				rgb = area(rgb, rgb == AREA_GROUND ? look : null, art, art && look.lift > 0 && truth == 0 && (kind == DhGroundColours.SNOW || kind == DhGroundColours.GROUND && "SNOW".equals(look.material)),
					art && !DhGroundColours.wet(kind), kind == DhGroundColours.GROUND && look.lift > 0, kind == DhGroundColours.SNOW || "SNOW".equals(look.material), wx0 + si * sample, wz0 + sj * sample, sample, polish);
				// (PL-025 §8 ⑧ (integrate 9865a4e4d), without meshArt only: the three finest tiers' land varied by place; meshArt has
				// its own (DhGroundPalette.varied, in area() above))
				if (!art && t.tier <= 2 && !DhGroundColours.wet(kind)) rgb = varied(rgb, kind, look, wx0 + (si + 0.5) * sample, wz0 + (sj + 0.5) * sample);
				// (NativeImage is ABGR. The ground's alpha: its baked hill shade, PL-025 §8 ⑦; the water's alpha: what the server
				// called it, land 255, water under 0.4 (WATER-1: its depth, depthAlpha), so under 0.5 is water as before)
				int shade = (int) Math.round(255 * shade(t, (si + 0.5) / DhGroundColours.SUB, (sj + 0.5) / DhGroundColours.SUB));
				out[si * side + sj] = shade << 24 | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF);
				out[side * side + si * side + sj] = (DhGroundColours.wet(kind) ? depthAlpha(bedDepth[si * side + sj]) << 24 : 0xFF000000) | (water & 0xFF) << 16 | (water & 0xFF00) | (water >> 16 & 0xFF);
			}
		}
		return out;
	}

	/**
	 * Tile t's worked-out samples (pixels()) into its block of its tier's textures, the borders, uploaded. Render thread; its
	 * textures made here if they are not there (ready()).
	 */
	static void put(DhGroundTile t, int[] px, boolean sharp, java.util.function.LongPredicate had) {
		lastFlushBytes = 0;
		// The queue prepares planes on separate frames. Direct test and repair callers
		// also require a complete pair on return.
		if (!ready(t.tier) && !prepareOne(t.tier)) prepareOne(t.tier);
		STATS[13]++;
		long fill = System.nanoTime();
		NativeImage img = TEXTURES[t.tier].getPixels(), wimg = WATER[t.tier].getPixels();
		if (img == null || wimg == null) return;
		int side = DhGroundColours.SIDE, x0, z0;
		if (slots()) {
			Integer s = SLOT.get(t.key());
			if (s == null) {
				Integer free = slotsOf(t.tier).poll();
				if (free == null) {
					// (all taken: should not be; counted, and the first block written over)
					slotsFull++;
					free = 0;
				}
				SLOT.put(t.key(), s = free);
			}
			x0 = s % PER * PITCH + B;
			z0 = s / PER * PITCH + B;
		} else {
			x0 = DhGroundColours.texel(t.tx, TEX);
			z0 = DhGroundColours.texel(t.tz, TEX);
			int block = t.tier << 20 | (x0 / side) << 10 | z0 / side;
			Long was = OWNER.put(block, t.key());
			if (was != null && was != t.key() && had.test(was)) overwrites++;
		}
		for (int si = 0; si < side; si++) for (int sj = 0; sj < side; sj++) {
			img.setPixelRGBA(x0 + si, z0 + sj, px[si * side + sj]);
			wimg.setPixelRGBA(x0 + si, z0 + sj, px[side * side + si * side + sj]);
		}
		// (candidate blocker A, AIRC 11-25: not uploaded here; the blocks and strips put this frame go up together in flush(),
		// one upload a row of blocks a texture, so a slow driver (llvmpipe) pays its per-upload cost once a row, not ten times a tile)
		if (slots()) {
			borders(t, img, x0, z0, 0);
			borders(t, wimg, x0, z0, 1);
			dirty(t.tier, 0, x0 - B, z0 - B, PITCH, PITCH);
			dirty(t.tier, 1, x0 - B, z0 - B, PITCH, PITCH);
		} else {
			dirty(t.tier, 0, x0, z0, side, side);
			dirty(t.tier, 1, x0, z0, side, side);
		}
		BLUR[t.tier] = !sharp || (slots() && DhGroundConfig.meshVisualUpgrade());
		STATS[17] += System.nanoTime() - fill;
		// (meshBatchUpload off: at once, as before)
		if (!com.yourname.radaraddon.dhground.DhGroundConfig.meshBatchUpload()) lastFlushBytes = flush();
	}

	/** Render-thread counters for this upload pass, no per-frame objects.
	 * 0 queue ns (includes creation), 1 flush ns, 2 atlas creation ns, 3 image upload ns,
	 * 4 calls, 5 bytes, 6 slowest call ns, 7 tier, 8 plane (0 ground, 1 water), 9 width, 10 height,
	 * 11 largest call bytes, 12 tile allowance, 13 written tiles, 14/15 created tier/plane,
	 * 16 bind ns, 17 CPU fill and borders ns, 18 PBO copies. Non-batched puts include flush in queue time. */
	private static final long[] STATS = new long[19];
	private static long costPerTile;

	public static void uploadStats(long[] dst) {
		System.arraycopy(STATS, 0, dst, 0, Math.min(dst.length, STATS.length));
	}

	static void beginUploads(long budget) {
		// Normal and truth lanes share admission. Keep room for both; once started,
		// the tile, water and every affected seam must be visible together.
		long n = STATS[13];
		if (n > 0) {
			long sample = Math.min(1_500_000L, (STATS[1] + STATS[17]) / n);
			costPerTile = Math.max(sample, (7 * costPerTile + sample) / 8);
		}
		java.util.Arrays.fill(STATS, 0);
		STATS[7] = STATS[8] = STATS[14] = STATS[15] = -1;
		STATS[12] = Math.max(2, Math.min(8, budget / Math.max(50_000L, costPerTile)));
	}

	static boolean canPut() { return STATS[13] < STATS[12]; }
	static void queueTime(long ns) { STATS[0] += ns; }

	/** Split cold allocation across frames. Tile remains queued with no atlas slot
	 * or HAVE entry until both textures exist. */
	static boolean prepareOne(int tier) {
		int side = size();
		if ((TEXTURES[tier] != null && !valid(TEXTURES[tier], side))
				|| (WATER[tier] != null && !valid(WATER[tier], side))) {
			SHARP[tier] = null;
			if (TEXTURES[tier] != null) TEXTURES[tier].close();
			if (WATER[tier] != null) WATER[tier].close();
			TEXTURES[tier] = WATER[tier] = null;
			discard(tier * 2);
			discard(tier * 2 + 1);
		}
		if (TEXTURES[tier] != null && WATER[tier] != null) return true;
		boolean ground = TEXTURES[tier] == null;
		long start = System.nanoTime();
		int unpack = DhGroundColourStream.detachUnpack();
		try {
			(ground ? TEXTURES : WATER)[tier] = new DynamicTexture(side, side, false);
		} finally {
			DhGroundColourStream.restoreUnpack(unpack);
		}
		STATS[2] += System.nanoTime() - start;
		STATS[14] = tier;
		STATS[15] = ground ? 0 : 1;
		SHARP[tier] = null;
		return TEXTURES[tier] != null && WATER[tier] != null;
	}

	// 32 x 32 slots per plane. All dirty rectangles (including exchanged borders)
	// lie inside a single slot. Pack four local coordinates in one integer.
	private static final int[] CELLS = new int[2 * DhGroundTile.TIERS * PER * PER];
	private static final int[] ROWS = new int[2 * DhGroundTile.TIERS * PER];
	private static final int[] PLANES = new int[2 * DhGroundTile.TIERS];
	private static final boolean[] BLUR = new boolean[DhGroundTile.TIERS];
	static long flushes, flushUploads, flushBytes;
	static long lastFlushBytes;

	private static void dirty(int tier, int tex, int x, int z, int w, int h) {
		int pitch = slots() ? PITCH : DhGroundColours.SIDE;
		int k = tier * 2 + tex, col = x / pitch, row = z / pitch;
		int line = k * PER + row, index = line * PER + col;
		int a = x % pitch, b = z % pitch, c = a + w, d = b + h;
		if ((ROWS[line] & (1 << col)) != 0) {
			int old = CELLS[index];
			a = Math.min(a, old & 255); b = Math.min(b, old >>> 8 & 255);
			c = Math.max(c, old >>> 16 & 255); d = Math.max(d, old >>> 24);
		}
		CELLS[index] = a | b << 8 | c << 16 | d << 24;
		ROWS[line] |= 1 << col;
		PLANES[k] |= 1 << row;
	}

	static boolean dirty() {
		for (int mask : PLANES) if (mask != 0) return true;
		return false;
	}

	private static void discard(int k) {
		for (int lines = PLANES[k]; lines != 0; lines &= lines - 1)
			ROWS[k * PER + Integer.numberOfTrailingZeros(lines)] = 0;
		PLANES[k] = 0;
	}

	/** NativeImage is the persistent staging image. Cap each call at three
	 * full blocks (15552 bytes); narrow border strips can share a longer run.
	 * Defer whole tiles before writing to keep ground, water and seams atomic. */
	static long flush() {
		if (!dirty()) return 0;
		long started = System.nanoTime();
		try {
			DhGroundColourStream.begin();
			return flushPlanes();
		} finally {
			DhGroundColourStream.finish();
			STATS[1] += System.nanoTime() - started;
		}
	}

	private static long flushPlanes() {
		long bytes = 0;
		int pitch = slots() ? PITCH : DhGroundColours.SIDE;
		for (int k = 0; k < PLANES.length; k++) {
			if (PLANES[k] == 0) continue;
			int tier = k / 2, tex = k & 1;
			DynamicTexture dt = tex == 0 ? TEXTURES[tier] : WATER[tier];
			NativeImage img = dt == null ? null : dt.getPixels();
			if (img == null) continue;
			SHARP[tier] = null;
			long bind = System.nanoTime();
			dt.bind();
			// NativeImage sets the min/mag filters per upload. Offset-based transfers
			// bypass it, so apply the identical filter once per dirty plane.
			if (DhGroundColourStream.active()) dt.setFilter(BLUR[tier], false);
			STATS[16] += System.nanoTime() - bind;
			for (int lines = PLANES[k]; lines != 0; lines &= lines - 1) {
				int row = Integer.numberOfTrailingZeros(lines);
				int line = k * PER + row, origin = row * pitch;
				for (int bits = ROWS[line]; bits != 0; ) {
					int col = Integer.numberOfTrailingZeros(bits);
					int r = CELLS[line * PER + col];
					int x = col * pitch + (r & 255), y = origin + (r >>> 8 & 255);
					int x1 = col * pitch + (r >>> 16 & 255), y1 = origin + (r >>> 24);
					bits &= bits - 1;
					while (bits != 0) {
						int next = Integer.numberOfTrailingZeros(bits);
						int q = CELLS[line * PER + next];
						if (next * pitch + (q & 255) - x1 > 2 * pitch) break;
						int right = next * pitch + (q >>> 16 & 255);
						int top = Math.min(y, origin + (q >>> 8 & 255));
						int bottom = Math.max(y1, origin + (q >>> 24));
						if ((right - x) * (bottom - top) > 3 * PITCH * PITCH) break;
						x1 = right;
						y = top;
						y1 = bottom;
						bits &= bits - 1;
					}
					int w = x1 - x, h = y1 - y;
					long before = System.nanoTime();
					if (!DhGroundColourStream.put(img, x, y, w, h))
						img.upload(0, x, y, x, y, w, h, BLUR[tier], false, false, false);
					else STATS[18]++;
					long elapsed = System.nanoTime() - before;
					int count = 4 * w * h;
					bytes += count;
					flushUploads++;
					STATS[3] += elapsed;
					STATS[4]++;
					STATS[5] += count;
					STATS[11] = Math.max(STATS[11], count);
					if (elapsed > STATS[6]) {
						STATS[6] = elapsed; STATS[7] = tier; STATS[8] = tex;
						STATS[9] = w; STATS[10] = h;
					}
				}
			}
			// Keep the plane dirty on an exception for an idempotent retry.
			discard(k);
		}
		if (bytes > 0) flushes++;
		flushBytes += bytes;
		return bytes;
	}

	/**
	 * Tile t's border (its block at x0, z0) from its four neighbours' edges where they have blocks, and their borders toward it
	 * from its edges (those strips uploaded); its own edge repeated where there is none; diagonal neighbours exchange their 2 x 2 corners too.
	 */
	private static void borders(DhGroundTile t, NativeImage img, int x0, int z0, int tex) {
		int side = DhGroundColours.SIDE;
		for (int d = 0; d < 4; d++) {
			int dx = d == 0 ? 1 : d == 1 ? -1 : 0, dz = d == 2 ? 1 : d == 3 ? -1 : 0;
			Integer ns = SLOT.get(DhGroundTile.key(t.tier, t.tx + dx, t.tz + dz));
			int nx0 = ns == null ? 0 : ns % PER * PITCH + B, nz0 = ns == null ? 0 : ns / PER * PITCH + B;
			boolean changed = false;
			for (int j = 0; j < side; j++) {
				for (int k = 0; k < B; k++) {
					// (along the edge j; across it k: our border texel, the neighbour's sample for it, theirs, ours for it)
					if (dx != 0) {
						int obx = dx > 0 ? x0 + side + k : x0 - B + k, osx = dx > 0 ? side - B + k : k;
						int nsx = dx > 0 ? k : side - B + k, nbx = dx > 0 ? nx0 - B + k : nx0 + side + k;
						int own = img.getPixelRGBA(x0 + osx, z0 + j);
						img.setPixelRGBA(obx, z0 + j, ns == null ? img.getPixelRGBA(dx > 0 ? x0 + side - 1 : x0, z0 + j) : img.getPixelRGBA(nx0 + nsx, nz0 + j));
						if (ns != null && img.getPixelRGBA(nbx, nz0 + j) != own) {
							img.setPixelRGBA(nbx, nz0 + j, own);
							changed = true;
						}
					} else {
						int obz = dz > 0 ? z0 + side + k : z0 - B + k, osz = dz > 0 ? side - B + k : k;
						int nsz = dz > 0 ? k : side - B + k, nbz = dz > 0 ? nz0 - B + k : nz0 + side + k;
						int own = img.getPixelRGBA(x0 + j, z0 + osz);
						img.setPixelRGBA(x0 + j, obz, ns == null ? img.getPixelRGBA(x0 + j, dz > 0 ? z0 + side - 1 : z0) : img.getPixelRGBA(nx0 + j, nz0 + nsz));
						if (ns != null && img.getPixelRGBA(nx0 + j, nbz) != own) {
							img.setPixelRGBA(nx0 + j, nbz, own);
							changed = true;
						}
					}
				}
			}
			// Unchanged apron pixels are already in the texture (or its pending dirty set).
			if (changed) {
				if (dx != 0) dirty(t.tier, tex, dx > 0 ? nx0 - B : nx0 + side, nz0, B, side);
				else dirty(t.tier, tex, nx0, dz > 0 ? nz0 - B : nz0 + side, side, B);
			}
		}
		// At a four-tile junction a bilinear tap needs the diagonal tile, too. The
		// neighbour may occupy any slot. Exchange *interior* texels in both directions
		// so the last tile arriving fixes all four corners regardless of arrival order.
		boolean stitch = DhGroundConfig.meshVisualUpgrade();
		for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2) {
			Integer ns = stitch ? SLOT.get(DhGroundTile.key(t.tier, t.tx + dx, t.tz + dz)) : null;
			int x = x0 + (dx < 0 ? -B : side), z = z0 + (dz < 0 ? -B : side);
			if (ns == null) {
				int own = img.getPixelRGBA(x0 + (dx < 0 ? 0 : side - 1), z0 + (dz < 0 ? 0 : side - 1));
				for (int a = 0; a < B; a++) for (int b = 0; b < B; b++) img.setPixelRGBA(x + a, z + b, own);
				continue;
			}
			int nx = ns % PER * PITCH + B + (dx < 0 ? side : -B);
			int nz = ns / PER * PITCH + B + (dz < 0 ? side : -B);
			boolean changed = false;
			for (int a = 0; a < B; a++) for (int b = 0; b < B; b++) {
				img.setPixelRGBA(x + a, z + b, img.getPixelRGBA(nx + dx * B + a, nz + dz * B + b));
				int own = img.getPixelRGBA(x - dx * B + a, z - dz * B + b);
				if (img.getPixelRGBA(nx + a, nz + b) != own) {
					img.setPixelRGBA(nx + a, nz + b, own);
					changed = true;
				}
			}
			if (changed) dirty(t.tier, tex, nx, nz, B, B);
		}
	}

	/**
	 * The bench's check (11-24): tile `key`'s sample (si along x, sj along z) as it is in its tier's texture now, ground (water
	 * false) or the water's face, as 0xRRGGBB (no light, no air); -1 if the tile has no block there. Render thread.
	 */
	public static int texel(long key, int si, int sj, boolean water) {
		int tier = DhGroundTile.keyTier(key);
		DynamicTexture tex = water ? WATER[tier] : TEXTURES[tier];
		NativeImage img = tex == null ? null : tex.getPixels();
		if (img == null) return -1;
		int x, z;
		if (slots()) {
			Integer s = SLOT.get(key);
			if (s == null) return -1;
			x = s % PER * PITCH + B + si;
			z = s / PER * PITCH + B + sj;
		} else {
			x = DhGroundColours.texel(DhGroundTile.keyX(key), TEX) + si;
			z = DhGroundColours.texel(DhGroundTile.keyZ(key), TEX) + sj;
		}
		int abgr = img.getPixelRGBA(x, z);
		return (abgr & 0xFF) << 16 | (abgr & 0xFF00) | (abgr >> 16 & 0xFF);
	}

	/**
	 * FM2-1b (11-25): tile t's texels as they are in its tier's textures now, as pixels() makes them (SIDE x SIDE ground, then as
	 * many water; ABGR as NativeImage keeps them), for a corrected tile's blend (DhGroundMeshTruth); null if it has no block. Render thread.
	 */
	static int[] read(DhGroundTile t) {
		NativeImage img = TEXTURES[t.tier] == null ? null : TEXTURES[t.tier].getPixels(), wimg = WATER[t.tier] == null ? null : WATER[t.tier].getPixels();
		if (img == null || wimg == null) return null;
		int side = DhGroundColours.SIDE, x0, z0;
		if (slots()) {
			Integer s = SLOT.get(t.key());
			if (s == null) return null;
			x0 = s % PER * PITCH + B;
			z0 = s / PER * PITCH + B;
		} else {
			x0 = DhGroundColours.texel(t.tx, TEX);
			z0 = DhGroundColours.texel(t.tz, TEX);
			Long owner = OWNER.get(t.tier << 20 | (x0 / side) << 10 | z0 / side);
			if (owner == null || owner != t.key()) return null;
		}
		int[] out = new int[2 * side * side];
		for (int si = 0; si < side; si++) for (int sj = 0; sj < side; sj++) {
			out[si * side + sj] = img.getPixelRGBA(x0 + si, z0 + sj);
			out[side * side + si * side + sj] = wimg.getPixelRGBA(x0 + si, z0 + sj);
		}
		return out;
	}

	static void clear() {
		DhGroundColourStream.clear();
		overwrites = slotsFull = 0;
		lastFlushBytes = 0;
		for (int k = 0; k < PLANES.length; k++) discard(k);
		costPerTile = 0;
		java.util.Arrays.fill(STATS, 0);
		SLOT.clear();
		java.util.Arrays.fill(SHARP, null);
		java.util.Arrays.fill(FREE_SLOTS, null);
		OWNER.clear();
		for (int t = 0; t < TEXTURES.length; t++) {
			if (TEXTURES[t] != null) TEXTURES[t].close();
			TEXTURES[t] = null;
			if (WATER[t] != null) WATER[t].close();
			WATER[t] = null;
		}
	}

	/** The filter each tier's textures were last set to (null: not yet). */
	private static final Boolean[] SHARP = new Boolean[DhGroundTile.TIERS];

	/**
	 * `sharp`: NEAREST (hard sample edges) or LINEAR, set here as the camera's height has it now, not by whichever upload came
	 * last (PL-025 §8 ⑤: low down the three nearest tiers sharp, the stand-ins among them too: their blur was mostly LINEAR).
	 */
	static void bind(int t, boolean sharp) {
		if (slots() && DhGroundConfig.meshVisualUpgrade()) sharp = false;
		if (TEXTURES[t] != null && !Boolean.valueOf(sharp).equals(SHARP[t])) {
			TEXTURES[t].setFilter(!sharp, false);
			if (WATER[t] != null) WATER[t].setFilter(!sharp, false);
			SHARP[t] = sharp;
		}
		RenderSystem.setShaderTexture(0, textureId(t));
		RenderSystem.setShaderTexture(1, WATER[t] == null ? 0 : WATER[t].getId());
	}
}

