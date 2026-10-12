package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 小航弹 {@code LittlebombEntity} 落点：原版 AbstractArrow 积分，不是真空抛物线。
 * 出膛见 {@code BombDropSafe.finishDrop}（舰速 m/s÷20 + 下抛 0.32 + 挂向 0.12，重力开着）。
 * 飞行见 1.20.1 箭矢 tick：先按当前速度位移，再 ×0.99，再 vy−0.05。不拖 VS、无制导。
 * 顶层类，无内部类型。
 */
public final class DsLittleBombBallistics {

	/** AbstractArrow 空气阻力。 */
	public static final double AIR_DRAG = 0.99;
	/** AbstractArrow {@code 0.05F} 重力，每 tick。 */
	public static final double GRAVITY = 0.05;
	/** {@code BombDropSafe} 下抛。 */
	public static final double EJECT_DOWN = 0.32;
	/** {@code BombDropSafe} 沿挂架方向。 */
	public static final double HANG_TOSS = 0.12;
	/** 与 {@code BombDropSafe} 相同的每 tick 速度帽（格/tick）。 */
	public static final double VEL_CAP = 8.0;
	public static final double ALONG_SHORT = 12.0;
	public static final double ALONG_PAST = 8.0;
	private static final int MAX_TICKS = 240;

	private DsLittleBombBallistics() {
	}

	/**
	 * 预测落点沿进场方向相对目标：负=还够不着（短），正=已经越过。
	 * 仍在接近且落点刚到目标前（约 12 格内、越过不超过 8 格）才投。
	 */
	public static boolean shouldRelease(ServerLevel level, Object ship, Vec3 spawn, double tx, double ty, double tz) {
		if (level == null || spawn == null) {
			return false;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		Vec3 v = initialBlocksPerTick(ship, spawn);
		double along = alongTrackError(spawn.x, spawn.y, spawn.z, v.x, v.y, v.z, tx, ty, tz);
		if (!Double.isFinite(along)) {
			return false;
		}
		double hx = tx - spawn.x;
		double hz = tz - spawn.z;
		if (v.x * hx + v.z * hz <= 0.0) {
			return false;
		}
		if (along > ALONG_PAST) {
			return false;
		}
		return along >= -ALONG_SHORT;
	}

	public static Vec3 initialBlocksPerTick(Object ship, Vec3 spawn) {
		Vec3 down = new Vec3(0.0, -1.0, 0.0);
		if (ship != null) {
			Vec3 d = VS2ReflectionHelper.transformDirectionToWorld(ship, 0.0, -1.0, 0.0);
			if (d != null && d.lengthSqr() > 1.0e-10) {
				down = d.normalize();
			}
		}
		Vec3 hang = down;
		Vec3 shipBt = Vec3.ZERO;
		if (ship != null && spawn != null) {
			Vec3 ms = VS2ReflectionHelper.getPointWorldVelocity(ship, spawn);
			if (ms != null) {
				shipBt = ms.scale(1.0 / 20.0);
			}
			if (shipBt.lengthSqr() > VEL_CAP * VEL_CAP) {
				shipBt = shipBt.normalize().scale(VEL_CAP);
			}
		}
		return shipBt.add(down.scale(EJECT_DOWN)).add(hang.scale(HANG_TOSS));
	}

	public static double alongTrackError(double x, double y, double z, double vx, double vy, double vz,
			double tx, double ty, double tz) {
		double hx = tx - x;
		double hz = tz - z;
		double hn = Math.hypot(hx, hz);
		if (hn < 1.0e-4) {
			return Double.NaN;
		}
		hx /= hn;
		hz /= hn;
		double px = x;
		double py = y;
		double pz = z;
		double sx = vx;
		double sy = vy;
		double sz = vz;
		for (int i = 0; i < MAX_TICKS; i++) {
			double ny = py + sy;
			if (ny <= ty) {
				double frac = 0.0;
				if (Math.abs(sy) > 1.0e-8) {
					frac = (ty - py) / sy;
				}
				if (frac < 0.0) {
					frac = 0.0;
				}
				if (frac > 1.0) {
					frac = 1.0;
				}
				double ix = px + sx * frac;
				double iz = pz + sz * frac;
				return (ix - tx) * hx + (iz - tz) * hz;
			}
			px += sx;
			py = ny;
			pz += sz;
			sx *= AIR_DRAG;
			sy *= AIR_DRAG;
			sz *= AIR_DRAG;
			sy -= GRAVITY;
		}
		return Double.NaN;
	}

	public static Vec3 spawnBelow(Vec3 own) {
		if (own == null) {
			return Vec3.ZERO;
		}
		return new Vec3(own.x, own.y - 1.0, own.z);
	}
}
