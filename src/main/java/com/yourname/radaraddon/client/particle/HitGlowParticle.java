package com.yourname.radaraddon.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.HitVfxRenderType;
import com.yourname.radaraddon.client.HitVfxVertex;
import com.yourname.radaraddon.vs2.ShipAnchor;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * VFX-HIT-1 soft billboard (card 3.6): flash and glow (fake light; additive, full bright), hot spot and fire tongue (translucent,
 * full bright), all hit_glow.png, and dust (translucent, lit, tinted, hit_dust.png). A hot spot on a ship is anchored (TK-015
 * rule 1): its position is re-resolved from the ship's render transform every tick, so it rides along with a moving tank.
 */
@OnlyIn(Dist.CLIENT)
public class HitGlowParticle extends TextureSheetParticle {
	public static final int SPRITE_GLOW = 0, SPRITE_DUST = 1;

	private final SpriteSet sprites;
	private float size0 = 0.5f, size1 = 0.5f, alpha0 = 1f;
	private boolean additive = true;
	private boolean bright = true;
	private boolean flicker;
	private boolean detached;
	private ShipAnchorPoint anchor;
	private double ox, oy, oz;

	protected HitGlowParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
		super(level, x, y, z);
		this.sprites = sprites;
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
		this.lifetime = 2;
		this.gravity = 0f;
		this.friction = 0.9f;
		this.hasPhysics = false;
		this.setSprite(sprites.get(SPRITE_GLOW, 1));
	}

	/**
	 * @param size0    half size at birth (the quad is twice as wide), @param size1 at death
	 * @param rgb      0xRRGGBB
	 * @param additive add light (flash / glow) or translucent (hot spot, fire, dust)
	 * @param bright   full bright (flash, glow, hot spot, fire) or lit by the world (dust)
	 * @param sprite   {@link #SPRITE_GLOW} / {@link #SPRITE_DUST}
	 */
	public HitGlowParticle setup(int life, float size0, float size1, int rgb, float alpha, boolean additive, boolean bright, int sprite,
	                             boolean flicker) {
		this.lifetime = Math.max(1, life);
		this.size0 = size0;
		this.size1 = size1;
		this.quadSize = size0;
		this.rCol = (rgb >> 16 & 255) / 255f;
		this.gCol = (rgb >> 8 & 255) / 255f;
		this.bCol = (rgb & 255) / 255f;
		this.alpha0 = alpha;
		this.alpha = alpha;
		this.additive = additive;
		this.bright = bright;
		this.flicker = flicker;
		this.setSprite(sprites.get(sprite, 1));
		return this;
	}

	/** The event may be outside loaded terrain and the camera's clipping volume. */
	public void detached() {
		detached = true;
	}

	@Override
	public boolean shouldCull() {
		return !detached && super.shouldCull();
	}

	/** Ride a ship: world position = anchor resolved this tick + (ox, oy, oz). */
	public HitGlowParticle anchor(ShipAnchorPoint a, double ox, double oy, double oz) {
		this.anchor = a != null && a.onShip() ? a : null;
		this.ox = ox;
		this.oy = oy;
		this.oz = oz;
		return this;
	}

	@Override
	public void tick() {
		if (anchor != null) {
			this.xo = this.x;
			this.yo = this.y;
			this.zo = this.z;
			if (this.age++ >= this.lifetime) {
				this.remove();
				return;
			}
			Vec3 p = ShipAnchor.resolve(this.level, anchor);
			this.setPos(p.x + ox, p.y + oy, p.z + oz);
		} else {
			super.tick();
		}
		float f = (float) this.age / Math.max(1, this.lifetime);
		float a = alpha0 * (bright ? (1f - f) : (1f - f) * (1f - f) * 0.5f + (1f - f) * 0.5f);
		if (flicker) a *= 0.7f + 0.3f * this.random.nextFloat();
		this.alpha = Math.max(0f, a);
	}

	@Override
	public float getQuadSize(float partialTick) {
		float f = Math.min(1f, (this.age + partialTick) / Math.max(1, this.lifetime));
		return size0 + (size1 - size0) * f;
	}

	/** Additive light (flash, glow), self-lit glow (hot spot, fire) or lit matter (dust). VFX-HIT-2: shader-pack aware. */
	@Override
	public ParticleRenderType getRenderType() {
		return additive ? HitVfxRenderType.ADDITIVE : bright ? HitVfxRenderType.GLOW : ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	/** SingleQuadParticle's camera-facing quad, written in the batch's layout (VFX-HIT-2, {@link HitVfxVertex}). */
	@Override
	public void render(VertexConsumer buffer, Camera camera, float partialTick) {
		ParticleRenderType type = getRenderType();
		if (HitVfxVertex.skip(type)) return;
		boolean entity = HitVfxVertex.entity(type);
		Vec3 cam = camera.getPosition();
		float px = (float) (Mth.lerp(partialTick, this.xo, this.x) - cam.x);
		float py = (float) (Mth.lerp(partialTick, this.yo, this.y) - cam.y);
		float pz = (float) (Mth.lerp(partialTick, this.zo, this.z) - cam.z);
		Quaternionf q = camera.rotation();
		float size = getQuadSize(partialTick);
		if (detached) {
			// Keep angular size and direction as the camera moves. Leave simulation coordinates untouched.
			float fog = com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart();
			float cap = net.minecraft.client.Minecraft.getInstance().options.getEffectiveRenderDistance() * 8f;
			if (fog > 1f) cap = Math.min(cap, fog);
			float distance = Mth.sqrt(px * px + py * py + pz * pz);
			if (distance > cap) {
				float scale = cap / distance;
				px *= scale;
				py *= scale;
				pz *= scale;
				size *= scale;
			}
		}
		Vector3f[] c = {new Vector3f(-1f, -1f, 0f), new Vector3f(-1f, 1f, 0f), new Vector3f(1f, 1f, 0f), new Vector3f(1f, -1f, 0f)};
		for (Vector3f v : c) {
			v.rotate(q);
			v.mul(size);
			v.add(px, py, pz);
		}
		float u0 = getU0(), u1 = getU1(), v0 = getV0(), v1 = getV1();
		int light = getLightColor(partialTick);
		HitVfxVertex.put(buffer, entity, c[0].x(), c[0].y(), c[0].z(), u1, v1, rCol, gCol, bCol, alpha, light);
		HitVfxVertex.put(buffer, entity, c[1].x(), c[1].y(), c[1].z(), u1, v0, rCol, gCol, bCol, alpha, light);
		HitVfxVertex.put(buffer, entity, c[2].x(), c[2].y(), c[2].z(), u0, v0, rCol, gCol, bCol, alpha, light);
		HitVfxVertex.put(buffer, entity, c[3].x(), c[3].y(), c[3].z(), u0, v1, rCol, gCol, bCol, alpha, light);
	}

	@Override
	public int getLightColor(float partialTick) {
		return bright ? 0xF000F0 : super.getLightColor(partialTick);
	}
}
