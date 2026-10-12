package com.yourname.radaraddon.bread.cannon;

/**
 * 喷火器过热：最长连续喷射 20 秒，打满后 15 秒冷却。无限弹药。
 * 顶层类，禁止塞进 EventBus / Screen。
 */
public final class FlameHeat {

	public static final int MAX_FIRE_TICKS = 20 * 20;
	public static final int COOL_TICKS = 15 * 20;
	public static final byte EVT_ON = 71;
	public static final byte EVT_OFF = 72;

	private FlameHeat() {}

	public static boolean overheat(int cool) {
		return cool > 0;
	}

	/**
	 * {@code hc[0]} = heat，{@code hc[1]} = cool。
	 *
	 * @return 本 tick 是否允许开火
	 */
	public static boolean tick(int[] hc, boolean wantFire) {
		if (hc == null || hc.length < 2) {
			return false;
		}
		int heat = Math.max(0, hc[0]);
		int cool = Math.max(0, hc[1]);
		boolean can = false;
		if (cool > 0) {
			cool--;
			if (cool == 0) {
				heat = 0;
			}
		} else if (!wantFire) {
			if (heat > 0) {
				heat--;
			}
		} else if (heat >= MAX_FIRE_TICKS) {
			cool = COOL_TICKS;
		} else {
			heat++;
			can = true;
		}
		hc[0] = heat;
		hc[1] = cool;
		return can;
	}
}
