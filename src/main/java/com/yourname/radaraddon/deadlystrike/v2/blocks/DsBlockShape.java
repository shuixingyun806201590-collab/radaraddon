package com.yourname.radaraddon.deadlystrike.v2.blocks;

/** Snap shape. A block only fits a socket of the same shape, so players cannot build an invalid sentence. */
public enum DsBlockShape {
	/** Top of a stack: when it runs and how important it is. */
	HAT,
	/** One step in a stack: control flow or an action. */
	STATEMENT,
	/** Yes/no question placed in a condition socket. */
	CONDITION
}
