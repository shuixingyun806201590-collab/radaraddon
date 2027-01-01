package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.GiantLayout;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import javax.annotation.Nullable;
import net.minecraft.world.phys.AABB;

/** GT-1 一条巨型履带的环带缓存（客户端，按部件摆法 + 各负重轮抬高量化到 0.05 px 判断要不要重算）。 */
final class GiantLoopCache {
	@Nullable
	private GiantLayout layout;
	private GiantLayout boundsLayout;
	private AABB bounds;
	int heightPx, lengthPx;
	private long[] key = new long[0];
	double[] lift = new double[0];
	boolean[] skip = new boolean[0];

	// Layouts are replaced wholesale. Keep the bounds key separate from the belt key:
	// a culled or thrown track hasn't necessarily rebuilt the loop for this layout yet.
	AABB bounds(GiantLayout l) {
		if (l != boundsLayout) {
			heightPx = lengthPx = 0;
			for (int i = 0; i < l.size(); i++) {
				heightPx = Math.max(heightPx, (l.y[i] + l.kinds[i].up) * 16);
				lengthPx = Math.max(lengthPx, (l.along[i] + l.kinds[i].along) * 16);
			}
			// Same three-block clearance as the local clip test, including detached pieces.
			bounds = l.bounds().inflate(2);
			boundsLayout = l;
		}
		return bounds;
	}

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
