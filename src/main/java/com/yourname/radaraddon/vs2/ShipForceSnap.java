package com.yourname.radaraddon.vs2;

/**
 * 每船施力窗口快照。必须独立顶层类，禁止 {@code ShipForceLedger$Snap}。
 */
public record ShipForceSnap(int forceHits, int torqueHits, float magSum, long javaNs) {
	public static final ShipForceSnap ZERO = new ShipForceSnap(0, 0, 0f, 0L);

	public boolean inducerHot() {
		return forceHits + torqueHits >= 24 || magSum >= 5.0e6f || javaNs >= 2_000_000L;
	}
}
