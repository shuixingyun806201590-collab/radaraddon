package com.yourname.radaraddon.vs2;

/**
 * Krunch 岛级计时快照。必须独立顶层类：挂在 {@link PhysicsIslandTelemetry} 上的内部 record
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}
 * （先例 {@code PhysicsTelemetry$Snapshot}）。
 */
public record PhysicsIslandSnap(
		int islandCount,
		long worldPreNs,
		long islandStepNsTotal,
		long islandStepNsMax,
		int hottestIslandId,
		long hottestIslandShipId,
		int islandBodyCountMax,
		int forceFlushHits
) {
	public static final PhysicsIslandSnap ZERO = new PhysicsIslandSnap(0, 0, 0, 0, -1, 0, 0, 0);
}
