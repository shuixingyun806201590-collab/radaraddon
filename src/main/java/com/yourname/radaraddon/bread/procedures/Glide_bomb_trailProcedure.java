package com.yourname.radaraddon.bread.procedures;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.guidance.JdamGpsSteer;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;

/**
 * 滑翔炸弹：10 tick 后关箭矢重力、每 tick 微下坠 0.01；
 * 吊舱开激光时跟瞄准点，否则坐标模式且 FOV≤90° 以指令速度 2 转向目标。
 */
public class Glide_bomb_trailProcedure {
	private static final double FOV_DEG = 90.0;
	private static final double CMD_SPEED = 2.0;

	public static void execute(Entity bomb) {
		if (bomb == null)
			return;
		bomb.getPersistentData().putDouble("fadongji", bomb.getPersistentData().getDouble("fadongji") + 1);
		if (BombDropSafe.suppressGuidance(bomb))
			return;
		if (bomb.getPersistentData().getDouble("fadongji") <= 10)
			return;

		if (com.yourname.radaraddon.eo.OpticalWeaponService.guide(bomb)) return;

		bomb.setNoGravity(true);
		bomb.push(0.0, -0.01, 0.0);

		if (LaserSpotGuidance.tryMitlAfterOptical(bomb.level(), bomb, CMD_SPEED, 10.0))
			return;

		if (com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(bomb))
			return;

		if (!JdamGpsSteer.coordMode(bomb))
			return;

		double dx = bomb.getPersistentData().getDouble("target_x") - bomb.getX();
		double dy = bomb.getPersistentData().getDouble("target_y") - bomb.getY();
		double dz = bomb.getPersistentData().getDouble("target_z") - bomb.getZ();
		double dis = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dis < 0.4)
			return;
		Vec3 vel = bomb.getDeltaMovement();
		double speed = vel.length();
		if (speed <= 1.0E-3) {
			com.yourname.radaraddon.munition.ServerVel.set(bomb, new Vec3(CMD_SPEED * dx / dis, CMD_SPEED * dy / dis, CMD_SPEED * dz / dis));
			return;
		}
		double cos = Mth.clamp((dx * vel.x + dy * vel.y + dz * vel.z) / (dis * speed), -1.0, 1.0);
		double angle = Math.toDegrees(Math.acos(cos));
		if (angle > FOV_DEG)
			return;
		double turn = Math.min(900.0 / Math.max(angle, 1.0), 10.0);
		com.yourname.radaraddon.munition.ServerVel.set(bomb, new Vec3(
				vel.x + (CMD_SPEED * (dx / dis) - vel.x) / turn,
				vel.y + (CMD_SPEED * (dy / dis) - vel.y) / turn,
				vel.z + (CMD_SPEED * (dz / dis) - vel.z) / turn));
	}
}
