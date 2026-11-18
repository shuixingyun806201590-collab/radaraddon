package com.yourname.radaraddon.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.HitVfxClient;
import com.yourname.radaraddon.client.HitVfxRenderType;
import com.yourname.radaraddon.client.HitVfxVertex;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * VFX-HIT-2 mark on a struck block face (card 3.4): a quad lying on the face, its four corners kept in the hit's frame
 * (shipyard on a ship, TK-015 rule 1) and turned into world space every frame through the ship's render transform
 * ({@link HitVfxClient#corners}), so the mark rides along with a moving tank. Two layers per mark: the dark mark (lit, translucent,
 * {@link com.yourname.radaraddon.sfx.hit.HitVfxMarks#DECAL_LIFE} ticks, fading at the end) and a short hot glow (self-lit).
 * Removed when the struck block is no longer a full block (checked every 10 ticks).
 */
@OnlyIn(Dist.CLIENT)
public class HitDecalParticle extends TextureSheetParticle {
	public static final int SPRITE_SCRAPE = 0, SPRITE_DENT = 1, SPRITE_HOLE = 2, SPRITE_CHIP = 3, SPRITE_SPLINTER = 4, SPRITE_GLOW = 5;
	private static final int SPRITE_LAST = 5;

	private final SpriteSet sprites;
	private long shipId;
	private final double[] local = new double[12];
	private final double[] world = new double[12];
	private final double[] now = new double[12];
	private final float[] uv = new float[8];
	private int bx, by, bz;
	private boolean hot;
	private int fade = 1;
	private float alpha0 = 1f;

	protected HitDecalParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
		super(level, x, y, z);
		this.sprites = sprites;
		this.xd = this.yd = this.zd = 0;
		this.gravity = 0f;
		this.hasPhysics = false;
		this.lifetime = 20;
		this.setSprite(sprites.get(SPRITE_DENT, SPRITE_LAST));
	}

	/**
	 * @param local corners a, b, c, d in the hit's frame (x, y, z each), wound towards the outside of the face
	 * @param world the same corners in world space now (used when the ship cannot be resolved later)
	 * @param uvs   u, v per corner in 0..1 of the sprite
	 */
	public HitDecalParticle setup(long shipId, double[] local, double[] world, float[] uvs, int bx, int by, int bz, int sprite, int life,
	                              int fade, boolean hot, int rgb, float alpha) {
		this.shipId = shipId;
		System.arraycopy(local, 0, this.local, 0, 12);
		System.arraycopy(world, 0, this.world, 0, 12);
		this.bx = bx;
		this.by = by;
		this.bz = bz;
		this.setSprite(sprites.get(Math.max(0, Math.min(SPRITE_LAST, sprite)), SPRITE_LAST));
		for (int i = 0; i < 4; i++) {
			uv[i * 2] = getU0() + (getU1() - getU0()) * uvs[i * 2];
			uv[i * 2 + 1] = getV0() + (getV1() - getV0()) * uvs[i * 2 + 1];
		}
		this.lifetime = Math.max(1, life);
		this.fade = Math.max(1, Math.min(fade, this.lifetime));
		this.hot = hot;
		this.rCol = (rgb >> 16 & 255) / 255f;
		this.gCol = (rgb >> 8 & 255) / 255f;
		this.bCol = (rgb & 255) / 255f;
		this.alpha0 = alpha;
		this.alpha = alpha;
		place();
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		double ext = 0;
		for (int i = 1; i < 4; i++) {
			ext = Math.max(ext, Math.abs(world[i * 3] - world[0]) + Math.abs(world[i * 3 + 1] - world[1]) + Math.abs(world[i * 3 + 2] - world[2]));
		}
		this.setSize((float) Math.min(2.0, ext + 0.1), (float) Math.min(2.0, ext + 0.1));
		place();
		return this;
	}

	/** Ends it now (the oldest mark when there are too many). */
	public void expire() {
		this.remove();
	}

	/** The particle position (light, culling) = the centre of the corners this tick. */
	private void place() {
		HitVfxClient.corners(this.level, shipId, local, world, now, false);
		this.setPos((now[0] + now[3] + now[6] + now[9]) * 0.25, (now[1] + now[4] + now[7] + now[10]) * 0.25,
				(now[2] + now[5] + now[8] + now[11]) * 0.25);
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
		if (this.age % 10 == 0) {
			BlockPos p = new BlockPos(bx, by, bz);
			BlockState s = this.level.getBlockState(p);
			if (s.isAir() || !s.isCollisionShapeFullBlock(this.level, p)) {
				this.remove();
				return;
			}
		}
		if (shipId != 0L) place();
		float f = (float) this.age / this.lifetime;
		if (hot) {
			// white-orange to dull red while it cools, fading out
			this.gCol = Math.max(0.1f, 0.75f * (1 - f));
			this.bCol = Math.max(0.02f, 0.35f * (1 - f * 1.5f));
			this.alpha = alpha0 * (1 - f);
		} else {
			int left = this.lifetime - this.age;
			this.alpha = left >= fade ? alpha0 : alpha0 * left / (float) fade;
		}
	}

	@Override
	public ParticleRenderType getRenderType() {
		return hot ? HitVfxRenderType.GLOW : ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	public int getLightColor(float partialTick) {
		return hot ? 0xF000F0 : super.getLightColor(partialTick);
	}

	@Override
	public void render(VertexConsumer buffer, Camera camera, float partialTick) {
		ParticleRenderType type = getRenderType();
		if (HitVfxVertex.skip(type)) return;
		boolean entity = HitVfxVertex.entity(type);
		HitVfxClient.corners(this.level, shipId, local, world, now, true);
		Vec3 cam = camera.getPosition();
		int light = getLightColor(partialTick);
		for (int i = 0; i < 4; i++) {
			HitVfxVertex.put(buffer, entity, now[i * 3] - cam.x, now[i * 3 + 1] - cam.y, now[i * 3 + 2] - cam.z, uv[i * 2], uv[i * 2 + 1],
					rCol, gCol, bCol, alpha, light);
		}
	}
}
