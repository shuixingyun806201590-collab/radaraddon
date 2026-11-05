package com.yourname.radaraddon;

/**
 * TC-2 own-ship protection, as decided by the user 2026-11-03 (pure Java, no Minecraft / VS types: javac-testable).
 *
 * <p>Why it exists: the VS physics thread is not in step with the game tick, so a hull can catch up with or sit on a
 * round it just launched and the round bursts on its own ship. The old answer (launch ship AABB + 8 for the whole
 * flight, a 100-tick blast window, a fixed noclip window) also cancelled real hits: a big ship's AABB covers targets
 * right beside it. The rules now:
 * <ol>
 *   <li>Collision: a round of ours never hits its launch ship or a ship of the same airframe/assembly group
 *   ({@link #ownHull}); the hit is ignored, at any age, so no event is ever produced there.</li>
 *   <li>Fuze: a proximity / anchor / voxel fuze only works on a target that is not own ({@link #fuzeTarget}).</li>
 *   <li>Blast cancel is a narrow backstop only ({@link #cancelBlast}): launch ship known (not a late context), round
 *   younger than {@link #BLAST_TICKS}, and a launch-group voxel within {@link #BLAST_RADIUS} of the burst point (hull
 *   pose of this tick plus the physics lead). Nothing else, whatever the AABB says.</li>
 *   <li>Launch separation ({@link #holdNoclip}): a rack round keeps its launch noclip until it is clear of the hull AND
 *   its distance from the rack seat, in the launch ship's own frame, is growing; no fixed tick (capped).</li>
 * </ol>
 */
public final class OwnShipGuard {
	/** Rule 3: the blast backstop only exists this long after launch. */
	public static final int BLAST_TICKS = 60;
	/** Rule 3: ... and only for a burst this close to a real launch-group voxel. */
	public static final double BLAST_RADIUS = 2.0;
	/** Rule 4: the seat distance must grow by more than this per tick (blocks) to count as separating. */
	public static final double RECEDE_EPS = 0.05;
	/** Rule 4: hard cap of the hold (own hits stay ignored by rule 1 after it anyway). */
	public static final int MAX_HOLD_TICKS = 100;

	private OwnShipGuard() {}

	/** Rule 1: is {@code hitShip} the launch ship, the ship the round spawned on, or in the launch ship's group? */
	public static boolean ownHull(long hitShip, long launch, long spawnShip, long[] launchGroup) {
		if (hitShip == 0L) return false;
		if (launch != 0L && hitShip == launch) return true;
		if (spawnShip != 0L && hitShip == spawnShip) return true;
		if (launch == 0L || launchGroup == null) return false;
		for (long id : launchGroup) {
			if (id == hitShip) return true;
		}
		return false;
	}

	/** Rule 2: a fuze may fire on this target ship (0 = no ship target: the fuze has nothing of its own to protect). */
	public static boolean fuzeTarget(long target, long launch, long spawnShip, long[] launchGroup) {
		return !ownHull(target, launch, spawnShip, launchGroup);
	}

	/**
	 * Rule 3. {@code launchKnown}: a launch ship stamped at launch; {@code lateContext}: the round's context was first
	 * recorded late (its "launch ship" may be the target, 11-01); {@code voxelNear}: a launch-group voxel within
	 * {@link #BLAST_RADIUS} of the burst, physics lead included.
	 */
	public static boolean cancelBlast(boolean launchKnown, boolean lateContext, int ageTicks, boolean voxelNear) {
		return launchKnown && !lateContext && ageTicks >= 0 && ageTicks < BLAST_TICKS && voxelNear;
	}

	/** Rule 3 window alone (the voxel probe is the expensive part: skip it outside the window). */
	public static boolean blastWindow(int ageTicks) {
		return ageTicks >= 0 && ageTicks < BLAST_TICKS;
	}

	/**
	 * Rule 4. Hold the launch noclip? {@code clear}: no launch-ship voxel near the round's body and look-ahead (physics
	 * lead included); {@code prevSeatDist}/{@code seatDist}: the round's distance from its rack seat in the launch ship's
	 * frame last tick / now (NaN when unknown: the first probe never releases).
	 */
	public static boolean holdNoclip(int ageTicks, boolean clear, double prevSeatDist, double seatDist) {
		if (ageTicks >= MAX_HOLD_TICKS) return false;
		return !(clear && receding(prevSeatDist, seatDist));
	}

	/** Rule 4: the round moves away from its seat in the hull's own frame. */
	public static boolean receding(double prevSeatDist, double seatDist) {
		return Double.isFinite(prevSeatDist) && Double.isFinite(seatDist) && seatDist > prevSeatDist + RECEDE_EPS;
	}
}
