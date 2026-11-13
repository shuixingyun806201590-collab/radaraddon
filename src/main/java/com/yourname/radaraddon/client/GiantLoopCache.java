package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.GiantLayout;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import java.util.Arrays;
import javax.annotation.Nullable;

/** GT-1 一条巨型履带的环带缓存（客户端，按部件摆法 + 各负重轮抬高量化到 0.05 px 判断要不要重算）。 */
final class GiantLoopCache {
	@Nullable
	private GiantLayout layout;
	private long[] key = new long[0];
	@Nullable
	private TrackLoop loop;

	@Nullable
	TrackLoop get(GiantLayout l, double[] lift) {
		long[] k = new long[lift.length];
		for (int i = 0; i < lift.length; i++) k[i] = Math.round(lift[i] * 20.0);
		if (loop != null && l == layout && Arrays.equals(k, key)) return loop;
		double[][] c = l.circles(lift);
		if (c[0].length < 2) return null;
		layout = l;
		key = k;
		loop = TrackLoop.ofCircles(c[0], c[1], c[2]);
		return loop;
	}
}
