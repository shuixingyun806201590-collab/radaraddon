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

/**
 * BREAD-HMG-2 card 3.3: the bread mod's spent-case particle (castingparticle), as in the 2.7.0 jar (javap): 0.2 x 0.2, life
 * 15 +- 5 ticks, gravity 1, collides, keeps the given velocity, full bright, opaque sheet.
 */
@OnlyIn(Dist.CLIENT)
public class CastingparticleParticle extends TextureSheetParticle {
	public static CastingparticleParticleProvider provider(SpriteSet sprites) {
		return new CastingparticleParticleProvider(sprites);
	}

	public static class CastingparticleParticleProvider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;

		public CastingparticleParticleProvider(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
			return new CastingparticleParticle(level, x, y, z, vx, vy, vz, sprites);
		}
	}

	protected CastingparticleParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
		super(level, x, y, z);
		setSize(0.2F, 0.2F);
		lifetime = Math.max(1, 15 + (random.nextInt(10) - 5));
		gravity = 1.0F;
		hasPhysics = true;
		xd = vx;
		yd = vy;
		zd = vz;
		pickSprite(sprites);
	}

	@Override
	public int getLightColor(float partialTick) {
		return 15728880;
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
	}
}
