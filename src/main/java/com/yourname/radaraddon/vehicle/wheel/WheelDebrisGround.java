package com.yourname.radaraddon.vehicle.wheel;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import net.minecraft.world.level.Level;

/**
 * TR-6 H 掉落端轮（{@link WheelDebris}）在游戏里的地面：{@link WheelLevelProbe}（主线程、只读已加载区块的方块碰撞高度，未加载 = NaN）
 * 加每列缓存——同一 tick 同一个竖直窗口里每列只扫一次（一 tick 十个小步、上百个采样点都落在几列里）。每 tick 开头 {@link #clear}。顶层类。
 */
public final class WheelDebrisGround implements WheelHeightProbe {
	private final WheelLevelProbe probe;
	private final Long2DoubleOpenHashMap cache = new Long2DoubleOpenHashMap();
	private double top = Double.NaN, bottom = Double.NaN;

	public WheelDebrisGround(Level level) {
		this.probe = new WheelLevelProbe(level);
	}

	/** 新的一 tick：方块可能变了，缓存清掉。 */
	public void clear() {
		cache.clear();
		top = bottom = Double.NaN;
	}

	@Override
	public double top(double x, double z, double yTop, double yBottom) {
		if (yTop != top || yBottom != bottom) {
			cache.clear();
			top = yTop;
			bottom = yBottom;
		}
		long key = ((long) Math.floor(x) << 32) ^ ((long) Math.floor(z) & 0xffffffffL);
		if (cache.containsKey(key)) return cache.get(key);
		double v = probe.top(x, z, yTop, yBottom);
		cache.put(key, v);
		return v;
	}
}
