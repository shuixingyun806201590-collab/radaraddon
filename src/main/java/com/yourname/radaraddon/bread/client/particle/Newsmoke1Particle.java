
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
public class Newsmoke1Particle extends com.yourname.radaraddon.client.TerrainSpriteParticle {
	public static Newsmoke1ParticleProvider provider(SpriteSet spriteSet) {
		return new Newsmoke1ParticleProvider(spriteSet);
	}

	public static class Newsmoke1ParticleProvider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet spriteSet;

		public Newsmoke1ParticleProvider(SpriteSet spriteSet) {
			this.spriteSet = spriteSet;
		}

		public Particle createParticle(SimpleParticleType typeIn, ClientLevel worldIn, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
			try { return new Newsmoke1Particle(worldIn, x, y, z, xSpeed, ySpeed, zSpeed, this.spriteSet); } catch (NullPointerException | IllegalStateException ex) { return null; }
		}
	}

	private final SpriteSet spriteSet;

	protected Newsmoke1Particle(ClientLevel world, double x, double y, double z, double vx, double vy, double vz, SpriteSet spriteSet) {
		super(world, x, y, z);
		this.spriteSet = spriteSet;
		this.setSize(0.1f, 0.1f);
		this.quadSize *= 20f;
		this.lifetime = (int) Math.max(1, 430 + (this.random.nextInt(40) - 20));
		this.gravity = 0.005f;
		this.hasPhysics = true;
		this.xd = vx * 0.1;
		this.yd = vy * 0.1;
		this.zd = vz * 0.1;
		this.setSpriteFromAge(spriteSet);
	}

	@Override
	public ParticleRenderType getRenderType() {
		return com.yourname.radaraddon.client.ParticleWaterDepth.sheetOpaque(this);
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.removed) {
			this.setSprite(this.spriteSet.get((this.age / 7) % 67 + 1, 67));
		}
	}
}
