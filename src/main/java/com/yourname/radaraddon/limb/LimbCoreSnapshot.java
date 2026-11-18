package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreTargets;

/**
 * LIMB-7b: one planner tick of the new core as the main thread hands it to the ship's physics thread (VsFootInducer):
 * the targets (a fresh object every tick, never changed after), the planner's time they are for (s, game time / 20) and
 * when they were published (System.nanoTime; the physics drops them after {@link LimbFootSpec#STALE_NANOS}). Pure.
 * Top-level class.
 */
public final class LimbCoreSnapshot {
	public final CoreTargets targets;
	public final double planNow;
	public final long nanos;
	public final int feet;

	public LimbCoreSnapshot(CoreTargets targets, double planNow, long nanos) {
		this.targets = targets;
		this.planNow = planNow;
		this.nanos = nanos;
		this.feet = targets.foot.length;
	}
}
