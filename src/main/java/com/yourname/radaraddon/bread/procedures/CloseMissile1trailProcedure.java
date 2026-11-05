package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.SimpleParticleType;

import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

/** 近距红外空空弹 trail：推力包线 + 尾烟；制导与近炸全部交给红外导引头（guidance/ir/IrSeekerFlight）。 */
public class CloseMissile1trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.AamDropSafe.tickSuppressFlight(immediatesourceentity))
			return;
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
			double boost = com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(5, 0.1));
			Vec3 v = immediatesourceentity.getDeltaMovement();
			com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity,
					com.yourname.radaraddon.AamDropSafe.motorBoost(immediatesourceentity, v, boost, Double.POSITIVE_INFINITY));
		}
		// 纯红外（IR-R1，用户 10-19）：弹上导引头只看热点、追视线角，丢锁就滑行；不按船号/生物身份锁定。
		if (world instanceof ServerLevel sl)
			com.yourname.radaraddon.guidance.ir.IrSeekerFlight.tick(sl, immediatesourceentity);
		MunitionFlightBudget.rememberLaunch(immediatesourceentity);
		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, CombatRangeConfig.CLOSE_AAM_FLY)) {
			CloseMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
		}
	}
}
