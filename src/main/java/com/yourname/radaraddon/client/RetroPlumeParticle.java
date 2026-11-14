package com.yourname.radaraddon.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * PC-4 r5 (user 11-12 "这烟和喷气就没做好 做的一坨 需要你去查阅资料和照片或者逐帧分析视频"): the retro rockets' exhaust,
 * worked out from references (NASA public-domain photos and video, card section 0d) - the bread arsenal's own frames
 * (rocketmissiletrail_3 1..8: white-yellow core to orange; newsmoke_2 4..27: a grey puff growing), given the size, speed,
 * life and fade the bread classes fix:
 * <ul>
 * <li>{@link #FLAME}: a small, fast flame sprite down a nozzle's jet, growing and going white-yellow to orange in 3-5
 * ticks - many a tick make one cone of flame per nozzle (the Peacekeeper / AA-2 solid motor: a short, very bright
 * cone). Full bright. Its size follows its speed (a weak jet is short and thin).</li>
 * <li>{@link #SMOKE}: blown out of the flame's tip on down the jet - the jet is far faster than the rig sinks, so its smoke
 * streams thirty-odd blocks out and down, clear of the tank (the nozzles are canted), before it stops, swells, rises a
 * little and drifts with the wind - the billowing, widening column the AA-2 frames show. Striking the ground it spreads
 * along it instead.</li>
 * <li>{@link #DUST}: once the jets reach the ground: blown out along it in a lobe per nozzle (the Soyuz TMA-17
 * touchdown frames: separate radial fingers), tan, swelling, then drifting off downwind as one cloud.</li>
 * </ul>
 * Velocities in blocks a tick, as given. Translucent, fading out over the last of its life. Top-level class.
 */
public class RetroPlumeParticle extends TextureSheetParticle {

	public static final int FLAME = 0, SMOKE = 1, DUST = 2;
	/** A full-throttle flame sprite's speed (blocks a tick): its size scales with how fast it is sent. */
	static final double FLAME_SPEED = 1.1;
	/** The wind the smoke and dust settle into (blocks a tick), turning slowly with the day. */
	static final double WIND = 0.03;

	private final SpriteSet sprites;
	private final int kind;
	private final float size0, size1, alpha0;

	RetroPlumeParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites, int kind) {
		super(level, x, y, z);
		this.sprites = sprites;
		this.kind = kind;
		xd = vx;
		yd = vy;
		zd = vz;
		hasPhysics = false;
		gravity = 0.0F;
		double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
		float jitter = 0.85F + random.nextFloat() * 0.3F;
		if (kind == FLAME) {
			float k = (float) Math.max(0.6, Math.min(1.3, speed / FLAME_SPEED));
			lifetime = 3 + random.nextInt(3);
			size0 = 0.24F * k * jitter;
			size1 = 0.85F * k * jitter;
			alpha0 = 0.95F;
		} else if (kind == SMOKE) {
			lifetime = 60 + random.nextInt(30);
			size0 = 0.9F * jitter;
			size1 = 3.4F * jitter;
			alpha0 = 0.92F;
			float g = 0.86F + random.nextFloat() * 0.1F;                // white-grey, a touch warm
			setColor(g, g * 0.98F, g * 0.95F);
		} else {
			lifetime = 90 + random.nextInt(50);
			size0 = 0.7F * jitter;
			size1 = 4.0F * jitter;
			alpha0 = 0.85F;
			float g = 0.9F + random.nextFloat() * 0.1F;                 // the ground's dust: tan
			setColor(0.80F * g, 0.71F * g, 0.58F * g);
		}
		quadSize = size0;
		alpha = alpha0;
		setSprite(sprites.get(0, lifetime));
	}

	/** The provider for one kind, on the bread frames its particle json names. */
	public static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites, int kind) {
		return (type, level, x, y, z, vx, vy, vz) -> new RetroPlumeParticle(level, x, y, z, vx, vy, vz, sprites, kind);
	}

	@Override
	public void tick() {
		xo = x;
		yo = y;
		zo = z;
		if (age++ >= lifetime) {
			remove();
			return;
		}
		float t = (float) age / lifetime;
		if (kind == FLAME) {
			xd *= 0.82;
			yd *= 0.82;
			zd *= 0.82;
		} else {
			// the jet's push dies in a few blocks; then the wind takes it, smoke rising a little (hot), dust hugging the ground
			double a = level.getDayTime() / 24000.0 * Math.PI * 2.0, wx = Math.cos(a) * WIND, wz = Math.sin(a) * WIND;
			double rise = kind == SMOKE ? 0.02 : 0.006, keep = kind == SMOKE ? 0.96 : 0.9;
			xd = xd * keep + wx * (1.0 - keep);
			yd = yd * keep + rise * (1.0 - keep);
			zd = zd * keep + wz * (1.0 - keep);
		}
		if (kind != FLAME && yd < 0.0 && level.getBlockState(BlockPos.containing(x, y + yd - 0.3, z)).blocksMotion()) {
			yd = 0.0;                                                        // the ground: spread along it, never into it
		}
		move(xd, yd, zd);
		float grow = 1.0F - (1.0F - t) * (1.0F - t);
		quadSize = size0 + (size1 - size0) * grow;
		alpha = t < 0.55F ? alpha0 : alpha0 * Math.max(0.0F, 1.0F - (t - 0.55F) / 0.45F);
		setSprite(sprites.get(age, lifetime));
	}

	@Override
	public int getLightColor(float partialTick) {
		return kind == FLAME ? 15728880 : super.getLightColor(partialTick);
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}
}
