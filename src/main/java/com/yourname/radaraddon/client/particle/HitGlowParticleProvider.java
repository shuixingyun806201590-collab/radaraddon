package com.yourname.radaraddon.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** VFX-HIT-1: provider for radaraddon:hit_glow (top-level, AGENTS). */
@OnlyIn(Dist.CLIENT)
public final class HitGlowParticleProvider implements ParticleProvider<SimpleParticleType> {
	private final SpriteSet sprites;

	public HitGlowParticleProvider(SpriteSet sprites) {
		this.sprites = sprites;
	}

	@Override
	public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
		return new HitGlowParticle(level, x, y, z, vx, vy, vz, sprites);
	}
}
