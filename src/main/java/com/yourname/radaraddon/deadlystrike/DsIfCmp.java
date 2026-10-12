package com.yourname.radaraddon.deadlystrike;

/**
 * 通用「如果」的比较符。顶层枚举。
 */
public enum DsIfCmp {
	LT,
	GT,
	EQ;

	public String symbol() {
		if (this == GT) {
			return ">";
		}
		if (this == EQ) {
			return "=";
		}
		return "<";
	}

	public static DsIfCmp byOrdinal(int ordinal) {
		DsIfCmp[] all = values();
		if (ordinal < 0 || ordinal >= all.length) {
			return LT;
		}
		return all[ordinal];
	}
}
