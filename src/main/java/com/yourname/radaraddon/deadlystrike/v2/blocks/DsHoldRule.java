package com.yourname.radaraddon.deadlystrike.v2.blocks;

/** How long an action keeps its resources once granted. */
public enum DsHoldRule {
	/** One tick (a shot, a release, a mode change). */
	ONCE,
	/** Seconds from the {@code sec} field. */
	SECONDS,
	/** Turn angle from the {@code deg} field at the legacy 6 degrees per tick, at least 8 ticks. */
	ANGLE,
	/** Fixed ten ticks (face target). */
	FIXED
}
