package com.yourname.radaraddon.ai.ship;

/**
 * What the owner of a player-placed ship AI core (SH-3) tells the hull to do; the campaign's warships always sail {@link #PATROL} round
 * their stronghold. Saved on the core as its ordinal (ShipCoreBlockEntity, NBT "ShipAiOrder"). Top-level enum.
 */
public enum ShipOrder {
	/** Round the centre at the set radius; fights by manoeuvre (close in, beam-on, open out) when the rules of engagement allow. */
	PATROL("巡逻"),
	/** Escort the owner: a slot behind the owner's hull (or the owner on foot); guns engage, the station is kept. */
	FOLLOW("跟随我"),
	/** Sail to the set point along a route and hold there; guns engage on the way. */
	GOTO("前往坐标"),
	/** Stop and hold position; guns engage. */
	HOLD("停泊");

	public final String label;

	ShipOrder(String label) {
		this.label = label;
	}

	public static ShipOrder of(int ordinal) {
		ShipOrder[] all = values();
		return ordinal < 0 || ordinal >= all.length ? PATROL : all[ordinal];
	}
}
