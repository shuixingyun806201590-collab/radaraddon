package com.yourname.radaraddon.ai;

import net.minecraft.world.phys.Vec3;

/**
 * 空战这一拍的方位和能量。顶层类，勿写成飞控的内部类型。
 */
public final class FighterGeometry {

	public static final int HOT = 1;
	public static final int COLD = 2;
	public static final int BEAM = 3;

	public final int aspect;
	public final double altDelta;
	public final double closure;
	public final boolean slow;
	public final boolean bothSlow;
	public final boolean climbing;
	public final double noseDot;

	private FighterGeometry(int aspect, double altDelta, double closure, boolean slow, boolean bothSlow,
							boolean climbing, double noseDot) {
		this.aspect = aspect;
		this.altDelta = altDelta;
		this.closure = closure;
		this.slow = slow;
		this.bothSlow = bothSlow;
		this.climbing = climbing;
		this.noseDot = noseDot;
	}

	public static FighterGeometry of(Vec3 own, Vec3 nose, Vec3 target, Vec3 targetVel, Vec3 ownVel, double closure) {
		if (own == null || target == null) {
			return new FighterGeometry(BEAM, 0.0, closure, false, false, false, 0.0);
		}
		Vec3 tv = targetVel == null ? Vec3.ZERO : targetVel;
		Vec3 ov = ownVel == null ? Vec3.ZERO : ownVel;
		double toX = own.x - target.x;
		double toZ = own.z - target.z;
		double toH = Math.hypot(toX, toZ);
		double vx = tv.x;
		double vz = tv.z;
		double vh = Math.hypot(vx, vz);
		int aspect = BEAM;
		if (toH > 1.0 && vh > 6.0) {
			double dot = (vx * toX + vz * toZ) / (vh * toH);
			if (dot > 0.5) aspect = HOT;
			else if (dot < -0.34) aspect = COLD;
		}
		double nx = nose == null ? 0.0 : nose.x;
		double ny = nose == null ? 0.0 : nose.y;
		double nz = nose == null ? 1.0 : nose.z;
		double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
		double noseDot = 0.0;
		double dx = target.x - own.x;
		double dy = target.y - own.y;
		double dz = target.z - own.z;
		double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (nl > 1.0e-4 && dl > 1.0) {
			noseDot = (nx * dx + ny * dy + nz * dz) / (nl * dl);
		}
		double ownH = Math.hypot(ov.x, ov.z);
		boolean slow = vh > 8.0 && ownH < vh * 0.82;
		boolean bothSlow = ownH < 18.0 && vh < 18.0;
		boolean climbing = tv.y > 2.0 && target.y > own.y + 8.0;
		return new FighterGeometry(aspect, target.y - own.y, closure, slow, bothSlow, climbing, noseDot);
	}
}
