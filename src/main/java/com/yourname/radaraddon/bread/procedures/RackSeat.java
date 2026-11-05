package com.yourname.radaraddon.bread.procedures;

/**
 * RLV-2: where a rack-mounted missile body sits in its rack model (pure constants, javac-testable).
 *
 * <p>Close / medium / far AAM, AGM, ARM, TV and mixed rack models put the missile body under the pylon: x/z at the
 * block centre (front-back span -14..30 px, i.e. centred on the block), y about -1..9 px. The old spawn
 * (2.6 ahead, 1.0 below the block floor) made the round appear 2.6 blocks in front of and under the rack
 * (user 11-01: "挂架上的雾气消失，然后武器突然在前方下面的位置出现"). Muzzle speed, ignition delay, guidance and
 * range are unchanged; only the start point moves back onto the seat.
 */
public final class RackSeat {
	/** Along the rack facing from the block centre. */
	public static final double ALONG = 0.0;
	/** From the block floor: the body's middle (models: -1..9 px, centre ~4 px). */
	public static final double DROP_Y = 0.25;
	/** The pre-RLV-2 point, for comparison only (still used by rockets, contraption racks and seeker origins). */
	public static final double LEGACY_ALONG = 2.6;
	public static final double LEGACY_DROP_Y = -1.0;

	private RackSeat() {}
}
