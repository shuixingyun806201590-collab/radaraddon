package com.yourname.radaraddon.ai.ship;

/**
 * What a player-placed ship AI core knows about one other hull (or a player on foot) when it decides friend or foe (SH-3, ShipIffRule).
 * Filled by ShipIff from the world, by the tests by hand. Top-level data class, public fields, all false / 0 by default.
 */
public final class ShipIffFacts {
	/** The other hull is this hull. */
	public boolean self;
	/** The other hull carries the owner (the owner's own vehicle), or the person is the owner. */
	public boolean owner;
	/** The other hull carries a ship AI core of the same owner (a sister AI ship). */
	public boolean sisterCore;
	/** IFF codes (IffRegistry: 0 = none set) of this hull and the other. */
	public int ownCode, otherCode;
	/** The other hull is a live campaign unit (the campaign's enemy forces). */
	public boolean campaignUnit;
	/** The other hull is a TAOV AI vehicle; and whether TAOV counts it as the same team / an ally / hired by players. */
	public boolean taovAi, taovAlly;
	/** The other hull (or person) fired on this hull recently (ShipAttackLog). */
	public boolean attacker;
	/** The core's switch: engage hulls / people with no IFF code set (default off: "未设 IFF 的玩家默认不打"). */
	public boolean engageUnset;
	/** The other is a person on foot, not a hull (no IFF code of its own). */
	public boolean person;
	/** The person is exempt (spectator / creative under the campaign rule) or a fake player. */
	public boolean exempt;
}
