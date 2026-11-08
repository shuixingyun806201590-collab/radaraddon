package com.yourname.radaraddon.client.particle;

import com.yourname.radaraddon.client.FarParticleCull;
import com.yourname.radaraddon.client.ConventionalShockwaveBurst;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Warium {@code ShockRingParticle}: 可见冲击环，寿命和 quad 有上限以免齐射后吃光帧数。
 * {@code vx} 当作倍率（&lt;1 当 1）。{@code shouldCull=false}；远距走 FarParticleCull 并按拉近比例缩小 quad。
 */
@OnlyIn(Dist.CLIENT)
public class WariumShockRingParticle extends TextureSheetParticle {
	private final SpriteSet sprites;
	private final float grow;
	private final double ox;
	private final double oy;
	private final double oz;
	private ConventionalShockwaveBurst front;

	protected WariumShockRingParticle(ClientLevel level, double x, double y, double z,
									  double sizeHint, SpriteSet sprites) {
		super(level, x, y, z);
		this.sprites = sprites;
		this.grow = sizeHint >= 1.0 ? (float) Math.min(sizeHint, 12.0) : 1.0F;
		this.ox = x;
		this.oy = y;
		this.oz = z;
		this.setSize(0.2F, 0.2F);
		this.lifetime = 28;
		this.gravity = 0.0F;
		this.hasPhysics = false;
		this.xd = 0.0;
		this.yd = 0.0;
		this.zd = 0.0;
		this.setSpriteFromAge(sprites);
	}

	@Override
	public boolean shouldCull() {
		return false;
	}

	@Override
	public int getLightColor(float partialTick) {
		return 0xF000F0;
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	/** The packed conventional front uses the same radius and clock as the refractive shell. */
	public void followFront(ConventionalShockwaveBurst burst, int elapsed) {
		front = burst;
		lifetime = (int) Math.ceil(burst.frontLife());
		age = Math.max(0, Math.min(elapsed, lifetime));
		setSpriteFromAge(sprites);
	}

	@Override
	public float getQuadSize(float partialTicks) {
		if (front != null && (!ShaderPipelineCompat.packInUse() || ShaderPipelineCompat.shadowPass())) return 0.0F;
		float q = front == null ? Math.min(36.0F, (float) (8.5 * (age + partialTicks) * grow))
				: (float) front.front(age + partialTicks);
		Minecraft mc = Minecraft.getInstance();
		if (mc.gameRenderer == null) {
			return q;
		}
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		double trueDist = cam.distanceTo(new Vec3(this.ox, this.oy, this.oz));
		if (front == null && trueDist > 180.0) {
			q = Math.max(q, (float) Math.min(36.0, trueDist * 0.03));
		}
		double drawDist = cam.distanceTo(new Vec3(this.x, this.y, this.z));
		if (trueDist > 8.0 && drawDist > 8.0 && Math.abs(drawDist - trueDist) > 4.0) {
			q = (float) (q * (drawDist / trueDist));
			if (front == null && q > 36.0F) q = 36.0F;
		}
		return q;
	}

	@Override
	public void tick() {
		super.tick();
		float q = this.getQuadSize(0.0F);
		float bb = Math.min(q, 12.0F);
		this.setSize(bb, bb);
		if (!this.removed) {
			if (front != null) {
				setSpriteFromAge(sprites);
				setAlpha((float) Math.sqrt(ConventionalShockwaveBurst.clamp(1.0 - age / front.frontLife())));
			} else {
				this.setSprite(this.sprites.get((this.age / 21) % 4 + 1, 4));
			}
		}
	}

	@OnlyIn(Dist.CLIENT)
	public static class Provider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;

		public Provider(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level,
									   double x, double y, double z, double vx, double vy, double vz) {
			WariumShockRingParticle p = new WariumShockRingParticle(level, x, y, z, vx, sprites);
			FarParticleCull.mark(p, x, y, z);
			return p;
		}
	}
}
