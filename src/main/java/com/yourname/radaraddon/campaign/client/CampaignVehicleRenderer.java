package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignVehicleBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;

/**
 * Campaign node vehicle: art mesh centred on the root block, hull turned to the block FACING, turret / guns / radar
 * articulated from the synced block-entity state; wreck blocks draw the art wreck model.
 */
public class CampaignVehicleRenderer implements BlockEntityRenderer<CampaignVehicleBlockEntity> {
    /** Search radar turn rate, degrees per tick. */
    static final float RADAR_SPIN = 9f;

    public CampaignVehicleRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(CampaignVehicleBlockEntity be, float pt, PoseStack p, MultiBufferSource b, int light, int overlay) {
        CampaignKind kind = be.kind();
        String id = kind == CampaignKind.TOR ? "tor" : kind == CampaignKind.GEPARD ? "gepard" : "t72";
        float hull = be.hullYaw();
        p.pushPose();
        p.translate(.5, 0, .5);
        p.mulPose(Axis.YP.rotationDegrees(hull));
        if (be.wreck()) {
            VehicleModels.draw(id + "_wreck", VehiclePose.REST, p, b, light, overlay);
        } else {
            float yaw = Float.isNaN(be.renderYaw) ? hull : Mth.rotLerp(pt, be.prevRenderYaw, be.renderYaw);
            float pitch = Mth.lerp(pt, be.prevRenderPitch, be.renderPitch);
            long time = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
            float spin = ((time + pt) * RADAR_SPIN) % 360f;
            VehicleModels.draw(id, new VehiclePose(Mth.wrapDegrees(yaw - hull), pitch, spin, kind == CampaignKind.TOR ? be.mask : -1), p, b, light, overlay);
        }
        p.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(CampaignVehicleBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 192;
    }
}
