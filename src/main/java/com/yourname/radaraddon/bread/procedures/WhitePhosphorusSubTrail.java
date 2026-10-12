package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

/**
 * 白磷子弹药尾烟。无内部类。
 */
public final class WhitePhosphorusSubTrail {

	private WhitePhosphorusSubTrail() {}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity sub) {
		if (sub == null) {
			return;
		}
		if (world.isClientSide()) {
			world.addParticle(MianbaosModernwarfareModParticleTypes.NEWTRAILSMOKEWHITE.get(), x, y, z, 0, 0, 0);
			world.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_5.get(), x, y, z, 0, 0, 0);
		}
		sub.setNoGravity(true);
		sub.push(0.0, -0.03, 0.0);
	}
}
