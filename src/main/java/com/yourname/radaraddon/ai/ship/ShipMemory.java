package com.yourname.radaraddon.ai.ship;

/** What the ship AI carries between ticks for one hull (seconds, radians). Top-level data class. */
public final class ShipMemory {
	public ShipMode mode = ShipMode.PATROL;
	public double modeSince = -1e9;
	/** The side the target is kept on (+1 = starboard, the target to the right of the bow; -1 = port); 0 = not chosen yet. */
	public int side;
	public double lastAsm = -1e9, lastSam = -1e9, lastGun = -1e9;
	/** Patrol: angle round home (rad), advanced as it goes. */
	public double patrolAngle;
	/** Retreating for good (hit points under ShipPlanner.RETREAT_HP once: no coming back to fight on the way home). */
	public boolean retreating;
}
