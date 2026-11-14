package com.yourname.radaraddon.client.particle;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Old rocket-shrapnel look (sooty streak) without an arrow entity.
 * Gravity matches AbstractArrow (~0.05/tick): particle gravity is scaled by 0.04.
 */
@OnlyIn(Dist.CLIENT)
public class WariumSmokeShrapnelParticle extends TextureSheetParticle {

	protected WariumSmokeShrapnelParticle(ClientLevel level, double x, double y, double z,
										  double vx, double vy, double vz, SpriteSet sprites) {
		super(level, x, y, z);
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
		this.lifetime = 52 + this.random.nextInt(24);
		this.gravity = 1.35F;
		this.friction = 0.99F;
		this.hasPhysics = false;
		this.quadSize = 0.62F + this.random.nextFloat() * 0.38F;
		this.setSize(0.45F, 0.45F);
		this.rCol = 0.18F + this.random.nextFloat() * 0.08F;
		this.gCol = 0.16F + this.random.nextFloat() * 0.06F;
		this.bCol = 0.14F + this.random.nextFloat() * 0.05F;
		this.alpha = 0.95F;
		this.pickSprite(sprites);
	}

	@Override
	public boolean shouldCull() {
		return false;
	}

	@Override
	public int getLightColor(float partialTick) {
		return com.yourname.radaraddon.client.PackSmokeLight.of(super.getLightColor(partialTick));
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.removed) return;
		if ((this.age % 8) == 0) {
			this.level.addParticle(MianbaosModernwarfareModParticleTypes.SHRAPNEL_TRAILSMOKE_2.get(),
					this.x, this.y, this.z, this.xd * 8.0, this.yd * 8.0, this.zd * 8.0);
		}
		if (this.age > this.lifetime - 10) {
			this.alpha *= 0.84F;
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
			return new WariumSmokeShrapnelParticle(level, x, y, z, vx, vy, vz, this.sprites);
		}
	}
}
