package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-15: the pure part of an AI-driven heavy RCWS (the IFV's heavy autocannon remote weapon station, user 11-03), shared by the game
 * adapter ({@code GroundRcwsGun}) and the offline bench so both lay and fire it the same way:
 * <ul>
 * <li>angles in the station's world convention ({@code RcwsAimSolver.look}): yaw 0 = +Z, positive toward −X; pitch positive = down;</li>
 * <li>a rate-limited commanded direction — the station itself snaps to any angle at once, the AI turns it at {@code yawRate} /
 * {@code pitchRate} so the turret is seen to traverse (and cannot flick onto a target behind it);</li>
 * <li>the fire gate: the barrel within {@link #tolerance} of the ballistic solution;</li>
 * <li>the missile job: {@link #IDLE} → {@link #AIMING} (straight at the hull, then lock along the barrel and launch) → {@link #GUIDING}
 * (the lock steers the station until the missile has had time to arrive) → idle; a lock that does not come within {@code aimTimeout}
 * ends the job and the launcher waits {@code failCool}.</li>
 * </ul>
 * Top-level class, one per station.
 */
public final class GroundRcwsAim {
	public static final int IDLE = 0, AIMING = 1, GUIDING = 2;
	/** Turret traverse / elevation rates (deg/s) and the station's pitch range (deg, negative = up). */
	public double yawRate = 45.0, pitchRate = 30.0, pitchMin = -60.0, pitchMax = 60.0;
	/** Commanded direction (deg); NaN until the first command (taken from the station's own look). */
	public double cmdYaw = Double.NaN, cmdPitch = Double.NaN;
	// ---- missile job ----
	public int state = IDLE;
	public long jobTarget, jobSince = Long.MIN_VALUE, guideUntil = Long.MIN_VALUE, coolUntil = Long.MIN_VALUE;
	/** Ticks to get the barrel on the hull and the lock; wait after a failed job; between launches. */
	public int aimTimeout = 80, failCool = 100, launchGap = 60;
	/** Average missile speed (m/s: 1.6 blocks/tick ×1.06 for 8 ticks, then 1.4–3.2) and the margin added to its time of flight. */
	public double missileSpeed = 45.0;
	public int guideExtra = 30;
	/** Barrel error (deg) under which the lock is tried. */
	public double lockTol = 0.75;
	/** Report: missiles launched, jobs that never locked. */
	public int launched, lockFails;

	private final double[] da = new double[3], db = new double[3];

	/** World yaw (deg) of direction (x, y, z) in the station convention. */
	public static double yawDeg(double x, double y, double z) {
		return Math.toDegrees(Math.atan2(-x, z));
	}

	/** World pitch (deg, positive = down) of direction (x, y, z). */
	public static double pitchDeg(double x, double y, double z) {
		double l = Math.sqrt(x * x + y * y + z * z);
		return l < 1.0e-12 ? 0.0 : Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, -y / l))));
	}

	/** Unit direction of (yaw, pitch) into {@code out}. */
	public static void dir(double yawDeg, double pitchDeg, double[] out) {
		double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
		out[0] = -Math.sin(y) * Math.cos(p);
		out[1] = -Math.sin(p);
		out[2] = Math.cos(y) * Math.cos(p);
	}

	/** Nav heading (atan2(x, z), the tactical layer's convention) of a station yaw. */
	public static double navHeading(double yawDeg) {
		return GroundPlanner.wrap(-Math.toRadians(yawDeg));
	}

	/** Angle between two directions (deg). */
	public static double angleDeg(double ax, double ay, double az, double bx, double by, double bz) {
		double la = Math.sqrt(ax * ax + ay * ay + az * az), lb = Math.sqrt(bx * bx + by * by + bz * bz);
		if (la < 1.0e-12 || lb < 1.0e-12) return 180.0;
		double c = (ax * bx + ay * by + az * bz) / (la * lb);
		return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, c))));
	}

	/** Fire gate (deg): the target's half size seen from the gun, 0.25–1.5°. */
	public static double tolerance(double range, double radius) {
		return Math.max(0.25, Math.min(1.5, Math.toDegrees(Math.atan2(0.7 * Math.max(0.3, radius), Math.max(1.0, range)))));
	}

	static double wrapDeg(double a) {
		a = a % 360.0;
		if (a > 180.0) a -= 360.0;
		if (a < -180.0) a += 360.0;
		return a;
	}

	/** Starts the commanded direction where the station looks now (no snap on the first command). */
	public void seed(double yawDeg, double pitchDeg) {
		if (Double.isNaN(cmdYaw)) {
			cmdYaw = wrapDeg(yawDeg);
			cmdPitch = Math.max(pitchMin, Math.min(pitchMax, pitchDeg));
		}
	}

	/** One tick (1/20 s) toward (yaw, pitch); returns the error left (deg) between the commanded and the wanted direction. */
	public double slew(double wantYaw, double wantPitch) {
		if (Double.isNaN(cmdYaw)) seed(wantYaw, wantPitch);
		double dy = wrapDeg(wantYaw - cmdYaw), sy = yawRate / 20.0;
		cmdYaw = wrapDeg(cmdYaw + Math.max(-sy, Math.min(sy, dy)));
		double wp = Math.max(pitchMin, Math.min(pitchMax, wantPitch)), dp = wp - cmdPitch, sp = pitchRate / 20.0;
		cmdPitch += Math.max(-sp, Math.min(sp, dp));
		dir(cmdYaw, cmdPitch, da);
		dir(wantYaw, wantPitch, db);
		return angleDeg(da[0], da[1], da[2], db[0], db[1], db[2]);
	}

	// ---- missile job ----

	/** A job can start: missiles aboard, idle, past the cooldown. */
	public boolean ready(long now, int missiles) {
		return missiles > 0 && state == IDLE && (coolUntil == Long.MIN_VALUE || now >= coolUntil);
	}

	public boolean busy() {
		return state != IDLE;
	}

	public void start(long now, long target) {
		state = AIMING;
		jobTarget = target;
		jobSince = now;
	}

	/** The barrel has been on the hull too long without a lock: give the job up. */
	public boolean aimTimedOut(long now) {
		return state == AIMING && now - jobSince > aimTimeout;
	}

	public void lockFailed(long now) {
		state = IDLE;
		lockFails++;
		coolUntil = now + failCool;
	}

	/** Launched at a hull {@code range} m away: guide for its time of flight plus a margin. */
	public void launched(long now, double range) {
		state = GUIDING;
		launched++;
		guideUntil = now + guideTicks(range);
	}

	public int guideTicks(double range) {
		return (int) Math.ceil(20.0 * Math.max(0.0, range) / missileSpeed) + guideExtra;
	}

	public boolean guideDone(long now) {
		return state == GUIDING && now >= guideUntil;
	}

	/** The guidance is over (arrived or timed out): the lock is to be dropped; the next launch waits {@code launchGap}. */
	public void end(long now) {
		state = IDLE;
		coolUntil = now + launchGap;
	}
}
