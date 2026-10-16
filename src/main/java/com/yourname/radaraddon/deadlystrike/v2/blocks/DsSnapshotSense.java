package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;

/**
 * Block facts read from the existing V2 snapshot. This adapter only maps fields.
 * Real sources, filled by the pilot or {@code DsSurfaceSense} before the program runs:
 * ground/air from the ship cache or the pilot's last legal contact,
 * bombCommit/release from the bomb bay and the little-bomb release check,
 * hardSafety from the pilot's safety flag, noseAligned from the nose dot,
 * nosePresent/ammo from the nose mount, inbound from the missile-warning sense,
 * range/altitude from the ship positions, agmLock from {@code DsAgmLock}, fcLock from the fire-control sense.
 */
public final class DsSnapshotSense implements DsBlockSense {
	private final DsSituationSnapshot snap;
	private final boolean gunCooling;
	private final int gunAmmo;

	public DsSnapshotSense(DsSituationSnapshot snap) {
		this(snap, false);
	}

	public DsSnapshotSense(DsSituationSnapshot snap, boolean gunCooling) {
		this(snap, gunCooling, snap == null ? 0 : snap.noseAmmo);
	}

	/** {@code gunAmmo} is the mount stock when the snapshot only carried the unmeasured sentinel. */
	public DsSnapshotSense(DsSituationSnapshot snap, boolean gunCooling, int gunAmmo) {
		this.snap = snap;
		this.gunCooling = gunCooling;
		this.gunAmmo = gunAmmo;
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
			case GUN_READY -> gunCooling || !snap.nosePresent ? Boolean.FALSE
					: gunAmmo == Integer.MIN_VALUE ? null : gunAmmo == -1 || gunAmmo > 0;
			case NOSE_ON -> snap.noseAligned;
			case FC_LOCK -> snap.fcLock;
			case AGM_LOCK -> snap.agmLock;
			case BOMB_COMMIT -> snap.bombCommit;
			case HARD_SAFETY -> snap.hardSafety;
			case RELEASE_POINT -> snap.bombRelease;
			case WINGMAN_ENGAGED -> snap.joint.wingmanEngaged;
			case BITTEN -> snap.joint.bitten;
			case IN_SALVO -> snap.joint.inSalvoWindow;
			case RWR_FCR -> snap.rwrKind == 2;
			case RWR_SEARCH -> snap.rwrKind == 1;
			case TORPEDO_ENV -> snap.extra.envelopeOk;
			case FAN_BEARING -> snap.extra.fanBearingOk;
			case ON_MINE_LINE -> Double.isFinite(snap.extra.mineLine);
			case MINES_EMPTY -> snap.extra.minesEmpty;
			default -> null;
		};
	}

	@Override
	public double value(String key) {
		return switch (key) {
			case RANGE -> snap.range;
			case ALTITUDE -> snap.altitude;
			case WINGMAN_RANGE -> snap.joint.teammateRange;
			case TEAMMATE_COUNT -> snap.joint.teammateCount;
			case RWR_CONE -> Double.isFinite(snap.extra.rwrRelDeg) ? Math.abs(snap.extra.rwrRelDeg) : Double.NaN;
			case MINE_LINE -> snap.extra.mineLine;
			default -> Double.NaN;
		};
	}
}
