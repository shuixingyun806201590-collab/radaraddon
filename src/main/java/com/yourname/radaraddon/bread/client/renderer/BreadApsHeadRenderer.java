package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import com.yourname.radaraddon.bread.hardkill.BreadApsBaseBlock;
import com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity;
import com.yourname.radaraddon.bread.hardkill.BreadApsLauncherBlock;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;

/**
 * B2A-2 3.2 / 3.4: draws an APS base or launcher from its block-state model. On a live turret everything is first turned
 * with the turret (TurretFrames.renderTurn, as the bread HMG renderer); a base-station launcher's head is then turned about
 * the block's vertical centre line by its bearing. Uses the renderer's buffer only.
 */
public class BreadApsHeadRenderer implements BlockEntityRenderer<BreadApsBlockEntity> {
	public BreadApsHeadRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(BreadApsBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
		BlockState state = be.getBlockState();
		boolean launcher = state.getBlock() instanceof BreadApsLauncherBlock;
		if (!launcher && !(state.getBlock() instanceof BreadApsBaseBlock)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		BlockPos pos = be.getBlockPos();
		BakedModel model = mc.getBlockRenderer().getBlockModel(state);
		// Create already supplied this captured BE's local→world pose. Only real retained turret blocks need the extra turn.
		double[] turn = ContraptionWeapons.byBE(be) == null ? TurretFrames.renderTurn(be.getLevel(), pos, partialTick) : null;
		int lit = turn == null ? light : LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(TurretFrames.point(be.getLevel(), pos, Vec3.atCenterOf(pos), partialTick)));
		pose.pushPose();
		if (turn != null) {
			pose.translate(turn[0], turn[1], turn[2]);
			pose.mulPose(Axis.YP.rotationDegrees((float) -turn[3]));
			pose.translate(-turn[0], -turn[1], -turn[2]);
		}
		if (launcher) {
			pose.translate(0.5, 0.0, 0.5);
			// bearing is clockwise seen from above (+ = right); a positive Y rotation turns counter-clockwise
			pose.mulPose(Axis.YP.rotationDegrees(-be.renderYaw(partialTick)));
			pose.translate(-0.5, 0.0, -0.5);
		}
		mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffer.getBuffer(Sheets.cutoutBlockSheet()), state, model, 1, 1, 1, lit, overlay,
				ModelData.EMPTY, null);
		pose.popPose();
	}
}
