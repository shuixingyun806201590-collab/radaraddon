package com.yourname.radaraddon.bread.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class Explosionsmall2Particle extends TextureSheetParticle {
	public static ParticleProvider<SimpleParticleType> provider(SpriteSet spriteSet) {
		return new Explosionsmall2ParticleProvider(spriteSet);
	}

	public static final class Explosionsmall2ParticleProvider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet spriteSet;

		public Explosionsmall2ParticleProvider(SpriteSet spriteSet) {
			this.spriteSet = spriteSet;
		}

		@Override
		public Particle createParticle(SimpleParticleType typeIn, ClientLevel worldIn, double x, double y, double z,
				double xSpeed, double ySpeed, double zSpeed) {
			try {
				return new Explosionsmall2Particle(worldIn, x, y, z, xSpeed, ySpeed, zSpeed, this.spriteSet);
			} catch (NullPointerException | IllegalStateException ex) {
				return null;
			}
		}
	}

	private final SpriteSet spriteSet;

	protected Explosionsmall2Particle(ClientLevel world, double x, double y, double z, double vx, double vy, double vz,
			SpriteSet spriteSet) {
		super(world, x, y, z);
		this.spriteSet = spriteSet;
		this.setSize(0.1f, 0.1f);
		this.quadSize *= 9f;
		this.lifetime = Math.max(1, 80 + (this.random.nextInt(20) - 10));
		this.gravity = -0.015f;
		this.hasPhysics = true;
		this.xd = vx * 0.3;
		this.yd = vy * 0.3;
		this.zd = vz * 0.3;
		this.setSpriteFromAge(spriteSet);
	}

	@Override
	public int getLightColor(float partialTick) {
		return 15728880;
	}

	@Override
	public ParticleRenderType getRenderType() {
		return com.yourname.radaraddon.client.ParticleWaterDepth.sheetOpaque(this);
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.removed) {
			this.setSprite(this.spriteSet.get((this.age / 1) % 123 + 1, 123));
		}
	}
}
