package com.yourname.radaraddon.client.particle;

import com.yourname.radaraddon.client.fx.BackfaceBurst;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * OP-01 backface chip: a hot fragment with gravity, yellow-orange to orange to grey over its life. It rides its
 * burst's ship (moved by the ship's per-tick shift) and stops on the first solid block, ship or terrain, leaving a
 * wisp of smoke and, for the first few, a small flame.
 */
@OnlyIn(Dist.CLIENT)
public class BackfaceChipParticle extends TextureSheetParticle {
	private BackfaceBurst burst;
	private boolean stopped;
	private int stoppedAt;

	protected BackfaceChipParticle(ClientLevel level, double x, double y, double z,
								   double vx, double vy, double vz, SpriteSet sprites) {
		super(level, x, y, z);
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
		this.lifetime = 14 + this.random.nextInt(11);
		this.gravity = 1.0F;
		this.friction = 0.97F;
		this.hasPhysics = false;
		this.quadSize = 0.05F + this.random.nextFloat() * 0.05F;
		this.setSize(0.1F, 0.1F);
		this.pickSprite(sprites);
		colour(0);
	}

	public void attach(BackfaceBurst burst) {
		this.burst = burst;
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	public int getLightColor(float partialTick) {
		return age < lifetime / 2 ? 0xF000F0 : super.getLightColor(partialTick);
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		if (this.age++ >= this.lifetime) {
			this.remove();
			return;
		}
		double nx = this.x, ny = this.y, nz = this.z;
		if (burst != null) {
			Vec3 s = burst.shift();
			nx += s.x; ny += s.y; nz += s.z;
		}
		if (!stopped) {
			this.yd -= 0.04 * this.gravity;
			double tx = nx + this.xd, ty = ny + this.yd, tz = nz + this.zd;
			if (solid(tx, ty, tz)) {
				stopped = true;
				stoppedAt = age;
				this.xd = this.yd = this.zd = 0;
				level.addParticle(ParticleTypes.SMOKE, nx, ny, nz, 0, 0.02, 0);
				if (burst != null && burst.takeFlame()) level.addParticle(ParticleTypes.SMALL_FLAME, nx, ny, nz, 0, 0.005, 0);
				this.lifetime = Math.min(this.lifetime, age + 10);
			} else {
				nx = tx; ny = ty; nz = tz;
				this.xd *= this.friction;
				this.yd *= this.friction;
				this.zd *= this.friction;
			}
		}
		this.setPos(nx, ny, nz);
		colour((float) age / Math.max(1, lifetime));
		if (stopped) this.alpha = Math.max(0f, 1f - (age - stoppedAt) / 10f);
	}

	private boolean solid(double x, double y, double z) {
		BlockPos world = BlockPos.containing(x, y, z);
		if (!level.getBlockState(world).getCollisionShape(level, world).isEmpty()) return true;
		if (burst == null || !burst.onShip()) return false;
		BlockPos yard = BlockPos.containing(burst.toLocal(new Vec3(x, y, z)));
		return !level.getBlockState(yard).getCollisionShape(level, yard).isEmpty();
	}

	/** Yellow-orange, then orange by 30% of life, then cooling to grey. */
	private void colour(float f) {
		if (f < 0.3f) {
			float t = f / 0.3f;
			this.rCol = 1.0f;
			this.gCol = 0.82f - 0.32f * t;
			this.bCol = 0.45f - 0.30f * t;
		} else {
			float t = Math.min(1f, (f - 0.3f) / 0.7f);
			this.rCol = 1.0f - 0.58f * t;
			this.gCol = 0.50f - 0.10f * t;
			this.bCol = 0.15f + 0.23f * t;
		}
	}

	@OnlyIn(Dist.CLIENT)
	public static class Provider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;

		public Provider(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level,
									   double x, double y, double z, double vx, double vy, double vz) {
			return new BackfaceChipParticle(level, x, y, z, vx, vy, vz, this.sprites);
		}
	}
}
