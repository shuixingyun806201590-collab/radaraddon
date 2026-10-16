package com.yourname.radaraddon.deadlystrike.v2.blocks;

/**
 * Read-only facts for one tick. Implementations never query the world from here; they read a snapshot
 * that was built before the program runs. Unknown flags return null and unknown values return NaN.
 */
public interface DsBlockSense {
	String HAS_AIR = "HAS_AIR";
	String HAS_GROUND = "HAS_GROUND";
	String INBOUND = "INBOUND";
	String GUN_READY = "GUN_READY";
	String NOSE_ON = "NOSE_ON";
	String FC_LOCK = "FC_LOCK";
	String AGM_LOCK = "AGM_LOCK";
	String BOMB_COMMIT = "BOMB_COMMIT";
	String RELEASE_POINT = "RELEASE_POINT";
	String RANGE = "RANGE";
	String ALTITUDE = "ALTITUDE";
	String HARD_SAFETY = "HARD_SAFETY";
	String WINGMAN_ENGAGED = "WINGMAN_ENGAGED";
	String WINGMAN_RANGE = "WINGMAN_RANGE";
	String TEAMMATE_COUNT = "TEAMMATE_COUNT";
	String BITTEN = "BITTEN";
	String IN_SALVO = "IN_SALVO";
	String RWR_FCR = "RWR_FCR";
	String RWR_SEARCH = "RWR_SEARCH";
	String RWR_CONE = "RWR_CONE";
	String TORPEDO_ENV = "TORPEDO_ENV";
	String FAN_BEARING = "FAN_BEARING";
	String ON_MINE_LINE = "ON_MINE_LINE";
	String MINES_EMPTY = "MINES_EMPTY";
	String MINE_LINE = "MINE_LINE";

	long gameTime();

	/** TRUE, FALSE, or null when the world did not measure it. */
	Boolean flag(String key);

	/** Measured value, or NaN when unknown. */
	double value(String key);
}
