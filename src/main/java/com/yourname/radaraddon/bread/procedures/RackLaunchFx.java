package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * RLV-2 optional look: a cold-eject puff at the rack seat and a flash at the tail when the motor lights. Vanilla
 * particle packets only (no mod channel). Server side; a no-op on the client.
 */
public final class RackLaunchFx {
	private RackLaunchFx() {}

	/** Cold eject: small cloud where the body sat. */
	public static void coldEject(Entity missile) {
		if (missile == null || !(missile.level() instanceof ServerLevel sl)) return;
		sl.sendParticles(ParticleTypes.CLOUD, missile.getX(), missile.getY(), missile.getZ(), 6, 0.35, 0.15, 0.35, 0.02);
	}

	/** Ignition: flame + smoke one body half-length behind, along {@code axis} (unit, world). */
	public static void ignite(Entity missile, Vec3 axis) {
		if (missile == null || !(missile.level() instanceof ServerLevel sl)) return;
		Vec3 a = axis == null || axis.lengthSqr() < 1.0e-8 ? Vec3.ZERO : axis.normalize();
		Vec3 tail = missile.position().subtract(a.scale(1.5));
		sl.sendParticles(ParticleTypes.FLAME, tail.x, tail.y, tail.z, 10, 0.12, 0.12, 0.12, 0.04);
		sl.sendParticles(ParticleTypes.LARGE_SMOKE, tail.x, tail.y, tail.z, 4, 0.2, 0.2, 0.2, 0.01);
	}
}
