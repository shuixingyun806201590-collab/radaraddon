package com.yourname.radaraddon.deadlystrike.v2;

/**
 * Snapshot, virtual machine, arbiter, adapter, receipt. Pilots only implement {@link DsUnitAdapter}.
 */
public final class DsUnitController {
	private DsUnitController() {
	}

	public static DsActionFrame tick(long shipId, DsBrainRuntime runtime, DsSituationSnapshot snap, DsUnitAdapter adapter) {
		if (runtime == null || snap == null) return new DsActionFrame(java.util.List.of(), java.util.List.of());
		int[] nose = DsMountStock.read(shipId, "NOSE_GUN");
		if (nose != null) runtime.importNose(nose[0], nose[1]);
		DsActionFrame frame = runtime.tick(snap, adapter == null
				? (proposal, unused) -> DsExecutionReceipt.blocked(proposal, "no adapter")
				: adapter::apply);
		DsMountStock.remember(shipId, "NOSE_GUN", runtime.noseCooldown(), runtime.noseAmmo());
		return frame;
	}
}
