package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 高悠悠 / 滞后 / 剪刀的退出原因。只记真实原因，不能把安全接管标成战术成功。
 * 顶层类，勿写内部类型。
 */
public final class AcmTacticExit {

	public static final int NONE = 0;
	public static final int RECOVER = 1;
	public static final int TIMEOUT = 2;
	public static final int SLOW = 3;
	public static final int TERRAIN = 4;
	public static final int COLLIDE = 5;
	public static final int STALE = 6;
	public static final int REVERSE = 7;
	public static final int INBOUND = 8;
	public static final int SECOND = 9;
	public static final int FAR = 10;
	public static final int SLOW_TARGET = 11;
	public static final int TRAIL_CLEAR = 12;
	public static final int OVERSHOOT = 13;
	public static final int NO_REVERSAL = 14;
	public static final int LIMIT = 15;
	public static final int MATE = 16;
	public static final int PAIR_FAR = 17;
	public static final int PAIR_NEAR = 18;
	public static final int BOTH_DEFEND = 19;
	public static final int HANDOFF = 20;
	public static final int CHASE_CLEAR = 21;

	private AcmTacticExit() {
	}

	public static boolean urgent(int reason) {
		return reason == SLOW || reason == TERRAIN || reason == COLLIDE || reason == STALE
				|| reason == INBOUND || reason == SECOND || reason == REVERSE || reason == MATE
				|| reason == PAIR_NEAR || reason == BOTH_DEFEND;
	}

	public static String name(int reason) {
		if (reason == RECOVER) {
			return "recover";
		}
		if (reason == TIMEOUT) {
			return "timeout";
		}
		if (reason == SLOW) {
			return "slow";
		}
		if (reason == TERRAIN) {
			return "terrain";
		}
		if (reason == COLLIDE) {
			return "collide";
		}
		if (reason == STALE) {
			return "stale";
		}
		if (reason == REVERSE) {
			return "reverse";
		}
		if (reason == INBOUND) {
			return "inbound";
		}
		if (reason == SECOND) {
			return "second";
		}
		if (reason == FAR) {
			return "far";
		}
		if (reason == SLOW_TARGET) {
			return "slow_target";
		}
		if (reason == TRAIL_CLEAR) {
			return "trail_clear";
		}
		if (reason == OVERSHOOT) {
			return "overshoot";
		}
		if (reason == NO_REVERSAL) {
			return "no_reversal";
		}
		if (reason == LIMIT) {
			return "limit";
		}
		if (reason == MATE) {
			return "mate";
		}
		if (reason == PAIR_FAR) {
			return "pair_far";
		}
		if (reason == PAIR_NEAR) {
			return "pair_near";
		}
		if (reason == BOTH_DEFEND) {
			return "both_defend";
		}
		if (reason == HANDOFF) {
			return "handoff";
		}
		if (reason == CHASE_CLEAR) {
			return "chase_clear";
		}
		return "none";
	}
}
