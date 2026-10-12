package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.entity.Littlebomb2Entity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 集束火箭：接近地面时裂成小炸弹。不跑 /forceload。
 */
public final class FarRocketClusterTrail {

	private FarRocketClusterTrail() {}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity rocket) {
		if (rocket == null) {
			return;
		}
		FarRocketTtrailProcedure.execute(world, x, y, z, rocket);
		if (!(world instanceof ServerLevel sl) || !rocket.isAlive()) {
			return;
		}
		if (rocket.getPersistentData().getBoolean("split")) {
			return;
		}
		Vec3 vel = rocket.getDeltaMovement();
		if (vel.y >= 0 || vel.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 ahead = rocket.position().add(vel.normalize().scale(8));
		BlockPos bp = BlockPos.containing(ahead);
		BlockState st = sl.getBlockState(bp);
		if (st.isAir()) {
			return;
		}
		rocket.getPersistentData().putBoolean("split", true);
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 1.0F, rocket);
		sl.explode(null, x, y, z, 1.0F, Level.ExplosionInteraction.NONE);
		sl.playSound(null, BlockPos.containing(x, y, z), SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL, 3.0F, 1.0F);
		double speed = vel.length();
		RandomSource rng = sl.random;
		for (int i = 0; i < 4; i++) {
			AbstractArrow sub = new Littlebomb2Entity(MianbaosModernwarfareModEntities.LITTLEBOMB_2.get(), sl);
			sub.setBaseDamage(5);
			sub.setKnockback(1);
			sub.setSilent(true);
			sub.setPos(x, y, z);
			sub.shoot(vel.x + Mth.nextDouble(rng, -2, 2), vel.y + Mth.nextDouble(rng, -2, 2),
					vel.z + Mth.nextDouble(rng, -2, 2), (float) speed, 10.0F);
			sl.addFreshEntity(sub);
		}
		if (!rocket.level().isClientSide()) {
			rocket.discard();
		}
	}
}
