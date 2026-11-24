package com.yourname.radaraddon.bread.rpg;

/** What one candidate cell is, for BreadRpgBlockBreak.pick. */
public enum BreadRpgCell {
	/** Nothing there: the jet passes, nothing spent. */
	AIR,
	/** Breakable if the budget allows. */
	SOLID,
	/** Reactive armour (radaraddon:era): it goes, and nothing behind it. */
	ERA,
	/** Slat cage (radaraddon:fencearmor): only this cell goes, nothing behind it. */
	CAGE,
	/** Unbreakable here (hardness < 0, liquid, unloaded, protected, CBC NO_DAMAGE): the jet stops. */
	BLOCKED
}
