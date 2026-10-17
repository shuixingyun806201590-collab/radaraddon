package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 水平剪刀 A / 观察 / 反向 状态。不存档。顶层类，勿写内部类型。
 */
public final class AcmScissorsState {

	public static final int NONE = 0;
	public static final int A = 1;
	public static final int OBSERVE = 2;
	public static final int B = 3;

	public int phase;
	public long enterTick;
	public AcmVec enterFwd;
	public AcmVec enterPos;
	public double enterY;
	public double enterHeading;
	public int side = 1;
	public double lastTurnOrigin;
	public double headingTarget;
	public long lastTurnTick;
	public int reversals;
	public int observeTicks;
	public int trailHold;
	public int overshootHold;
	public int latSign;
	public int exitReason;
	public long coolUntil;
	public long targetId;

	public boolean active() {
		return phase != NONE;
	}

	public void begin(long tick, AcmVec own, AcmVec fwd, int side, long tgt) {
		phase = A;
		enterTick = tick;
		enterFwd = fwd.horizontal().norm(AcmVec.NORTH);
		enterPos = own;
		enterY = own.y;
		enterHeading = AcmTactics.headingDeg(enterFwd);
		this.side = side < 0 ? -1 : 1;
		lastTurnOrigin = enterHeading;
		headingTarget = enterHeading + this.side * 50.0;
		lastTurnTick = tick;
		reversals = 0;
		observeTicks = 0;
		trailHold = 0;
		overshootHold = 0;
		latSign = 0;
		exitReason = AcmTacticExit.NONE;
		targetId = tgt;
	}

	public void clear(long tick, int reason, long coolTicks) {
		phase = NONE;
		exitReason = reason;
		coolUntil = tick + coolTicks;
		observeTicks = 0;
		trailHold = 0;
		overshootHold = 0;
	}

	public boolean cooling(long tick) {
		return tick < coolUntil;
	}
}
