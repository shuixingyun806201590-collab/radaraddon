package com.yourname.radaraddon.deadlystrike.v2;

/** Survival deploy happens only after a quote has actually been charged. */
public final class DsSpawnDecision {
	private DsSpawnDecision() {
	}

	public static boolean mayDeploy(boolean creative, boolean charged) {
		return creative || charged;
	}
}
