package com.yourname.radaraddon.vehicle.ladder.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.client.VehicleModels;
import com.yourname.radaraddon.campaign.client.VehiclePose;
import com.yourname.radaraddon.vehicle.ladder.BoardingLadderEntity;
import com.yourname.radaraddon.vehicle.ladder.BoardingLadderGeometry;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Boarding ladder (BL-1): GPT's art mesh (vehicle_models/boarding_ladder.json, the art's own axes: X toward the aircraft)
 * turned so its X is the entity's facing, the stages, stays, wheels and feet posed by BoardingLadderGeometry.rig - the same
 * geometry the collision cells use. Top-level class (render path).
 */
public class BoardingLadderRenderer extends EntityRenderer<BoardingLadderEntity> {
    static final String MODEL = "boarding_ladder";

    public BoardingLadderRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = .9f;
    }

    @Override
    public void render(BoardingLadderEntity e, float yaw, float pt, PoseStack p, MultiBufferSource b, int light) {
        double h = Mth.lerp(pt, e.prevHeight, e.renderHeight), feet = Mth.lerp(pt, e.prevFeet, e.feet), wheel = Mth.lerp(pt, e.prevWheel, e.wheel);
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(-(yaw + 90)));   // model +X = the facing (-sin yaw, 0, cos yaw), as BoardingLadderGeometry.worldBox
        VehicleModels.draw(MODEL, new VehiclePose(BoardingLadderGeometry.RIG, BoardingLadderGeometry.rig(h, feet, wheel)), p, b, light, OverlayTexture.NO_OVERLAY);
        p.popPose();
        super.render(e, yaw, pt, p, b, light);
    }

    @Override
    public ResourceLocation getTextureLocation(BoardingLadderEntity e) { return VehicleModels.texture(MODEL); }
}
