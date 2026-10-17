package com.yourname.radaraddon.ai;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 空战走线。TAOV 只收朝向和速度，所以每个动作都是瞄准点偏移加俯仰。
 * 顶层类，勿写内部类型，勿对枚举做 switch。
 */
public final class FighterManeuver {

	public static final int LEAD = 1;
	public static final int PURE = 2;
	public static final int LAG = 3;
	public static final int HIGH_YOYO = 4;
	public static final int LOW_YOYO = 5;
	public static final int CRANK = 6;
	public static final int CRANK_WIDE = 7;
	public static final int NOTCH = 8;
	public static final int SEPARATE = 9;
	public static final int OFFSET = 10;
	public static final int IMMELMANN = 11;
	public static final int SPLIT_S = 12;
	public static final int SCISSOR = 13;
	public static final int LANE = 14;
	public static final int STRAFE = 15;
	public static final int CLIMB = 16;
	/** 三九线：目标放在正侧方，平飞或爬升，不压头。 */
	public static final int BEAM = 17;

	private FighterManeuver() {}

	public static double speed(int move) {
		if (move == NOTCH || move == SEPARATE || move == SPLIT_S) return 58.0;
		if (move == HIGH_YOYO || move == IMMELMANN || move == CLIMB) return 44.0;
		if (move == CRANK || move == CRANK_WIDE || move == OFFSET || move == LANE || move == STRAFE || move == BEAM) return 52.0;
		return 48.0;
	}

	public static Vec3 aim(ServerLevel sl, Vec3 own, Vec3 nose, Vec3 target, Vec3 vel,
						   int move, int sign, double floor) {
		return aim(sl, own, nose, target, vel, move, sign, floor, 0);
	}

	public static Vec3 aim(ServerLevel sl, Vec3 own, Vec3 nose, Vec3 target, Vec3 vel,
						   int move, int sign, double floor, int laneDeg) {
		if (own == null) return new Vec3(0.0, 0.2, 1.0);
		Vec3 n = nose == null ? new Vec3(0.0, 0.0, 1.0) : nose;
		double nx = n.x;
		double nz = n.z;
		double nh = Math.hypot(nx, nz);
		if (nh < 1.0e-5) {
			nx = 0.0;
			nz = 1.0;
		} else {
			nx /= nh;
			nz /= nh;
		}
		Vec3 tgt = target == null ? own.add(nx * 16.0, 0.0, nz * 16.0) : target;
		Vec3 v = vel == null ? Vec3.ZERO : vel;
		int side = sign >= 0 ? 1 : -1;
		double dx = tgt.x - own.x;
		double dz = tgt.z - own.z;
		double horiz = Math.hypot(dx, dz);
		double bx = horiz < 1.0e-3 ? nx : dx / horiz;
		double bz = horiz < 1.0e-3 ? nz : dz / horiz;

		double ax;
		double az;
		double wantY = floor + BvrAirSteer.CRUISE_ABOVE;
		if (move == LEAD) {
			ax = bx * horiz + v.x * 20.0;
			az = bz * horiz + v.z * 20.0;
		} else if (move == LAG || move == HIGH_YOYO) {
			ax = bx * horiz - v.x * 28.0;
			az = bz * horiz - v.z * 28.0;
			if (move == HIGH_YOYO) wantY = own.y + 36.0;
		} else if (move == SCISSOR) {
			ax = bx * horiz - v.x * 28.0;
			az = bz * horiz - v.z * 28.0;
			Vec3 off = rotate(ax, az, 25.0 * side);
			ax = off.x;
			az = off.z;
		} else if (move == LOW_YOYO) {
			ax = bx * horiz + v.x * 16.0;
			az = bz * horiz + v.z * 16.0;
			wantY = Math.max(floor + AiAltitude.PERCH, own.y - 10.0);
		} else if (move == CRANK) {
			Vec3 off = rotate(bx, bz, 40.0 * side);
			ax = off.x;
			az = off.z;
		} else if (move == CRANK_WIDE) {
			Vec3 off = rotate(bx, bz, 50.0 * side);
			ax = off.x;
			az = off.z;
		} else if (move == NOTCH || move == BEAM) {
			Vec3 off = rotate(bx, bz, 90.0 * side);
			ax = off.x;
			az = off.z;
			wantY = Math.max(floor + AiAltitude.PERCH, own.y + 6.0);
		} else if (move == OFFSET) {
			Vec3 off = rotate(bx, bz, 30.0 * side);
			ax = off.x;
			az = off.z;
			wantY = own.y + (side > 0 ? 8.0 : -6.0);
		} else if (move == LANE) {
			Vec3 off = rotate(bx, bz, laneDeg);
			ax = off.x;
			az = off.z;
			wantY = own.y + 8.0;
		} else if (move == STRAFE) {
			Vec3 off = rotate(bx, bz, 55.0 * side);
			ax = off.x;
			az = off.z;
			wantY = Math.max(floor + 16.0, own.y + 14.0);
		} else if (move == CLIMB) {
			ax = bx;
			az = bz;
			wantY = own.y + 40.0;
		} else if (move == IMMELMANN) {
			ax = nx;
			az = nz;
			wantY = own.y + 36.0;
		} else if (move == SPLIT_S) {
			ax = -bx;
			az = -bz;
			wantY = Math.max(floor + AiAltitude.PERCH, own.y + 8.0);
		} else if (move == SEPARATE) {
			ax = -bx * 40.0 - v.x * 10.0;
			az = -bz * 40.0 - v.z * 10.0;
			wantY = floor + BvrAirSteer.CRUISE_ABOVE + 8.0;
		} else {
			ax = bx;
			az = bz;
		}

		double hl = Math.hypot(ax, az);
		if (hl < 1.0e-5) {
			ax = nx;
			az = nz;
		} else {
			ax /= hl;
			az /= hl;
		}
		if (wantY < floor + AiAltitude.PERCH) wantY = floor + AiAltitude.PERCH;
		if (wantY > AiAltitude.CEILING) wantY = AiAltitude.CEILING;
		double dy = (wantY - own.y) * 0.045;
		if (move == IMMELMANN && dy < 0.55) dy = 0.62;
		if ((move == STRAFE || move == CLIMB || move == BEAM) && own.y < wantY - 2.0 && dy < 0.22) dy = 0.28;
		dy = AiAltitude.pitch(own.y, floor, dy);
		Vec3 dir = new Vec3(ax, dy, az);
		double len = dir.length();
		if (len < 1.0e-6) return new Vec3(ax, 0.2, az);
		return dir.scale(1.0 / len);
	}

	private static Vec3 rotate(double x, double z, double deg) {
		double a = Math.toRadians(deg);
		double c = Math.cos(a);
		double s = Math.sin(a);
		return new Vec3(x * c - z * s, 0.0, x * s + z * c);
	}
}
