package com.yourname.radaraddon.deadlystrike.v2;

/** Explicit weapon or flight action. Not inferred from a whole-graph guess. */
public enum DsActionKind {
	BOMB_RELEASE,
	NOSE_GUN_BURST,
	TAIL_GUN_BURST,
	AAM_CLOSE,
	AAM_FAR,
	AGM_FIRE,
	COUNTERMEASURE,
	HELI_GUN_BURST,
	FLIGHT_MANEUVER,
	GRAPH_WAIT,
	GRAPH_TURN,
	GRAPH_CLIMB,
	GRAPH_DIVE,
	GRAPH_SPEED,
	GRAPH_FACE,
	GRAPH_DEFEND,
	GRAPH_ENGAGE,
	GRAPH_RTB,
	GRAPH_SEPARATE,
	PGM_RELEASE,
	TORPEDO_RELEASE,
	ARM_FIRE,
	SALVO_WAIT,
	SALVO_OPEN,
	MINE_DROP;

	public static DsActionKind parse(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		try {
			return valueOf(name.trim());
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}
}
