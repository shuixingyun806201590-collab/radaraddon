package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 屁股舱门上的 Create 浅灰阀门手轮（OBJ），不能塞进 JSON cube。顶层类。
 */
@OnlyIn(Dist.CLIENT)
public final class NavalLandingPodHandleRender {

	private static BlockState cached;

	private NavalLandingPodHandleRender() {
	}

	public static void afterUnbakedOrigin(PoseStack pose, MultiBufferSource buffers, int light) {
		BlockState handle = handleState();
		if (handle == null || pose == null || buffers == null) {
			return;
		}
		pose.pushPose();
		pose.translate(0.5, 0.0, 0.5);
		pose.mulPose(Axis.XP.rotationDegrees(180.0f));
		pose.scale(0.42f, 0.42f, 0.42f);
		pose.translate(-0.5, 0.0, -0.5);
		Minecraft.getInstance().getBlockRenderer().renderSingleBlock(
				handle, pose, buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	public static void applyBlockFacing(PoseStack pose, Direction facing) {
		if (pose == null || facing == null) {
			return;
		}
		switch (facing) {
			case DOWN -> pose.mulPose(Axis.XP.rotationDegrees(180.0f));
			case NORTH -> pose.mulPose(Axis.XP.rotationDegrees(90.0f));
			case SOUTH -> {
				pose.mulPose(Axis.XP.rotationDegrees(90.0f));
				pose.mulPose(Axis.YP.rotationDegrees(180.0f));
			}
			case WEST -> {
				pose.mulPose(Axis.XP.rotationDegrees(90.0f));
				pose.mulPose(Axis.YP.rotationDegrees(270.0f));
			}
			case EAST -> {
				pose.mulPose(Axis.XP.rotationDegrees(90.0f));
				pose.mulPose(Axis.YP.rotationDegrees(90.0f));
			}
			default -> {
			}
		}
	}

	private static BlockState handleState() {
		if (cached != null) {
			return cached;
		}
		Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("create", "light_gray_valve_handle"));
		if (block == null) {
			return null;
		}
		cached = block.defaultBlockState();
		return cached;
	}
}
