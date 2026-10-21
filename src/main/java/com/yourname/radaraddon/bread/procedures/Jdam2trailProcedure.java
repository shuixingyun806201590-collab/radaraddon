package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.guidance.JdamGpsSteer;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;

public class Jdam2trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double dis = 0;
		double dis_x = 0;
		double dis_y = 0;
		double dis_z = 0;
		double velocity = 0;
		double velocity2 = 0;
		double acosx = 0;
		double acosy = 0;
		double acosz = 0;
		double angle = 0;
		Entity target = null;
		immediatesourceentity.getPersistentData().putDouble("fadongji", (immediatesourceentity.getPersistentData().getDouble("fadongji") + 1));
		if (BombDropSafe.suppressGuidance(immediatesourceentity))
			return;
		if (immediatesourceentity.getPersistentData().getDouble("fadongji") >= 10
				&& LaserSpotGuidance.tryMitlGuide(world, immediatesourceentity, 3.0, 10.0)) {
			return;
		}
		if (com.yourname.radaraddon.guidance.GuidanceAuthority
				.shouldSkipBreadHoming(immediatesourceentity)) {
			return;
		}
		if (JdamGpsSteer.coordMode(immediatesourceentity)
				&& immediatesourceentity.getPersistentData().getDouble("fadongji") > 10) {
			JdamGpsSteer.steer(immediatesourceentity);
			return;
		}
		if (immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == false) {
			target = LaserSpotGuidance.resolvePreferredSpot(world, x, y, z, immediatesourceentity);
			if (!(target == null) && immediatesourceentity.getPersistentData().getDouble("fadongji") >= 10) {
				velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
				dis_x = target.getX() - immediatesourceentity.getX();
				dis_y = target.getY() - immediatesourceentity.getY();
				dis_z = target.getZ() - immediatesourceentity.getZ();
				dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
				angle = Math.toDegrees(Math.acos((dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / (dis * velocity)));
				if (angle <= 90) {
					com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, new Vec3((immediatesourceentity.getDeltaMovement().x() + (3 * (dis_x / dis) - immediatesourceentity.getDeltaMovement().x()) / Math.min(900 / angle, 10)),
							(immediatesourceentity.getDeltaMovement().y() + (3 * (dis_y / dis) - immediatesourceentity.getDeltaMovement().y()) / Math.min(900 / angle, 10)),
							(immediatesourceentity.getDeltaMovement().z() + (3 * (dis_z / dis) - immediatesourceentity.getDeltaMovement().z()) / Math.min(900 / angle, 10))));
				}
			}
		}
		if (immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == true) {
			dis_x = immediatesourceentity.getPersistentData().getDouble("target_x") - immediatesourceentity.getX();
			dis_y = immediatesourceentity.getPersistentData().getDouble("target_y") - immediatesourceentity.getY();
			dis_z = immediatesourceentity.getPersistentData().getDouble("target_z") - immediatesourceentity.getZ();
			dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
			velocity = Math.sqrt(immediatesourceentity.getDeltaMovement().x() * immediatesourceentity.getDeltaMovement().x() + immediatesourceentity.getDeltaMovement().y() * immediatesourceentity.getDeltaMovement().y()
					+ immediatesourceentity.getDeltaMovement().z() * immediatesourceentity.getDeltaMovement().z());
			angle = Math.toDegrees(Math.acos((dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / (dis * velocity)));
			if (immediatesourceentity.getPersistentData().getDouble("fadongji") > 10) {
				if (angle <= 90) {
					com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, new Vec3((immediatesourceentity.getDeltaMovement().x() + (3 * (dis_x / dis) - immediatesourceentity.getDeltaMovement().x()) / Math.min(900 / angle, 10)),
							(immediatesourceentity.getDeltaMovement().y() + (3 * (dis_y / dis) - immediatesourceentity.getDeltaMovement().y()) / Math.min(900 / angle, 10)),
							(immediatesourceentity.getDeltaMovement().z() + (3 * (dis_z / dis) - immediatesourceentity.getDeltaMovement().z()) / Math.min(900 / angle, 10))));
				}
			}
		}
	}
}
