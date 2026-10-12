package com.yourname.radaraddon.ai;

import net.minecraft.world.phys.Vec3;

/**
 * 敌机在后半球、朝我们飞、800 格内，算被咬尾。顶层类，勿写内部类型。
 */
public final class AiTailRead {

	private AiTailRead() {}

	public static boolean behind(Vec3 own, Vec3 nose, Vec3 target, Vec3 targetVel, double horiz) {
		if (own == null || target == null) return false;
		if (horiz < 40.0 || horiz > 800.0) return false;
		double dx = target.x - own.x;
		double dz = target.z - own.z;
		double dh = Math.hypot(dx, dz);
		if (dh < 1.0) return false;
		double nx = nose == null ? 0.0 : nose.x;
		double nz = nose == null ? 1.0 : nose.z;
		double nh = Math.hypot(nx, nz);
		if (nh < 1.0e-5) return false;
		nx /= nh;
		nz /= nh;
		double noseDot = nx * (dx / dh) + nz * (dz / dh);
		if (noseDot > -0.2) return false;
		if (targetVel == null) return false;
		double vh = Math.hypot(targetVel.x, targetVel.z);
		if (vh < 6.0) return false;
		double chase = (targetVel.x * (-dx) + targetVel.z * (-dz)) / (vh * dh);
		return chase > 0.35;
	}

	public static boolean slower(Vec3 ownVel, Vec3 targetVel) {
		if (targetVel == null) return false;
		double vh = Math.hypot(targetVel.x, targetVel.z);
		if (vh <= 8.0) return false;
		double ox = ownVel == null ? 0.0 : ownVel.x;
		double oz = ownVel == null ? 0.0 : ownVel.z;
		return Math.hypot(ox, oz) < vh * 0.82;
	}
}
