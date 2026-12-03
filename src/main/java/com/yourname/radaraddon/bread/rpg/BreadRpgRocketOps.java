package com.yourname.radaraddon.bread.rpg;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.procedures.PortableRpgHeExplode;
import com.yourname.radaraddon.bread.procedures.PortableRpgHeatExplode;
import com.yourname.radaraddon.destruction.BlastWorldPoint;

/** Flight shared by both RPG rockets: constant speed, exact contact terminal, client trail and lifetime air burst. */
public final class BreadRpgRocketOps {
	private BreadRpgRocketOps() {}

	/** Resolve an actual contact without AbstractArrow's embedding step (which overwrites the incoming velocity). */
	public static void impact(AbstractArrow rocket, BreadRpgLoad load, HitResult hit) {
		if (rocket.level().isClientSide() || !rocket.isAlive() || hit == null || hit.getType() == HitResult.Type.MISS) return;
		if (BreadRpgFlight.ignoreImpact(rocket, hit)) {
			com.yourname.radaraddon.BreadMissileVsSafety.noteIgnoredHit(rocket, hit);
			return;
		}
		Vec3 world = BlastWorldPoint.worldOrNull(rocket.level(), hit.getLocation());
		if (world == null) return;
		// This is the real impact, not a recurring world/shipyard pin or a retry in front of the hull.
		// Entity terminals otherwise use the tick-start position, up to a whole flight step behind the target.
		rocket.setPos(world.x, world.y, world.z);
		terminal(rocket, load, hit instanceof BlockHitResult block ? block : null);
	}

	public static void tick(AbstractArrow rocket, BreadRpgLoad load, boolean inGround) {
		Level level = rocket.level();
		if (!inGround) {
			Vec3 v = rocket.getDeltaMovement();
			double s = v.length();
			if (s > 1.0e-3) {
				rocket.setDeltaMovement(v.scale(BreadRpgRules.SPEED / s));
				alignFlightOrientation(rocket, v);
			}
			if (level.isClientSide()) {
				trail(level, rocket);
			}
		}
		if (!level.isClientSide() && rocket.isAlive() && rocket.tickCount >= BreadRpgRules.LIFE_TICKS) {
			terminal(rocket, load, null);
		}
	}

	private static void alignFlightOrientation(AbstractArrow rocket, Vec3 velocity) {
		// Minecraft 1.20.1's noPhysics arrow branch points yaw against its velocity. RPG uses that branch only for
		// transport, so restore the forward flight pose on both sides after the parent tick. At the vertical pole,
		// retain the previous valid yaw; interpolate across angle wrap by the shortest arc.
		double horizontal = Math.hypot(velocity.x, velocity.z);
		float yaw = horizontal > 1.0e-8
				? (float) Math.toDegrees(Math.atan2(velocity.x, velocity.z)) : rocket.yRotO;
		float pitch = (float) Math.toDegrees(Math.atan2(velocity.y, horizontal));
		rocket.setYRot(yaw);
		rocket.setXRot(pitch);
		rocket.yRotO = yaw + (float) Math.IEEEremainder(rocket.yRotO - yaw, 360.0);
		rocket.xRotO = pitch + (float) Math.IEEEremainder(rocket.xRotO - pitch, 360.0);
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

