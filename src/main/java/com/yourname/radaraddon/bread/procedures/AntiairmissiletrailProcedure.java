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
 * 舰载防空弹 / 单兵防空弹飞控：推力包线 + 尾烟，制导与近炸全部交给红外导引头（guidance/ir/IrSeekerFlight）。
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
			com.yourname.radaraddon.munition.ServerVel.set(missile, v.x * boost, v.y * boost, v.z * boost);
		}

		// 舰载红外防空 / 单兵防空 / 双模（IR-R1、IR-R2）：一律由弹上红外导引头接管（只追热点，雷达只做双模中制导）。
		// 旧的船号截获、频道、生物 UUID 锁定已删除（旧码见 archive/pre-ir-eo-reset-20261019）。
		if (world instanceof ServerLevel irLevel) {
			boolean ir = com.yourname.radaraddon.guidance.ir.IrSeekerFlight.tick(irLevel, missile);
			// SL-1: no lock (never, or lost past the seeker memory) -> self-destruct now, not at the 1500-block envelope
			if (ir && missile.isAlive() && com.yourname.radaraddon.guidance.ir.IrSeekerFlight.blindTooLong(missile)) {
				com.yourname.radaraddon.destruction.TerminalDiag.note("ir_sam_blind_destruct", "IR SAM " + missile.getId()
						+ " self-destruct: no seeker lock for " + missile.getPersistentData().getInt(com.yourname.radaraddon.guidance.ir.IrSeekerFlight.NBT_BLIND)
						+ " ticks (hadLock=" + missile.getPersistentData().getBoolean(com.yourname.radaraddon.guidance.ir.IrSeekerFlight.NBT_HAD_LOCK) + ") age=" + missile.tickCount);
				PortableantiairmissileexplodeProcedure.execute(world, x, y, z, missile);
				return;
			}
		}
		MunitionFlightBudget.rememberLaunch(missile);
		float flyBudget = kind == AamKind.AA_IR_RADAR ? CombatRangeConfig.AA_DUAL_FLY : CombatRangeConfig.AA_IR_FLY;
		if (missile.isAlive() && com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(missile, flyBudget)) {
			PortableantiairmissileexplodeProcedure.execute(world, x, y, z, missile);
		}
	}
}
