package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.core.particles.SimpleParticleType;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.guidance.GuidanceAuthority;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.guidance.JdamGpsSteer;

/**
 * 激光制导导弹拖尾/制导。相对原面包逻辑：
 * - 零速度时跳过 acos，避免 NaN
 * - 优先跟踪吊舱打标的 Laserpoint（radaraddon_lgb_spot）
 * - 手动瞄准 / 吊舱线控优先
 */
public class Missile3trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.AamDropSafe.tickSuppressFlight(immediatesourceentity))
			return;
		double dis;
		double dis_x;
		double dis_y;
		double dis_z;
		double velocity;
		double angle;
		Entity target = null;
		immediatesourceentity.getPersistentData().putDouble("fadongji1", (immediatesourceentity.getPersistentData().getDouble("fadongji1") + 1));
		immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
		if (world.isClientSide() && com.yourname.radaraddon.munition.MissileBurnout.showExhaust(immediatesourceentity)) {
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get()), x, y, z, 0, 0, 0);
			if (com.yourname.radaraddon.munition.MissileSmokeBudget.tryReserve(immediatesourceentity.level(),
					immediatesourceentity.level().getGameTime(), immediatesourceentity.getId(), x, y, z, 2, 134)) {
				RandomSource random = immediatesourceentity.level().random;
				for (int i = 0; i < 2; i++) {
					world.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(), x, y, z,
							Mth.nextDouble(random, -0.5, 0.5), Mth.nextDouble(random, -0.5, 0.5), Mth.nextDouble(random, -0.5, 0.5));
				}
			}
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.COUNTERMEASURETRAIL_1.get()), x, y, z, 0, 0, 0);
		}
		if (com.yourname.radaraddon.eo.OpticalWeaponService.guide(immediatesourceentity)) {
			if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity,
					com.yourname.radaraddon.combat.CombatRangeConfig.AGM_FLY)) {
				MissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
			}
			return;
		}
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 10) {
			com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, new Vec3((immediatesourceentity.getDeltaMovement().x() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(7, 0.1))), (immediatesourceentity.getDeltaMovement().y() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(7, 0.1))), (immediatesourceentity.getDeltaMovement().z() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(7, 0.1)))));
		}
		Vec3 vel = immediatesourceentity.getDeltaMovement();
		velocity = vel.length();
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") > 10
				&& LaserSpotGuidance.tryMitlGuide(world, immediatesourceentity, 7.0, 5.0)) {
			if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity,
					com.yourname.radaraddon.combat.CombatRangeConfig.AGM_FLY)) {
				MissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
			}
			return;
		}
		boolean radarGuided = GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity);
		boolean gpsHome = JdamGpsSteer.coordMode(immediatesourceentity);
		double tx = immediatesourceentity.getPersistentData().getDouble("target_x");
		double ty = immediatesourceentity.getPersistentData().getDouble("target_y");
		double tz = immediatesourceentity.getPersistentData().getDouble("target_z");
		boolean gpsOk = gpsHome && Double.isFinite(tx) && Double.isFinite(ty) && Double.isFinite(tz)
				&& (tx * tx + ty * ty + tz * tz) > 1.0;
		if (!radarGuided && gpsOk && immediatesourceentity.getPersistentData().getDouble("fadongji1") > 10) {
			LaserSpotGuidance.steerTowardPoint(immediatesourceentity, new Vec3(tx, ty, tz), 7.0, 5.0);
		} else if (!radarGuided) {
		target = LaserSpotGuidance.resolvePreferredSpot(world, x, y, z, immediatesourceentity);
		if (target != null && velocity > 1.0E-3) {
			dis_x = target.getX() - immediatesourceentity.getX();
			dis_y = target.getY() - immediatesourceentity.getY();
			dis_z = target.getZ() - immediatesourceentity.getZ();
			dis = Math.sqrt(dis_x * dis_x + dis_y * dis_y + dis_z * dis_z);
			if (dis > 1.0E-3 && immediatesourceentity.getPersistentData().getDouble("fadongji1") > 10) {
				com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, target.position(), dis <= 80.0, 7.0, false);
			}
		}
		}
		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity,
				com.yourname.radaraddon.combat.CombatRangeConfig.AGM_FLY)) {
			MissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
		}
	}
}
