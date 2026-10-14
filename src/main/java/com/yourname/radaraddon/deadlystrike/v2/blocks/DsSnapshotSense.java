package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;

/**
 * Block facts read from the existing V2 snapshot. This adapter only maps fields; whether the snapshot
 * itself is measured or hard-coded is the snapshot builder's job (see C5 item 4).
 */
public final class DsSnapshotSense implements DsBlockSense {
	private final DsSituationSnapshot snap;
	private final boolean gunCooling;

	public DsSnapshotSense(DsSituationSnapshot snap) {
		this(snap, false);
	}

	public DsSnapshotSense(DsSituationSnapshot snap, boolean gunCooling) {
		this.snap = snap;
		this.gunCooling = gunCooling;
	}

	@Override
	public long gameTime() {
		return snap.gameTime;
	}

	@Override
	public Boolean flag(String key) {
		return switch (key) {
			case HAS_AIR -> snap.air != null && snap.air.usable(snap.dimension, snap.gameTime);
			case HAS_GROUND -> snap.ground != null && snap.ground.usable(snap.dimension, snap.gameTime);
			case INBOUND -> snap.inbound;
			case GUN_READY -> gunCooling ? Boolean.FALSE
					: !snap.nosePresent ? Boolean.FALSE
					: snap.noseAmmo == Integer.MIN_VALUE ? null : snap.noseAmmo == -1 || snap.noseAmmo > 0;
			case NOSE_ON -> snap.noseAligned;
			case FC_LOCK -> snap.fcLock;
			case AGM_LOCK -> snap.agmLock;
			case BOMB_COMMIT -> snap.bombCommit;
			case HARD_SAFETY -> snap.hardSafety;
			case RELEASE_POINT -> snap.bombRelease;
			default -> null;
		};
	}

	@Override
	public double value(String key) {
		return switch (key) {
			case RANGE -> snap.range;
			case ALTITUDE -> snap.altitude;
			default -> Double.NaN;
		};
	}
}
