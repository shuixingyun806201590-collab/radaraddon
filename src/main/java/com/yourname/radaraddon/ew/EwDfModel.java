package com.yourname.radaraddon.ew;

import net.minecraft.world.phys.Vec3;

/**
 * 吊舱测向驻留。数值与 {@code EwPodIndex} 原来的状态机相同：
 * 换源驻留减半，丢失每拍 −2，fuzz 8/22 × (1.15 − 比例)，竖直 4·(1 − 比例)，
 * 抖动取 shipId×17 异或 time/8。
 */
public final class EwDfModel {
	private EwDfModel() {
	}

	public static EwDfStep step(long ownShipId, long gameTime,
			int dfTicks, int dfNeed, long dfShip, int dfKind,
			boolean hasDesignate, boolean designateFar,
			boolean hit, long hitShipId, boolean hitFcr, Vec3 hitWorld) {
		if (!hit) {
			if (hasDesignate && designateFar) {
				return new EwDfStep(Math.max(dfTicks, dfNeed), dfNeed, dfShip, dfKind, null, true, dfShip);
			}
			return new EwDfStep(Math.max(0, dfTicks - 2), dfNeed, dfShip, dfKind, null, false, 0L);
		}
		int need = hitFcr ? EwRwrSampler.DF_FCR_TICKS : EwRwrSampler.DF_SEARCH_TICKS;
		int kind = hitFcr ? 2 : 1;
		if (dfShip != hitShipId || dfKind != kind) {
			dfTicks = Math.max(0, dfTicks / 2);
			dfShip = hitShipId;
			dfKind = kind;
		}
		dfNeed = need;
		dfTicks = Math.min(need, dfTicks + 1);
		double fuzz = hitFcr ? 8.0 : 22.0;
		long hash = ownShipId * 17L ^ gameTime / 8L;
		double u = ((hash & 255) / 255.0) * 2.0 - 1.0;
		double v = (((hash >> 8) & 255) / 255.0) * 2.0 - 1.0;
		double shrink = dfTicks / (double) Math.max(1, need);
		Vec3 guess = hitWorld.add(
				u * fuzz * (1.15 - shrink),
				v * 4.0 * (1.0 - shrink),
				v * fuzz * (1.15 - shrink));
		boolean done = dfTicks >= need;
		return new EwDfStep(dfTicks, dfNeed, dfShip, dfKind, guess, done, done ? hitShipId : 0L);
	}
}
