package com.yourname.radaraddon.client;

import software.bernie.geckolib.cache.object.GeoCube;

/**
 * TR-6 H 履带模型诱导轮 / 主动轮骨骼里的轮轴方块（{@code art/track/geometry.py} {@code dual_wheel} / {@code build} 的 {@code axle}：
 * 截面 2 × 2 px、不转）。端轮打掉以后车上只画它（断轴，{@link TrackRenderer}），掉在地上的轮子不画它（{@link ThrownWheelRenderer}）。
 * 契约由 {@code tools/ai/test_track_wheel_debris.py} 核对：两种履带的 idler / sprocket 骨骼各正好一块这样的方块。顶层类。
 */
public final class TrackAxleCubes {
	/** 轮轴截面边长 px（geometry.AXLE_R × 2）。 */
	public static final double AXLE_SIDE = 2.0;

	private TrackAxleCubes() {}

	public static boolean axle(GeoCube c) {
		return Math.abs(c.size().y - AXLE_SIDE) < 1e-4 && Math.abs(c.size().z - AXLE_SIDE) < 1e-4 && c.size().x > AXLE_SIDE
				&& Math.abs(c.rotation().x) < 1e-6 && Math.abs(c.rotation().y) < 1e-6 && Math.abs(c.rotation().z) < 1e-6;
	}
}
