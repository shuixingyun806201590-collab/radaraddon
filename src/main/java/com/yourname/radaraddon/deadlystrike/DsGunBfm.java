package com.yourname.radaraddon.deadlystrike;

/**
 * 机炮格斗 BFM。能打先打；平盘才短暂出平面/反向。顶层类，勿写内部类型。
 */
public final class DsGunBfm {

	public static final int PURE = 1;
	public static final int LEAD = 2;
	public static final int LAG = 3;
	public static final int YOYO = 4;
	public static final int BREAK = 5;
	public static final int OFFSET = 6;
	public static final int EXTEND = 7;
	public static final int LOW = 8;
	public static final int REVERSE = 9;

	private DsGunBfm() {
	}

	public static boolean sticky(int t) {
		return t == YOYO || t == OFFSET;
	}

	public static int pick(double range, int aspect, double noseDot, double altDelta,
			boolean opening, boolean circling, double agl, int sign, int held, int heldLeft) {
		if (agl < 24.0) {
			return YOYO;
		}
		if (range >= 35.0 && range <= 130.0 && noseDot > 0.72) {
			return LEAD;
		}
		if (heldLeft > 0 && sticky(held) && range < 220.0) {
			return held;
		}
		if (circling && agl < 80.0 && range < 140.0) {
			return sign >= 0 ? YOYO : OFFSET;
		}
		if (noseDot < 0.12 && agl > 80.0 && range < 160.0) {
			return BREAK;
		}
		if (opening && range < 80.0) {
			return LAG;
		}
		if (range > 110.0) {
			return PURE;
		}
		return LAG;
	}

	public static String name(int t) {
		if (t == LAG) {
			return "LAG";
		}
		if (t == YOYO) {
			return "YOYO";
		}
		if (t == BREAK) {
			return "BREAK";
		}
		if (t == OFFSET) {
			return "OFFSET";
		}
		if (t == PURE) {
			return "PURE";
		}
		if (t == EXTEND) {
			return "EXTEND";
		}
		if (t == LOW) {
			return "LOW";
		}
		if (t == REVERSE) {
			return "REVERSE";
		}
		return "LEAD";
	}
}
