package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.parachute.AirdropCrateEntity;
import com.yourname.radaraddon.parachute.RoundShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * PC-2 / PC-3: a falling airdrop - the packed chest or barrel itself (the block's own model; a double chest both halves),
 * and over it, once the static line has pulled, the round cargo canopy with its lines to the load's top corners, or the
 * cluster of three (RoundCanopyDraw.drawCluster) on slings from the confluence. Drawn unturned, as it will stand.
 * Landed, the chest stands in the world and only the canopies are drawn, collapsing and settling beside it. Top-level
 * class.
 */
public final class AirdropCrateRenderer extends EntityRenderer<AirdropCrateEntity> {

	/** The crate's top corners (the risers), half a block out from its middle. */
	static final double CORNER = 0.45;

	public AirdropCrateRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		shadowRadius = 0.5F;
	}

	@Override
	public ResourceLocation getTextureLocation(AirdropCrateEntity e) {
		return ParachuteRenderer.TEX;
	}

	@Override
	public void render(AirdropCrateEntity e, float entityYaw, float pt, PoseStack ms, MultiBufferSource buffers, int light) {
		boolean landed = e.state() == AirdropCrateEntity.LANDED;
		double deploy = e.deployTicks(pt), time = e.age() + pt, collapse = e.collapse(pt);
		int[] off = e.offset();
		BlockState second = e.block2();
		// the payload as it will stand (not turned: it is put down exactly so), the second half of a double chest beside it;
		// rigged as the reference photos' bundles: on a skid board, webbing straps over it, the packed chutes on top until
		// the static line pulls them
		if (!landed) {
			ms.pushPose();
			ms.translate(-0.5, 0.0, -0.5);
			Minecraft.getInstance().getBlockRenderer().renderSingleBlock(e.block(), ms, buffers, light, OverlayTexture.NO_OVERLAY);
			if (second != null) {
				ms.translate(off[0], 0.0, off[1]);
				Minecraft.getInstance().getBlockRenderer().renderSingleBlock(second, ms, buffers, light, OverlayTexture.NO_OVERLAY);
			}
			ms.popPose();
			rigging(e, ms, buffers, light, off, second != null, deploy);
		}
		if (deploy >= 0.0) {
			ms.pushPose();
			double cx = second != null ? off[0] * 0.5 : 0.0, cz = second != null ? off[1] * 0.5 : 0.0;
			ms.translate(cx, 1.0, cz);                                      // over the middle of the load's top
			Matrix4f m = ms.last().pose();
			Matrix3f nm = ms.last().normal();
			VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RoundCanopyDraw.TEX));
			double ground = landed ? -1.0 + 0.03 : Double.NEGATIVE_INFINITY;
			double hx = CORNER + Math.abs(cx), hz = CORNER + Math.abs(cz);    // the load's top corners
			double[][] corners = new double[4][];
			double[][][] risers = new double[2][2][];
			for (int sx = 0; sx < 2; sx++) {
				for (int sz = 0; sz < 2; sz++) {
					double[] r = {hx * (sx == 1 ? 1 : -1), 0.0, hz * (sz == 1 ? 1 : -1)};
					if (landed) {
						r[1] = Mth.lerp(collapse, r[1], ground);
					}
					risers[sx][sz] = r;
					corners[sx * 2 + sz] = new double[] {hx * (sx == 1 ? 1 : -1), 0.0, hz * (sz == 1 ? 1 : -1)};
				}
			}
			double[] sw = RoundShape.swing(time, deploy);
			double calm = 0.6 * (1.0 - collapse);                            // a crate swings less than a jumper
			int canopyLight = ParachuteRenderer.brighter(light, LevelRenderer.getLightColor(e.level(), e.canopyPos()));
			double drape = landed ? RoundShape.drape(collapse) : 0.0;
			if (e.canopies() >= RoundShape.CLUSTER) {
				RoundCanopyDraw.drawCluster(vc, m, nm, deploy, time, sw[0] * calm * 0.6, sw[1] * calm * 0.6, collapse, drape, ground, e.color(),
						canopyLight, light, corners);
			} else {
				RoundCanopyDraw.draw(vc, m, nm, deploy, time, sw[0] * calm, sw[1] * calm, collapse, drape, ground, e.color(), canopyLight, light, risers);
			}
			ms.popPose();
		}
		super.render(e, entityYaw, pt, ms, buffers, light);
	}

	/** The skid board, the webbing straps (one each way over the top and down the sides), the packs before the line pulls. */
	static void rigging(AirdropCrateEntity e, PoseStack ms, MultiBufferSource buffers, int light, int[] off, boolean pair, double deploy) {
		double x0 = -0.5 + Math.min(0, pair ? off[0] : 0), x1 = 0.5 + Math.max(0, pair ? off[0] : 0);
		double z0 = -0.5 + Math.min(0, pair ? off[1] : 0), z1 = 0.5 + Math.max(0, pair ? off[1] : 0);
		double cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
		BlockState skid = Blocks.SPRUCE_SLAB.defaultBlockState(), strap = Blocks.WHITE_WOOL.defaultBlockState(), pack = Blocks.GRAY_WOOL.defaultBlockState();
		block(ms, buffers, light, skid, x0 - 0.06, -0.13, z0 - 0.06, x1 - x0 + 0.12, 0.26, z1 - z0 + 0.12);   // a bottom slab: half its height shows
		double t = 0.025, w = 0.14;
		block(ms, buffers, light, strap, x0 - t, 1.0, cz - w / 2, x1 - x0 + 2 * t, t, w);
		block(ms, buffers, light, strap, cx - w / 2, 1.0, z0 - t, w, t, z1 - z0 + 2 * t);
		block(ms, buffers, light, strap, x0 - t, 0.0, cz - w / 2, t, 1.0, w);
		block(ms, buffers, light, strap, x1, 0.0, cz - w / 2, t, 1.0, w);
		block(ms, buffers, light, strap, cx - w / 2, 0.0, z0 - t, w, 1.0, t);
		block(ms, buffers, light, strap, cx - w / 2, 0.0, z1, w, 1.0, t);
		if (deploy < 0.0) {
			int n = e.canopies() >= RoundShape.CLUSTER ? RoundShape.CLUSTER : 1;
			for (int k = 0; k < n; k++) {
				double px = n == 1 ? cx : cx + (k - 1) * 0.42 * Math.max(1.0, (x1 - x0) / 1.4);
				block(ms, buffers, light, pack, px - 0.2, 1.0 + t, cz - 0.24, 0.4, 0.22, 0.48);
			}
		}
	}

	/** A block's model stretched into a box (x, y, z the corner; w, h, d the size), unturned. */
	static void block(PoseStack ms, MultiBufferSource buffers, int light, BlockState state, double x, double y, double z, double w, double h, double d) {
		ms.pushPose();
		ms.translate(x, y, z);
		ms.scale((float) w, (float) h, (float) d);
		Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, ms, buffers, light, OverlayTexture.NO_OVERLAY);
		ms.popPose();
	}
}
