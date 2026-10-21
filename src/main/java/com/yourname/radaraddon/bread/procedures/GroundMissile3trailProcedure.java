package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.guidance.LivingAamGuidance;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSeekerOutcome;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Comparator;
import java.util.List;

/**
 * 垂发防空弹：出管后接 SeekerBrain（FOV+过载），不再 GPS 平飞俯冲。
 */
public class GroundMissile3trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity missile) {
		if (missile == null) return;

		AamKind.VLS_SAM.tag(missile);
		missile.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(missile));
		if (com.yourname.radaraddon.munition.MissileBurnout.allowSubmergedAscentBoost(missile)) {
			missile.push(0, 0.25, 0);
		} else if (!missile.isUnderWater()) {
			missile.getPersistentData().putDouble("fadongji1", missile.getPersistentData().getDouble("fadongji1") + 1);
		}

		double age = missile.getPersistentData().getDouble("fadongji1");
		if (age >= 2 && age < 10) {
			world.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get(), x, y, z, 0, 0.15, 0);
		}
		if (age >= 10 && age <= 20) {
			int particleAmount = 5;
			double particleRadius = Mth.nextInt(RandomSource.create(), 3, 6);
			for (int i = 0; i < particleAmount; i++) {
				world.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get(), x, y, z,
						Mth.nextDouble(RandomSource.create(), -1, 1) * particleRadius,
						Mth.nextDouble(RandomSource.create(), -0.75, 0) * particleRadius,
						Mth.nextDouble(RandomSource.create(), -1, 1) * particleRadius);
			}
		}
		if (com.yourname.radaraddon.munition.MissileBurnout.showExhaust(missile) && age >= 10) {
			world.addParticle(MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_4.get(), x, y, z, 0, 0, 0);
			world.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_3.get(), x, y, z,
					Mth.nextDouble(RandomSource.create(), -1, 1),
					Mth.nextDouble(RandomSource.create(), -1, 1),
					Mth.nextDouble(RandomSource.create(), -1, 1));
		}
		if (age == 10 && world instanceof Level level) {
			var snd = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher"));
			if (snd != null) {
				if (!level.isClientSide()) {
					level.playSound(null, BlockPos.containing(x, y, z), snd, SoundSource.NEUTRAL, 8, 0.8f);
				} else {
					level.playLocalSound(x, y, z, snd, SoundSource.NEUTRAL, 8, 0.8f, false);
				}
			}
		}
		if (com.yourname.radaraddon.munition.MissileBurnout.engineOn(missile)
				&& age >= 10 && age < 16
				&& missile.getPersistentData().getLong("target_ship") == 0L
				&& !missile.getPersistentData().getBoolean("radaraddon_guided")) {
			double boost = com.yourname.radaraddon.flight.MissileTuning.boost(missile, Math.pow(10, 0.025));
			Vec3 v = missile.getDeltaMovement();
			com.yourname.radaraddon.munition.ServerVel.set(missile, v.x * boost, v.y * boost, v.z * boost);
		}

		AamProfile profile = AamProfile.of(AamKind.VLS_SAM);
		if (age >= 16 && !MissileGuidanceSystem.isRadarGuided(missile)) {
			MissileGuidanceSystem.tryAcquireNearestShip(missile, CombatRangeConfig.VLS_SAM_LOCK,
					Math.max(35.0, profile.seekerHalfConeDeg() * 1.6));
		}

		boolean radarGuided = MissileGuidanceSystem.isRadarGuided(missile)
				|| com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(missile);
		if (!radarGuided && age >= 16 && age <= 2000
				&& !missile.getPersistentData().getBoolean("jamed")
				&& !missile.getPersistentData().getBoolean(LivingAamGuidance.NBT_LOST)) {
			Entity heat = findConeTarget(world, missile, x, y, z, profile);
			if (heat != null && world instanceof ServerLevel sl) {
				AamSeekerOutcome outcome = LivingAamGuidance.guide(sl, missile, heat, profile);
				if (outcome == AamSeekerOutcome.AIRBURST
						|| missile.position().distanceTo(heat.position()) <= 6.0) {
					GroundMissileexplodeProcedure.execute(world, x, y, z, missile);
					return;
				}
			}
		}

		com.yourname.radaraddon.munition.VlsFlight.unstickIfStalled(missile);
		com.yourname.radaraddon.munition.VlsFlight.puffFar(missile);
		com.yourname.radaraddon.munition.VlsFlight.consumeIfSpent(missile);
	}

	private static Entity findConeTarget(LevelAccessor world, Entity missile,
			double x, double y, double z, AamProfile profile) {
		final Vec3 center = new Vec3(x, y, z);
		double box = Math.min(160.0, profile.seekerRange() * 0.08);
		List<Entity> found = world.getEntitiesOfClass(Entity.class, new AABB(center, center).inflate(box), e -> true)
				.stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(center))).toList();
		for (Entity e : found) {
			if (e == missile || !(e instanceof LivingEntity living) || !living.isAlive()) continue;
			if (living.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())) continue;
			if (!inForwardCone(missile, e.position(), profile.seekerHalfConeDeg())) continue;
			if (!living.level().isClientSide()) {
				living.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.LOCKON_2.get(), 5, 1, false, false));
			}
			return e;
		}
		return null;
	}

	private static boolean inForwardCone(Entity missile, Vec3 targetPos, double halfConeDeg) {
		Vec3 vel = missile.getDeltaMovement();
		if (vel.lengthSqr() < 1e-8) return false;
		Vec3 to = targetPos.subtract(missile.position());
		double dist = to.length();
		if (dist < 1e-6) return true;
		double cos = vel.normalize().dot(to.scale(1.0 / dist));
		cos = Math.max(-1.0, Math.min(1.0, cos));
		return Math.toDegrees(Math.acos(cos)) <= halfConeDeg;
	}
}
