package com.yourname.radaraddon.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Warium fire-explosion sheets (size 1 / 2 / 3). No block physics — VS ships hitch if they collide. */
@OnlyIn(Dist.CLIENT)
public class WariumFireExplosionParticle extends TextureSheetParticle {
	private final SpriteSet sprites;

	protected WariumFireExplosionParticle(ClientLevel level, double x, double y, double z,
										  double vx, double vy, double vz, SpriteSet sprites,
										  float quadMul, int lifeBase) {
		super(level, x, y, z);
		this.sprites = sprites;
		this.setSize(0.2F, 0.2F);
		this.quadSize *= quadMul;
		this.lifetime = Math.max(1, lifeBase + this.random.nextInt(24) - 12);
		this.gravity = -0.01F;
		this.hasPhysics = false;
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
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
		return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.removed) {
			this.setSpriteFromAge(this.sprites);
		}
	}

	@OnlyIn(Dist.CLIENT)
	public static class Provider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;
		private final float quadMul;
		private final int lifeBase;

		public Provider(SpriteSet sprites, float quadMul, int lifeBase) {
			this.sprites = sprites;
			this.quadMul = quadMul;
			this.lifeBase = lifeBase;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level,
									   double x, double y, double z, double vx, double vy, double vz) {
			return new WariumFireExplosionParticle(level, x, y, z, vx, vy, vz, sprites, quadMul, lifeBase);
		}
	}
}
