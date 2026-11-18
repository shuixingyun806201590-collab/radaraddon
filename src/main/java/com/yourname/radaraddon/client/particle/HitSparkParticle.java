package com.yourname.radaraddon.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.HitVfxRenderType;
import com.yourname.radaraddon.client.HitVfxVertex;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * VFX-HIT-1 streak (card 3.6): a quad stretched along the velocity, facing the camera, head bright and tail fading
 * (hit_spark.png). One class for the radial sparks, round embers (short), dark metal chips (not bright) and the deflected tracer
 * (long). The spawner calls {@link #setup}; until then it is a plain short white spark. Translucent but full bright by default:
 * additive light vanishes against a white wall in daylight (real-game run 1, 11-18).
 */
@OnlyIn(Dist.CLIENT)
public class HitSparkParticle extends TextureSheetParticle {
	private float width = 0.05f;
	/** Streak length = speed x this many ticks (never shorter than 1.5 widths). */
	private float lengthTicks = 1.6f;
	private float hr = 1f, hg = 1f, hb = 1f, cr = 1f, cg = 0.5f, cb = 0.1f;
	private boolean additive;
	private boolean bright = true;

	protected HitSparkParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
		super(level, x, y, z);
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
		this.lifetime = 6;
		this.gravity = 0.5f;
		this.friction = 0.92f;
		this.hasPhysics = false;
		this.pickSprite(sprites);
		this.setSize(0.05f, 0.05f);
	}

	/**
	 * @param hot      RGB at birth, @param cool RGB at death (0xRRGGBB)
	 * @param bright   full bright (sparks, embers, tracer) or lit by the world (chips)
	 * @param additive add light (night glow) or translucent (keeps its colour on a white wall in daylight; the default for sparks)
	 */
	public HitSparkParticle setup(int life, float width, float lengthTicks, int hot, int cool, float gravity, float friction, boolean physics,
	                              boolean bright, boolean additive) {
		this.lifetime = Math.max(1, life);
		this.width = width;
		this.lengthTicks = lengthTicks;
		this.hr = (hot >> 16 & 255) / 255f;
		this.hg = (hot >> 8 & 255) / 255f;
		this.hb = (hot & 255) / 255f;
		this.cr = (cool >> 16 & 255) / 255f;
		this.cg = (cool >> 8 & 255) / 255f;
		this.cb = (cool & 255) / 255f;
		this.gravity = gravity;
		this.friction = friction;
		this.hasPhysics = physics;
		this.additive = additive;
		this.bright = bright;
		colour(0f);
		return this;
	}

	@Override
	public void tick() {
		super.tick();
		colour((float) this.age / Math.max(1, this.lifetime));
	}

	private void colour(float f) {
		float t = Math.min(1f, f * 1.4f);
		this.rCol = hr + (cr - hr) * t;
		this.gCol = hg + (cg - hg) * t;
		this.bCol = hb + (cb - hb) * t;
		this.alpha = f < 0.6f ? 1f : Math.max(0f, 1f - (f - 0.6f) / 0.4f);
	}

	/** Additive light, self-lit glow (full bright: sparks, embers, tracer), or lit matter (chips). VFX-HIT-2: shader-pack aware. */
	@Override
	public ParticleRenderType getRenderType() {
		return additive ? HitVfxRenderType.ADDITIVE : bright ? HitVfxRenderType.GLOW : ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	public int getLightColor(float partialTick) {
		return bright ? 0xF000F0 : super.getLightColor(partialTick);
	}

	@Override
	public void render(VertexConsumer buffer, Camera camera, float partialTick) {
		ParticleRenderType type = getRenderType();
		if (HitVfxVertex.skip(type)) return;
		boolean entity = HitVfxVertex.entity(type);
		Vec3 cam = camera.getPosition();
		double hx = Mth.lerp(partialTick, this.xo, this.x) - cam.x;
		double hy = Mth.lerp(partialTick, this.yo, this.y) - cam.y;
		double hz = Mth.lerp(partialTick, this.zo, this.z) - cam.z;
		double vx = this.xd, vy = this.yd, vz = this.zd;
		double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
		double len = Math.max(width * 1.5, speed * lengthTicks);
		double ux, uy, uz;
		if (speed > 1.0e-4) {
			ux = vx / speed; uy = vy / speed; uz = vz / speed;
		} else {
			ux = 0; uy = 1; uz = 0;
		}
		double tx = hx - ux * len, ty = hy - uy * len, tz = hz - uz * len;
		// side = m x u (m: camera -> streak middle), so the quad winds counter-clockwise towards the camera (front face)
		double mx = (hx + tx) * 0.5, my = (hy + ty) * 0.5, mz = (hz + tz) * 0.5;
		double sx = my * uz - mz * uy, sy = mz * ux - mx * uz, sz = mx * uy - my * ux;
		double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (sl < 1.0e-6) {   // looking straight down the streak: draw it as a small square facing the camera
			org.joml.Vector3f l = camera.getLeftVector();
			sx = -l.x(); sy = -l.y(); sz = -l.z();
			sl = 1.0;
			tx = hx - camera.getUpVector().x() * width;
			ty = hy - camera.getUpVector().y() * width;
			tz = hz - camera.getUpVector().z() * width;
		}
		double half = width * 0.5 / sl;
		sx *= half; sy *= half; sz *= half;
		float u0 = getU0(), u1 = getU1(), v0 = getV0(), v1 = getV1();
		int light = getLightColor(partialTick);
		HitVfxVertex.put(buffer, entity, hx + sx, hy + sy, hz + sz, u0, v0, rCol, gCol, bCol, alpha, light);
		HitVfxVertex.put(buffer, entity, hx - sx, hy - sy, hz - sz, u0, v1, rCol, gCol, bCol, alpha, light);
		HitVfxVertex.put(buffer, entity, tx - sx, ty - sy, tz - sz, u1, v1, rCol, gCol, bCol, alpha, light);
		HitVfxVertex.put(buffer, entity, tx + sx, ty + sy, tz + sz, u1, v0, rCol, gCol, bCol, alpha, light);
	}
}
