package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;
import com.yourname.radaraddon.guidance.LivingAamGuidance;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSeekerOutcome;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/**
 * 舰载防空弹飞控（并入空空架构）：
 * 推力包线 → 锥内截获 VS 舰（MissileGuidanceSystem）→ 雷达舵面接管；
 * 未截获时保留频道 / 热源面包转向。近炸由 MGS 统一判定，本类不提前炸舰。
 */
public class AntiairmissiletrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity missile) {
		if (missile == null) return;
		if (com.yourname.radaraddon.AamDropSafe.tickSuppressFlight(missile)) return;

		// 跨区飞行统一由 WeaponFlightChunkSupport 的临时票维护，禁止永久 /forceload。

		double age = missile.getPersistentData().getDouble("fadongji1") + 1.0;
		missile.getPersistentData().putDouble("fadongji1", age);
		missile.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(missile));

		AamKind kind = AamKind.fromEntity(missile);
		if (!kind.isAam()) {
			kind = AamKind.IR_FOX2;
			kind.tag(missile);
		}
		AamProfile profile = AamProfile.of(kind);

		if (com.yourname.radaraddon.munition.MissileBurnout.showExhaust(missile)) {
			world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(),
					x, y, z, 0, 0, 0);
			world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),
					x, y, z,
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5),
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5),
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5));
			world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),
					x, y, z,
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5),
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5),
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5));
		}
		if (age <= 10 && !MissileGuidanceSystem.isRadarGuided(missile)) {
			Vec3 v = missile.getDeltaMovement();
			double boost = com.yourname.radaraddon.flight.MissileTuning.boost(missile, Math.pow(5, 0.1));
			missile.setDeltaMovement(v.x * boost, v.y * boost, v.z * boost);
		}

		// 纯红外（舰载红外防空 / 单兵防空，IR-R1）：弹上导引头接管，旧的身份截获/频道/生物锁定只留给双模弹。
		if (kind == AamKind.IR_FOX2 && world instanceof ServerLevel irLevel) {
			com.yourname.radaraddon.guidance.ir.IrSeekerFlight.tick(irLevel, missile);
			MunitionFlightBudget.rememberLaunch(missile);
			if (missile.isAlive() && com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(missile, CombatRangeConfig.AA_IR_FLY)) {
				PortableantiairmissileexplodeProcedure.execute(world, x, y, z, missile);
			}
			return;
		}
		double lockRange = kind == AamKind.AA_IR_RADAR
				? CombatRangeConfig.AA_DUAL_LOCK
				: CombatRangeConfig.AA_IR_LOCK;
		boolean manpadsLock = missile.getPersistentData().getBoolean("radaraddon_manpads")
				&& !missile.getPersistentData().getString("target").isEmpty();
		if (age >= 8 && !MissileGuidanceSystem.isRadarGuided(missile) && !manpadsLock) {
			// 截获锥略宽于导引头，便于咬住；真正视场约束在 AamSeekerLogic
			MissileGuidanceSystem.tryAcquireNearestShip(missile, lockRange,
					Math.max(45.0, profile.seekerHalfConeDeg() * 2.0));
		}

		boolean radarGuided = MissileGuidanceSystem.isRadarGuided(missile);
		MunitionFlightBudget.rememberLaunch(missile);
		float flyBudget = kind == AamKind.AA_IR_RADAR
				? CombatRangeConfig.AA_DUAL_FLY
				: CombatRangeConfig.AA_IR_FLY;

		if (radarGuided) {
			// 转向 / 近炸全部交给 MissileGuidanceSystem
			if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(missile, flyBudget)) {
				PortableantiairmissileexplodeProcedure.execute(world, x, y, z, missile);
			}
			return;
		}

		// —— 未截获舰：频道 / 热源面包转向（不炸舰，只碰实体近炸）——
		Vec3 vel = missile.getDeltaMovement();
		Entity target = null;
		boolean seekerLost = missile.getPersistentData().getBoolean(LivingAamGuidance.NBT_LOST);

		boolean channelMode = missile.getPersistentData().getBoolean("频道模式");
		String channel = missile.getPersistentData().getString("频道");
		if (!seekerLost && channelMode && !missile.getPersistentData().getBoolean("jamed")) {
			target = findChannelTarget(world, missile, x, y, z, channel, profile);
		}
		if (!seekerLost && target == null && !missile.getPersistentData().getBoolean("jamed")) {
			target = findUuidTarget(world, missile);
		}
		if (!seekerLost && target == null && !missile.getPersistentData().getBoolean("jamed")) {
			target = findHeatTarget(world, missile, x, y, z, profile);
		}
		if (target != null && age >= 10 && age <= 2000 && world instanceof ServerLevel sl) {
			AamSeekerOutcome outcome = LivingAamGuidance.guide(sl, missile, target, profile);
			if (outcome == AamSeekerOutcome.AIRBURST
					|| missile.position().distanceTo(target.position()) <= 10.0) {
				PortableantiairmissileexplodeProcedure.execute(world, x, y, z, missile);
				return;
			}
		}

		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(missile, flyBudget)) {
			PortableantiairmissileexplodeProcedure.execute(world, x, y, z, missile);
		}
	}

	private static Entity findChannelTarget(LevelAccessor world, Entity missile,
			double x, double y, double z, String channel, AamProfile profile) {
		Entity e = com.yourname.radaraddon.guidance.ChannelLivingLookup.nearest(
				world, new Vec3(x, y, z), missile, channel,
				hit -> inForwardCone(missile, hit.position(), profile.seekerHalfConeDeg() * 2.5));
		if (e instanceof LivingEntity living
				&& !living.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())
				&& inForwardCone(missile, e.position(), profile.seekerHalfConeDeg() * 2.5)) {
			if (e instanceof Player p && !p.level().isClientSide()) {
				p.displayClientMessage(Component.literal("抱歉，导弹来袭！"), true);
			}
			if (!living.level().isClientSide()) {
				living.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.LOCKON_2.get(), 5, 1, false, false));
			}
			return e;
		}
		return null;
	}

	private static Entity findUuidTarget(LevelAccessor world, Entity missile) {
		String id = missile.getPersistentData().getString("target");
		if (id == null || id.isEmpty() || !(world instanceof ServerLevel sl)) {
			return null;
		}
		Entity e;
		try {
			e = sl.getEntity(java.util.UUID.fromString(id));
		} catch (Exception ignored) {
			return null;
		}
		if (e == null || e == missile || !e.isAlive()) {
			return null;
		}
		if (e instanceof LivingEntity living && living.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get())) {
			return null;
		}
		if (e instanceof LivingEntity living && !living.level().isClientSide()) {
			living.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.LOCKON_2.get(), 5, 1, false, false));
			living.addEffect(new MobEffectInstance(MobEffects.GLOWING, 5, 1, false, false));
		}
		return e;
	}

	private static Entity findHeatTarget(LevelAccessor world, Entity missile,
			double x, double y, double z, AamProfile profile) {
		final Vec3 center = new Vec3(x, y, z);
		double box = Math.min(200.0, profile.seekerRange());
		List<Entity> found = world.getEntitiesOfClass(Entity.class, new AABB(center, center).inflate(box / 2.0), e -> true)
				.stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(center))).toList();
		for (Entity e : found) {
			if (e == missile || !(e instanceof LivingEntity living)) continue;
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
