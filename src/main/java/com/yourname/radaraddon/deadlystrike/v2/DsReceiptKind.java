package com.yourname.radaraddon.deadlystrike.v2;

/** What the actuator actually did. A request is not a launch. */
public enum DsReceiptKind {
	ACCEPTED,
	FIRED,
	BLOCKED,
	FAILED,
	PARTIAL
}
