package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 世界方块上补画 Create 阀门手轮。顶层类，禁止内部类型。
 */
@OnlyIn(Dist.CLIENT)
public class NavalLandingPodBlockEntityRenderer implements BlockEntityRenderer<NavalLandingPodBlockEntity> {

	public NavalLandingPodBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(NavalLandingPodBlockEntity be, float partialTick, PoseStack poseStack,
			MultiBufferSource buffers, int packedLight, int packedOverlay) {
		if (be == null || poseStack == null) {
			return;
		}
		BlockState state = be.getBlockState();
		Direction facing = Direction.UP;
		if (state != null && state.hasProperty(BlockStateProperties.FACING)) {
			facing = state.getValue(BlockStateProperties.FACING);
		}
		poseStack.pushPose();
		NavalLandingPodHandleRender.applyBlockFacing(poseStack, facing);
		NavalLandingPodHandleRender.afterUnbakedOrigin(poseStack, buffers, packedLight);
		poseStack.popPose();
	}
}
