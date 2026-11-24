package com.yourname.radaraddon.bread.rpg;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * World side of the back-blast (BREAD-B2A 3.1 / Q3): one entity query over the cone's box, living entities only, each
 * needing a clear line from the shooter's eye. Never touches blocks.
 */
public final class BreadRpgBackblastFx {
	private BreadRpgBackblastFx() {}

	public static void apply(ServerLevel level, Player shooter, Vec3 eye, Vec3 look) {
		Vec3 back = look.normalize().scale(-1);
		Vec3 tip = eye.add(back.scale(BreadRpgBackblast.LENGTH));
		double r = BreadRpgBackblast.LENGTH * Math.tan(Math.toRadians(BreadRpgBackblast.HALF_ANGLE_DEG));
		AABB box = new AABB(eye, tip).inflate(r);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != shooter && e.isAlive() && !e.isSpectator())) {
			Vec3 p = e.getBoundingBox().getCenter();
			float dmg = BreadRpgBackblast.damageAt(eye.x, eye.y, eye.z, look.x, look.y, look.z, p.x, p.y, p.z);
			if (dmg <= 0.0F) {
				continue;
			}
			if (level.clip(new ClipContext(eye, p, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter)).getType() != HitResult.Type.MISS) {
				continue;
			}
			if (e.hurt(level.damageSources().explosion(shooter, shooter), dmg)) {
				e.setSecondsOnFire(BreadRpgBackblast.BURN_SECONDS);
				e.push(back.x * BreadRpgBackblast.PUSH, back.y * BreadRpgBackblast.PUSH + 0.1, back.z * BreadRpgBackblast.PUSH);
				e.hurtMarked = true;
			}
		}
		Vec3 wall = eye.add(back.scale(BreadRpgBackblast.WALL_CHECK));
		if (level.clip(new ClipContext(eye, wall, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter)).getType() != HitResult.Type.MISS) {
			shooter.hurt(level.damageSources().explosion(null, null), BreadRpgBackblast.WALL_DAMAGE);
		}
		for (int i = 0; i < 12; i++) {
			double t = 0.5 + level.random.nextDouble() * (BreadRpgBackblast.LENGTH * 0.6);
			Vec3 p = eye.add(back.scale(t)).add(level.random.nextGaussian() * 0.25 * t * 0.5, level.random.nextGaussian() * 0.15, level.random.nextGaussian() * 0.25 * t * 0.5);
			level.sendParticles((i & 1) == 0 ? ParticleTypes.CLOUD : ParticleTypes.FLAME, p.x, p.y, p.z, 1, 0, 0, 0, 0.02);
		}
	}
}
