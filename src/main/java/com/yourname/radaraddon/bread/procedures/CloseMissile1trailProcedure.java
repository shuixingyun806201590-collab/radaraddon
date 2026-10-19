package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;
import com.yourname.radaraddon.guidance.LivingAamGuidance;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSeekerOutcome;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.entity.CountermeasureEntity;

import java.util.List;
import java.util.Comparator;

public class CloseMissile1trailProcedure {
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
		double fX = 0;
		double fY = 0;
		double fZ = 0;
		double fvY = 0;
		double fvX = 0;
		double ftY = 0;
		double fvZ = 0;
		double ftX = 0;
		double ftZ = 0;
		double ft = 0;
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
			immediatesourceentity
					.setDeltaMovement(new Vec3((immediatesourceentity.getDeltaMovement().x() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(5, 0.1))), (immediatesourceentity.getDeltaMovement().y() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(5, 0.1))), (immediatesourceentity.getDeltaMovement().z() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(5, 0.1)))));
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
