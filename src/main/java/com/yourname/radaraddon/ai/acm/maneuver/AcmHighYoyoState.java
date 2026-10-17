package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 高悠悠 A/B 序列状态。不存档。顶层类，勿写内部类型。
 */
public final class AcmHighYoyoState {

	public static final int NONE = 0;
	public static final int A = 1;
	public static final int B = 2;

	public int phase;
	public long enterTick;
	public double enterY;
	public AcmVec aim;
	public long aimTick = Long.MIN_VALUE;
	public int recoverHold;
	public int exitReason;
	public long coolUntil;
	public long targetId;

	public boolean active() {
		return phase != NONE;
	}

	public void begin(long tick, double y, long tgt) {
		phase = A;
		enterTick = tick;
		enterY = y;
		aim = null;
		aimTick = Long.MIN_VALUE;
		recoverHold = 0;
		exitReason = AcmTacticExit.NONE;
		targetId = tgt;
	}

	public void clear(long tick, int reason, long coolTicks) {
		phase = NONE;
		exitReason = reason;
		coolUntil = tick + coolTicks;
		aim = null;
		recoverHold = 0;
	}

	public boolean cooling(long tick) {
		return tick < coolUntil;
	}
}
