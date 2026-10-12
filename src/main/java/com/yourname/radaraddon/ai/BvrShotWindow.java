package com.yourname.radaraddon.ai;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 空空发射窗口：机头对准才放，初速沿目标视线，避免机动中把弹打进海里。
 * 顶层类，勿写内部类型。
 */
public final class BvrShotWindow {

	public static final int FAR_STABLE = 20;

	private static final double NOSE_COS = Math.cos(Math.toRadians(18.0));

	private BvrShotWindow() {}

	/** 连续稳定解。这一拍不成立就清零，不能靠「已经下了纯追击」空转。 */
	public static int step(int ticks, boolean stable) {
		if (!stable) return 0;
		if (ticks < 0) return 1;
		return ticks + 1;
	}

	public static boolean noseOn(Vec3 own, Vec3 nose, Vec3 target) {
		if (own == null || nose == null || target == null) return false;
		if (nose.lengthSqr() < 1.0e-6) return false;
		Vec3 n = nose.normalize();
		if (n.y < -0.05) return false;
		Vec3 to = target.subtract(own);
		if (to.lengthSqr() < 4.0) return false;
		return n.dot(to.normalize()) >= NOSE_COS;
	}

	/** 沿视线出手。几乎水平时略抬头，免得重力先把弹按进海里。 */
	public static Vec3 launchDir(Vec3 own, Vec3 target) {
		if (own == null || target == null) return new Vec3(0.0, 0.15, 1.0);
		Vec3 to = target.subtract(own);
		double len = to.length();
		if (len < 0.05) return new Vec3(0.0, 0.15, 1.0);
		double x = to.x / len;
		double y = to.y / len;
		double z = to.z / len;
		if (y < 0.0) {
			if (y < 0.20) y = 0.20;
		} else if (y < 0.12) {
			y = 0.12;
		}
		double h = Math.sqrt(x * x + z * z);
		if (h < 1.0e-4) return new Vec3(0.0, y >= 0 ? 1.0 : -1.0, 0.0);
		double scale = Math.sqrt(Math.max(0.0, 1.0 - y * y)) / h;
		return new Vec3(x * scale, y, z * scale);
	}

	public static void lookAlong(Entity missile, Vec3 dir) {
		if (missile == null || dir == null || dir.lengthSqr() < 1.0e-8) return;
		Vec3 u = dir.normalize();
		float yaw = (float) (Mth.atan2(-u.x, u.z) * Mth.RAD_TO_DEG);
		float pitch = (float) (Mth.atan2(-u.y, Math.sqrt(u.x * u.x + u.z * u.z)) * Mth.RAD_TO_DEG);
		missile.setYRot(yaw);
		missile.setXRot(pitch);
		missile.yRotO = yaw;
		missile.xRotO = pitch;
	}
}
