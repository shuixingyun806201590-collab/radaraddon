package com.yourname.radaraddon.airc.client;

import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircTopology;
import com.yourname.radaraddon.airc.game.AircConfig;
import com.yourname.radaraddon.airc.game.AircShipView;
import com.yourname.radaraddon.airc.game.AircWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * AIRC-4: the spray where pouring water lands, the bubbles where air escapes through an opening against the water, and the
 * sound of it. Once a client tick, for the ships near the camera; the amounts follow the flow the server sent.
 */
final class AircLeakEffects {
	private static final double NEAR = 72.0;
	private static final AircLeakShape LEAK = new AircLeakShape();
	private static long ticks;

	private AircLeakEffects() {
	}

	static void tick(ClientLevel level, AircWorld world) {
		ticks++;
		if (!AircConfig.effects()) return;
		Minecraft mc = Minecraft.getInstance();
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		RandomSource random = level.random;
		double loudest = 0, lx = 0, ly = 0, lz = 0;
		for (AircShipView v : world.views()) {
			if (cam.x < v.minX - NEAR || cam.x > v.maxX + NEAR || cam.y < v.minY - NEAR || cam.y > v.maxY + NEAR || cam.z < v.minZ - NEAR || cam.z > v.maxZ + NEAR) continue;
			AircTopology t = v.topology;
			int[] portals = world.flowPortals(v.shipId);
			float[] flows = world.flowWater(v.shipId);
			byte[] gas = world.flowGas(v.shipId);
			for (int i = 0; i < portals.length && i < flows.length; i++) {
				double flow = Math.abs(flows[i]);
				if (LEAK.compute(t, portals[i], flows[i], v.toWorld, v.surfaceY, v.seaY)) {
					// where it lands: under the middle of the pouring part's lower edge (or of the hatch)
					double x = 0, z = 0;
					int n = LEAK.corners, used = 0;
					for (int k = 0; k < n; k++) {
						if (!LEAK.floor && LEAK.wet[3 * k + 1] > LEAK.lowY + 0.3) continue;
						x += LEAK.wet[3 * k];
						z += LEAK.wet[3 * k + 2];
						used++;
					}
					if (used > 0 && LEAK.landY < LEAK.lowY - 0.05) {
						x = x / used + LEAK.nx * 0.2;
						z = z / used + LEAK.nz * 0.2;
						int drops = (int) Math.min(6, 1 + flow * 2);
						for (int d = 0; d < drops; d++) {
							level.addParticle(ParticleTypes.SPLASH, x + (random.nextDouble() - 0.5) * 0.9, LEAK.landY + 0.05, z + (random.nextDouble() - 0.5) * 0.9, (random.nextDouble() - 0.5) * 0.3, 0.1 + random.nextDouble() * 0.2,
									(random.nextDouble() - 0.5) * 0.3);
						}
						if (flow > loudest) {
							loudest = flow;
							lx = x;
							ly = LEAK.landY;
							lz = z;
						}
					}
				}
				if (i < gas.length && gas[i] != 0 && portals[i] >= 0 && portals[i] < t.portals.length && random.nextInt(2) == 0) bubbles(level, v, t, t.portals[portals[i]], random);
			}
		}
		if (loudest > 0.05 && ticks % 14 == 0 && cam.distanceToSqr(lx, ly, lz) < 40 * 40) {
			level.playLocalSound(lx, ly, lz, SoundEvents.WATER_AMBIENT, SoundSource.AMBIENT, (float) Math.min(1.0, 0.25 + loudest * 0.2), 0.8f + random.nextFloat() * 0.4f, false);
		}
	}

	/** Air going up through an opening against the water: bubbles from a point of the opening. */
	private static void bubbles(ClientLevel level, AircShipView v, AircTopology t, AircPortal p, RandomSource random) {
		double u = p.u0 + random.nextDouble() * (p.u1 - p.u0), w = p.v0 + random.nextDouble() * (p.v1 - p.v0);
		double lx = (p.axis == 0 ? p.plane : u) + t.ox, ly = (p.axis == 1 ? p.plane : p.axis == 0 ? u : w) + t.oy, lz = (p.axis == 2 ? p.plane : w) + t.oz;
		final double[] m = v.toWorld;
		double x = m[0] * lx + m[1] * ly + m[2] * lz + m[3], y = m[4] * lx + m[5] * ly + m[6] * lz + m[7], z = m[8] * lx + m[9] * ly + m[10] * lz + m[11];
		level.addParticle(ParticleTypes.BUBBLE_COLUMN_UP, x, y + 0.1, z, 0, 0.15, 0);
	}
}
