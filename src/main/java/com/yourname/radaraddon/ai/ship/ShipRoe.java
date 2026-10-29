package com.yourname.radaraddon.ai.ship;

/**
 * Rules of engagement of a player-placed ship AI core (SH-3); the campaign's warships fight {@link #FREE}. Saved on the core as its
 * ordinal (NBT "ShipAiRoe"). Top-level enum.
 */
public enum ShipRoe {
	/** Engage every hostile the IFF rule names. */
	FREE("自由开火"),
	/** Fire only after this hull has been fired upon (ShipAttackLog), at hostiles; the attacker first. */
	RETURN_FIRE("只还击"),
	/** Never fire; sail the order only. */
	HOLD_FIRE("禁止开火");

	public final String label;

	ShipRoe(String label) {
		this.label = label;
	}

	public static ShipRoe of(int ordinal) {
		ShipRoe[] all = values();
		return ordinal < 0 || ordinal >= all.length ? FREE : all[ordinal];
	}
}
