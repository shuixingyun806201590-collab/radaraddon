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

/** Fast metal-chip tracers. No physics, no entities. */
@OnlyIn(Dist.CLIENT)
public class WariumFragParticle extends TextureSheetParticle {

	protected WariumFragParticle(ClientLevel level, double x, double y, double z,
								 double vx, double vy, double vz, SpriteSet sprites) {
		super(level, x, y, z);
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
		this.lifetime = 18 + this.random.nextInt(10);
		this.gravity = 1.15F;
		this.friction = 0.985F;
		this.hasPhysics = false;
		this.quadSize = 0.42F + this.random.nextFloat() * 0.28F;
		this.setSize(0.35F, 0.35F);
		this.roll = this.random.nextFloat() * ((float) Math.PI * 2.0F);
		this.oRoll = this.roll;
		this.rCol = 0.78F + this.random.nextFloat() * 0.18F;
		this.gCol = 0.74F + this.random.nextFloat() * 0.12F;
		this.bCol = 0.62F + this.random.nextFloat() * 0.10F;
		this.pickSprite(sprites);
	}

	@Override
	public boolean shouldCull() {
		return true;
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
		this.oRoll = this.roll;
		this.roll += 0.55F;
		super.tick();
		if (this.age > this.lifetime - 10) {
			this.alpha *= 0.82F;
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
			return new WariumFragParticle(level, x, y, z, vx, vy, vz, this.sprites);
		}
	}
}
