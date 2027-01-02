package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.rcws.CannonTurretBlock;
import com.yourname.radaraddon.rcws.HeavyRcwsBlock;
import com.yourname.radaraddon.rcws.LegacyMgRcwsBlock;
import com.yourname.radaraddon.rcws.MgRcwsBlock;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** 底座不动。可水平旋转只偏航，可俯仰再抬头。载入失败就画原来的整块模型。 */
public class RcwsStationRenderer implements BlockEntityRenderer<RcwsStationBlockEntity> {

    public RcwsStationRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(RcwsStationBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffer,
                       int light, int overlay) {
        if (be == null || be.isRemoved()) return;
        BlockState state = be.getBlockState();
        boolean pod = state.getBlock() instanceof CannonTurretBlock;
        boolean heavy = state.getBlock() instanceof HeavyRcwsBlock;
        boolean legacy = state.getBlock() instanceof LegacyMgRcwsBlock;
        if (legacy && !state.getValue(LegacyMgRcwsBlock.ANIMATED)) return;
        RcwsGroupedModel model = legacy ? RcwsGroupedModel.legacyGreen()
                : pod ? RcwsGroupedModel.gunPod() : RcwsGroupedModel.get(heavy);
        pose.pushPose();
        // Create has already applied the captured cell's full transform to this PoseStack.
        double[] turn = com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(be) == null
                ? com.yourname.radaraddon.turret.TurretFrames.renderTurn(be.getLevel(), be.getBlockPos(), partial) : null;
        if (turn != null) {
            pose.translate(turn[0], turn[1]+turn[4], turn[2]);
            pose.mulPose(Axis.YP.rotationDegrees((float) -turn[3]));
            pose.translate(-turn[0], -turn[1], -turn[2]);
            com.yourname.radaraddon.tank.client.GroupPose.apply(pose, be);
        }
        if (model == null) {
            var blocks = Minecraft.getInstance().getBlockRenderer();
            blocks.getModelRenderer().renderModel(pose.last(), buffer.getBuffer(RenderType.cutout()),
                    state, blocks.getBlockModel(state), 1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
            return;
        }
        Direction facing = Direction.NORTH;
        if (state.hasProperty(MgRcwsBlock.FACING)) {
            facing = state.getValue(MgRcwsBlock.FACING);
        }
        float faceY = com.yourname.radaraddon.rcws.RcwsMountPose.faceYaw(facing);
        float rest = com.yourname.radaraddon.rcws.RcwsMountPose.restYaw(facing);
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-faceY));
        pose.translate(-0.5, -0.5, -0.5);
        model.render(pose, buffer, light, be.yaw() - rest, be.pitch());
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(RcwsStationBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}

