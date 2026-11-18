package com.yourname.radaraddon.dhground.client;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;

/**
 * PL-024 B: what the rough ground of a biome looks like from far off: one colour, which of Distant Horizons' materials
 * (it shades them differently), how much higher than the bare ground it stands (woods), and the colour of its water.
 * By the biome's name, as vanilla and most world generators name theirs; whatever is not recognised is grass.
 */
public final class DhGroundLook {
	public static final DhGroundLook UNKNOWN = new DhGroundLook(0x79C05A, "GRASS", 0, 0x274A8D);
	public final int rgb, lift, water;
	public final String material;

	private DhGroundLook(int rgb, String material, int lift, int water) {
		this.rgb = rgb;
		this.material = material;
		this.lift = lift;
		this.water = water;
	}

	public static DhGroundLook of(Registry<Biome> biomes, int id) {
		Biome biome = id < 0 ? null : biomes.byId(id);
		if (biome == null) return UNKNOWN;
		ResourceLocation key = biomes.getKey(biome);
		String name = key == null ? "" : key.getPath();
		// (the tint over the water texture, which is a good deal darker than white)
		int water = scale(biome.getWaterColor(), 62);
		if (name.contains("desert") || name.contains("beach")) return new DhGroundLook(0xDBD3A0, "SAND", 0, water);
		if (name.contains("badlands")) return new DhGroundLook(0xBE6621, "TERRACOTTA", 0, water);
		if (name.contains("snowy") || name.contains("frozen") || name.contains("ice") || name.contains("grove") || name.contains("slopes")) return new DhGroundLook(0xF0F5F5, "SNOW", 0, water);
		if (name.contains("peaks") || name.contains("stony") || name.contains("windswept")) return new DhGroundLook(0x828282, "STONE", 0, water);
		if (name.contains("forest") || name.contains("taiga") || name.contains("jungle") || name.contains("woods")) return new DhGroundLook(scale(biome.getFoliageColor(), 75), "LEAVES", 4, water);
		return new DhGroundLook(scale(biome.getGrassColor(0, 0), 100), "GRASS", 0, water);
	}

	private static int scale(int rgb, int percent) {
		int r = (rgb >> 16 & 255) * percent / 100, g = (rgb >> 8 & 255) * percent / 100, b = (rgb & 255) * percent / 100;
		return r << 16 | g << 8 | b;
	}

	/** A little lighter or darker from one cell to the next: a hillside of one flat colour reads as nothing. */
	public static int varied(int rgb, int x, int z) {
		int k = (int) (((x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL) >>> 40) & 15) - 8;
		int r = Math.max(0, Math.min(255, (rgb >> 16 & 255) + k)), g = Math.max(0, Math.min(255, (rgb >> 8 & 255) + k)), b = Math.max(0, Math.min(255, (rgb & 255) + k));
		return r << 16 | g << 8 | b;
	}
}
