package com.yourname.radaraddon.bread.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * BREAD-HMG-2 (user 11-23 "make the cases 3D"): a spent case as a small brass box (six faces in the particle sheet, no own
 * buffer), tumbling in the air, bouncing once or twice, then lying a few seconds. Client only; the server sends the
 * ejection velocity (count 0). Texture {@code hmg_casing}: columns 0-1 the rim, 2-11 the body, 12-15 the neck.
 */
@OnlyIn(Dist.CLIENT)
public class CastingparticleParticle extends TextureSheetParticle {
	static final float HALF_W = 0.028F, HALF_L = 0.085F;
	private final Quaternionf rot = new Quaternionf(), oRot = new Quaternionf();
	private final Vector3f spinAxis;
	private float spin;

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
		setSize(0.12F, 0.12F);
		lifetime = 60 + random.nextInt(20);
		gravity = 1.0F;
		hasPhysics = true;
		xd = vx + (random.nextDouble() - 0.5) * 0.03;
		yd = vy + random.nextDouble() * 0.04;
		zd = vz + (random.nextDouble() - 0.5) * 0.03;
		rot.rotateY(random.nextFloat() * (float) Math.PI * 2.0F).rotateX((random.nextFloat() - 0.5F) * 1.2F);
		oRot.set(rot);
		spinAxis = new Vector3f(random.nextFloat() - 0.5F, random.nextFloat() - 0.5F, random.nextFloat() - 0.5F).normalize();
		spin = 0.45F + random.nextFloat() * 0.35F;
		pickSprite(sprites);
	}

	@Override
	public void tick() {
		xo = x;
		yo = y;
		zo = z;
		oRot.set(rot);
		if (age++ >= lifetime) {
			remove();
			return;
		}
		yd -= 0.04 * gravity;
		double fall = yd;
		move(xd, yd, zd);
		if (onGround) {
			if (fall < -0.08) {
				yd = -fall * 0.35;
				spin *= 0.55F;
			} else {
				yd = 0.0;
				spin *= 0.3F;
			}
			xd *= 0.55;
			zd *= 0.55;
		}
		xd *= 0.98;
		yd *= 0.98;
		zd *= 0.98;
		if (spin > 0.01F) rot.rotateAxis(spin, spinAxis.x, spinAxis.y, spinAxis.z);
	}

	@Override
	public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
		Vec3 cam = camera.getPosition();
		float px = (float) (net.minecraft.util.Mth.lerp(partialTicks, xo, x) - cam.x());
		float py = (float) (net.minecraft.util.Mth.lerp(partialTicks, yo, y) - cam.y()) + HALF_W;
		float pz = (float) (net.minecraft.util.Mth.lerp(partialTicks, zo, z) - cam.z());
		Quaternionf q = new Quaternionf(oRot).slerp(rot, partialTicks);
		int light = getLightColor(partialTicks);
		// each face: outward normal n and tangents (u, v) with u x v = n, so the corners run counter-clockwise from outside
		face(buffer, q, px, py, pz, light, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0.80F);
		face(buffer, q, px, py, pz, light, -1, 0, 0, 0, 0, 1, 0, 1, 0, 0.80F);
		face(buffer, q, px, py, pz, light, 0, 1, 0, 0, 0, 1, 1, 0, 0, 1.00F);
		face(buffer, q, px, py, pz, light, 0, -1, 0, 1, 0, 0, 0, 0, 1, 0.55F);
		face(buffer, q, px, py, pz, light, 0, 0, 1, 1, 0, 0, 0, 1, 0, 0.90F);
		face(buffer, q, px, py, pz, light, 0, 0, -1, 0, 1, 0, 1, 0, 0, 0.70F);
	}

	private void face(VertexConsumer b, Quaternionf q, float px, float py, float pz, int light, float nx, float ny, float nz, float ux, float uy, float uz,
			float vx, float vy, float vz, float shade) {
		float[][] c = { { -1, -1 }, { 1, -1 }, { 1, 1 }, { -1, 1 } };
		boolean cap = nz != 0;
		for (float[] k : c) {
			float lx = nx * HALF_W + (ux * k[0] + vx * k[1]) * HALF_W, ly = ny * HALF_W + (uy * k[0] + vy * k[1]) * HALF_W;
			float lz = nz * HALF_L + (uz * k[0] + vz * k[1]) * HALF_L;
			Vector3f p = q.transform(new Vector3f(lx, ly, lz));
			float texU, texV;
			if (cap) {
				// end caps: the rim (z-) or the neck (z+), a 2 x 2 px patch
				float u0 = nz < 0 ? 0.0F : 13.0F;
				texU = getSpriteU(u0 + (k[0] + 1) * 1.0F);
				texV = getSpriteV(6.0F + (k[1] + 1) * 1.0F);
			} else {
				// long faces: length along the texture's x (rim -> neck), width across rows 2..14
				float along = (lz / HALF_L + 1.0F) * 8.0F;
				float across = (uz == 0 ? k[0] : k[1]) * 0.5F + 0.5F;
				texU = getSpriteU(along);
				texV = getSpriteV(2.0F + across * 12.0F);
			}
			b.vertex(px + p.x, py + p.y, pz + p.z).uv(texU, texV).color(rCol * shade, gCol * shade, bCol * shade, alpha).uv2(light).endVertex();
		}
	}

	private float getSpriteU(float px16) {
		return sprite.getU(px16);
	}

	private float getSpriteV(float px16) {
		return sprite.getV(px16);
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
	}
}
