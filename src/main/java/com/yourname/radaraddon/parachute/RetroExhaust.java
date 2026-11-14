package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * PC-4 r5 (user 11-12 "这烟和喷气就没做好 做的一坨 需要你去查阅资料和照片或者逐帧分析视频"): the retro rockets' exhaust,
 * after references (card section 0d: NASA's Soyuz TMA-17 touchdown photos; the Ascent Abort-2 launch video frame by
 * frame) and on the bread arsenal's own frames (particle types retro_flame / retro_smoke / retro_dust,
 * RetroPlumeParticle):
 * <ul>
 * <li>a cone of flame down each of the four canted nozzles: small, fast flame sprites, more and faster the harder the
 * rockets push ({@link #flameSpeed}) - a short, very bright cone, as a solid motor's;</li>
 * <li>smoke blown out of each flame's tip on down its jet, as much as the propellant burnt ({@link #smokeChance}), streaming out and down round
 * the tank before it stops, swells and drifts: a billowing, widening column; spreading along the ground where it
 * reaches it;</li>
 * <li>once the jets reach the ground ({@link #reach}), dust blown out along it in a lobe per nozzle, more the nearer;</li>
 * <li>{@link #flash} at ignition: a burst of flame and a ring of smoke pushed out all round (the abort motor's lobed
 * cloud).</li>
 * <li>r6 (user 11-14 "这个灰色的烟太少了"): on top of the chance puff, {@link #extraSmoke} more a nozzle a tick spread
 * along the jet - five times the smoke at full thrust and more while it barely pushes, a thick column even while the
 * canopies still hold most of the weight;
 * the ignition ring twice as full.</li>
 * </ul>
 * Client only, from the canopies' entity tick (never the render loop), at the pack as this client draws the ship;
 * smoke and dust admitted through MissileSmokeBudget as the arsenal's rockets. No client classes (Level.addParticle).
 * Top-level class.
 */
public final class RetroExhaust {

	/** The four nozzles about the pack's axis and their exit under the confluence (m), as RetroCanopyRenderer draws them. */
	static final double NOZZLE = 0.2, EXIT = 1.0;
	/** The jets canted out from the axis (rad), each down its own diagonal. */
	static final double CANT = 0.5;
	/** Smoke and dust particles' life cap for the budget (ticks; RetroPlumeParticle lives at most this). */
	static final int SMOKE_LIFE = 140;

	private RetroExhaust() {}

	/** A flame sprite's speed (blocks a tick) for a throttle (thrust over weight): a weak jet short, a full one long. */
	static double flameSpeed(float throttle) {
		return 0.6 + 0.6 * Math.min(1.0, Math.max(0.0, throttle));
	}

	/** How far down the jets blow the ground's dust (m) for a throttle. */
	static double reach(float throttle) {
		return 6.0 + 12.0 * Math.min(1.0, Math.max(0.0, throttle));
	}

	/** The chance a nozzle puffs smoke a tick for a throttle: the smoke as the propellant burnt, never quite none. */
	static double smokeChance(float throttle) {
		return Math.min(1.0, Math.max(0.15, 0.1 + 1.2 * throttle));
	}

	/** Smoke puffs a nozzle a tick on top of the chance one (r6): 2 while it barely pushes, 4 at full. */
	static int extraSmoke(float throttle) {
		return 2 + (int) Math.round(2.0 * Math.min(1.0, Math.max(0.0, throttle)));
	}

	/** Flame sprites a nozzle a tick for a throttle: 1 while it barely pushes, 3 at full. */
	static int flamesPerNozzle(float throttle) {
		return 1 + (int) Math.round(2.0 * Math.min(1.0, Math.max(0.0, throttle)));
	}

	/** Client, while the rockets push: one tick of flame, smoke and dust. */
	static void tick(RetroCanopyEntity e) {
		Level level = e.level();
		Vec3 exit = exitCentre(e);
		RandomSource r = level.getRandom();
		float thr = e.throttle();
		double out = Math.sin(CANT) / Math.sqrt(2.0), down = Math.cos(CANT);
		double speed = flameSpeed(thr);
		long now = level.getGameTime();
		double smoke = smokeChance(thr);
		for (int n = 0; n < 4; n++) {
			double sx = n % 2 == 0 ? -1.0 : 1.0, sz = n < 2 ? -1.0 : 1.0;
			double dx = sx * out, dy = -down, dz = sz * out;                     // the jet, unit
			double nx = exit.x + sx * RetroExhaust.NOZZLE, ny = exit.y, nz = exit.z + sz * RetroExhaust.NOZZLE;
			for (int k = flamesPerNozzle(thr); k > 0; k--) {
				double s = speed * (0.9 + r.nextDouble() * 0.2), j = 0.06;
				level.addParticle(ParachuteRegistry.RETRO_FLAME.get(), true, nx + (r.nextDouble() - 0.5) * 0.1, ny, nz + (r.nextDouble() - 0.5) * 0.1,
						(dx + (r.nextDouble() - 0.5) * j) * s, (dy + (r.nextDouble() - 0.5) * j) * s, (dz + (r.nextDouble() - 0.5) * j) * s);
			}
			// smoke from the flame tips, as much as the propellant burnt: thin while the canopies hold the weight, four
			// unbroken streams at full thrust
			if (r.nextDouble() < smoke) {
				double s = 0.9 + 0.7 * speed, tip = 0.6 + 1.6 * speed + r.nextDouble() * s;   // ~35 blocks on down the jet;
				double x = nx + dx * tip, y = ny + dy * tip, z = nz + dz * tip;            // spread over a tick's travel: unbroken
				spawn(level, now, e, ParachuteRegistry.RETRO_SMOKE.get(), x, y, z,
						(dx + (r.nextDouble() - 0.5) * 0.35) * s, dy * s, (dz + (r.nextDouble() - 0.5) * 0.35) * s);
			}
			// r6: more of it, spread over the tick's travel down the jet and a little wider, so the column reads as one
			for (int k = extraSmoke(thr); k > 0; k--) {
				double s = (0.9 + 0.7 * speed) * (0.85 + 0.3 * r.nextDouble()), tip = 0.6 + 1.6 * speed + r.nextDouble() * s;
				double w = 0.35 + 0.2 * r.nextDouble();
				spawn(level, now, e, ParachuteRegistry.RETRO_SMOKE.get(), nx + dx * tip, ny + dy * tip, nz + dz * tip,
						(dx + (r.nextDouble() - 0.5) * w) * s, dy * s, (dz + (r.nextDouble() - 0.5) * w) * s);
			}
		}
		// the ground: each jet strikes it down its diagonal; the dust goes out along it from there, a lobe a nozzle
		double drop = exit.y - e.groundY(), reach = reach(thr);
		if (drop > 0.0 && drop < reach) {
			double near = 1.0 - drop / reach;
			for (int n = 0; n < 4; n++) {
				if (r.nextDouble() > 0.35 + 0.65 * near) {
					continue;
				}
				double sx = n % 2 == 0 ? -1.0 : 1.0, sz = n < 2 ? -1.0 : 1.0, lobe = Math.atan2(sz, sx) + (r.nextDouble() - 0.5) * 0.7;
				double hit = drop * Math.tan(CANT) + 0.6 + r.nextDouble() * 1.2;
				double x = exit.x + Math.cos(lobe) * hit, y = e.groundY() + 0.3, z = exit.z + Math.sin(lobe) * hit;
				double s = 0.3 + 0.55 * near;
				spawn(level, now, e, ParachuteRegistry.RETRO_DUST.get(), x, y, z, Math.cos(lobe) * s, 0.03 + r.nextDouble() * 0.04, Math.sin(lobe) * s);
			}
		}
	}

	/** Client, as the rockets light: a burst of flame at the pack and a ring of smoke pushed out all round it. */
	static void flash(RetroCanopyEntity e) {
		Level level = e.level();
		Vec3 exit = exitCentre(e);
		RandomSource r = level.getRandom();
		long now = level.getGameTime();
		for (int k = 0; k < 14; k++) {
			double a = r.nextDouble() * Math.PI * 2.0, s = 1.4 + r.nextDouble() * 0.4;
			level.addParticle(ParachuteRegistry.RETRO_FLAME.get(), true, exit.x, exit.y, exit.z, Math.cos(a) * 0.6 * s, -0.7 * s, Math.sin(a) * 0.6 * s);
		}
		for (int k = 0; k < 16; k++) {                                       // pushed ~8 blocks out: the abort motor's lobed cloud (r6: twice as full)
			double a = k * Math.PI / 8.0 + r.nextDouble() * 0.5, s = 0.8 + r.nextDouble() * 0.4;
			spawn(level, now, e, ParachuteRegistry.RETRO_SMOKE.get(), exit.x + Math.cos(a) * 0.5, exit.y - 0.6, exit.z + Math.sin(a) * 0.5,
					Math.cos(a) * s, -0.3 * s, Math.sin(a) * s);
		}
	}

	/** The middle of the four nozzle exits, at the pack as this client draws the ship. */
	private static Vec3 exitCentre(RetroCanopyEntity e) {
		Level level = e.level();
		Object ship = VsPhysics.isLiveLevel(level) ? VsPhysics.shipAt(level, e.attach()) : null;
		Vec3 at = ship != null && VsPhysics.shipId(ship) == e.shipId() ? RetroCanopyEntity.attachWorld(ship, e.attach(), true) : null;
		if (at == null) {
			at = e.position();
		}
		return new Vec3(at.x, at.y + RetroCanopyEntity.LIFT - EXIT, at.z);
	}

	private static void spawn(Level level, long now, RetroCanopyEntity e, SimpleParticleType type, double x, double y, double z, double vx, double vy, double vz) {
		if (MissileSmokeBudget.tryReserve(level, now, e.getId(), x, y, z, 1, SMOKE_LIFE)) {
			level.addParticle(type, true, x, y, z, vx, vy, vz);
		}
	}
}
