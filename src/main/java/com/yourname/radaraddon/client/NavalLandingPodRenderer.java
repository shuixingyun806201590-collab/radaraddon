package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodSeats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer;

/**
 * 摇篮不画；飞行/落地画空心仓 + Create 阀门手轮。顶层类。
 */
public class NavalLandingPodRenderer extends BigCannonProjectileRenderer<NavalLandingPodProjectile> {

	public NavalLandingPodRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public boolean shouldRender(NavalLandingPodProjectile entity, Frustum camera, double camX, double camY, double camZ) {
		if (entity == null || entity.isCradled() || entity.isInvisible()) {
			return false;
		}
		if (NavalLandingPodCabinClient.hideOwnShell(entity)) {
			return false;
		}
		return super.shouldRender(entity, camera, camX, camY, camZ);
	}

	@Override
	public void render(NavalLandingPodProjectile entity, float entityYaw, float partialTicks, PoseStack poseStack,
			MultiBufferSource buffers, int packedLight) {
		if (entity == null || entity.isCradled() || entity.isInvisible()) {
			return;
		}
		if (NavalLandingPodCabinClient.hideOwnShell(entity)) {
			return;
		}
		BlockState blockState = entity.getRenderedBlockState();
		if (blockState.getRenderShape() == RenderShape.MODEL) {
			Vec3 vel = entity.poseDir();
			poseStack.pushPose();
			poseStack.mulPoseMatrix(NavalLandingPodSeats.cbcFacing(vel));
			poseStack.translate(-0.5, -0.5, -0.5);
			Minecraft.getInstance().getBlockRenderer().renderSingleBlock(
					blockState, poseStack, buffers, packedLight, OverlayTexture.NO_OVERLAY);
			poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
			NavalLandingPodHandleRender.afterUnbakedOrigin(poseStack, buffers, packedLight);
			poseStack.popPose();
		}
	}
}
