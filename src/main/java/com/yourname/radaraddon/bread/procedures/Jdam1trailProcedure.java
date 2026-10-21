package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.guidance.JdamGpsSteer;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;

/**
 * JDAM-1：吊舱开激光跟瞄准点；精确制导任务走 GPS。
 */
public class Jdam1trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		immediatesourceentity.getPersistentData().putDouble("fadongji", (immediatesourceentity.getPersistentData().getDouble("fadongji") + 1));
		if (BombDropSafe.suppressGuidance(immediatesourceentity)
				|| immediatesourceentity.getPersistentData().getDouble("fadongji") < 10)
			return;

		if (LaserSpotGuidance.tryMitlGuide(world, immediatesourceentity, 3.0, 10.0))
			return;

		if (com.yourname.radaraddon.guidance.GuidanceAuthority
				.shouldSkipBreadHoming(immediatesourceentity))
			return;

		if (JdamGpsSteer.coordMode(immediatesourceentity)) {
			JdamGpsSteer.steer(immediatesourceentity);
			return;
		}

		var target = LaserSpotGuidance.resolvePreferredSpot(world, x, y, z, immediatesourceentity);
		if (target == null)
			return;
		Vec3 vel = immediatesourceentity.getDeltaMovement();
		double velocity = vel.length();
		if (velocity <= 1.0E-3)
			return;
		double dis_x = target.getX() - immediatesourceentity.getX();
		double dis_y = target.getY() - immediatesourceentity.getY();
		double dis_z = target.getZ() - immediatesourceentity.getZ();
		double dis = Math.sqrt(dis_x * dis_x + dis_y * dis_y + dis_z * dis_z);
		if (dis <= 1.0E-3)
			return;
		double cos = (dis_x * vel.x + dis_y * vel.y + dis_z * vel.z) / (dis * velocity);
		cos = Mth.clamp(cos, -1.0, 1.0);
		double angle = Math.toDegrees(Math.acos(cos));
		if (angle <= 90) {
			double turn = Math.min(900 / Math.max(angle, 1.0), 10.0);
			com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, new Vec3(
					vel.x + (3 * (dis_x / dis) - vel.x) / turn,
					vel.y + (3 * (dis_y / dis) - vel.y) / turn,
					vel.z + (3 * (dis_z / dis) - vel.z) / turn));
		}
	}
}
