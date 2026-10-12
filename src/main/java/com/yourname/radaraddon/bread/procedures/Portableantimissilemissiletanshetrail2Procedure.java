package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

/**
 * 反导尾迹：客户端本地烟 + 服务端制导（含强制远距粒子）。
 */
public class Portableantimissilemissiletanshetrail2Procedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null) return;

		// 客户端实体 tick：本地尾烟（与 AGM trail 的 addParticle 一致）
		if (world.isClientSide()) {
			double age = immediatesourceentity.getPersistentData().getDouble(ApsInterceptorGuidance.NBT_AGE);
			// 客户端年龄可能滞后，用实体存活时间兜底
			if (age < 2) age = immediatesourceentity.tickCount;
			if (age >= 2 && age <= 160) {
				world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(),
						x, y, z, 0, 0, 0);
				world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),
						x, y, z,
						Mth.nextDouble(RandomSource.create(), -0.45, 0.45),
						Mth.nextDouble(RandomSource.create(), -0.45, 0.45),
						Mth.nextDouble(RandomSource.create(), -0.45, 0.45));
				world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),
						x, y, z,
						Mth.nextDouble(RandomSource.create(), -0.45, 0.45),
						Mth.nextDouble(RandomSource.create(), -0.45, 0.45),
						Mth.nextDouble(RandomSource.create(), -0.45, 0.45));
			}
			return;
		}

		if (world instanceof Level level) {
			ApsInterceptorGuidance.tick(immediatesourceentity, level);
		}
	}
}
