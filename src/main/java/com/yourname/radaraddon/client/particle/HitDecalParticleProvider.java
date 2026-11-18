package com.yourname.radaraddon.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** VFX-HIT-2: provider for radaraddon:hit_decal (top-level, AGENTS). */
@OnlyIn(Dist.CLIENT)
public final class HitDecalParticleProvider implements ParticleProvider<SimpleParticleType> {
	private final SpriteSet sprites;

	public HitDecalParticleProvider(SpriteSet sprites) {
		this.sprites = sprites;
	}

	@Override
	public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
		return new HitDecalParticle(level, x, y, z, sprites);
	}
}
