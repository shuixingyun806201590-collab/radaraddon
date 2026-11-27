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
import com.yourname.radaraddon.guidance.LivingAamGuidance;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSeekerOutcome;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.entity.CountermeasureEntity;

import java.util.List;
import java.util.Comparator;

public class FarMissile1trailProcedure {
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
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 10
				&& !com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity)) {
			Vec3 boost = immediatesourceentity.getDeltaMovement();
			double sp = boost.length();
			if (sp > 1.0e-6 && sp < 5.0 * com.yourname.radaraddon.flight.MissileTuning.get(immediatesourceentity).speed()) {
				double base = com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(6, 0.1));
				double cap = 5.0 * com.yourname.radaraddon.flight.MissileTuning.get(immediatesourceentity).speed() / sp;
				com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity,
						com.yourname.radaraddon.AamDropSafe.motorBoost(immediatesourceentity, boost, base, cap));
			}
		}
		// 远程空空（ARH）：无火控锁目标则直飞，禁止锥内搜舰。
		// 惯导 = 已对「锁定过的目标」在脱锁后继续飞，不是自动找所有目标。
		MunitionFlightBudget.tickFarActiveGate(immediatesourceentity, CombatRangeConfig.FAR_AAM_ACTIVE_AFTER);
		boolean radarGuided = MissileGuidanceSystem.isRadarGuided(immediatesourceentity);
		boolean aiShot = com.yourname.radaraddon.guidance.SeekerGLimit.isAi(immediatesourceentity)
				|| com.yourname.radaraddon.guidance.SeekerGLimit.overshot(immediatesourceentity);
		if (immediatesourceentity.getPersistentData().getBoolean("\u9501\u5B9A\u6A21\u5F0F")
				&& !radarGuided && !aiShot
				&& !immediatesourceentity.getPersistentData().getBoolean(LivingAamGuidance.NBT_LOST)) {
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
			if (target != null && world instanceof ServerLevel sl
					&& immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 10
					&& immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 8000) {
				AamProfile profile = AamProfile.of(AamKind.fromEntity(immediatesourceentity));
				AamSeekerOutcome outcome = LivingAamGuidance.guide(sl, immediatesourceentity, target, profile);
				if (outcome == AamSeekerOutcome.AIRBURST
						|| immediatesourceentity.position().distanceTo(target.position()) <= 10.0) {
					FarMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
				}
			}
		}
		// After the rack's initial boost, an unassigned round still needs its normal flight step.
		// Otherwise AbstractArrow's drag is the only update while the motor is running.
		if (world instanceof ServerLevel && target == null && !radarGuided && !aiShot
				&& com.yourname.radaraddon.AamDropSafe.isDropTagged(immediatesourceentity)
				&& immediatesourceentity.getPersistentData().getDouble("fadongji1") > 10
				&& !com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity)
				&& com.yourname.radaraddon.munition.MissileBurnout.engineOn(immediatesourceentity)) {
			com.yourname.radaraddon.MissileDynamics.applyPoweredFlight(immediatesourceentity,
					com.yourname.radaraddon.MissileFlightProfiles.forEntity(immediatesourceentity));
		}
		MunitionFlightBudget.rememberLaunch(immediatesourceentity);
		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, CombatRangeConfig.FAR_AAM_FLY)) {
			FarMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
		}
	}
}
