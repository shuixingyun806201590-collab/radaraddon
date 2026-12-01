package com.yourname.radaraddon.ai.ground.gun;

/**
 * GV-9: lays a CBC cannon mount (TAOV structure turret) exactly the way TAOV's own cannon controller does
 * ({@code CannonControllerBlockEntity.tickRotation}, also {@code ShipGunAccess.lay}): yaw / pitch interface speed =
 * clamp(-100 · error / 20, ±100) on the mount's own angles ({@code taov$getYaw / taov$getPitch}, ship frame, the same convention as
 * {@link GroundGunFrame}: yaw = atan2(-x, z), pitch up), yaw less the hull's yaw rate, pitch speed negated when the gun's initial
 * direction is positive along X or negative along Y / Z ({@link #pitchFlip}). Why the signs hold: CBC turns {@code cannonYaw -= 0.0375 · yaw
 * speed} and {@code cannonPitch += 0.0375 · pitch speed · s} with s = +1 for exactly the directions this flips, so both errors shrink by
 * 0.1875 per tick. Pure Java, top-level class.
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

	static double rate(double target, double current) {
		double v = -ROT_SPEED * GroundGunFrame.wrap(target - current) / SMOOTH;
		return v > ROT_SPEED ? ROT_SPEED : v < -ROT_SPEED ? -ROT_SPEED : v;
	}

	/** TAOV / CBC: (initial direction points along +) == (its axis is X) → the pitch speed is negated. Arguments: its step x / y / z. */
	public static boolean pitchFlip(int sx, int sy, int sz) {
		return (sx + sy + sz > 0) == (sx != 0);
	}
}
