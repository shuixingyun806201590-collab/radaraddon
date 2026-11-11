package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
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
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * PC-2: a falling airdrop - the packed chest or barrel itself (the block's own model), and over it, once the static line
 * has pulled it, the round cargo canopy (RoundCanopyDraw) with its lines to the crate's top corners. Landed, the chest
 * stands in the world and only the canopy is drawn, collapsing and settling beside it. Top-level class.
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
		float heading = Mth.rotLerp(pt, e.yRotO, e.getYRot());
		ms.pushPose();
		ms.mulPose(Axis.YP.rotationDegrees(-heading));
		if (!landed) {
			ms.pushPose();
			ms.translate(-0.5, 0.0, -0.5);
			Minecraft.getInstance().getBlockRenderer().renderSingleBlock(e.block(), ms, buffers, light, OverlayTexture.NO_OVERLAY);
			ms.popPose();
		}
		if (deploy >= 0.0) {
			ms.translate(0.0, 1.0, 0.0);
			Matrix4f m = ms.last().pose();
			Matrix3f nm = ms.last().normal();
			VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(ParachuteRenderer.TEX));
			double ground = landed ? -1.0 + 0.03 : Double.NEGATIVE_INFINITY;
			double[][][] risers = new double[2][2][];
			for (int sx = 0; sx < 2; sx++) {
				for (int sz = 0; sz < 2; sz++) {
					double[] r = {CORNER * (sx == 1 ? 1 : -1), 0.0, CORNER * (sz == 1 ? 1 : -1)};
					if (landed) {
						r[1] = Mth.lerp(collapse, r[1], ground);
					}
					risers[sx][sz] = r;
				}
			}
			double[] sw = RoundShape.swing(time, deploy);
			double calm = 0.6 * (1.0 - collapse);                            // a crate swings less than a jumper
			int canopyLight = ParachuteRenderer.brighter(light, LevelRenderer.getLightColor(e.level(), e.canopyPos()));
			RoundCanopyDraw.draw(vc, m, nm, deploy, time, sw[0] * calm, sw[1] * calm, collapse, landed ? RoundShape.drape(collapse) : 0.0,
					ground, e.color(), canopyLight, light, risers);
		}
		ms.popPose();
		super.render(e, entityYaw, pt, ms, buffers, light);
	}
}
