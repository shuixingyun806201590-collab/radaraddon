package com.yourname.radaraddon.bread.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class ShellRackBurstParticleProvider implements ParticleProvider<SimpleParticleType> {
	private final SpriteSet spriteSet;
	private final float quadMul;
	private final int life;
	private final int jitter;
	private final float gravity;
	private final int frameDiv;
	private final int frames;

	private ShellRackBurstParticleProvider(SpriteSet spriteSet, float quadMul, int life, int jitter,
			float gravity, int frameDiv, int frames) {
		this.spriteSet = spriteSet;
		this.quadMul = quadMul;
		this.life = life;
		this.jitter = jitter;
		this.gravity = gravity;
		this.frameDiv = frameDiv;
		this.frames = frames;
	}

	/** 主爆火焰（红/橙/黄/黑）。 */
	public static ParticleProvider<SimpleParticleType> flame(SpriteSet spriteSet) {
		return new ShellRackBurstParticleProvider(spriteSet, 10f, 20, 20, -0.75f, 5, 6);
	}

	/** 余烬/灰烟（small + gray）。 */
	public static ParticleProvider<SimpleParticleType> ember(SpriteSet spriteSet) {
		return new ShellRackBurstParticleProvider(spriteSet, 5f, 50, 20, -0.5f, 10, 6);
	}

	@Override
	public Particle createParticle(SimpleParticleType type, ClientLevel world, double x, double y, double z,
			double xSpeed, double ySpeed, double zSpeed) {
		try {
			return new ShellRackBurstParticle(world, x, y, z, xSpeed, ySpeed, zSpeed, this.spriteSet,
					this.quadMul, this.life, this.jitter, this.gravity, this.frameDiv, this.frames);
		} catch (NullPointerException | IllegalStateException ex) {
			return null;
		}
	}
}
