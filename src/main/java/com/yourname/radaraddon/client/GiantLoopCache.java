package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.GiantLayout;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import javax.annotation.Nullable;

/** GT-1 一条巨型履带的环带缓存（客户端，按部件摆法 + 各负重轮抬高量化到 0.05 px 判断要不要重算）。 */
final class GiantLoopCache {
	@Nullable
	private GiantLayout layout;
	private long[] key = new long[0];
	double[] lift = new double[0];
	boolean[] skip = new boolean[0];

	void size(int n) {
		if (lift.length == n) return;
		lift = new double[n];
		skip = new boolean[n];
	}
	@Nullable
	private TrackLoop loop;

	@Nullable
	TrackLoop get(GiantLayout l, double[] lift) {
		return get(l, lift, null);
	}

	/** 同上；GT-1 R1 {@code skip} = 打坏拿掉的负重轮（环带不绕它；一起进缓存键）。 */
	@Nullable
	TrackLoop get(GiantLayout l, double[] lift, @Nullable boolean[] skip) {
		boolean same = loop != null && l == layout && key.length == lift.length;
		if (key.length != lift.length) key = new long[lift.length];
		for (int i = 0; i < lift.length; i++) {
			long value = skip != null && i < skip.length && skip[i] ? Long.MIN_VALUE : Math.round(lift[i] * 20.0);
			same &= value == key[i];
			key[i] = value;
		}
		if (same) return loop;
		double[][] c = l.circles(lift, skip);
		if (c[0].length < 2) return loop = null;
		layout = l;
		loop = TrackLoop.ofCircles(c[0], c[1], c[2]);
		return loop;
	}
}
