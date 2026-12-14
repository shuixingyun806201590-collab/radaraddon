package com.yourname.radaraddon.limb;

import net.minecraft.world.phys.Vec3;

final class ClawSuspension {
	private ClawSuspension() {}

	static Vec3 goal(int k, Vec3 f, Vec3 suspendedGoal, Vec3 center, Vec3 mount, Vec3 point, double reach) {
		int fw=(k&1)-((k>>1)&1), rt=((k>>3)&1)-((k>>2)&1), up=((k>>4)&1)-((k>>5)&1);
		Vec3 step=new Vec3(f.x*fw-f.z*rt,up,f.z*fw+f.x*rt).normalize().scale(0.19);
		Vec3 offset=suspendedGoal.add(step).subtract(center);
		if (offset.length()>1.45) offset=offset.normalize().scale(1.45);
		Vec3 radial=mount.add(offset).subtract(point);
		double limit=Math.max(0.5,reach*0.94);
		if (radial.length()>limit) radial=radial.normalize().scale(limit);
		return center.add(point.add(radial).subtract(mount));
	}

	static double bias() {
		return 9.81/(LimbTentacleAnchor.OMEGA*LimbTentacleAnchor.OMEGA);
	}
}
