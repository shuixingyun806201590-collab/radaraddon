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
public class Heavymachinegunfireparticle2Particle extends TextureSheetParticle {
	private final SpriteSet sprites;

	public static Heavymachinegunfireparticle2ParticleProvider provider(SpriteSet sprites) {
		return new Heavymachinegunfireparticle2ParticleProvider(sprites);
	}

	public static class Heavymachinegunfireparticle2ParticleProvider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;
		public Heavymachinegunfireparticle2ParticleProvider(SpriteSet sprites) { this.sprites = sprites; }
		@Override public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
			return new Heavymachinegunfireparticle2Particle(level, x, y, z, sprites);
		}
	}

	protected Heavymachinegunfireparticle2Particle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
		super(level, x, y, z);
		this.sprites = sprites;
		lifetime = 3;
		quadSize = 0.25F;
		setSpriteFromAge(sprites);
	}

	@Override public void tick() {
		if (age++ >= lifetime) remove();
		else setSpriteFromAge(sprites);
	}

	@Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_LIT; }
}
