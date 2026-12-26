package com.yourname.radaraddon.ai.ground.gun;

/**
 * GV-9: lays a CBC cannon mount (TAOV structure turret) exactly the way TAOV's own cannon controller does
 * ({@code CannonControllerBlockEntity.tickRotation}, also {@code ShipGunAccess.lay}): yaw / pitch interface speed =
 * clamp(-100 · error / 20, ±100) on the mount's own angles ({@code taov$getYaw / taov$getPitch}, ship frame, the same convention as
 * {@link GroundGunFrame}: yaw = atan2(-x, z), pitch up), yaw less the hull's yaw rate, pitch speed negated when the gun's initial
 * direction is positive along X or negative along Y / Z ({@link #pitchFlip}). Why the signs hold: CBC turns {@code cannonYaw -= 0.0375 · yaw
 * speed} and {@code cannonPitch += 0.0375 · pitch speed · s} with s = +1 for exactly the directions this flips, so both errors shrink by
 * 0.1875 per tick. AI tanks additionally pass the yaw output through {@link #traverse} before it reaches CBC.
 */
public final class GroundMountServo {
	/** TAOV CannonControllerBlockEntity defaults (rotationSpeed, smoothAngle), as ShipGunAccess. */
	static final double ROT_SPEED = 100.0, SMOOTH = 20.0;

	double cmdYaw = Double.NaN, cmdPitch = Double.NaN;

	/** Setpoints for another native mount adapter; the existing TAOV rate law remains shared. */
	public void command(double yaw, double pitch) { cmdYaw=yaw;cmdPitch=pitch; }

	/** Interface speeds {yaw, pitch} for this tick from the mount's angles (deg); zero on an axis without a command. */
	public double[] step(double mountYaw, double mountPitch, double omegaYDeg, boolean pitchFlip) {
		double yaw = Double.isNaN(cmdYaw) ? 0.0 : rate(cmdYaw, mountYaw) - omegaYDeg;
		double pitch = Double.isNaN(cmdPitch) ? 0.0 : rate(cmdPitch, mountPitch);
		return new double[] {yaw, pitchFlip ? -pitch : pitch};
	}

	// Create convertToAngular = rpm * 0.3, CBC mount reduction = 1/8.
	private static final double DPS_PER_SPEED = 20.0 * 0.3 / 8.0;
	private long driveTick = Long.MIN_VALUE;
	private double drive;

	void stopTraverse() {
		drive = 0;
		driveTick = Long.MIN_VALUE;
	}

	/** AI only. Limit the actual interface output, including the hull correction. */
	double traverse(long tick, double requested, double mountYaw, double yawDps) {
		if (!Double.isFinite(requested) || !Double.isFinite(cmdYaw) || !Double.isFinite(mountYaw)
				|| !(yawDps > 0) || !Double.isFinite(yawDps)) {
			stopTraverse();
			return 0;
		}
		if (driveTick == tick) return drive;
		if (driveTick != tick - 1) drive = 0;
		driveTick = tick;
		double max = yawDps / DPS_PER_SPEED;
		double step = max / Math.ceil(144.0 / yawDps); // 6 ticks for T72, 14 for N1000
		double demand = Math.max(-max, Math.min(max, requested));
		// The two paths are nearly equal at the rear. Keep turning through heading jitter there.
		if (demand * drive < 0 && Math.abs(GroundGunFrame.wrap(cmdYaw - mountYaw)) > 177)
			demand = -demand;
		if (drive * demand < 0) {
			drive = Math.copySign(Math.max(0, Math.abs(drive) - step), drive);
		} else {
			// Preserve proportional braking near the setpoint, without drifting past it.
			drive = Math.copySign(Math.min(Math.abs(demand), Math.abs(drive) + step), demand);
		}
		return drive;
	}

	static double rate(double target, double current) {
		double v = -ROT_SPEED * GroundGunFrame.wrap(target - current) / SMOOTH;
		return v > ROT_SPEED ? ROT_SPEED : v < -ROT_SPEED ? -ROT_SPEED : v;
	}

	/** TAOV / CBC: (initial direction points along +) == (its axis is X) → the pitch speed is negated. Arguments: its step x / y / z. */
	public static boolean pitchFlip(int sx, int sy, int sz) {
		return (sx + sy + sz > 0) == (sx != 0);
	}
}
