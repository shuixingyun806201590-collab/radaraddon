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

/** Warium large-smoke sheets (size 1 / 2 / 3). */
@OnlyIn(Dist.CLIENT)
public class WariumLargeSmokeParticle extends TextureSheetParticle {

	protected WariumLargeSmokeParticle(ClientLevel level, double x, double y, double z,
									   double vx, double vy, double vz, SpriteSet sprites,
									   float quadMul, int lifeBase) {
		super(level, x, y, z);
		this.setSize(5.0F, 5.0F);
		this.quadSize *= quadMul;
		this.lifetime = Math.max(1, lifeBase + this.random.nextInt(320) - 160);
		this.gravity = -0.01F;
		this.hasPhysics = true;
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
		this.pickSprite(sprites);
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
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
			return new WariumLargeSmokeParticle(level, x, y, z, vx, vy, vz, sprites, quadMul, lifeBase);
		}
	}
}
