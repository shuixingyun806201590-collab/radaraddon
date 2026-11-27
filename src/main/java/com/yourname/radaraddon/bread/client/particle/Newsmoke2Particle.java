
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
public class Newsmoke2Particle extends com.yourname.radaraddon.client.TerrainSpriteParticle {
	public static Newsmoke2ParticleProvider provider(SpriteSet spriteSet) {
		return new Newsmoke2ParticleProvider(spriteSet);
	}

	public static class Newsmoke2ParticleProvider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet spriteSet;

		public Newsmoke2ParticleProvider(SpriteSet spriteSet) {
			this.spriteSet = spriteSet;
		}

		public Particle createParticle(SimpleParticleType typeIn, ClientLevel worldIn, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
			try { return new Newsmoke2Particle(worldIn, x, y, z, xSpeed, ySpeed, zSpeed, this.spriteSet); } catch (NullPointerException | IllegalStateException ex) { return null; }
		}
	}

	private final SpriteSet spriteSet;

	protected Newsmoke2Particle(ClientLevel world, double x, double y, double z, double vx, double vy, double vz, SpriteSet spriteSet) {
		super(world, x, y, z);
		this.spriteSet = spriteSet;
		this.setSize(0.1f, 0.1f);
		this.quadSize *= 8f;
		com.yourname.radaraddon.client.MissileTrailVis.scale(this, world, x, y, z);
		this.lifetime = com.yourname.radaraddon.munition.MissileSmokeBudget.NEWSMOKE2_LIFETIME;
		this.gravity = 0.005f;
		this.hasPhysics = false; // Decorative exhaust does not need per-particle block collision.
		this.xd = vx * 0.035;
		this.yd = vy * 0.035;
		this.zd = vz * 0.035;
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
			this.setSprite(this.spriteSet.get((this.age / 5) % 67 + 1, 67));
		}
	}
}
