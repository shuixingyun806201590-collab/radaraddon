package com.yourname.radaraddon.ai.acm;

/**
 * Loaded air-to-air rack slots by AcmKinds code (from the real blueprint racks via DsLoadoutScan) plus
 * whether a gun is usable. Immutable top-level class.
 */
public final class AcmLoadout {
	public static final AcmLoadout EMPTY = new AcmLoadout(new int[AcmKinds.COUNT], false);

	private final int[] counts;
	public final boolean gun;
	/** Profile of the first ready IR rail in the same slot order used by AcmRacks.fire. */
	public final AcmMissileSpec closeSpec;

	public AcmLoadout(int[] counts, boolean gun) {
		this(counts, gun, null);
	}

	AcmLoadout(int[] counts, boolean gun, AcmMissileSpec closeSpec) {
		this.closeSpec = closeSpec;
		this.counts = new int[AcmKinds.COUNT];
		if (counts != null) {
			for (int i = 0; i < AcmKinds.COUNT && i < counts.length; i++) this.counts[i] = Math.max(0, counts[i]);
		}
		this.gun = gun;
	}

	public int count(int kind) {
		return kind > 0 && kind < AcmKinds.COUNT ? counts[kind] : 0;
	}

	public boolean anyAam() {
		for (int k = 1; k < AcmKinds.COUNT; k++) {
			if (counts[k] > 0) return true;
		}
		return false;
	}

	public boolean anyRadarAam() {
		return counts[AcmKinds.SARH] > 0 || counts[AcmKinds.ARH_MED] > 0 || counts[AcmKinds.ARH_MED_2] > 0 || counts[AcmKinds.ARH_FAR] > 0;
	}
}
