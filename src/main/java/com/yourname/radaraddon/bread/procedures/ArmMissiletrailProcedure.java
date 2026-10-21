package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;
import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.entity.CountermeasureEntity;

import java.util.List;
import java.util.Comparator;

public class ArmMissiletrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.AamDropSafe.tickSuppressFlight(immediatesourceentity))
			return;
		Entity target = null;
		double dis = 0;
		double dis_x = 0;
		double dis_y = 0;
		double dis_z = 0;
		double velocity = 0;
		double angle = 0;
		double dis_x2 = 0;
		double dis_y2 = 0;
		double dis_z2 = 0;
		double dis2 = 0;
		double angle2 = 0;
		String channel = "";
		// 跨区飞行由 WeaponFlightChunkSupport 的临时票维护。
		immediatesourceentity.getPersistentData().putDouble("fadongji1", (immediatesourceentity.getPersistentData().getDouble("fadongji1") + 1));
		immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
		if (com.yourname.radaraddon.munition.MissileBurnout.showExhaust(immediatesourceentity)) {
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get()), x, y, z, 0, 0, 0);
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
					(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
					(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
		}
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 10) {
			com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, new Vec3((immediatesourceentity.getDeltaMovement().x() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(6, 0.1))), (immediatesourceentity.getDeltaMovement().y() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(6, 0.1))), (immediatesourceentity.getDeltaMovement().z() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(6, 0.1)))));
		}
		// 反辐射：无需预锁，前向锥 ~200 格自寻辐射源（排除本舰）
		if (com.yourname.radaraddon.AntiRadiationHelper.isArmCapable(immediatesourceentity)
				&& immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 6) {
			com.yourname.radaraddon.guidance.ArmSeeker.tryAutonomousAcquire(immediatesourceentity);
		} else if (immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 8
				&& !MissileGuidanceSystem.isRadarGuided(immediatesourceentity)) {
			MissileGuidanceSystem.tryAcquireNearestShip(immediatesourceentity, CombatRangeConfig.ARM_LOCK, 110);
		}
		boolean radarGuided = MissileGuidanceSystem.isRadarGuided(immediatesourceentity);
		if (immediatesourceentity.getPersistentData().getBoolean("\u9501\u5B9A\u6A21\u5F0F") && !radarGuided) {
			velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
			channel = immediatesourceentity.getPersistentData().getString("\u9891\u9053");
			if (!immediatesourceentity.getPersistentData().getBoolean("jamed")) {
				Entity entityiterator = com.yourname.radaraddon.guidance.ChannelLivingLookup.nearest(
						world, new Vec3(x, y, z), immediatesourceentity, channel);
				if (entityiterator instanceof LivingEntity living
						&& !living.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())) {
					target = entityiterator;
					if (!living.level().isClientSide()) {
						living.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.LOCKON_2.get(), 5, 1, false, false));
						living.addEffect(new MobEffectInstance(MobEffects.GLOWING, 5, 1, false, false));
					}
				}
			}
			Vec3 aimAt = target != null ? target.position() : null;
			if (world instanceof ServerLevel _slArm) {
				Vec3 bait = com.yourname.radaraddon.guidance.aam.CountermeasureCloud.resolveTrailBait(
						_slArm, immediatesourceentity, new Vec3(x, y, z),
						immediatesourceentity.getDeltaMovement(), 80.0, 600.0, 120.0, 0.1);
				if (bait != null) {
					immediatesourceentity.getPersistentData().putBoolean("jamed", true);
					aimAt = bait;
				}
			}
			if (aimAt != null) {
				if (immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 10 && immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 6000) {
					dis_x2 = aimAt.x - immediatesourceentity.getX();
					dis_y2 = aimAt.y - immediatesourceentity.getY();
					dis_z2 = aimAt.z - immediatesourceentity.getZ();
					dis2 = Math.sqrt(Math.pow(dis_x2, 2) + Math.pow(dis_y2, 2) + Math.pow(dis_z2, 2));
					double _denS = Math.max(dis2 * Math.max(velocity, 1.0e-6), 1.0e-6);
					double _cosS = (dis_x2 * immediatesourceentity.getDeltaMovement().x() + dis_y2 * immediatesourceentity.getDeltaMovement().y() + dis_z2 * immediatesourceentity.getDeltaMovement().z()) / _denS;
					_cosS = Math.max(-1.0, Math.min(1.0, _cosS));
					angle2 = Math.max(Math.toDegrees(Math.acos(_cosS)), 1.0);
					if (Double.isNaN(angle2) || Double.isInfinite(angle2)) angle2 = 1.0;
					com.yourname.radaraddon.guidance.BreadPnSteer.toward(
							immediatesourceentity, aimAt, dis2 <= 80.0, 0.0, false);
					if (Math.floor(dis2) <= 10) {
						ArmMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
					}
				}
			}
		}
		MunitionFlightBudget.rememberLaunch(immediatesourceentity);
		{
			double armMax = AntiRadiationHelper.getEmitterBlockPos(immediatesourceentity) != null
					? CombatRangeConfig.ARM_FLY_WITH_LOCK : CombatRangeConfig.ARM_FLY;
			if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, armMax)) {
				ArmMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
			}
		}
	}
}
