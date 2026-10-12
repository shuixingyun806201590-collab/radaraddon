package com.yourname.radaraddon.fire;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 弱火：火贴着的方块，CBC toughness/hardness 和原版防爆/硬度按倍率下调。
 * 对标 TAOV {@code ScaledBlockArmorPropertiesProvider}，但是逐块而不是整船。
 */
public final class WeakFireNerf {

	public static final float MUL_FRESH = 0.82f;
	public static final float MUL_MIN = 0.16f;

	private static final ConcurrentHashMap<Long, Float> BY_KEY = new ConcurrentHashMap<>();

	private WeakFireNerf() {}

	public static void publish(Level level, BlockPos pos, float heat01) {
		if (level == null || pos == null || level.isClientSide) {
			return;
		}
		float h = clamp01(heat01);
		BY_KEY.put(key(level, pos), lerp(MUL_FRESH, MUL_MIN, h));
	}

	public static void clear(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return;
		}
		BY_KEY.remove(key(level, pos));
	}

	public static float multiplier(BlockGetter world, BlockPos pos) {
		if (!(world instanceof Level level) || pos == null) {
			return 1.0f;
		}
		Float m = BY_KEY.get(key(level, pos));
		return m != null ? m : 1.0f;
	}

	public static double scaleArmor(Level level, BlockPos pos, double value) {
		if (value <= 0.0 || !Double.isFinite(value)) {
			return value;
		}
		float m = multiplier(level, pos);
		return m >= 0.999f ? value : value * m;
	}

	public static float scale(BlockGetter world, BlockPos pos, float value) {
		if (value <= 0.0f || !Float.isFinite(value)) {
			return value;
		}
		float m = multiplier(world, pos);
		return m >= 0.999f ? value : value * m;
	}

	private static long key(Level level, BlockPos pos) {
		ResourceKey<Level> dim = level.dimension();
		int dimHash = dim == null ? 0 : dim.location().hashCode();
		return ((long) dimHash << 32) ^ pos.asLong();
	}

	private static float clamp01(float v) {
		if (v < 0.0f) {
			return 0.0f;
		}
		return Math.min(1.0f, v);
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * clamp01(t);
	}
}
