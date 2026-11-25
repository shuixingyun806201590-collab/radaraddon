package com.yourname.radaraddon.dhground.client;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;

/**
 * PL-024 B: what the rough ground of a biome looks like from far off: one colour, which of Distant Horizons' materials
 * (it shades them differently), how much higher than the bare ground it stands (woods), and the colour of its water.
 * By the biome's properties and tags (11-24; before by its name, which took a cherry grove for snow); otherwise grass.
 */
public final class DhGroundLook {
	public static final DhGroundLook UNKNOWN = new DhGroundLook(0x79C05A, "GRASS", 0, 0x274A8D);
	public final int rgb, lift, water;
	/** The biome's own water colour, the tint vanilla puts over the water texture (FAR-MESH water 11-24: DhGroundPalette.vanillaWater). */
	public final int waterTint;
	/** From what height the biome has snow, vanilla's way (11-24): its base temperature falls 0.05 a 40 blocks over 80, snow under 0.15. */
	public final double snowFrom;
	public final String material;

	private DhGroundLook(int rgb, String material, int lift, int water) {
		this(rgb, material, lift, water, Double.POSITIVE_INFINITY, 0x3F76E4);
	}

	private DhGroundLook(int rgb, String material, int lift, int water, double snowFrom, int waterTint) {
		this.waterTint = waterTint;
		this.snowFrom = snowFrom;
		this.rgb = rgb;
		this.material = material;
		this.lift = lift;
		this.water = water;
	}

	public static DhGroundLook of(Registry<Biome> biomes, int id) {
		Biome biome = id < 0 ? null : biomes.byId(id);
		if (biome == null) return UNKNOWN;
		ResourceLocation key = biomes.getKey(biome);
		net.minecraft.core.Holder<Biome> h = biomes.getHolder(id).orElse(null);
		// (the tint over the water texture, which is a good deal darker than white)
		int water = scale(biome.getWaterColor(), 62);
		DhGroundLook look = by(biome, h, water);
		// (once a biome: what it was taken for, for the bench's check of the drawn ground against the real; user / Fable 11-24)
		if (LOGGED.add(id)) LOGGER.info("FAR-MESH look {} -> {} (base temperature {})", key, look.material, biome.getBaseTemperature());
		return look;
	}

	private static final java.util.Set<Integer> LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

	/**
	 * By the biome's properties and tags, not its name (user 11-24: a cherry grove, green woods with pink flowers, drawn as snow
	 * for "grove" in its name; modded biomes follow no naming either): snow where it is cold enough to snow (vanilla's 0.15 base
	 * temperature) and not sea; sand on beaches and deserts; terracotta in badlands; stone on mountain peaks; leaves in woods;
	 * grass otherwise.
	 */
	private static DhGroundLook by(Biome biome, net.minecraft.core.Holder<Biome> h, int water) {
		DhGroundLook l = by0(biome, h, water);
		float t = biome.getBaseTemperature();
		double from = t < 0.15f ? Double.NEGATIVE_INFINITY : 80 + (t - 0.15) * 800;
		return new DhGroundLook(l.rgb, l.material, l.lift, l.water, from, biome.getWaterColor() & 0xFFFFFF);
	}

	private static DhGroundLook by0(Biome biome, net.minecraft.core.Holder<Biome> h, int water) {
		boolean sea = h != null && (h.is(net.minecraft.tags.BiomeTags.IS_OCEAN) || h.is(net.minecraft.tags.BiomeTags.IS_RIVER));
		// (Fable 11-24: snowy woods are spruce on snow, not a white sheet: lift as woods, the mesh draws dark crowns on the snow)
		boolean woods = h != null && (h.is(net.minecraft.tags.BiomeTags.IS_FOREST) || h.is(net.minecraft.tags.BiomeTags.IS_TAIGA) || h.is(net.minecraft.tags.BiomeTags.IS_JUNGLE));
		if (biome.getBaseTemperature() < 0.15f && !sea) return new DhGroundLook(0xF0F5F5, "SNOW", woods ? 4 : 0, water);
		if (h == null) return new DhGroundLook(scale(biome.getGrassColor(0, 0), 100), "GRASS", 0, water);
		if (h.is(net.minecraft.tags.BiomeTags.IS_BEACH) || h.is(net.minecraftforge.common.Tags.Biomes.IS_DESERT)) return new DhGroundLook(0xDBD3A0, "SAND", 0, water);
		if (h.is(net.minecraft.tags.BiomeTags.IS_BADLANDS)) return new DhGroundLook(0xBE6621, "TERRACOTTA", 0, water);
		if (h.is(net.minecraftforge.common.Tags.Biomes.IS_PEAK)) return new DhGroundLook(0x828282, "STONE", 0, water);
		if (h.is(net.minecraft.tags.BiomeTags.IS_FOREST) || h.is(net.minecraft.tags.BiomeTags.IS_TAIGA) || h.is(net.minecraft.tags.BiomeTags.IS_JUNGLE)) return new DhGroundLook(scale(biome.getFoliageColor(), 75), "LEAVES", 4, water);
		return new DhGroundLook(scale(biome.getGrassColor(0, 0), 100), "GRASS", 0, water);
	}

	/**
	 * DH-B2-P2 (PL-025 7c a): the near tiers' cells look like where they are, not only like their biome: water darker the deeper
	 * it is; bare stone on a steep slope (a rise of more than a cell's width to a neighbour); snow high up; sand on the shore; and
	 * woods stand 3 to 7 blocks over the ground by the cell, in a darker green (tree tops). {rgb, lift, material index: 0 the
	 * biome's own, 1 stone, 2 snow, 3 sand}.
	 */
	public static int[] near(DhGroundLook look, int height, int sea, int steepest, int cell, boolean shore, int x, int z) {
		// (in four bands, not by the block: a shade a cell made the merged water into stripes; container screenshots 11-23)
		if (height < sea) return new int[] {water(look, sea - height), 0, 0};
		// (11-24 truth check: where it snows, rock only past a slope of 2; snow between)
		boolean snows = height >= look.snowFrom;
		if (steepest > (snows ? 2 * cell : cell)) return new int[] {0x7A7A7A, 0, 1};
		if (snows) return new int[] {0xF0F5F5, 0, 2};
		if (shore && height <= sea + 2) return new int[] {0xDBD3A0, 0, 3};
		// (tree tops the same over two cells by two, so that woods still merge: AIRC 11-23)
		if (look.lift > 0) {
			long bx = Math.floorDiv(x, 2 * cell), bz = Math.floorDiv(z, 2 * cell);
			return new int[] {scale(look.rgb, 85), 3 + (int) (((bx * 0x9E3779B97F4A7C15L ^ bz * 0xC2B2AE3D27D4EB4FL) >>> 33) % 5), 0};
		}
		return new int[] {look.rgb, 0, 0};
	}

	/** Depth band of water (0 to 3, every 8 blocks). */
	public static int band(int depth) {
		return Math.max(0, Math.min(3, depth / 8));
	}

	/** Water's colour by its depth band (all tiers). */
	public static int water(DhGroundLook look, int depth) {
		return scale(look.water, 100 - 12 * band(depth));
	}

	public static final String[] NEAR_MATERIALS = {null, "STONE", "SNOW", "SAND"};

	public static int scale(int rgb, int percent) {
		int r = Math.min(255, (rgb >> 16 & 255) * percent / 100), g = Math.min(255, (rgb >> 8 & 255) * percent / 100), b = Math.min(255, (rgb & 255) * percent / 100);
		return r << 16 | g << 8 | b;
	}

	/** A little lighter or darker from one cell to the next: a hillside of one flat colour reads as nothing. */
	public static int varied(int rgb, int x, int z) {
		int k = (int) (((x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL) >>> 40) & 15) - 8;
		int r = Math.max(0, Math.min(255, (rgb >> 16 & 255) + k)), g = Math.max(0, Math.min(255, (rgb >> 8 & 255) + k)), b = Math.max(0, Math.min(255, (rgb & 255) + k));
		return r << 16 | g << 8 | b;
	}
}
