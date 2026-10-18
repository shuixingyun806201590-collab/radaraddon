package com.yourname.radaraddon.deadlystrike.v2;

/** Read-only picture of one tick. Unknown stays unknown; this object does not query the world. */
public final class DsSituationSnapshot {
	public final long gameTime;
	public final String dimension;
	public final DsTargetRef ground;
	public final DsTargetRef air;
	public final boolean bombCommit;
	public final boolean bombRelease;
	public final boolean hardSafety;
	public final boolean noseAligned;
	public final boolean nosePresent;
	public final int noseAmmo;
	public final double aimX;
	public final double aimY;
	public final double aimZ;
	/** A missile is actually inbound. Unknown is false and does not count as a threat. */
	public final boolean inbound;
	/** Metres to the chosen target. NaN when the world did not measure it. */
	public final double range;
	/** Own altitude. NaN when unknown. */
	public final double altitude;
	public final boolean agmLock;
	public final boolean fcLock;
	public final int rwrLevel;
	public final int rwrKind;
	public final int rwrSector;
	public final boolean rwrLocalized;
	public final long rwrEmitterShip;
	public final DsJointView joint;
	public final DsSenseExtra extra;

	public DsSituationSnapshot(long gameTime, String dimension, DsTargetRef ground, DsTargetRef air,
			boolean bombCommit, boolean bombRelease, boolean hardSafety, boolean noseAligned, boolean nosePresent, int noseAmmo,
			double aimX, double aimY, double aimZ) {
		this(gameTime, dimension, ground, air, bombCommit, bombRelease, hardSafety, noseAligned, nosePresent, noseAmmo,
				aimX, aimY, aimZ, false, Double.NaN, Double.NaN, false, false);
	}

	public DsSituationSnapshot(long gameTime, String dimension, DsTargetRef ground, DsTargetRef air,
			boolean bombCommit, boolean bombRelease, boolean hardSafety, boolean noseAligned, boolean nosePresent, int noseAmmo,
			double aimX, double aimY, double aimZ, boolean inbound, double range, double altitude, boolean agmLock, boolean fcLock) {
		this(gameTime, dimension, ground, air, bombCommit, bombRelease, hardSafety, noseAligned, nosePresent, noseAmmo,
				aimX, aimY, aimZ, inbound, range, altitude, agmLock, fcLock, 0, 0, -1, false, 0L);
	}

	public DsSituationSnapshot(long gameTime, String dimension, DsTargetRef ground, DsTargetRef air,
			boolean bombCommit, boolean bombRelease, boolean hardSafety, boolean noseAligned, boolean nosePresent, int noseAmmo,
			double aimX, double aimY, double aimZ, boolean inbound, double range, double altitude, boolean agmLock, boolean fcLock,
			int rwrLevel, int rwrKind, int rwrSector, boolean rwrLocalized, long rwrEmitterShip) {
		this(gameTime, dimension, ground, air, bombCommit, bombRelease, hardSafety, noseAligned, nosePresent, noseAmmo,
				aimX, aimY, aimZ, inbound, range, altitude, agmLock, fcLock, rwrLevel, rwrKind, rwrSector, rwrLocalized,
				rwrEmitterShip, DsJointView.NONE);
	}

	public DsSituationSnapshot(long gameTime, String dimension, DsTargetRef ground, DsTargetRef air,
			boolean bombCommit, boolean bombRelease, boolean hardSafety, boolean noseAligned, boolean nosePresent, int noseAmmo,
			double aimX, double aimY, double aimZ, boolean inbound, double range, double altitude, boolean agmLock, boolean fcLock,
			int rwrLevel, int rwrKind, int rwrSector, boolean rwrLocalized, long rwrEmitterShip, DsJointView joint) {
		this(gameTime, dimension, ground, air, bombCommit, bombRelease, hardSafety, noseAligned, nosePresent, noseAmmo,
				aimX, aimY, aimZ, inbound, range, altitude, agmLock, fcLock, rwrLevel, rwrKind, rwrSector, rwrLocalized,
				rwrEmitterShip, joint, DsSenseExtra.NONE);
	}

	public DsSituationSnapshot(long gameTime, String dimension, DsTargetRef ground, DsTargetRef air,
			boolean bombCommit, boolean bombRelease, boolean hardSafety, boolean noseAligned, boolean nosePresent, int noseAmmo,
			double aimX, double aimY, double aimZ, boolean inbound, double range, double altitude, boolean agmLock, boolean fcLock,
			int rwrLevel, int rwrKind, int rwrSector, boolean rwrLocalized, long rwrEmitterShip, DsJointView joint,
			DsSenseExtra extra) {
		this.gameTime = gameTime;
		this.dimension = dimension == null ? "minecraft:overworld" : dimension;
		this.ground = ground;
		this.air = air;
		this.bombCommit = bombCommit;
		this.bombRelease = bombRelease;
		this.hardSafety = hardSafety;
		this.noseAligned = noseAligned;
		this.nosePresent = nosePresent;
		this.noseAmmo = noseAmmo;
		this.aimX = aimX;
		this.aimY = aimY;
		this.aimZ = aimZ;
		this.inbound = inbound;
		this.range = range;
		this.altitude = altitude;
		this.agmLock = agmLock;
		this.fcLock = fcLock;
		this.rwrLevel = rwrLevel;
		this.rwrKind = rwrKind;
		this.rwrSector = rwrSector;
		this.rwrLocalized = rwrLocalized;
		this.rwrEmitterShip = rwrEmitterShip;
		this.joint = joint == null ? DsJointView.NONE : joint;
		this.extra = extra == null ? DsSenseExtra.NONE : extra;
	}

	public DsSituationSnapshot withJoint(DsJointView next) {
		return new DsSituationSnapshot(gameTime, dimension, ground, air, bombCommit, bombRelease, hardSafety, noseAligned,
				nosePresent, noseAmmo, aimX, aimY, aimZ, inbound, range, altitude, agmLock, fcLock, rwrLevel, rwrKind, rwrSector,
				rwrLocalized, rwrEmitterShip, next, extra);
	}

    public DsSituationSnapshot withAim(double x, double y, double z) {
        return new DsSituationSnapshot(gameTime, dimension, ground, air, bombCommit, bombRelease, hardSafety,
                noseAligned, nosePresent, noseAmmo, x, y, z, inbound, range, altitude, agmLock, fcLock,
                rwrLevel, rwrKind, rwrSector, rwrLocalized, rwrEmitterShip, joint, extra);
    }

	public DsSituationSnapshot withExtra(DsSenseExtra next) {
		return new DsSituationSnapshot(gameTime, dimension, ground, air, bombCommit, bombRelease, hardSafety, noseAligned,
				nosePresent, noseAmmo, aimX, aimY, aimZ, inbound, range, altitude, agmLock, fcLock, rwrLevel, rwrKind, rwrSector,
				rwrLocalized, rwrEmitterShip, joint, next);
	}

	public static DsSituationSnapshot cruise(long time) {
		DsTargetRef ground = new DsTargetRef("minecraft:overworld", "SURFACE", "G", time, true, false);
		return new DsSituationSnapshot(time, "minecraft:overworld", ground, null, false, false, false, false, true, -1, 0, 0, 0);
	}
}
