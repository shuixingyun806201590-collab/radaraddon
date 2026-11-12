package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * PC-4 (user 11-12 "火箭喷出用我们mod面包军火库的已经有的素材"): the retro rockets' exhaust from the bread arsenal's own
 * particles - the rocket flame (ROCKETMISSILETRAIL_3, full bright, as the arsenal's missiles) down each nozzle's canted jet,
 * its smoke (NEWSMOKE_2) blown down out of the jets, and once the jets reach the ground the smoke blown out along it all
 * round the tank. Client only, from the canopies' entity tick while they push (never the render loop), at the pack as
 * this client draws the ship; the smoke is admitted through MissileSmokeBudget as the arsenal's own rockets. No client
 * classes (Level.addParticle). Top-level class.
 */
public final class RetroExhaust {

	/** The four nozzles about the pack's axis and their exit under the confluence (m), as RetroCanopyRenderer draws them. */
	static final double NOZZLE = 0.2, EXIT = 1.0;
	/** Flame sprites down each jet, metres from the exit; the jets canted out from the axis (rad), each its own diagonal. */
	static final double[] JET = {0.0, 0.8, 1.6};
	static final double CANT = 0.5;
	/** The jets blow the ground's dust up once the nozzles are this near it (m); how far round the tank it starts (m). */
	static final double DUST_FROM = 24.0, DUST_RING = 2.5;

	private RetroExhaust() {}

	/** Flame sprites down each jet for a throttle (thrust over weight): one while it barely pushes, all of JET from 0.6 up. */
	static int jetLength(float throttle) {
		return throttle < 0.25F ? 1 : throttle < 0.6F ? 2 : JET.length;
	}

	/** Client, while the rockets push: one tick of flame and smoke. */
	static void tick(RetroCanopyEntity e) {
		Level level = e.level();
		Object ship = VsPhysics.isLiveLevel(level) ? VsPhysics.shipAt(level, e.attach()) : null;
		Vec3 at = ship != null && VsPhysics.shipId(ship) == e.shipId() ? RetroCanopyEntity.attachWorld(ship, e.attach(), true) : null;
		if (at == null) {
			at = e.position();
		}
		double cx = at.x, cy = at.y + RetroCanopyEntity.LIFT - EXIT, cz = at.z;
		RandomSource r = level.getRandom();
		SimpleParticleType flame = MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get();
		SimpleParticleType smoke = MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get();
		long now = level.getGameTime();
		double out = Math.sin(CANT) / Math.sqrt(2.0), down = Math.cos(CANT);
		// the jets as long as the rockets push: a flicker while the canopies still hold most of the weight, full at the end
		int jet = jetLength(e.throttle());
		// smoke: one nozzle a tick in turn (every other tick while it barely pushes) - a burn lasts many seconds
		for (int n = 0; n < 4; n++) {
			double sx = n % 2 == 0 ? -1.0 : 1.0, sz = n < 2 ? -1.0 : 1.0;
			double nx = cx + sx * NOZZLE, nz = cz + sz * NOZZLE;
			for (int j = 0; j < jet; j++) {
				double d = JET[j];
				level.addParticle(flame, true, nx + sx * out * d, cy - down * d, nz + sz * out * d, 0.0, 0.0, 0.0);
			}
			double d = JET[JET.length - 1] + 0.8, speed = 8.0 + r.nextDouble() * 4.0;
			double x = nx + sx * out * d, y = cy - down * d, z = nz + sz * out * d;
			boolean puff = e.tickCount % 4 == n && (e.throttle() >= 0.3F || e.tickCount % 8 < 4);
			if (puff && MissileSmokeBudget.tryReserve(level, now, e.getId(), x, y, z, 1, MissileSmokeBudget.NEWSMOKE2_LIFETIME)) {
				// NEWSMOKE_2 takes its velocity x 0.035: blown on down the jet, spreading a little
				level.addParticle(smoke, true, x, y, z, sx * out * speed + (r.nextDouble() - 0.5) * 3.0, -down * speed,
						sz * out * speed + (r.nextDouble() - 0.5) * 3.0);
			}
		}
		double above = cy - e.groundY();
		if (above < DUST_FROM && e.tickCount % 2 == 0) {                // a long burn ends slowly: dust every other tick
			int puffs = above < DUST_FROM * 0.4 ? 2 : 1;
			for (int k = 0; k < puffs; k++) {
				double a = r.nextDouble() * Math.PI * 2.0, rad = DUST_RING + r.nextDouble() * 1.5;
				double x = cx + Math.cos(a) * rad, y = e.groundY() + 0.4, z = cz + Math.sin(a) * rad;
				if (MissileSmokeBudget.tryReserve(level, now, e.getId(), x, y, z, 1, MissileSmokeBudget.NEWSMOKE2_LIFETIME)) {
					double out = 9.0 + r.nextDouble() * 6.0;                 // blown out along the ground
					level.addParticle(smoke, true, x, y, z, Math.cos(a) * out, 1.0 + r.nextDouble(), Math.sin(a) * out);
				}
			}
		}
	}
}
