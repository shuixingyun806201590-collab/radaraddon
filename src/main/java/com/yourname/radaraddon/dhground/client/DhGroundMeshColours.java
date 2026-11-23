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
	static void put(DhGroundTile t, Registry<Biome> biomes, Map<Integer, DhGroundLook> looks, boolean sharp, java.util.function.LongPredicate had) {
		if (TEXTURES[t.tier] == null) TEXTURES[t.tier] = new DynamicTexture(TEX, TEX, false);
		NativeImage img = TEXTURES[t.tier].getPixels();
		if (img == null) return;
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
				switch (kind) {
					case DhGroundColours.SAND -> rgb = 0xDBD3A0;
					case DhGroundColours.SNOW -> rgb = 0xF0F5F5;
					case DhGroundColours.STONE -> rgb = 0x7A7A7A;
					case DhGroundColours.GROUND -> rgb = look.lift > 0 ? DhGroundLook.scale(look.rgb, 85) : look.rgb;
					default -> rgb = DhGroundLook.water(look, (kind - DhGroundColours.WATER) * 8 + 4);
				}
				if (kind < DhGroundColours.WATER) {
					// (flecks, a few per cent lighter or darker by the sample's place in the world)
					int wx = (int) Math.floor(wx0 + si * sample), wz = (int) Math.floor(wz0 + sj * sample);
					rgb = DhGroundLook.scale(rgb, (int) Math.round(100 + 6 * DhGroundMeshMath.hash(wx, wz)));
				}
				// (NativeImage is ABGR)
				// (alpha: land 255, water 0; the shader shows water colour only on the water's own flat face, 11-23)
				img.setPixelRGBA(x0 + si, z0 + sj, (kind >= DhGroundColours.WATER ? 0 : 0xFF000000) | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF));
			}
		}
		TEXTURES[t.tier].bind();
		img.upload(0, x0, z0, x0, z0, side, side, !sharp, false, false, false);
	}

	static void clear() {
		overwrites = slotsFull = 0;
		SLOT.clear();
		java.util.Arrays.fill(FREE_SLOTS, null);
		OWNER.clear();
		for (int t = 0; t < TEXTURES.length; t++) {
			if (TEXTURES[t] != null) TEXTURES[t].close();
			TEXTURES[t] = null;
		}
	}

	static void bind(int t) {
		RenderSystem.setShaderTexture(0, textureId(t));
	}
}
