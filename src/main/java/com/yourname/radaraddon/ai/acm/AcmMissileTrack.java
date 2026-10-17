package com.yourname.radaraddon.ai.acm;

/** Memory of one visually seen missile. Mutable, top-level. */
public final class AcmMissileTrack {
	public final int entityId;
	public final int kind;
	public final long firstSeen;
	/** Estimated launch age when first seen (from motor state and observed speed). */
	public final int ageAtFirstSight;
	public long lastSeen;
	public double x;
	public double y;
	public double z;
	public double vx;
	public double vy;
	public double vz;
	public boolean burning;

	public AcmMissileTrack(int entityId, int kind, long firstSeen, int ageAtFirstSight) {
		this.entityId = entityId;
		this.kind = kind;
		this.firstSeen = firstSeen;
		this.ageAtFirstSight = ageAtFirstSight;
		this.lastSeen = firstSeen;
	}

	public int ageAt(long now) {
		long a = ageAtFirstSight + Math.max(0L, now - firstSeen);
		return a > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) a;
	}

	public double speed() {
		return Math.sqrt(vx * vx + vy * vy + vz * vz);
	}
}
