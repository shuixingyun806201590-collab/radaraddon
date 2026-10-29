package com.yourname.radaraddon.ai.ship;

/** Friend or foe as a player-placed ship AI core sees another hull (SH-3, ShipIffRule). Top-level enum. */
public enum ShipIffVerdict {
	/** Never fired on, never in the line of fire. */
	FRIEND,
	/** Not engaged (unknown: no IFF code, no campaign / TAOV identity), but not protected from the line of fire. */
	NEUTRAL,
	/** A target. */
	HOSTILE
}
