package com.yourname.radaraddon.bread.rpg;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.procedures.PortableRpgHeExplode;
import com.yourname.radaraddon.bread.procedures.PortableRpgHeatExplode;

/** Flight shared by both RPG rockets: constant speed, client trail, air burst at end of life. No pinning, no re-positioning. */
public final class BreadRpgRocketOps {
	private BreadRpgRocketOps() {}

	public static void tick(AbstractArrow rocket, BreadRpgLoad load, boolean inGround) {
		Level level = rocket.level();
		if (!inGround) {
			Vec3 v = rocket.getDeltaMovement();
			double s = v.length();
			if (s > 1.0e-3) {
				rocket.setDeltaMovement(v.scale(BreadRpgRules.SPEED / s));
			}
			if (level.isClientSide()) {
				trail(level, rocket);
			}
		}
		if (!level.isClientSide() && rocket.isAlive() && rocket.tickCount >= BreadRpgRules.LIFE_TICKS) {
			terminal(rocket, load, null);
		}
	}

	public static void terminal(AbstractArrow rocket, BreadRpgLoad load, BlockHitResult hit) {
		if (rocket.level().isClientSide()) {
			return;
		}
		if (load == BreadRpgLoad.HE) {
			PortableRpgHeExplode.execute(rocket, hit);
		} else {
			PortableRpgHeatExplode.execute(rocket, hit);
		}
	}

	private static void trail(Level level, AbstractArrow rocket) {
		level.addParticle(MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3SMALL.get(), rocket.getX(), rocket.getY(), rocket.getZ(), 0, 0, 0);
		if ((rocket.tickCount & 1) == 0) {
			var rng = level.random;
			level.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(), rocket.getX(), rocket.getY(), rocket.getZ(),
					rng.nextGaussian() * 0.15, rng.nextGaussian() * 0.15, rng.nextGaussian() * 0.15);
		}
	}
}
