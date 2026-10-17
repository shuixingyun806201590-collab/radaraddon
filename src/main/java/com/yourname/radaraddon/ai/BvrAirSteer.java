package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.radar.RadarTerrainLos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * BVR 飞控：巡航高度、地形前视、保距。顶层类，勿塞进 BE。
 */
public final class BvrAirSteer {

	public static final double SEA = 63.0;
	public static final double SEA_CLEAR = 18.0;
	public static final double TERRAIN_PAD = 16.0;
	public static final double MIN_FLOOR = 78.0;
	public static final double CRUISE_ABOVE = 88.0;
	public static final double STANDOFF = 480.0;
	public static final double TOO_CLOSE = 300.0;
	public static final double TOO_FAR = 720.0;
	public static final double CRUISE_SPEED = 48.0;
	public static final double BREAK_SPEED = 58.0;
	public static final double COOL_SPEED = 52.0;

	private BvrAirSteer() {}

	public static double speed(BvrAirPhase phase) {
		if (phase == BvrAirPhase.BREAK) return BREAK_SPEED;
		if (phase == BvrAirPhase.COOL) return COOL_SPEED;
		return CRUISE_SPEED;
	}

	public static Vec3 aim(ServerLevel sl, Vec3 own, Vec3 nose, BvrAirPhase phase,
						   double tx, double ty, double tz, int breakSign, double holdRange) {
		return aim(sl, own, nose, phase, tx, ty, tz, breakSign, holdRange, 0);
	}

	public static Vec3 aim(ServerLevel sl, Vec3 own, Vec3 nose, BvrAirPhase phase,
						   double tx, double ty, double tz, int breakSign, double holdRange, int shape) {
		return aim(sl, own, nose, phase, tx, ty, tz, breakSign, holdRange, shape, 0);
	}

	public static Vec3 aim(ServerLevel sl, Vec3 own, Vec3 nose, BvrAirPhase phase,
						   double tx, double ty, double tz, int breakSign, double holdRange,
						   int shape, int laneDeg) {
		if (own == null) return new Vec3(0.0, 0.2, 1.0);
		Vec3 n = nose == null ? new Vec3(0.0, 0.0, 1.0) : nose;
		double nx = n.x;
		double nz = n.z;
		double nh = Math.sqrt(nx * nx + nz * nz);
		if (nh < 1.0e-5) {
			nx = 0.0;
			nz = 1.0;
			nh = 1.0;
		} else {
			nx /= nh;
			nz /= nh;
		}

		Vec3 horiz;
		if (shape == 2) {
			horiz = crankHoriz(own, nx, nz, tx, tz, breakSign, 30.0);
		} else if (shape == 1) {
			horiz = crankHoriz(own, nx, nz, tx, tz, breakSign, 45.0);
		} else if (shape == 3) {
			int sgn = laneDeg >= 0 ? 1 : -1;
			double deg = Math.abs(laneDeg);
			if (deg < 1.0) deg = 25.0;
			horiz = crankHoriz(own, nx, nz, tx, tz, sgn, deg);
		} else if (shape == 4) {
			horiz = pursuitHoriz(own, nx, nz, tx, tz);
		} else if (shape == 5) {
			horiz = crankHoriz(own, nx, nz, tx, tz, breakSign, 55.0);
		} else if (shape == 6) {
			horiz = breakHoriz(own, nx, nz, tx, tz, breakSign);
		} else if (shape == 7) {
			horiz = crankHoriz(own, nx, nz, tx, tz, breakSign, 40.0);
		} else if (phase == BvrAirPhase.BREAK) {
			horiz = breakHoriz(own, nx, nz, tx, tz, breakSign);
		} else if (phase == BvrAirPhase.COOL) {
			horiz = coolHoriz(own, nx, nz, tx, tz, breakSign);
		} else if (phase == BvrAirPhase.FIRE) {
			horiz = pursuitHoriz(own, nx, nz, tx, tz);
		} else if (phase == BvrAirPhase.WARM || phase == BvrAirPhase.WATCH) {
			horiz = standoffHoriz(own, nx, nz, tx, tz, breakSign, holdRange);
		} else {
			horiz = new Vec3(nx, 0.0, nz);
		}

		double hx = horiz.x;
		double hz = horiz.z;
		double hl = Math.sqrt(hx * hx + hz * hz);
		if (hl < 1.0e-5) {
			hx = nx;
			hz = nz;
			hl = 1.0;
		} else {
			hx /= hl;
			hz /= hl;
		}

		double floor = AiAltitude.floorAhead(sl, own.x, own.z, hx, hz, nx, nz);
		double cruiseY = floor + CRUISE_ABOVE;
		if (cruiseY > AiAltitude.CEILING) cruiseY = AiAltitude.CEILING;

		double wantY = cruiseY;
		if (shape == 1) {
			wantY = cruiseY;
		} else if (shape == 4) {
			wantY = Math.min(AiAltitude.CEILING, own.y + 40.0);
		} else if (shape == 5) {
			wantY = Math.max(cruiseY, own.y + 14.0);
		} else if (phase == BvrAirPhase.BREAK) {
			wantY = Math.max(floor + AiAltitude.PERCH, own.y);
			if (own.y < floor + 28.0) wantY = cruiseY;
		} else if (phase == BvrAirPhase.COOL) {
			wantY = Math.min(AiAltitude.CEILING, cruiseY + 12.0);
		}

		double dy = (wantY - own.y) * 0.045;
		if ((shape == 4 || shape == 5) && own.y < wantY - 2.0 && dy < 0.22) dy = 0.28;
		dy = AiAltitude.pitch(own.y, floor, dy);

		Vec3 dir = new Vec3(hx, dy, hz);
		double len = dir.length();
		if (len < 1.0e-6) return new Vec3(hx, 0.2, hz);
		return dir.scale(1.0 / len);
	}

	public static double floorY(ServerLevel sl, double x, double z, double nx, double nz) {
		double terrain = SEA;
		if (sl != null) {
			int h0 = RadarTerrainLos.sampleHintHeight(sl, x, z, (int) SEA);
			if (h0 != Integer.MIN_VALUE) terrain = Math.max(terrain, h0);
			int[] dist = {24, 64, 120, 200};
			for (int d : dist) {
				int h = RadarTerrainLos.sampleHintHeight(sl, x + nx * d, z + nz * d, (int) SEA);
				if (h != Integer.MIN_VALUE) terrain = Math.max(terrain, h);
			}
		}
		double floor = Math.max(SEA + SEA_CLEAR, terrain + TERRAIN_PAD);
		if (floor < MIN_FLOOR) floor = MIN_FLOOR;
		return floor;
	}

	private static Vec3 pursuitHoriz(Vec3 own, double nx, double nz, double tx, double tz) {
		double dx = tx - own.x;
		double dz = tz - own.z;
		double horiz = Math.sqrt(dx * dx + dz * dz);
		if (horiz < 1.0e-3) return new Vec3(nx, 0.0, nz);
		return new Vec3(dx / horiz, 0.0, dz / horiz);
	}

	private static Vec3 crankHoriz(Vec3 own, double nx, double nz, double tx, double tz, int sign, double deg) {
		double dx = tx - own.x;
		double dz = tz - own.z;
		double horiz = Math.sqrt(dx * dx + dz * dz);
		double bx = horiz < 1.0e-3 ? nx : dx / horiz;
		double bz = horiz < 1.0e-3 ? nz : dz / horiz;
		double a = Math.toRadians(deg * (sign >= 0 ? 1.0 : -1.0));
		double c = Math.cos(a);
		double s = Math.sin(a);
		return new Vec3(bx * c - bz * s, 0.0, bx * s + bz * c);
	}

	private static Vec3 standoffHoriz(Vec3 own, double nx, double nz, double tx, double tz, int breakSign, double holdRange) {
		double dx = tx - own.x;
		double dz = tz - own.z;
		double horiz = Math.sqrt(dx * dx + dz * dz);
		int sign = breakSign >= 0 ? 1 : -1;
		if (horiz < 1.0e-3) {
			return new Vec3(nx, 0.0, nz);
		}
		double bx = dx / horiz;
		double bz = dz / horiz;
		double lx = -bz * sign;
		double lz = bx * sign;
		double farLine = holdRange > 1.0 ? holdRange * 1.08 : TOO_FAR;
		double closeLine = holdRange > 1.0 ? holdRange * 0.72 : TOO_CLOSE;
		double holdLine = holdRange > 1.0 ? holdRange : STANDOFF;
		if (horiz < 220.0) {
			return new Vec3(-bx, 0.0, -bz);
		}
		if (holdRange < 360.0) {
			if (horiz > farLine) return new Vec3(bx, 0.0, bz);
			if (horiz < closeLine) return new Vec3(-bx, 0.0, -bz);
			return new Vec3(nx, 0.0, nz);
		}
		if (horiz > farLine) {
			return new Vec3(bx * 0.98 + lx * 0.08, 0.0, bz * 0.98 + lz * 0.08);
		}
		if (horiz < closeLine) {
			return new Vec3(-bx * 0.92 + lx * 0.18, 0.0, -bz * 0.92 + lz * 0.18);
		}
		if (horiz < holdLine) {
			return new Vec3(-bx * 0.35 + lx * 0.22, 0.0, -bz * 0.35 + lz * 0.22);
		}
		return new Vec3(bx * 0.55 + lx * 0.16, 0.0, bz * 0.55 + lz * 0.16);
	}

	private static Vec3 breakHoriz(Vec3 own, double nx, double nz, double tx, double tz, int breakSign) {
		double dx = tx - own.x;
		double dz = tz - own.z;
		double horiz = Math.sqrt(dx * dx + dz * dz);
		int sign = breakSign >= 0 ? 1 : -1;
		double bx;
		double bz;
		if (horiz < 1.0e-3) {
			bx = nx;
			bz = nz;
		} else {
			bx = dx / horiz;
			bz = dz / horiz;
		}
		double lx = -bz * sign;
		double lz = bx * sign;
		if (horiz < TOO_CLOSE) {
			return new Vec3(-bx * 0.35 + lx * 0.94, 0.0, -bz * 0.35 + lz * 0.94);
		}
		return new Vec3(lx * 0.97 - bx * 0.12, 0.0, lz * 0.97 - bz * 0.12);
	}

	/** 弹药 CD：拉高、侧向切出，近了再拉开，不像 39 那样扎下去。 */
	private static Vec3 coolHoriz(Vec3 own, double nx, double nz, double tx, double tz, int breakSign) {
		double dx = tx - own.x;
		double dz = tz - own.z;
		double horiz = Math.sqrt(dx * dx + dz * dz);
		int sign = breakSign >= 0 ? 1 : -1;
		double bx;
		double bz;
		if (horiz < 1.0e-3) {
			bx = nx;
			bz = nz;
		} else {
			bx = dx / horiz;
			bz = dz / horiz;
		}
		double lx = -bz * sign;
		double lz = bx * sign;
		if (horiz < TOO_CLOSE) {
			return new Vec3(-bx * 0.72 + lx * 0.62, 0.0, -bz * 0.72 + lz * 0.62);
		}
		if (horiz < STANDOFF) {
			return new Vec3(-bx * 0.22 + lx * 0.96, 0.0, -bz * 0.22 + lz * 0.96);
		}
		return new Vec3(lx * 0.88 - bx * 0.18, 0.0, lz * 0.88 - bz * 0.18);
	}
}
