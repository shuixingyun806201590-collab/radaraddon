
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
public class Gassmoke1Particle extends TextureSheetParticle {
	public static Gassmoke1ParticleProvider provider(SpriteSet spriteSet) {
		return new Gassmoke1ParticleProvider(spriteSet);
	}

	public static class Gassmoke1ParticleProvider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet spriteSet;

		public Gassmoke1ParticleProvider(SpriteSet spriteSet) {
			this.spriteSet = spriteSet;
		}

		public Particle createParticle(SimpleParticleType typeIn, ClientLevel worldIn, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
			try { return new Gassmoke1Particle(worldIn, x, y, z, xSpeed, ySpeed, zSpeed, this.spriteSet); } catch (NullPointerException | IllegalStateException ex) { return null; }
		}
	}

	private final SpriteSet spriteSet;

	protected Gassmoke1Particle(ClientLevel world, double x, double y, double z, double vx, double vy, double vz, SpriteSet spriteSet) {
		super(world, x, y, z);
		this.spriteSet = spriteSet;
		this.setSize(0f, 0f);
		double spd = Math.sqrt(vx * vx + vy * vy + vz * vz);
		float sizeMul = spd > 12.0 ? (float) Math.min(2.6, spd / 10.0) : 1.0f;
		this.quadSize *= 25f * sizeMul;
		this.lifetime = (int) Math.max(1, 150 + (this.random.nextInt(40) - 20));
		this.gravity = 0.01f;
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
			this.setSprite(this.spriteSet.get((this.age / 5) % 35 + 1, 35));
		}
	}
}
