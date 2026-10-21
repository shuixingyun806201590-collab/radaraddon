package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.guidance.JdamGpsSteer;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * 钻地弹：开激光跟吊舱瞄准点；否则 GPS。穿甲开始后不再改舵。
 */
public class EarthpenetratorbombtrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity bomb) {
		if (bomb == null) {
			return;
		}
		if (world instanceof Level lvl && !VS2ReflectionHelper.isLiveMinecraftLevel(lvl)) {
			return;
		}
		bomb.getPersistentData().putDouble("fadongji", bomb.getPersistentData().getDouble("fadongji") + 1);
		if (bomb.getPersistentData().getBoolean("radaraddon_ep_boom")) {
			return;
		}
		if (bomb.getPersistentData().contains("radaraddon_ep_budget")
				&& bomb.getPersistentData().getFloat("radaraddon_ep_budget") < 6.99F) {
			return;
		}
		if (BombDropSafe.suppressGuidance(bomb)
				|| bomb.getPersistentData().getDouble("fadongji") < 10) {
			return;
		}
		if (LaserSpotGuidance.tryMitlGuide(world, bomb, 3.0, 10.0)) {
			return;
		}
		if (com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(bomb)) {
			return;
		}
		if (JdamGpsSteer.coordMode(bomb)) {
			JdamGpsSteer.steer(bomb);
			return;
		}
		var target = LaserSpotGuidance.resolvePreferredSpot(world, x, y, z, bomb);
		if (target == null) {
			return;
		}
		Vec3 vel = bomb.getDeltaMovement();
		double velocity = vel.length();
		if (velocity <= 1.0E-3) {
			return;
		}
		double dis_x = target.getX() - bomb.getX();
		double dis_y = target.getY() - bomb.getY();
		double dis_z = target.getZ() - bomb.getZ();
		double dis = Math.sqrt(dis_x * dis_x + dis_y * dis_y + dis_z * dis_z);
		if (dis <= 1.0E-3) {
			return;
		}
		double cos = Mth.clamp((dis_x * vel.x + dis_y * vel.y + dis_z * vel.z) / (dis * velocity), -1.0, 1.0);
		double angle = Math.toDegrees(Math.acos(cos));
		if (angle <= 90) {
			double turn = Math.min(900 / Math.max(angle, 1.0), 10.0);
			com.yourname.radaraddon.munition.ServerVel.set(bomb, new Vec3(
					vel.x + (3 * (dis_x / dis) - vel.x) / turn,
					vel.y + (3 * (dis_y / dis) - vel.y) / turn,
					vel.z + (3 * (dis_z / dis) - vel.z) / turn));
		}
	}
}
