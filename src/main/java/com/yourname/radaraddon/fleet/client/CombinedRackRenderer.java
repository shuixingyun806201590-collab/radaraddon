package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bread.block.CombinedRackBlock;
import com.yourname.radaraddon.bread.block.entity.CombinedRackBlockEntity;
import com.yourname.radaraddon.fleet.Kh38Mount;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Draws the registered Fleet entity meshes on their occupied rails. */
public final class CombinedRackRenderer implements BlockEntityRenderer<CombinedRackBlockEntity> {
    public CombinedRackRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(CombinedRackBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        var state = be.getBlockState();
        if (!(state.getBlock() instanceof CombinedRackBlock rack)) return;
        Direction facing = state.getValue(CombinedRackBlock.FACING);
        int shift = com.yourname.radaraddon.aam.RackVisualShift.readForge(be);
        if (shift == 0) shift = com.yourname.radaraddon.aam.RackVisualShift.cachedPacked(be.getBlockPos());
        for (int rail = 1; rail <= rack.capacity(); rail++) {
            var round = rack.round(state, rail).fleet;
            if (round == null) continue;
            var center = rack.railCenter(state, BlockPos.ZERO, rail, shift);
            pose.pushPose();
            pose.translate(center.x, center.y, center.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
            pose.mulPose(Axis.ZP.rotationDegrees(rack.railRoll(rail)));
            pose.scale(.65f, .65f, .65f);
            if(round.meshModel())pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            if(!round.meshModel())pose.mulPose(Axis.ZP.rotationDegrees(Kh38Mount.MODEL_Z_ROTATION));
            if(round.meshModel())SamModels.raw(round.id,-1,null,pose,buffers,light,overlay);
            else {
                FleetVisual mounted=FleetModels.missile(round);
                if(be.getLevel()!=net.minecraft.client.Minecraft.getInstance().level || !FleetPayloadMesh.draw(mounted,pose,buffers,light,overlay))FleetModels.draw(mounted,pose,buffers,light,overlay,null);
            }
            pose.popPose();
        }
    }

    @Override public int getViewDistance() { return 256; }
}
