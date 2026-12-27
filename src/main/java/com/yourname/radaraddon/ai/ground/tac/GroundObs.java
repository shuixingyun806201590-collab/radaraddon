package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5: one candidate target as the game (or the offline bench) hands it to {@link GroundSense} every sense tick: a player on foot,
 * a player's VS hull (vehicle, boat / ship, or a low aircraft), already filtered by the campaign's own friend-or-foe and exemption rules
 * ({@code CampaignIntel.exempt}, creative / spectator, the stronghold's reach). The sense layer only applies the ground rules on top:
 * range, aircraft height, line of sight. World frame, metres, m/s. Top-level data class, reused between ticks.
 */
public final class GroundObs {
	public long id;
	/** Optional per-deployment identity of a recyclable AI hull. */
	public String binding;
	/** {@link GroundTrack#FOOT} / VEHICLE / SHIP / HELI. */
	public int kind;
	public double x, y, z, vx, vy, vz;
	/** Horizontal half size (m) for the fire gate and the hit model; {@code height} the box height (m). */
	public double radius, height;
	/** Height of the hull / feet above the ground or water under it (m); aircraft are kept only when low. */
	public double agl;
	/**
	 * GV-14 vision inputs (reset by {@link #set}): how hard it is to see (1 = in the open; crouching, foliage, dark multiply it down),
	 * the last game tick it fired a gun (heard far, its flash seen), and a report this tick (intel: position known within this error, m; 0 = none).
	 */
	public double conceal = 1.0;
	public long firedTick = Long.MIN_VALUE;
	public double reportErr;

	public void set(long id, int kind, double x, double y, double z, double vx, double vy, double vz, double radius, double height, double agl) {
		this.conceal = 1.0;
		this.firedTick = Long.MIN_VALUE;
		this.reportErr = 0.0;
		this.id = id;
		this.binding = null;
		this.kind = kind;
		this.x = x;
		this.y = y;
		this.z = z;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		this.radius = radius;
		this.height = height;
		this.agl = agl;
	}
}
