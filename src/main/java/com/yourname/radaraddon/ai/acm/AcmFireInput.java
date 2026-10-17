package com.yourname.radaraddon.ai.acm;

/** Everything fire control may look at for one target this tick. Immutable top-level class. */
public final class AcmFireInput {
	public final long now;
	public final long target;
	public final double range;
	/** Target aspect, deg: 0 hot (nose on me), 180 flying straight away. */
	public final double aspectDeg;
	public final double tgtSpeed;
	/** Target altitude minus own, blocks. */
	public final double altDiff;
	/** Angle between my nose and the target, deg. */
	public final double offNoseDeg;
	public final boolean visual;
	/** Own radar holds a lock on this target (airborne radar lock or the virtual nose radar lock). */
	public final boolean radarLocked;
	public final double uncertainty;
	public final double ownSpeed;
	public final double aggression;
	public final AcmLoadout loadout;

	public AcmFireInput(long now, long target, double range, double aspectDeg, double tgtSpeed, double altDiff,
			double offNoseDeg, boolean visual, boolean radarLocked, double uncertainty, double ownSpeed,
			double aggression, AcmLoadout loadout) {
		this.now = now;
		this.target = target;
		this.range = range;
		this.aspectDeg = aspectDeg;
		this.tgtSpeed = tgtSpeed;
		this.altDiff = altDiff;
		this.offNoseDeg = offNoseDeg;
		this.visual = visual;
		this.radarLocked = radarLocked;
		this.uncertainty = uncertainty;
		this.ownSpeed = ownSpeed;
		this.aggression = aggression;
		this.loadout = loadout == null ? AcmLoadout.EMPTY : loadout;
	}
}
