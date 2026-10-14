package com.yourname.radaraddon.deadlystrike.learn;

/** What a recorded shot is allowed to mean. Unload and return are not kills. */
public enum DsLearnKind {
	UNKNOWN,
	REJECT,
	EMPTY,
	HIT,
	KILL,
	ASSIST,
	FRIENDLY,
	RTB,
	UNLOAD,
	LATE
}
