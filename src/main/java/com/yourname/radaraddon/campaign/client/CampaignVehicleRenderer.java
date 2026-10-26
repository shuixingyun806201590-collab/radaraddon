package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignVehicleBlockEntity;
import net.minecraft.client.Minecraft;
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
    /** Distance LODs (tools/ai/vehicle_lod.py; user 10-21: the T-72 mesh dropped frames): squared camera distance. */
    static final double LOD1 = 24 * 24, LOD2 = 64 * 64;
    /** Gepard firing: barrels alternate every 2 ticks (600 a minute), each runs back this far. */
    static final float RECOIL = .35f;

    public CampaignVehicleRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(CampaignVehicleBlockEntity be, float pt, PoseStack p, MultiBufferSource b, int light, int overlay) {
        CampaignKind kind = be.kind();
        String id = kind == CampaignKind.TOR ? "tor" : kind == CampaignKind.GEPARD ? "gepard" : kind == CampaignKind.SMERCH ? "smerch" : "t72";
        var cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double d2 = cam.distanceToSqr(be.getBlockPos().getX() + .5, be.getBlockPos().getY() + 1, be.getBlockPos().getZ() + .5);
        String lod = d2 > LOD2 ? "_lod2" : d2 > LOD1 ? "_lod1" : "";
        float hull = be.hullYaw();
        p.pushPose();
        p.translate(.5, 0, .5);
        p.mulPose(Axis.YP.rotationDegrees(hull));
        if (be.wreck()) {
            VehicleModels.draw(id + "_wreck" + lod, VehiclePose.REST, p, b, light, overlay);
        } else {
            float yaw = Float.isNaN(be.renderYaw) ? hull : Mth.rotLerp(pt, be.prevRenderYaw, be.renderYaw);
            float pitch = Mth.lerp(pt, be.prevRenderPitch, be.renderPitch);
            long time = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
            float spin = ((time + pt) * RADAR_SPIN) % 360f;
            float left = 0, right = 0;
            // firedAt is synced every few ticks while the Gepard shoots; recoil runs while it is recent
            if (kind == CampaignKind.GEPARD && time - be.firedAt < 6) {
                float t = time + pt;
                float kick = RECOIL * (1f - (t % 2f) / 2f); // runs back on the shot, returns over 2 ticks
                if (((int) (t / 2f) & 1) == 0) left = kick;
                else right = kick;
            }
            VehicleModels.draw(id + lod, new VehiclePose(Mth.wrapDegrees(yaw - hull), pitch, spin,
                    kind == CampaignKind.TOR ? be.mask : -1, left, right), p, b, light, overlay);
        }
        p.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(CampaignVehicleBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 384; // far ones draw the 1.6k-triangle LOD2 (user 10-21: vehicles vanished at range)
    }
}
