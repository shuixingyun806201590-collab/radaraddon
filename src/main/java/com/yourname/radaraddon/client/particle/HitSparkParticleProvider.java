package com.yourname.radaraddon.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** VFX-HIT-1: provider for radaraddon:hit_spark (top-level, AGENTS). */
@OnlyIn(Dist.CLIENT)
public final class HitSparkParticleProvider implements ParticleProvider<SimpleParticleType> {
	private final SpriteSet sprites;

	public HitSparkParticleProvider(SpriteSet sprites) {
		this.sprites = sprites;
	}

	@Override
	public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
		return new HitSparkParticle(level, x, y, z, vx, vy, vz, sprites);
	}
}
