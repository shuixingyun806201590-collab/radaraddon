package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 滞后追踪序列状态。不存档。顶层类，勿写内部类型。
 */
public final class AcmLagState {

	public boolean active;
	public long enterTick;
	public AcmVec rawAim;
	public AcmVec smoothAim;
	public long aimTick = Long.MIN_VALUE;
	public int recoverHold;
	public int farHold;
	public int exitReason;
	public long coolUntil;
	public long targetId;

	public void begin(long tick, long tgt) {
		active = true;
		enterTick = tick;
		rawAim = null;
		smoothAim = null;
		aimTick = Long.MIN_VALUE;
		recoverHold = 0;
		farHold = 0;
		exitReason = AcmTacticExit.NONE;
		targetId = tgt;
	}

	public void clear(long tick, int reason, long coolTicks) {
		active = false;
		exitReason = reason;
		coolUntil = tick + coolTicks;
		rawAim = null;
		smoothAim = null;
		recoverHold = 0;
		farHold = 0;
	}

	public boolean cooling(long tick) {
		return tick < coolUntil;
	}
}
