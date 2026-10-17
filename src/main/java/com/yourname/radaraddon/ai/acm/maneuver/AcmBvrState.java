package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 超视距战术相位状态（接敌 / 拖 / 重新接敌）。顶层类，勿写内部类型。
 */
public final class AcmBvrState {

	public int phase = AcmBvrTactics.COMMIT;
	public long since;
	public long lastDragEnd = Long.MIN_VALUE / 4;
	public int drags;
	public double dragStartRange;

	public long age(long tick) {
		return tick - since;
	}
}
