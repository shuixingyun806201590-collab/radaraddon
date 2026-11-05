package com.yourname.radaraddon.ai.ground.gun;

/**
 * GV-3 gun / turret constants of one AI tank type. Pure. Defaults are the T-72 blueprint (tools/ai/ground_blueprint.py):
 * steel quick-firing CBC gun, full big cartridge (power 4 → 8 blocks/tick), AP shot (gravity -0.05, drag 0.01 × |v|).
 * Top-level class.
 */
public final class GroundGunSpec {
	/** Turret traverse (T-72: about 24°/s). */
	public final double yawSlewDps;
	/** Elevation drive incl. stabiliser (the CBC mount itself would jump; the gunnery rate-limits its commands). */
	public final double elevSlewDps;
	public final double elevMin;
	public final double elevMax;
	/** Minimum elevation every {@link #profileStep}° of turret azimuth relative to the hull nose (barrel clears the hull). */
	private final double[] depression;
	public final int profileStep;
	/** Hull nose in the ship frame (MC yaw); the blueprint is never rotated in its shipyard, so this is 0 (south). */
	public final double hullYawLocal;
	public final int reloadTicks;
	public final double muzzleBpt;
	public final double gravity;
	public final double drag;
	/** FireControlSolver flag: true = drag × |v|, which is CBC's non-quadratic drag (MunitionLoadout.solverQuadratic). */
	public final boolean solverQuadratic;
	public final int maxFlightTicks;
	/** Distance from the trunnion to the CBC spawn point (one block behind the last barrel block). */
	public final double spawnOffset;
	public final int magazine;

	public GroundGunSpec(double yawSlewDps, double elevSlewDps, double elevMin, double elevMax, double[] depression,
			int profileStep, double hullYawLocal, int reloadTicks, double muzzleBpt, double gravity, double drag,
			boolean solverQuadratic, int maxFlightTicks, double spawnOffset, int magazine) {
		this.yawSlewDps = yawSlewDps;
		this.elevSlewDps = elevSlewDps;
		this.elevMin = elevMin;
		this.elevMax = elevMax;
		this.depression = depression == null || depression.length == 0 ? new double[] {elevMin} : depression.clone();
		this.profileStep = Math.max(1, profileStep);
		this.hullYawLocal = hullYawLocal;
		this.reloadTicks = reloadTicks;
		this.muzzleBpt = muzzleBpt;
		this.gravity = gravity;
		this.drag = drag;
		this.solverQuadratic = solverQuadratic;
		this.maxFlightTicks = maxFlightTicks;
		this.spawnOffset = spawnOffset;
		this.magazine = magazine;
	}

	/**
	 * Blueprint table (tools/ai/ground_blueprint.py check). GV-9: the gun sits two blocks over the CBC mount (TAOV structure turret); the floor
	 * is the hull under the barrel (-24° ahead … -13° over the rear corners), at most CBC's own cannon_mount limit (30°). The turret armour
	 * (cannon_companion contraption) does not stop the gun contraption or the round, so it does not count.
	 */
	public static final double[] T72_DEPRESSION = {
			-24.0, -24.0, -23.25, -23.25, -15.5, -15.25, -14.25, -14.25, -14.25, -15.5, -16.75, -18.0, -19.25, -20.25, -21.0, -22.0,
			-22.5, -23.25, -23.25, -23.25, -22.5, -22.0, -21.0, -20.25, -19.25, -18.0, -16.75, -15.5, -14.25, -14.25, -14.25, -13.75,
			-13.0, -13.0, -13.25, -13.5, -17.25, -13.5, -13.25, -13.0, -13.0, -13.75, -14.25, -14.25, -14.25, -15.5, -16.75, -18.0,
			-19.25, -20.25, -21.0, -22.0, -22.5, -23.25, -23.25, -23.25, -22.5, -22.0, -21.0, -20.25, -19.25, -18.0, -16.75, -15.5,
			-14.25, -14.25, -14.25, -15.25, -15.5, -23.25, -23.25, -24.0
	};

	/** T-72: 24°/s traverse, 6°/s elevation, +14° up, down to CBC's cannon_mount 30° where the hull allows, 7.5 s reload, 39 rounds (22 carousel + 17 stowed). */
	public static GroundGunSpec t72(double[] depression) {
		return new GroundGunSpec(24.0, 6.0, -30.0, 14.0, depression == null ? T72_DEPRESSION : depression, 5, 0.0, 150,
				8.0, -0.05, 0.01, true, 200, 4.0, 39);
	}

	/**
	 * GV-11: the pitch range the CBC mount itself allows (cannon_mount datapack; the user's pack 11-02: −10..+85 against the −30 floor of
	 * the table): low / high solutions outside it are reported as limits instead of being commanded and never coming on target.
	 * Set from the mount once it is assembled ({@link GroundTurretPort#pitchRange}); unset = the table alone.
	 */
	private double mountMin = Double.NEGATIVE_INFINITY, mountMax = Double.POSITIVE_INFINITY;

	public void mountRange(double min, double max) {
		if (Double.isFinite(min)) mountMin = min;
		if (Double.isFinite(max)) mountMax = max;
	}

	/** Highest allowed elevation: the table's, capped by the mount. */
	public double maxElev() {
		return Math.min(elevMax, mountMax);
	}

	/** Lowest allowed elevation at a turret azimuth relative to the hull nose (right positive), linear between entries. */
	public double minElev(double relAzDeg) {
		double a = relAzDeg % 360.0;
		if (a < 0) {
			a += 360.0;
		}
		double idx = a / profileStep;
		int i0 = (int) Math.floor(idx) % depression.length;
		int i1 = (i0 + 1) % depression.length;
		double t = idx - Math.floor(idx);
		return Math.max(Math.max(elevMin, mountMin), Math.min(maxElev(), depression[i0] * (1.0 - t) + depression[i1] * t));
	}

	/** Highest {@link #minElev} along the shorter traverse from {@code fromAz} to {@code toAz} (1° steps, ends included). */
	public double minElevAlong(double fromAz, double toAz) {
		double d = GroundGunFrame.wrap(toAz - fromAz);
		int n = (int) Math.ceil(Math.abs(d));
		double m = Math.max(minElev(fromAz), minElev(toAz));
		for (int i = 1; i < n; i++) {
			m = Math.max(m, minElev(fromAz + d * i / n));
		}
		return m;
	}
}
