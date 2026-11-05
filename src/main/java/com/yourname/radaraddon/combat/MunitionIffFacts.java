package com.yourname.radaraddon.combat;

/**
 * What a defender (warning receiver / ECS / APS / CIWS / RCWS) knows about who launched one munition (IFF-1, MunitionIffRule).
 * Filled by IncomingMunitionFilter from the world, by the tests by hand. Top-level data class, public fields, 0 / false by default.
 * IFF codes follow IffRegistry: 0 = not set, never a match.
 */
public final class MunitionIffFacts {
	/** The defender's own VS hull (0 = ground installation). */
	public long ownShipId;
	/** The defender's effective IFF code (MunitionIffRule.ownCode: hull code, else the station's own / area code). */
	public int ownCode;
	/** Hulls the munition names as its launcher: launch_ship, radaraddon_host_ship, ShipAiFrom (0 = none). */
	public long launchShip, hostShip, fromShip;
	/** Live IffRegistry codes of those hulls (0 = none set / no hull). */
	public int launchCode, hostCode, fromCode;
	/** The launcher's IFF stamp written at launch (LaserPointerOps.NBT_LAUNCH_IFF, 0 = none). */
	public int stampCode;
	/** A launcher hull is a TAOV same-team / ally / IffRegistry ally of the defender hull (only known on a hull). */
	public boolean launcherAlly;
	/** The munition's owner is a real, live player: the IFF code of the vehicle that player is aboard now (0 = on foot / none). */
	public int playerShipCode;
	/**
	 * Only for a round with no launcher hull at all: the ground IFF area code (StationIff) of its launch point (spawn stamp), else of
	 * its on-foot owner player now. Judged live, never stamped (the stamp also keys laser-designator pairing).
	 */
	public int areaCode;
	/** That player is TAOV-friendly to the defender hull (TaovAllyIff.isFriendlyPlayer; only known on a hull). */
	public boolean playerAlly;
}
