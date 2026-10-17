package com.yourname.radaraddon.ai;

import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * 有时飞到目标另一侧一个固定点。角度在 0 到 180 度里随机，不是每拍跟着目标转。
 * 顶层类，勿写内部类型。
 */
public final class AiAttackShift {

	public static final int DRY_TICKS = 160;
	public static final int NOSE_DOWN_TICKS = 20;
	public static final float CHANCE = 0.34F;

	private AiAttackShift() {}

	public static boolean roll(RandomSource random) {
		return random != null && random.nextFloat() < CHANCE;
	}

	public static double rollDeg(RandomSource random) {
		if (random == null) return 60.0;
		return random.nextDouble() * 180.0;
	}

	public static Vec3 point(Vec3 own, double tx, double tz, double cruiseY, double deg, int sign) {
		double dx = own == null ? 1.0 : own.x - tx;
		double dz = own == null ? 0.0 : own.z - tz;
		double horiz = Math.hypot(dx, dz);
		double range = horiz;
		if (range > 1100.0) range = 900.0;
		if (range < 80.0) range = 80.0;
		double turn = deg;
		if (turn < 0.0) turn = 0.0;
		if (turn > 180.0) turn = 180.0;
		double bearing = Math.atan2(dz, dx);
		double side = sign >= 0 ? 1.0 : -1.0;
		double a = bearing + Math.toRadians(turn) * side;
		double y = cruiseY;
		if (y > AiAltitude.CEILING) y = AiAltitude.CEILING;
		return new Vec3(tx + Math.cos(a) * range, y, tz + Math.sin(a) * range);
	}

	public static boolean giveUp(int age, double rangeNow, double rangeAtStart) {
		if (age > 100) return true;
		if (rangeNow > 1400.0) return true;
		return rangeAtStart > 0.0 && rangeNow > rangeAtStart + 120.0;
	}

	public static boolean arrived(Vec3 own, double sx, double sz, double from, double tx, double tz, double needDeg) {
		if (own == null) return false;
		if (Math.hypot(own.x - sx, own.z - sz) < 80.0) return true;
		double now = AiAttackLane.bearing(own.x, own.z, tx, tz);
		double d = Math.atan2(Math.sin(now - from), Math.cos(now - from));
		return Math.abs(d) >= Math.toRadians(needDeg);
	}
}
