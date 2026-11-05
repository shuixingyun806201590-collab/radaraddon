package com.yourname.radaraddon.beampd.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.beampd.BeamPdBlockEntity;
import com.yourname.radaraddon.beampd.BeamPdGeometry;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * LZ-1 turret: the art bones as six meshes (tools/ai/import_beam_pd.py) on the art chain: base turned to the facing, yaw
 * (180 - yaw about +Y), pitch (about +X at PIVOT_Y), the two hinged doors (+-105 deg about +Y at the hinges), the emitter
 * glow plate (scaled 0.001..1). Emissive pass with the art's compact_laser_emissive.png. Same chain as BeamPdGeometry.
 */
public class BeamPdRenderer implements BlockEntityRenderer<BeamPdBlockEntity> {
    static final ResourceLocation GLOW = new ResourceLocation("radaraddon", "textures/sam/beam_pd_emissive.png");

    public BeamPdRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(BeamPdBlockEntity be, float pt, PoseStack p, MultiBufferSource b, int light, int overlay) {
        if (be.getLevel() == null || be.isRemoved()) return;
        float[] s = BeamPdTurn.shown(be, pt);
        p.pushPose();
        p.translate(.5, 0, .5);
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(180 - BeamPdBlockEntity.restYaw(be.getBlockState())));
        draw("beam_pd_base", p, b, light, overlay);
        p.popPose();
        p.mulPose(Axis.YP.rotationDegrees(180 - s[0]));
        draw("beam_pd_yaw", p, b, light, overlay);
        p.translate(0, BeamPdGeometry.PIVOT_Y, 0);
        p.mulPose(Axis.XP.rotationDegrees(s[1]));
        draw("beam_pd_pitch", p, b, light, overlay);
        door(p, b, light, overlay, -1, s[2]);
        door(p, b, light, overlay, 1, s[2]);
        if (s[3] > 0.01f) {
            p.pushPose();
            p.translate(0, BeamPdGeometry.EMIT_Y, BeamPdGeometry.EMIT_Z);
            float g = Math.max(0.001f, s[3]);
            p.scale(g, g, g);
            draw("beam_pd_glow", p, b, light, overlay);
            p.popPose();
        }
        p.popPose();
    }

    private static void door(PoseStack p, MultiBufferSource b, int light, int overlay, int side, float open) {
        p.pushPose();
        p.translate(side * BeamPdGeometry.HINGE_X, BeamPdGeometry.HINGE_Y, BeamPdGeometry.HINGE_Z);
        // Art: shutter_left +105, shutter_right -105 about +Y (outward and forward).
        p.mulPose(Axis.YP.rotationDegrees(-side * BeamPdGeometry.DOOR_OPEN_DEG * open));
        draw(side < 0 ? "beam_pd_door_l" : "beam_pd_door_r", p, b, light, overlay);
        p.popPose();
    }

    static void draw(String id, PoseStack p, MultiBufferSource b, int light, int overlay) {
        SamModels.raw(id, -1, null, p, b, light, overlay);
        SamModels.rawGlow(id, GLOW, -1, null, p, b, light, overlay);
    }

    @Override
    public boolean shouldRenderOffScreen(BeamPdBlockEntity be) { return true; }

    @Override
    public int getViewDistance() { return 128; }
}
