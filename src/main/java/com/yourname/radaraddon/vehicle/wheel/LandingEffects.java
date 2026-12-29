package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Non-destructive feedback and existing wheel damage. Crash settlement belongs exclusively to CraftSessions. */
final class LandingEffects {
	private LandingEffects() {}

	static void touch(ServerLevel level, Vec3 p) {
		level.sendParticles(ParticleTypes.CLOUD, p.x, p.y + 0.1, p.z, 5, 0.35, 0.04, 0.35, 0.025);
		level.playSound(null, p.x, p.y, p.z, SoundEvents.STONE_FALL, SoundSource.BLOCKS, 0.65f, 0.8f);
	}

	static void damage(ServerLevel level, long id, LandingFrame f, int peak, double sink, ImpactLimits limits) {
		if (peak < 0) return;
		double max = f.result().normalLoad()[peak];
		for (int i = 0; i < f.specs().length; i++) {
			WheelSpec spec = f.specs()[i];
			if (!spec.kind().isGear() || !f.contacts()[i].hit()) continue;
			int damage = LandingFrame.damage(f.result().normalLoad()[i], max, sink, limits);
			if (damage == WheelDamage.OK) continue;
			BlockPos cell = BlockPos.of(spec.key());
			if (ExistingBlockEntities.get(level, cell) instanceof WheelBlockEntityBase be && be.kind() == spec.kind()
					&& be.boundShipId() == id && be.wheelState() < damage) {
				// afterDamage -> WheelDamageFx, HP sync -> WheelHitFx; never call client code here.
				be.breakWheelNow(damage == WheelDamage.GONE);
			}
		}
	}

	static void slide(ServerLevel level, Object ship, LandingSurface surface, WheelVec curr, long tick, boolean severe) {
		WheelVec v = curr.sub(surface.velocity()).reject(surface.normal());
		double speed = v.length();
		if (!(speed > 0.02) || !Double.isFinite(speed)) return;
		double decel = surface.water() ? 14.0 : severe ? 9.0 : 7.0;
		VsPhysics.applyDeltaV(ship, LandingSurface.vec(v.mul(-Math.min(1, decel * 0.05 / speed))));
		if (speed < 0.5 || tick % 2 != 0) return;
		Vec3 p = surface.point();
		if (surface.water()) {
			level.sendParticles(ParticleTypes.SPLASH, p.x, p.y, p.z, 15, 0.6, 0.2, 0.6, 0.2);
		} else {
			level.sendParticles(MianbaosModernwarfareModParticleTypes.SPARK.get(), p.x, p.y, p.z, 6, 0.3, 0.1, 0.3, 0.3);
			level.sendParticles(MianbaosModernwarfareModParticleTypes.SSMOKE_6SMALL.get(), p.x, p.y, p.z, 2, 0.2, 0.1, 0.2, 0.03);
		}
		if (tick % 8 == 0) level.playSound(null, p.x, p.y, p.z,
				surface.water() ? SoundEvents.GENERIC_SPLASH : SoundEvents.AXE_SCRAPE, SoundSource.BLOCKS, 1.2f, 0.7f);
	}
}
