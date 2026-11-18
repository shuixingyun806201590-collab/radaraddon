package com.yourname.radaraddon.client.particle;

import com.yourname.radaraddon.client.HitVfxRenderType;
import com.yourname.radaraddon.vs2.ShipAnchor;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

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

	@Override
	public ParticleRenderType getRenderType() {
		return additive ? HitVfxRenderType.ADDITIVE : ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	public int getLightColor(float partialTick) {
		return bright ? 0xF000F0 : super.getLightColor(partialTick);
	}
}
