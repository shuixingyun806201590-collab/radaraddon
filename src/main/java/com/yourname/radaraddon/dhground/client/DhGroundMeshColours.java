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
 * FAR-MESH colour textures (PL-025 §8): one a tier, TEX x TEX colour samples laid over the world by its place modulo TEX (a
 * clipmap's toroidal texture: nothing moves as the camera does; a tile's 32 x 32 samples always fall in one aligned block, and
 * the rings never span more than TEX samples, so no two wanted tiles share one). A tile's block is written and uploaded when it
 * comes. The two nearest drawn tiers sampled NEAREST (hard edges, as the game's), the rest LINEAR. Render thread only.
 */
public final class DhGroundMeshColours {
	public static final int TEX = 512;
	private static final DynamicTexture[] TEXTURES = new DynamicTexture[DhGroundTile.TIERS];

	private DhGroundMeshColours() {
	}

	public static float uv(int t, int tileCoord, double samples) {
		return DhGroundColours.uv(tileCoord, samples, TEX);
	}

	public static int textureId(int t) {
		return TEXTURES[t] == null ? 0 : TEXTURES[t].getId();
	}

	/** Writes tile t's samples into its tier's texture and uploads that block. */
	static void put(DhGroundTile t, Registry<Biome> biomes, Map<Integer, DhGroundLook> looks, boolean sharp) {
		if (TEXTURES[t.tier] == null) TEXTURES[t.tier] = new DynamicTexture(TEX, TEX, false);
		NativeImage img = TEXTURES[t.tier].getPixels();
		if (img == null) return;
		int side = DhGroundColours.SIDE, x0 = DhGroundColours.texel(t.tx, TEX), z0 = DhGroundColours.texel(t.tz, TEX);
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
		for (int t = 0; t < TEXTURES.length; t++) {
			if (TEXTURES[t] != null) TEXTURES[t].close();
			TEXTURES[t] = null;
		}
	}

	static void bind(int t) {
		RenderSystem.setShaderTexture(0, textureId(t));
	}
}
