package com.yourname.radaraddon.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * 低空突防用地表高度。只用已加载 chunk 的 heightmap，禁止 getBlockEntity / getBaseHeight。
 */
public final class OrdinanceTerrain {

	public static final double AGL = 15.0;
	private static final double[] LOOK = {8, 16, 24, 32, 48, 64, 80, 96, 128, 160};

	private OrdinanceTerrain() {}

	public static double followY(Level level, double x, double z, double fallback) {
		if (!(level instanceof ServerLevel sl)) {
			return fallback;
		}
		int ix = Mth.floor(x);
		int iz = Mth.floor(z);
		if (!sl.hasChunk(ix >> 4, iz >> 4)) {
			return fallback;
		}
		int h = sl.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
		int min = sl.getMinBuildHeight();
		if (h <= min + 1) {
			return fallback;
		}
		return h + AGL;
	}

	/**
	 * 沿航路前视：取窗口内最高障碍 + AGL。上升坡提前加高度，让悬崖/高坡能提前爬。
	 */
	public static double lookAheadY(Level level, double x, double z, double dx, double dz, double fallback) {
		double yHere = followY(level, x, z, fallback);
		double peak = yHere;
		double prev = yHere;
		for (double d : LOOK) {
			double y = followY(level, x + dx * d, z + dz * d, prev);
			if (y > prev + 3.0) {
				double extra = Math.min(56.0, (y - prev) * (0.45 + d / 140.0));
				y += extra;
			}
			peak = Math.max(peak, y);
			prev = y;
		}
		return peak;
	}

	public static boolean chunkReady(Level level, BlockPos pos) {
		return level instanceof ServerLevel sl && pos != null && sl.hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
	}
}
