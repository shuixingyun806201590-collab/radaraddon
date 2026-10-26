package com.yourname.radaraddon.vehicle.wheel;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 全船红石汇总（一船一个，主线程用）。顶层类，纯 Java。
 * <p>
 * 每只轮子/起落架每 tick 报告自己几个面上的红石强度；全船取最大值：
 * 任意一只收到"收起"信号 → 全部起落架收起；刹车/左转/右转同理。这样一架飞机只需要接一处红石。
 * 超过 {@link #STALE_TICKS} 没报告的轮子不再计入（被拆、卸载）。
 */
public final class WheelControlBus {
	public static final int STALE_TICKS = 2;

	private final Map<Long, long[]> posts = new HashMap<>();

	/**
	 * @param retract 收起信号强度 0..15（&gt;0 = 收起）
	 * @param brake   刹车强度 0..15
	 * @param left    左转强度 0..15
	 * @param right   右转强度 0..15
	 */
	public synchronized void post(long key, long gameTime, int retract, int brake, int left, int right) {
		posts.put(key, new long[]{gameTime, clamp15(retract), clamp15(brake), clamp15(left), clamp15(right)});
	}

	public synchronized void remove(long key) { posts.remove(key); }

	public synchronized WheelControls resolve(long gameTime) {
		int retract = 0, brake = 0, left = 0, right = 0;
		for (Iterator<long[]> it = posts.values().iterator(); it.hasNext(); ) {
			long[] p = it.next();
			if (gameTime - p[0] > STALE_TICKS || p[0] - gameTime > STALE_TICKS) {
				it.remove();
				continue;
			}
			retract = Math.max(retract, (int) p[1]);
			brake = Math.max(brake, (int) p[2]);
			left = Math.max(left, (int) p[3]);
			right = Math.max(right, (int) p[4]);
		}
		return new WheelControls(retract > 0, brake / 15.0, (right - left) / 15.0);
	}

	private static long clamp15(int v) { return Math.max(0, Math.min(15, v)); }
}
