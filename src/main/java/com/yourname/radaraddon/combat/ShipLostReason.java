package com.yourname.radaraddon.combat;

/** 船离开世界的原因。数字越大越具体，同 tick 合并时保留更高的。 */
public enum ShipLostReason {
	UNKNOWN(0),
	DISCARDED(1),
	DELETED_BY_SHIPYARD(2),
	SUNK(3);

	private final int rank;

	ShipLostReason(int rank) {
		this.rank = rank;
	}

	public int rank() {
		return rank;
	}

	public static ShipLostReason byOrdinal(int ordinal) {
		ShipLostReason[] values = values();
		if (ordinal < 0 || ordinal >= values.length) return UNKNOWN;
		return values[ordinal];
	}
}
