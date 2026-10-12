package com.yourname.radaraddon.bread.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 面包 2.5.0 药架殉爆火焰/余烬。顶层类，不要做成 EventBus 内部类。
 */
@OnlyIn(Dist.CLIENT)
public final class ShellRackBurstParticle extends TextureSheetParticle {
	private final SpriteSet spriteSet;
	private final int frameDiv;
	private final int frames;

	ShellRackBurstParticle(ClientLevel world, double x, double y, double z, double vx, double vy, double vz,
			SpriteSet spriteSet, float quadMul, int life, int jitter, float gravity, int frameDiv, int frames) {
		super(world, x, y, z);
		this.spriteSet = spriteSet;
		this.frameDiv = Math.max(1, frameDiv);
		this.frames = Math.max(1, frames);
		this.setSize(0.2f, 0.2f);
		this.quadSize *= quadMul;
		this.lifetime = Math.max(1, life + (this.random.nextInt(jitter) - jitter / 2));
		this.gravity = gravity;
		this.hasPhysics = false;
		this.xd = vx * 1.5;
		this.yd = vy * 1.5;
		this.zd = vz * 1.5;
		this.setSpriteFromAge(spriteSet);
	}

	@Override
	public int getLightColor(float partialTick) {
		return 15728880;
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.removed) {
			this.setSprite(this.spriteSet.get((this.age / this.frameDiv) % this.frames + 1, this.frames));
		}
	}
}
