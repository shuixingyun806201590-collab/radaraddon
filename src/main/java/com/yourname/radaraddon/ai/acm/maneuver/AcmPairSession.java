package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 一次双机协同：同一战术编号、冻结左右轴、确认与主攻许可。不存档。顶层类，勿写内部类型。
 */
public final class AcmPairSession {

	public static final int KIND_NONE = 0;
	public static final int KIND_BRACKET = 1;
	public static final int KIND_SANDWICH = 2;

	public static final int PHASE_NONE = 0;
	public static final int PHASE_CONFIRM = 1;
	public static final int PHASE_SPREAD = 2;
	public static final int PHASE_APPROACH = 3;
	public static final int PHASE_FIGHT = 4;

	public long id;
	public int kind;
	public int phase;
	public long aId;
	public long bId;
	public long leftId;
	public long rightId;
	public long defendId;
	public long supportId;
	public long attackerId;
	public long targetId;
	public AcmVec axis = AcmVec.NORTH;
	public double enterAlt;
	public double enterHeading;
	public double lastRange;
	public long createdTick;
	public long phaseTick;
	public long confirmUntil;
	public boolean aConfirm;
	public boolean bConfirm;
	public boolean aReady;
	public boolean bReady;
	public boolean handoffReq;
	public long handoffUntil;
	public long roleHoldUntil;
	public long lastSwapTick;
	public long lastFireTick = Long.MIN_VALUE;
	public long lastAimTick = Long.MIN_VALUE;
	public AcmVec aimA;
	public AcmVec aimB;
	public int exitReason;
	public long farTicks;
	public long clearTicks;
	public long chaseTicks;
	public int lastExit;

	public boolean flying() {
		return phase == PHASE_SPREAD || phase == PHASE_APPROACH || phase == PHASE_FIGHT;
	}

	public boolean live() {
		return phase != PHASE_NONE;
	}

	public boolean isMember(long id) {
		return id == aId || id == bId;
	}

	public boolean isLeft(long id) {
		return id == leftId;
	}

	public boolean isDefended(long id) {
		return id == defendId;
	}

	public boolean isSupport(long id) {
		return id == supportId;
	}

	public boolean isAttacker(long id) {
		return id == attackerId;
	}

	public long other(long id) {
		return id == aId ? bId : aId;
	}

	public void markConfirm(long id) {
		if (id == aId) {
			aConfirm = true;
		} else if (id == bId) {
			bConfirm = true;
		}
	}

	public boolean bothConfirmed() {
		return aConfirm && bConfirm;
	}

	public void markReady(long id) {
		if (id == aId) {
			aReady = true;
		} else if (id == bId) {
			bReady = true;
		}
	}

	public boolean bothReady() {
		return aReady && bReady;
	}

	public int sideOf(long id) {
		return id == leftId ? -1 : 1;
	}

	public void setPhase(int next, long tick) {
		phase = next;
		phaseTick = tick;
	}
}
