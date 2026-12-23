package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

import java.util.concurrent.ThreadLocalRandom;

/** Shared particle work for the live near and far aircraft missile entities. */
final class AirMissilePlume {
	private AirMissilePlume() {}

	/** Fallback when no synchronized display proxy owns the effect. */
	static void visual(LevelAccessor world, double x, double y, double z, Entity entity) {
		long tick = entity.level().getGameTime();
		if (!MissileSmokeBudget.beginPlume(entity.level(), tick, entity.getUUID())) {
			AirCombatProbe.plume(3, 0);
			return;
		}
		int pressure = FlightFramePressure.local();
		double d2 = pressure == 0 ? 0 : MissileSmokeBudget.cameraDistanceSquared(entity.level(), x, y, z);
		int age = entity.tickCount, emitted = 0;
		int mask = RocketPlumeBudget.mask(tick, age, entity.getUUID().hashCode(), d2, pressure);
		if ((mask & RocketPlumeBudget.CORE) != 0) {
			world.addParticle(MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(), x, y, z, 0, 0, 0);
			emitted++;
		}
		int smoke = RocketPlumeBudget.fallbackSmoke(age, d2, pressure);
		if (smoke > 0 && MissileSmokeBudget.tryReserve(entity.level(), tick, entity.getUUID(), x, y, z,
				smoke, MissileSmokeBudget.NEWSMOKE2_LIFETIME)) {
			var rng = ThreadLocalRandom.current();
			for (int i = 0; i < smoke; i++) {
				world.addParticle(MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(), x, y, z,
						rng.nextDouble(-.5, .5), rng.nextDouble(-.5, .5), rng.nextDouble(-.5, .5));
			}
			emitted += smoke;
		}
		AirCombatProbe.plume(3, emitted);
	}
}
