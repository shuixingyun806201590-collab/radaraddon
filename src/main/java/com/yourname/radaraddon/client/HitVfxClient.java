package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.particle.HitGlowParticle;
import com.yourname.radaraddon.client.particle.HitSparkParticle;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.sfx.hit.HitSfxEvent;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.sfx.hit.HitVfxMath;
import com.yourname.radaraddon.sfx.hit.HitVfxPlan;
import com.yourname.radaraddon.vs2.ShipAnchor;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * VFX-HIT-1 client (render thread, card 3.5): turns one hit event into particles following {@link HitVfxPlan}. Called by
 * {@link HitSfxClient#receive} for every event, whatever the sound switches say. Particles go straight to the particle engine
 * ({@code createParticle}: no vanilla 32-block cut-off, like BackfaceFx), at most {@link #MAX_PER_TICK} per client tick.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class HitVfxClient {
	public static final int MAX_PER_TICK = 900;
	static final boolean LOG = Boolean.getBoolean("radaraddon.hitsfx.log");
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("radaraddon");
	private static final RandomSource RANDOM = RandomSource.create();
	private static final double[] UP = {0, 1, 0};

	private static long budgetTick = Long.MIN_VALUE;
	private static int budgetUsed;

	private HitVfxClient() {}

	/** Colours (0xRRGGBB) per style: flash, glow, spark hot / cool, hot spot. Research doc 1.0 (warm ricochet, user 11-18). */
	private static final int[] FLASH = {0xFFE7B0, 0xFFE3A8, 0xFFC879, 0xFFE0B0};
	private static final int[] GLOW = {0xFF8C33, 0xFF8A3A, 0xFF7322, 0xFFB070};
	private static final int[] SPARK_HOT = {0xFFD878, 0xFFD070, 0xFFB850, 0xFFD080};
	private static final int[] SPARK_COOL = {0xFF5010, 0xFF5A14, 0xE0300A, 0xFF6018};
	private static final int[] HOT_SPOT = {0xFF6A1A, 0xFF7426, 0xF2400D, 0xFF6A1A};
	private static final int EMBER_HOT = 0xFFA640, EMBER_COOL = 0x991405, CHIP = 0x4A4540, TRACER_HOT = 0xFF9A4A, TRACER_COOL = 0xFF3A10,
			FIRE = 0xFF7A1C;

	public static void spawn(Minecraft mc, HitSfxEvent e) {
		ClientLevel level = mc.level;
		if (level == null || e == null || !HitSfxClientConfig.vfxEnabled()) return;
		ShipAnchorPoint anchor = e.shipId != 0L ? new ShipAnchorPoint(e.shipId, e.lx, e.ly, e.lz, e.x, e.y, e.z) : null;
		Vec3 at = anchor != null ? ShipAnchor.resolve(level, anchor) : new Vec3(e.x, e.y, e.z);
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		double dist = cam.distanceTo(at);
		HitVfxPlan p = HitVfxPlan.of(e.kind, e.material, e.caliber, e.count(), e.dir(), e.normal(), dist, setting(mc),
				HitSfxClientConfig.vfxIntensity());
		if (p.empty) return;
		long now = level.getGameTime();
		if (now != budgetTick) {
			budgetTick = now;
			budgetUsed = 0;
		}
		boolean flashOnly = budgetUsed + p.total() > MAX_PER_TICK;
		budgetUsed += flashOnly ? 2 : p.total();
		int s = p.style;
		double[] n = p.n;
		double k = p.k;
		Vec3 face = at.add(n[0] * 0.08, n[1] * 0.08, n[2] * 0.08);
		// billboards are flat quads facing the camera: pull them towards it by their half size so they do not cut into the wall
		// (run 1: a glow half inside the armour showed as a hard-edged rectangle)
		Vec3 toCam = dist > 1.0e-3 ? cam.subtract(at).scale(1.0 / dist) : new Vec3(n[0], n[1], n[2]);
		if (p.flashSize > 0) {
			glow(mc, pull(face, toCam, p.flashSize, dist), Vec3.ZERO, p.flashLife, p.flashSize, p.flashSize * 1.3f, FLASH[s], 1f, true, true,
					HitGlowParticle.SPRITE_GLOW, false);
		}
		if (p.glowSize > 0) {
			glow(mc, pull(face, toCam, p.glowSize, dist), Vec3.ZERO, p.flashLife + 1, p.glowSize, p.glowSize * 1.15f, GLOW[s], p.glowAlpha,
					true, true, HitGlowParticle.SPRITE_GLOW, false);
		}
		if (LOG) LOGGER.info("[HITSFX] vfx {} {} {} dist={} total={}{}", e.kind, e.material, e.caliber, String.format("%.1f", dist), p.total(),
				flashOnly ? " (budget: flash only)" : "");
		if (flashOnly) return;
		// run 2: 0.034 blocks was 1-2 px at 9 blocks and vanished next to CBC's own debris; about 3-4 px now
		float width = (float) (0.02 + 0.04 * k);
		for (int i = 0; i < p.sparks; i++) {
			double[] dir;
			Vec3 from = face;
			int life;
			if (p.style == HitVfxPlan.STYLE_PENETRATE && RANDOM.nextDouble() < p.sparkForward) {
				dir = HitVfxMath.cone(p.d, Math.toRadians(30), RANDOM.nextDouble(), RANDOM.nextDouble());
				from = at.add(-n[0] * 0.3, -n[1] * 0.3, -n[2] * 0.3);
				life = 5 + RANDOM.nextInt(6);
			} else if (p.style == HitVfxPlan.STYLE_RICOCHET) {
				double[] h = HitVfxMath.cone(n, Math.toRadians(80), RANDOM.nextDouble(), RANDOM.nextDouble());
				dir = HitVfxMath.blend(h, p.r, p.sparkBias * (0.5 + 0.5 * RANDOM.nextDouble()));
				life = 4 + RANDOM.nextInt(5);
			} else if (p.style == HitVfxPlan.STYLE_SURFACE) {
				dir = HitVfxMath.cone(n, Math.toRadians(60), RANDOM.nextDouble(), RANDOM.nextDouble());
				life = 2 + RANDOM.nextInt(3);
			} else {
				dir = HitVfxMath.cone(n, Math.toRadians(p.style == HitVfxPlan.STYLE_PENETRATE ? 70 : 75), RANDOM.nextDouble(), RANDOM.nextDouble());
				life = (p.style == HitVfxPlan.STYLE_PENETRATE ? 5 : 3) + RANDOM.nextInt(5);
			}
			double v = p.sparkSpeed * (0.5 + RANDOM.nextDouble());
			spark(mc, from, dir, v, life, width, 2.0f, SPARK_HOT[s], SPARK_COOL[s], 0.5f, 0.88f, false, true, false);
		}
		for (int i = 0; i < p.embers; i++) {
			double[] dir = HitVfxMath.cone(n, Math.toRadians(85), RANDOM.nextDouble(), RANDOM.nextDouble());
			double v = 0.06 + 0.16 * RANDOM.nextDouble();
			int life = (p.style == HitVfxPlan.STYLE_PENETRATE ? 20 : 12) + RANDOM.nextInt(14);
			Particle q = spark(mc, face, dir, v, life, (float) (0.03 + 0.03 * k), 0.5f, EMBER_HOT, EMBER_COOL, 0.9f, 0.96f, true, true, false);
			if (q != null) q.setParticleSpeed(dir[0] * v, dir[1] * v + 0.08, dir[2] * v);
		}
		for (int i = 0; i < p.chips; i++) {
			double[] dir = HitVfxMath.cone(HitVfxMath.blend(n, UP, 0.6), Math.toRadians(50), RANDOM.nextDouble(), RANDOM.nextDouble());
			double v = 0.3 + 0.35 * RANDOM.nextDouble();
			spark(mc, face, dir, v, 20 + RANDOM.nextInt(15), (float) (0.03 + 0.04 * k), 0.4f, CHIP, CHIP, 1.0f, 0.97f, true, false, false);
		}
		if (p.tracer > 0) {
			spark(mc, face, p.r, 1.5 + 0.8 * k, (int) Math.round(5 + 3 * k), (float) (0.04 + 0.04 * k), 2.0f, TRACER_HOT, TRACER_COOL, 0.05f,
					0.99f, false, true, false);
		}
		if (p.hotLife > 0) {
			Vec3 hp = pull(face, toCam, p.hotSize, dist);
			HitGlowParticle h = glow(mc, hp, Vec3.ZERO, p.hotLife, p.hotSize, p.hotSize * 0.7f, HOT_SPOT[s], 0.95f, false, true,
					HitGlowParticle.SPRITE_GLOW, true);
			if (h != null && anchor != null) h.anchor(anchor, hp.x - at.x, hp.y - at.y, hp.z - at.z);
		}
		for (int i = 0; i < p.fire; i++) {
			double[] dir = HitVfxMath.cone(n, Math.toRadians(25), RANDOM.nextDouble(), RANDOM.nextDouble());
			double v = 0.06 + 0.06 * RANDOM.nextDouble();
			float size = (float) ((0.18 + 0.14 * RANDOM.nextDouble()) * k);
			glow(mc, pull(face.add(n[0] * 0.2, n[1] * 0.2, n[2] * 0.2), toCam, size, dist), new Vec3(dir[0] * v, dir[1] * v, dir[2] * v),
					5 + RANDOM.nextInt(4), size, size * 1.6f, FIRE, 0.85f, false, true, HitGlowParticle.SPRITE_GLOW, true);
		}
		for (int i = 0; i < p.smoke; i++) {
			ParticleOptions type = p.style == HitVfxPlan.STYLE_PENETRATE ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE;
			vanilla(mc, type, face, n[0] * 0.04 + jitter(0.02), n[1] * 0.04 + 0.03 + jitter(0.01), n[2] * 0.04 + jitter(0.02));
		}
		if (p.style == HitVfxPlan.STYLE_PENETRATE && k > 1.0) vanilla(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE, face, 0, 0.04, 0);
		if (p.debris > 0 || p.dust > 0) surface(mc, level, p, at, face, toCam, dist);
	}

	/** Towards the camera by a billboard's half size (at most 1.5 blocks, never past the camera). */
	static Vec3 pull(Vec3 at, Vec3 toCam, double half, double dist) {
		double d = Math.min(Math.min(half, 1.5), Math.max(0.0, dist - 0.5));
		return at.add(toCam.x * d, toCam.y * d, toCam.z * d);
	}

	/** Block debris thrown up in a crown, and dust in the block's own colour (earth / stone / wood). */
	private static void surface(Minecraft mc, ClientLevel level, HitVfxPlan p, Vec3 at, Vec3 face, Vec3 toCam, double dist) {
		double[] n = p.n;
		BlockPos pos = BlockPos.containing(at.x - n[0] * 0.2, at.y - n[1] * 0.2, at.z - n[2] * 0.2);
		if (!level.isLoaded(pos)) return;
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) return;
		double[] crown = HitVfxMath.blend(n, UP, 0.6);
		double k = p.k;
		BlockParticleOption block = new BlockParticleOption(ParticleTypes.BLOCK, state);
		for (int i = 0; i < p.debris; i++) {
			double[] dir = HitVfxMath.cone(crown, Math.toRadians(35), RANDOM.nextDouble(), RANDOM.nextDouble());
			double v = (0.25 + 0.45 * RANDOM.nextDouble()) * (0.6 + 0.4 * k);
			vanilla(mc, block, face, dir[0] * v, dir[1] * v, dir[2] * v);
		}
		int col = state.getMapColor(level, pos).col;
		int grey = 0x9A968E;
		int tint = mix(col == 0 ? grey : col, grey, p.material == HitSfxMaterial.WOOD ? 0.45 : 0.3);
		for (int i = 0; i < p.dust; i++) {
			double[] dir = HitVfxMath.cone(crown, Math.toRadians(30), RANDOM.nextDouble(), RANDOM.nextDouble());
			double v = 0.03 + 0.05 * RANDOM.nextDouble();
			float size = (float) ((0.25 + 0.4 * k) * (0.8 + 0.4 * RANDOM.nextDouble()));
			glow(mc, pull(face.add(dir[0] * 0.3 * k, dir[1] * 0.3 * k, dir[2] * 0.3 * k), toCam, size, dist),
					new Vec3(dir[0] * v, dir[1] * v + 0.015, dir[2] * v), 24 + RANDOM.nextInt(20), size, size * 2.2f, tint, 0.45f, false, false,
					HitGlowParticle.SPRITE_DUST, false);
		}
	}

	static int mix(int a, int b, double t) {
		int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
		int g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
		int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | g << 8 | bl;
	}

	private static double jitter(double a) {
		return (RANDOM.nextDouble() * 2 - 1) * a;
	}

	private static HitSparkParticle spark(Minecraft mc, Vec3 from, double[] dir, double v, int life, float width, float lengthTicks, int hot,
	                                      int cool, float gravity, float friction, boolean physics, boolean bright, boolean additive) {
		Particle q = mc.particleEngine.createParticle(ModParticles.HIT_SPARK.get(), from.x, from.y, from.z, dir[0] * v, dir[1] * v, dir[2] * v);
		if (!(q instanceof HitSparkParticle sp)) return null;
		return sp.setup(life, width, lengthTicks, hot, cool, gravity, friction, physics, bright, additive);
	}

	private static HitGlowParticle glow(Minecraft mc, Vec3 at, Vec3 vel, int life, float size0, float size1, int rgb, float alpha, boolean additive,
	                                    boolean bright, int sprite, boolean flicker) {
		Particle q = mc.particleEngine.createParticle(ModParticles.HIT_GLOW.get(), at.x, at.y, at.z, vel.x, vel.y, vel.z);
		if (!(q instanceof HitGlowParticle g)) return null;
		return g.setup(life, size0, size1, rgb, alpha, additive, bright, sprite, flicker);
	}

	/** Vanilla particle with the exact velocity (the vanilla constructors randomise and rescale it). */
	private static void vanilla(Minecraft mc, ParticleOptions type, Vec3 at, double vx, double vy, double vz) {
		Particle q = mc.particleEngine.createParticle(type, at.x, at.y, at.z, vx, vy, vz);
		if (q != null) q.setParticleSpeed(vx, vy, vz);
	}

	static int setting(Minecraft mc) {
		ParticleStatus st = mc.options.particles().get();
		return st == ParticleStatus.ALL ? HitVfxPlan.SETTING_ALL : st == ParticleStatus.DECREASED ? HitVfxPlan.SETTING_DECREASED
				: HitVfxPlan.SETTING_MINIMAL;
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
		budgetTick = Long.MIN_VALUE;
		budgetUsed = 0;
	}
}
