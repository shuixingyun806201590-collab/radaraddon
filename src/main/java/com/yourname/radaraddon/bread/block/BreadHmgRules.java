package com.yourname.radaraddon.bread.block;

/**
 * Aim limits and reload counts for the mounted heavy machine gun. No Minecraft types, so the offline test can compile it.
 * Pitch is positive upward, unlike the player camera.
 */
public final class BreadHmgRules {
	public static final double YAW_MAX = 60;
	public static final double PITCH_DOWN = 15;
	public static final double PITCH_UP = 40;
	public static final int BELT = 100;
	public static final int RELOAD_TICKS = 60;
	public static final int TRIGGER_HOLD_TICKS = 10;
	/** Original muzzle height above the block bottom. Decompiled {@code fromY = y + 0.4}. */
	public static final double MUZZLE_Y = 0.4;
	public static final double MUZZLE_REACH = 1.6;

	private BreadHmgRules() {}

	public static double wrapYaw(double yaw) {
		double w = yaw % 360.0;
		if (w <= -180.0) w += 360.0;
		if (w > 180.0) w -= 360.0;
		return w;
	}

	public static double[] clampAim(double yawRel, double pitch) {
		double yaw = wrapYaw(yawRel);
		if (yaw > YAW_MAX) yaw = YAW_MAX;
		if (yaw < -YAW_MAX) yaw = -YAW_MAX;
		if (pitch > PITCH_UP) pitch = PITCH_UP;
		if (pitch < -PITCH_DOWN) pitch = -PITCH_DOWN;
		return new double[] { yaw, pitch };
	}

	/** Built-frame unit direction. facingYaw is {@code Direction.toYRot()} (north = 180). */
	public static double[] dir(float facingYaw, double yawRel, double pitch) {
		double yaw = Math.toRadians(facingYaw + yawRel);
		double p = Math.toRadians(pitch);
		double cp = Math.cos(p);
		return new double[] { -Math.sin(yaw) * cp, Math.sin(p), Math.cos(yaw) * cp };
	}

	/** Built-frame direction to aim relative to the block facing. */
	public static double[] relAim(double bx, double by, double bz, float facingYaw) {
		double horiz = Math.sqrt(bx * bx + bz * bz);
		double yaw = Math.toDegrees(Math.atan2(-bx, bz));
		double pitch = Math.toDegrees(Math.atan2(by, horiz));
		return new double[] { wrapYaw(yaw - facingYaw), pitch };
	}

	/** Muzzle relative to the block's bottom centre. Zero aim matches the decompiled muzzle. */
	public static double[] muzzleBuilt(float facingYaw, double aimYaw, double aimPitch) {
		double[] d = dir(facingYaw, aimYaw, aimPitch);
		return new double[] { d[0] * MUZZLE_REACH, MUZZLE_Y + d[1] * MUZZLE_REACH, d[2] * MUZZLE_REACH };
	}

	/** BREAD-HMG-2 card 3.3: spent case, built frame: {x, y, z} off the block's bottom centre, then {vx, vy, vz}, out of the gun's right side. */
	public static double[] ejectBuilt(float facingYaw, double aimYaw, double aimPitch) {
		double[] d = dir(facingYaw, aimYaw, aimPitch);
		double yaw = Math.toRadians(facingYaw + aimYaw);
		double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
		return new double[] { d[0] * EJECT_BACK + rx * EJECT_SIDE, MUZZLE_Y + d[1] * EJECT_BACK, d[2] * EJECT_BACK + rz * EJECT_SIDE,
				rx * EJECT_SPEED, EJECT_UP, rz * EJECT_SPEED };
	}

	public static final double EJECT_BACK = 0.2, EJECT_SIDE = 0.25, EJECT_SPEED = 0.15, EJECT_UP = 0.12;

	public static int reloadTake(int belt, int inGun, int inPlayer) {
		int need = BELT - Math.max(0, belt);
		if (need <= 0) return 0;
		int fromGun = Math.min(need, Math.max(0, inGun));
		int fromPlayer = Math.min(need - fromGun, Math.max(0, inPlayer));
		return fromGun + fromPlayer;
	}

	public static boolean mayFire(boolean redstone, boolean triggerHeld, int belt, boolean reloading, boolean hasOperator) {
		if (hasOperator) return triggerHeld && belt > 0 && !reloading;
		return redstone;
	}
}
