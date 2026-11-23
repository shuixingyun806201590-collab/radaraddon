package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

/**
 * FAR-MESH colour textures (PL-025 §8): one a tier, TEX x TEX colour samples in blocks of 32 x 32, a tile's block written and
 * uploaded when it comes. The two nearest drawn tiers sampled NEAREST (hard edges, as the game's), the rest LINEAR. Render thread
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
	private static final DynamicTexture[] TEXTURES = new DynamicTexture[DhGroundTile.TIERS];
	/** The water's colour, a tier, the same blocks (Fable 11-23: the ground's texture is ground colour everywhere; the water's face takes its colour from here). */
	private static final DynamicTexture[] WATER = new DynamicTexture[DhGroundTile.TIERS];
	/** The sea bed's colour by depth band: sand, sandy gravel, gravel, mud. */
	private static final int[] BED = {0xD2C590, 0xAE9F78, 0x8A8478, 0x6E6658};
	/** Tile key -> its block (slots on); free blocks a tier. */
	private static final java.util.concurrent.ConcurrentHashMap<Long, Integer> SLOT = new java.util.concurrent.ConcurrentHashMap<>();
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
			Integer s = SLOT.get(t.key());
			int b = s == null ? 0 : s;
			return (float) (((alongX ? b % PER : b / PER) * DhGroundColours.SIDE + samples) / TEX);
		}
		return DhGroundColours.uv(alongX ? t.tx : t.tz, samples, TEX);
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
		if (TEXTURES[t.tier] == null) TEXTURES[t.tier] = new DynamicTexture(TEX, TEX, false);
		if (WATER[t.tier] == null) WATER[t.tier] = new DynamicTexture(TEX, TEX, false);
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
			x0 = s % PER * side;
			z0 = s / PER * side;
		} else {
			x0 = DhGroundColours.texel(t.tx, TEX);
			z0 = DhGroundColours.texel(t.tz, TEX);
			int block = t.tier << 20 | (x0 / side) << 10 | z0 / side;
			Long was = OWNER.put(block, t.key());
			if (was != null && was != t.key() && had.test(was)) overwrites++;
		}
		double sample = (double) t.cell() / DhGroundColours.SUB, wx0 = (double) t.tx * t.size(), wz0 = (double) t.tz * t.size();
		for (int si = 0; si < side; si++) {
			for (int sj = 0; sj < side; sj++) {
				int rgb;
				int id;
				int kind;
				if (t.colours != null) {
					byte code = t.colours[si * side + sj];
					int p = DhGroundColours.palette(code);
					id = p < t.palette.length ? t.palette[p] : -1;
					kind = DhGroundColours.kind(code);
				} else {
					// (a server without colours: the cell's biome, its ground)
					id = t.biome(si / DhGroundColours.SUB, sj / DhGroundColours.SUB);
					kind = DhGroundColours.GROUND;
				}
				DhGroundLook look = looks.computeIfAbsent(id, k -> DhGroundLook.of(biomes, k));
				// ground colour everywhere (under water the sea bed by depth), water colour everywhere (on land the shallows'): what
				// is ground and what is water is the shape's alone, the shader takes one or the other (Fable 11-23)
				int band = kind >= DhGroundColours.WATER ? kind - DhGroundColours.WATER : 0;
				switch (kind) {
					case DhGroundColours.SAND -> rgb = 0xDBD3A0;
					case DhGroundColours.SNOW -> rgb = 0xF0F5F5;
					case DhGroundColours.STONE -> rgb = 0x7A7A7A;
					case DhGroundColours.GROUND -> rgb = look.lift > 0 ? DhGroundLook.scale(look.rgb, 85) : look.rgb;
					default -> rgb = BED[band];
				}
				int water = DhGroundLook.water(look, band * 8 + 4);
				// (flecks, a few per cent lighter or darker by the sample's place in the world)
				int wx = (int) Math.floor(wx0 + si * sample), wz = (int) Math.floor(wz0 + sj * sample);
				rgb = DhGroundLook.scale(rgb, (int) Math.round(100 + 6 * DhGroundMeshMath.hash(wx, wz)));
				// (PL-025 §8 ⑧, the three finest tiers, land only: no new samples from the server, the colour varied by place.
				// A few steps of light and a touch of yellow or blue by a slow noise; woods get dark clumps of tree tops)
				if (t.tier <= 2 && kind < DhGroundColours.WATER) rgb = varied(rgb, kind, look, wx0 + (si + 0.5) * sample, wz0 + (sj + 0.5) * sample);
				// (NativeImage is ABGR. The ground's alpha: its baked hill shade, PL-025 §8 ⑦; the water's alpha: what the server
				// called it, land 255, water 0, for /radar_farmesh debug 3 only)
				int shade = (int) Math.round(255 * shade(t, (si + 0.5) / DhGroundColours.SUB, (sj + 0.5) / DhGroundColours.SUB));
				img.setPixelRGBA(x0 + si, z0 + sj, shade << 24 | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF));
				wimg.setPixelRGBA(x0 + si, z0 + sj, (kind >= DhGroundColours.WATER ? 0 : 0xFF000000) | (water & 0xFF) << 16 | (water & 0xFF00) | (water >> 16 & 0xFF));
			}
		}
		TEXTURES[t.tier].bind();
		img.upload(0, x0, z0, x0, z0, side, side, !sharp, false, false, false);
		WATER[t.tier].bind();
		wimg.upload(0, x0, z0, x0, z0, side, side, !sharp, false, false, false);
		// (the upload set the filter its way: bind sets it again as the camera's height has it)
		SHARP[t.tier] = null;
	}

	static void clear() {
		overwrites = slotsFull = 0;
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
		if (TEXTURES[t] != null && !Boolean.valueOf(sharp).equals(SHARP[t])) {
			TEXTURES[t].setFilter(!sharp, false);
			if (WATER[t] != null) WATER[t].setFilter(!sharp, false);
			SHARP[t] = sharp;
		}
		RenderSystem.setShaderTexture(0, textureId(t));
		RenderSystem.setShaderTexture(1, WATER[t] == null ? 0 : WATER[t].getId());
	}
}
