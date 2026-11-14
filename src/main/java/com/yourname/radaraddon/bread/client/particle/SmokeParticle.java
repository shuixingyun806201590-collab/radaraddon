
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
public class SmokeParticle extends TextureSheetParticle {
	public static SmokeParticleProvider provider(SpriteSet spriteSet) {
		return new SmokeParticleProvider(spriteSet);
	}

	public static class SmokeParticleProvider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet spriteSet;

		public SmokeParticleProvider(SpriteSet spriteSet) {
			this.spriteSet = spriteSet;
		}

		public Particle createParticle(SimpleParticleType typeIn, ClientLevel worldIn, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
			try { return new SmokeParticle(worldIn, x, y, z, xSpeed, ySpeed, zSpeed, this.spriteSet); } catch (NullPointerException | IllegalStateException ex) { return null; }
		}
	}

	private final SpriteSet spriteSet;

	protected SmokeParticle(ClientLevel world, double x, double y, double z, double vx, double vy, double vz, SpriteSet spriteSet) {
		super(world, x, y, z);
		this.spriteSet = spriteSet;
		this.setSize(0.5f, 0.5f);
		this.quadSize *= 40f;
		this.lifetime = 200;
		this.gravity = 0.1f;
		this.hasPhysics = true;
		this.xd = vx * 0.5;
		this.yd = vy * 0.5;
		this.zd = vz * 0.5;
		this.pickSprite(spriteSet);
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
	}
}
