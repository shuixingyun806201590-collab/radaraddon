package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5: one candidate target as the game (or the offline bench) hands it to {@link GroundSense} every sense tick: a player on foot,
 * a player's VS hull (vehicle, boat / ship, or a low aircraft), already filtered by the campaign's own friend-or-foe and exemption rules
 * ({@code CampaignIntel.exempt}, creative / spectator, the stronghold's reach). The sense layer only applies the ground rules on top:
 * range, aircraft height, line of sight. World frame, metres, m/s. Top-level data class, reused between ticks.
 */
public final class GroundObs {
	public long id;
	/** {@link GroundTrack#FOOT} / VEHICLE / SHIP / HELI. */
	public int kind;
	public double x, y, z, vx, vy, vz;
	/** Horizontal half size (m) for the fire gate and the hit model; {@code height} the box height (m). */
	public double radius, height;
	/** Height of the hull / feet above the ground or water under it (m); aircraft are kept only when low. */
	public double agl;

	public void set(long id, int kind, double x, double y, double z, double vx, double vy, double vz, double radius, double height, double agl) {
		this.id = id;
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
