package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class Fireball_tanshe_trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null) {
			return;
		}
		immediatesourceentity.setNoGravity(true);
		immediatesourceentity.push(0, -0.01, 0);
		double velocity = immediatesourceentity.getDeltaMovement().length();
		if (!world.getEntitiesOfClass(Player.class, AABB.ofSize(new Vec3(x, y, z), 5, 5, 5), e -> true).isEmpty()) {
			if (world instanceof Level _level) {
				float pitch = (float) Mth.nextDouble(RandomSource.create(), 0.8, 1);
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y, z), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.25F, pitch);
				} else {
					_level.playLocalSound(x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.25F, pitch, false);
				}
			}
		}
		double t = 0;
		for (int i = 0; i < 4; i++) {
			double inv = velocity > 1.0E-6 ? 1.0 / velocity : 0.0;
			world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.FIREBALLTANSHETRAILSMOKE.get(),
					immediatesourceentity.getX() + immediatesourceentity.getDeltaMovement().x() * inv * t,
					immediatesourceentity.getY() + immediatesourceentity.getDeltaMovement().y() * inv * t,
					immediatesourceentity.getZ() + immediatesourceentity.getDeltaMovement().z() * inv * t,
					0, 0, 0);
			t += 0.5;
		}
		world.addParticle(ParticleTypes.FLAME, x, y, z, 0, 0, 0);
		world.addParticle(ParticleTypes.LARGE_SMOKE, x, y, z,
				Mth.nextDouble(RandomSource.create(), -0.15, 0.15),
				Mth.nextDouble(RandomSource.create(), -0.15, 0.15),
				Mth.nextDouble(RandomSource.create(), -0.15, 0.15));
	}
}
