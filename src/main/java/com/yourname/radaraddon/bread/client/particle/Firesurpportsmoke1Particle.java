
package com.yourname.radaraddon.bread.client.particle;

import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.api.distmarker.Dist;

import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.multiplayer.ClientLevel;

@OnlyIn(Dist.CLIENT)
public class Firesurpportsmoke1Particle extends TextureSheetParticle {
	public static Firesurpportsmoke1ParticleProvider provider(SpriteSet spriteSet) {
		return new Firesurpportsmoke1ParticleProvider(spriteSet);
	}

	public static class Firesurpportsmoke1ParticleProvider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet spriteSet;

		public Firesurpportsmoke1ParticleProvider(SpriteSet spriteSet) {
			this.spriteSet = spriteSet;
		}

		public Particle createParticle(SimpleParticleType typeIn, ClientLevel worldIn, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
			try { return new Firesurpportsmoke1Particle(worldIn, x, y, z, xSpeed, ySpeed, zSpeed, this.spriteSet); } catch (NullPointerException | IllegalStateException ex) { return null; }
		}
	}

	private final SpriteSet spriteSet;

	protected Firesurpportsmoke1Particle(ClientLevel world, double x, double y, double z, double vx, double vy, double vz, SpriteSet spriteSet) {
		super(world, x, y, z);
		this.spriteSet = spriteSet;
		this.setSize(0f, 0f);
		this.quadSize *= 25f;
		this.lifetime = (int) Math.max(1, 110 + (this.random.nextInt(20) - 10));
		this.gravity = 0.01f;
		this.hasPhysics = false;
		this.xd = vx * 0.25;
		this.yd = vy * 0.25;
		this.zd = vz * 0.25;
		this.setSpriteFromAge(spriteSet);
	}

	@Override
	public int getLightColor(float partialTick) {
		return com.yourname.radaraddon.client.PackSmokeLight.of(super.getLightColor(partialTick));
	}

	@Override
	public ParticleRenderType getRenderType() {
		return com.yourname.radaraddon.client.ParticleWaterDepth.sheetOpaque(this);
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.removed) {
			this.setSprite(this.spriteSet.get((this.age / 2) % 61 + 1, 61));
		}
	}
}
