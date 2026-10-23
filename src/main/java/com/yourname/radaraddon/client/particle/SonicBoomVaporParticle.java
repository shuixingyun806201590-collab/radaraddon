package com.yourname.radaraddon.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 音爆白烟：复用 whitetrailsmoke_2 贴图，贴图大、寿命短。顶层类。
 * {@code vx} 传入期望 quad 尺寸（格），速度清零。
 */
@OnlyIn(Dist.CLIENT)
public class SonicBoomVaporParticle extends TextureSheetParticle {
	private final SpriteSet sprites;
	private final float baseQuad;

	protected SonicBoomVaporParticle(ClientLevel level, double x, double y, double z,
									   double sizeHint, SpriteSet sprites) {
		super(level, x, y, z);
		this.sprites = sprites;
		this.setSize(0.8F, 0.8F);
		this.baseQuad = (float) Mth.clamp(sizeHint, 5.0, 28.0);
		this.quadSize = this.baseQuad;
		this.lifetime = 10 + this.random.nextInt(5);
		this.gravity = 0.0F;
		this.hasPhysics = false;
		this.xd = 0.0;
		this.yd = 0.0;
		this.zd = 0.0;
		this.rCol = 0.96F;
		this.gCol = 0.98F;
		this.bCol = 1.0F;
		this.alpha = 0.78F;
		this.setSpriteFromAge(sprites);
	}

	@Override
	public boolean shouldCull() {
		return false;
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	public float getQuadSize(float partialTicks) {
		float t = (this.age + partialTicks) / (float) Math.max(1, this.lifetime);
		float grow = 0.82F + 0.22F * t;
		float fade = 1.0F - t * 0.72F;
		return this.baseQuad * grow * fade;
	}

	@Override
	public void tick() {
		super.tick();
		float life = (float) this.age / (float) Math.max(1, this.lifetime);
		this.alpha = Mth.clamp(0.78F * (1.0F - life), 0.0F, 0.78F);
		if (!this.removed) {
			this.setSprite(this.sprites.get((this.age) % 30 + 1, 30));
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
			return new SonicBoomVaporParticle(level, x, y, z, vx, sprites);
		}
	}
}
