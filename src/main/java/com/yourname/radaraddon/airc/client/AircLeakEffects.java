package com.yourname.radaraddon.airc.client;

import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircTopology;
import com.yourname.radaraddon.airc.game.AircConfig;
import com.yourname.radaraddon.airc.game.AircShipView;
import com.yourname.radaraddon.airc.game.AircWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * AIRC-4: the spray of pouring water (thrown up where a stream lands, torn off a fast jet on its way), the bubbles where air
 * escapes through an opening against the water, and the sound of it. Once a client tick, for the ships near the camera; the
 * amounts follow the flow the server sent.
 *
 * The spray is this class's own drops, not the game's particles: they are drawn with the chambers' water, before the sea's
 * surface is masked, so they are seen in a hold under the waterline from a deck above it (the game's particles come after the
 * mask and would be hidden there). A fixed number of them in plain arrays; nothing is allocated while they fly.
 */
final class AircLeakEffects {
	static final int MOST = 4096;
	private static final double NEAR = 72.0, GRAVITY = 10.0, DT = 0.05;
	private static final AircLeakShape LEAK = new AircLeakShape();
	private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();
	/** The drops: where they are and were a tick ago, how they move, the height they die at, age and life in ticks, size, light, and whether a drop is mist. */
	static final double[] X = new double[MOST], Y = new double[MOST], Z = new double[MOST], X0 = new double[MOST], Y0 = new double[MOST], Z0 = new double[MOST];
	private static final double[] VX = new double[MOST], VY = new double[MOST], VZ = new double[MOST], END = new double[MOST];
	static final float[] AGE = new float[MOST], LIFE = new float[MOST], SIZE = new float[MOST];
	static final int[] LIGHT = new int[MOST];
	static final boolean[] MIST = new boolean[MOST];
	static int count;
	private static long ticks;
	private static final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<double[]> BEFORE = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
	private static double[] shipNow, shipBefore;

	private AircLeakEffects() {
	}

	static void forget() {
		BEFORE.clear();
		count = 0;
	}

	static void tick(ClientLevel level, AircWorld world) {
		ticks++;
		move();
		// (ships that are gone are forgotten now and then)
		if (ticks % 1200 == 0) BEFORE.clear();
		if (!AircConfig.effects()) {
			count = 0;
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		RandomSource random = level.random;
		double loudest = 0, lx = 0, ly = 0, lz = 0;
		for (AircShipView v : world.views()) {
			// where the ship was a tick ago: its drops are thrown with the ship's own motion on top of the water's
			shipNow = v.toShip;
			shipBefore = BEFORE.put(v.shipId, v.toWorld);
			if (cam.x < v.minX - NEAR || cam.x > v.maxX + NEAR || cam.y < v.minY - NEAR || cam.y > v.maxY + NEAR || cam.z < v.minZ - NEAR || cam.z > v.maxZ + NEAR) continue;
			AircTopology t = v.topology;
			int[] portals = world.flowPortals(v.shipId);
			float[] flows = world.flowWater(v.shipId);
			byte[] gas = world.flowGas(v.shipId);
			for (int i = 0; i < portals.length && i < flows.length; i++) {
				double flow = Math.abs(flows[i]);
				if (LEAK.compute(t, portals[i], flows[i], v.toWorld, v.toShip, v.surfaceY, v.seaY)) {
					int n = LEAK.sections;
					double force = LEAK.force();
					{
						// the stream tears at its skin: drops fly off it all along its way, outwards and onwards (from its
						// skin, not from inside it, where the skin itself would hide them)
						int thrown = force > 0 ? (int) Math.ceil(Math.min(48, 1 + flow * 10) * force) : 0;
						double end = LEAK.landing != 0 ? LEAK.landY - 0.02 : LEAK.py[0] - 14;
						for (int d = 0; d < thrown; d++) {
							int k = random.nextInt(n);
							double bx = LEAK.ty[k] * LEAK.az - LEAK.tz[k] * LEAK.ay, by = LEAK.tz[k] * LEAK.ax - LEAK.tx[k] * LEAK.az, bz = LEAK.tx[k] * LEAK.ay - LEAK.ty[k] * LEAK.ax;
							double angle = random.nextDouble() * Math.PI * 2, ca = Math.cos(angle), sa = Math.sin(angle), r = 1.08;
							// (a point of the stream's skin: its section is as wide and as thick as it is drawn)
							double ra = 0.5 * LEAK.wide * LEAK.across(k), ru = 0.5 * LEAK.tall * LEAK.thick(k);
							double ox = ca * LEAK.ax + sa * bx, oy = ca * LEAK.ay + sa * by, oz = ca * LEAK.az + sa * bz, sp = LEAK.speed[k] * (0.75 + random.nextDouble() * 0.3), out = 0.4 + random.nextDouble() * 1.8;
							spawn(LEAK.px[k] + (ca * ra * LEAK.ax + sa * ru * bx) * r, LEAK.py[k] + (ca * ra * LEAK.ay + sa * ru * by) * r, LEAK.pz[k] + (ca * ra * LEAK.az + sa * ru * bz) * r, LEAK.tx[k] * sp + ox * out, LEAK.ty[k] * sp + oy * out + 0.4, LEAK.tz[k] * sp + oz * out, end, 14, 0.05f + random.nextFloat() * 0.07f,
									light(level, v, LEAK.px[k], LEAK.py[k], LEAK.pz[k]), false);
						}
					}
					if (LEAK.landing != 0 && force > 0) {
						double x = LEAK.landX, y = LEAK.landY, z = LEAK.landZ, hit = LEAK.landSpeed;
						int light = light(level, v, x, y + 0.3, z);
						// thrown up and outwards, the harder the faster it lands; carried on a little the way the stream was going
						int drops = (int) Math.ceil(Math.min(28, 6 + flow * 6) * force);
						double spread = 0.25 + 0.35 * LEAK.scale[n - 1] * Math.sqrt(LEAK.area), kick = Math.min(1.0 + 0.45 * hit, 6.0);
						for (int d = 0; d < drops; d++) {
							double angle = random.nextDouble() * Math.PI * 2, out = (0.3 + random.nextDouble()) * kick * 0.45, r = random.nextDouble() * spread;
							spawn(x + Math.cos(angle) * r, y + 0.05, z + Math.sin(angle) * r, Math.cos(angle) * out + LEAK.landVx * 0.25, (0.35 + random.nextDouble() * 0.65) * kick, Math.sin(angle) * out + LEAK.landVz * 0.25, y - 0.02,
									8 + random.nextInt(9), 0.045f + random.nextFloat() * 0.06f, light, false);
						}
						for (int puff = hit > 6 ? 4 : 2; puff > 0 && hit > 2.0 && flow > 0.15; puff--) {
							double angle = random.nextDouble() * Math.PI * 2;
							spawn(x + Math.cos(angle) * spread * 0.6, y + 0.15, z + Math.sin(angle) * spread * 0.6, Math.cos(angle) * 0.5, 0.5 + random.nextDouble() * 0.5, Math.sin(angle) * 0.5, Double.NEGATIVE_INFINITY, 14 + random.nextInt(10),
									0.09f + random.nextFloat() * 0.10f, light, true);
						}
						if (LEAK.landing == 1 && random.nextInt(3) == 0) level.addParticle(ParticleTypes.BUBBLE, x + (random.nextDouble() - 0.5) * spread, y - 0.3 - random.nextDouble() * 0.5, z + (random.nextDouble() - 0.5) * spread, 0, 0.05, 0);
						double loud = flow * (0.4 + 0.15 * hit) * force;
						if (loud > loudest) {
							loudest = loud;
							lx = x;
							ly = y;
							lz = z;
						}
					}
					// a fast jet tears: drops fly off it along its way
					if (LEAK.speed[0] > 5 && random.nextInt(3) == 0) {
						// and a breath of mist where it bursts in
						spawn(LEAK.px[0] + LEAK.nx * 0.4, LEAK.py[0], LEAK.pz[0] + LEAK.nz * 0.4, LEAK.nx * 1.5 + (random.nextDouble() - 0.5), 0.3 + random.nextDouble() * 0.6, LEAK.nz * 1.5 + (random.nextDouble() - 0.5), Double.NEGATIVE_INFINITY,
								12 + random.nextInt(8), 0.08f + random.nextFloat() * 0.08f, light(level, v, LEAK.px[0] + LEAK.nx * 0.5, LEAK.py[0], LEAK.pz[0] + LEAK.nz * 0.5), true);
					}
					if (LEAK.speed[0] > 3 && n > 2) {
						int k = 1 + random.nextInt(n - 2);
						double v0 = LEAK.speed[k] * 0.8;
						spawn(LEAK.px[k], LEAK.py[k], LEAK.pz[k], LEAK.tx[k] * v0 + (random.nextDouble() - 0.5) * 1.6, LEAK.ty[k] * v0 + random.nextDouble() * 1.2, LEAK.tz[k] * v0 + (random.nextDouble() - 0.5) * 1.6,
								LEAK.landing != 0 ? LEAK.landY - 0.02 : LEAK.py[k] - 12, 10 + random.nextInt(8), 0.04f + random.nextFloat() * 0.05f, light(level, v, LEAK.px[k], LEAK.py[k], LEAK.pz[k]), false);
					}
				}
				if (i < gas.length && gas[i] != 0 && portals[i] >= 0 && portals[i] < t.portals.length && random.nextInt(2) == 0) bubbles(level, v, t, t.portals[portals[i]], random);
			}
		}
		if (loudest > 0.05 && cam.distanceToSqr(lx, ly, lz) < 40 * 40) {
			if (ticks % 14 == 0) level.playLocalSound(lx, ly, lz, SoundEvents.WATER_AMBIENT, SoundSource.AMBIENT, (float) Math.min(1.0, 0.25 + loudest * 0.2), 0.8f + random.nextFloat() * 0.4f, false);
			if (loudest > 1.5 && ticks % 23 == 0) level.playLocalSound(lx, ly, lz, SoundEvents.GENERIC_SPLASH, SoundSource.AMBIENT, (float) Math.min(0.5, 0.1 + loudest * 0.05), 0.6f + random.nextFloat() * 0.3f, false);
		}
	}

	private static void spawn(double x, double y, double z, double vx, double vy, double vz, double end, int life, float size, int light, boolean mist) {
		// (no mist: flat squares of it read as blocks hanging in the air, in the test shots and in the user's game alike)
		if (count >= MOST || mist) return;
		if (shipNow != null) {
			// A drop leaves the ship with the ship's speed at that place (the place's shift since the last tick). Without it a
			// moving ship left its spray hanging in the world behind it (seen in the user's game: drops flying about a ship under
			// way). No word of the last tick, or a jump (the ship was moved by hand): no drop.
			if (shipBefore == null) return;
			final double[] a = shipNow, b = shipBefore;
			double lx = a[0] * x + a[1] * y + a[2] * z + a[3], ly = a[4] * x + a[5] * y + a[6] * z + a[7], lz = a[8] * x + a[9] * y + a[10] * z + a[11];
			double sx = (x - (b[0] * lx + b[1] * ly + b[2] * lz + b[3])) / DT, sy = (y - (b[4] * lx + b[5] * ly + b[6] * lz + b[7])) / DT, sz = (z - (b[8] * lx + b[9] * ly + b[10] * lz + b[11])) / DT;
			if (!(sx * sx + sy * sy + sz * sz < 60.0 * 60.0)) return;
			vx += sx;
			vy += sy;
			vz += sz;
		}
		int i = count++;
		// (where it would have been a tick ago: a drop is drawn along its flight from its first frame on)
		X[i] = x;
		Y[i] = y;
		Z[i] = z;
		X0[i] = x - vx * DT;
		Y0[i] = y - vy * DT;
		Z0[i] = z - vz * DT;
		VX[i] = vx;
		VY[i] = vy;
		VZ[i] = vz;
		END[i] = end;
		AGE[i] = 0;
		LIFE[i] = life;
		SIZE[i] = size;
		LIGHT[i] = light;
		MIST[i] = mist;
	}

	/** A tick of flight for every drop; those that have lived their time or fallen back to where they came from go (the last takes the place). */
	private static void move() {
		for (int i = 0; i < count; i++) {
			X0[i] = X[i];
			Y0[i] = Y[i];
			Z0[i] = Z[i];
			if (MIST[i]) {
				// hangs and spreads
				VX[i] *= 0.9;
				VY[i] *= 0.9;
				VZ[i] *= 0.9;
			} else VY[i] -= GRAVITY * DT;
			X[i] += VX[i] * DT;
			Y[i] += VY[i] * DT;
			Z[i] += VZ[i] * DT;
			if (++AGE[i] >= LIFE[i] || (VY[i] < 0 && Y[i] < END[i])) {
				int last = --count;
				X[i] = X[last];
				Y[i] = Y[last];
				Z[i] = Z[last];
				X0[i] = X0[last];
				Y0[i] = Y0[last];
				Z0[i] = Z0[last];
				VX[i] = VX[last];
				VY[i] = VY[last];
				VZ[i] = VZ[last];
				END[i] = END[last];
				AGE[i] = AGE[last];
				LIFE[i] = LIFE[last];
				SIZE[i] = SIZE[last];
				LIGHT[i] = LIGHT[last];
				MIST[i] = MIST[last];
				i--;
			}
		}
	}

	/** The light at a world point: the ship's own inside its hull, the world's outside it. */
	private static int light(ClientLevel level, AircShipView v, double x, double y, double z) {
		final double[] m = v.toShip;
		int lx = (int) Math.floor(m[0] * x + m[1] * y + m[2] * z + m[3]), ly = (int) Math.floor(m[4] * x + m[5] * y + m[6] * z + m[7]), lz = (int) Math.floor(m[8] * x + m[9] * y + m[10] * z + m[11]);
		AircTopology t = v.topology;
		if (t.unitAt(lx - t.ox, ly - t.oy, lz - t.oz) < 0) return LevelRenderer.getLightColor(level, AT.set((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)));
		return LevelRenderer.getLightColor(level, AT.set(lx, ly, lz));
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
