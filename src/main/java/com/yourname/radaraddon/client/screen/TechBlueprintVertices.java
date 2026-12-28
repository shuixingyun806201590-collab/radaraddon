package com.yourname.radaraddon.client.screen;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.antimissile.SeaRamGeometry;
import com.yourname.radaraddon.fleet.client.FleetVisual;
import com.yourname.radaraddon.fleet.client.SamNode;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.Resource;

import java.io.IOException;

/** Collect BEWLR body vertices without drawing into the world or mutating live model poses. */
final class TechBlueprintVertices implements VertexConsumer {
    private final TechProjection draft = new TechProjection();
    private final float[] xyz = new float[12];
    private int cursor;

    static TechProjection fleet(Minecraft mc, String item) {
        FleetVisual model = switch (item) {
            case "ww2_contact_mine" -> FleetVisual.CONTACT_MINE;
            case "p15_termit" -> FleetVisual.TERMIT;
            case "kh38mt" -> FleetVisual.KH38MT;
            case "spike_nlos" -> FleetVisual.SPIKE;
            case "rgm84_harpoon" -> FleetVisual.HARPOON;
            case "mk62_quickstrike" -> FleetVisual.MK62;
            case "mine_rail_release" -> FleetVisual.MINE_RAIL_RELEASE;
            case "mine_rail_extension" -> FleetVisual.MINE_RAIL_EXTENSION;
            case "mine_rail_rear" -> FleetVisual.MINE_RAIL_REAR;
            case "mk41_essm_cell","mk41_sm6_cell" -> FleetVisual.MK41_SINGLE;
            case "mk41_essm_vls","mk41_sm6_vls" -> FleetVisual.MK41_EIGHT;
            case "sm6_canister" -> FleetVisual.SM6_TUBE;
            case "spike_nlos_box" -> FleetVisual.SPIKE_BOX;
            case "spike_nlos_twin" -> FleetVisual.SPIKE_TWIN;
            case "p800_canister" -> FleetVisual.ONIKS_TUBE;
            case "p800_twin_launcher" -> FleetVisual.ONIKS_TWIN;
            case "3s14_vls" -> FleetVisual.VLS;
            case "p15_rack" -> FleetVisual.TERMIT_RACK;
            case "p15_launcher" -> FleetVisual.TERMIT_BOX;
            case "p800_oniks" -> FleetVisual.ONIKS;
            case "aim54c" -> FleetVisual.AIM54;
            case "kh58" -> FleetVisual.KH58;
            case "rim162_essm" -> FleetVisual.ESSM;
            case "sm6_standard" -> FleetVisual.SM6;
            case "r37m" -> FleetVisual.R37M;
            case "aim260a" -> FleetVisual.AIM260;
            case "ld10" -> FleetVisual.LD10;
            case "kh31p" -> FleetVisual.KH31P;
            default -> null;
        };
        if (model == null) return null;
        var output = new TechBlueprintVertices();
        var pose = new PoseStack();
        switch (model) {
            case MK41_EIGHT,MK41_SINGLE -> { }
            case CONTACT_MINE,MINE_RAIL_RELEASE,MINE_RAIL_EXTENSION,MINE_RAIL_REAR,
                 SPIKE_BOX,SPIKE_TWIN,TERMIT_RACK,TERMIT_BOX,ONIKS_TWIN,ONIKS_TUBE,VLS,SM6_TUBE ->
                    pose.mulPose(Axis.XP.rotationDegrees(180));
            default -> pose.mulPose(Axis.XP.rotationDegrees(-90));
        }
        mc.getEntityModels().bakeLayer(model.layer).render(pose,output,0,0);
        return output.draft.faces() > 0 ? output.draft : null;
    }

    static TechProjection infantry(Minecraft mc) {
        var output = new TechBlueprintVertices();
        var pose = new PoseStack();
        pose.mulPose(Axis.XP.rotationDegrees(180));
        mc.getEntityModels().bakeLayer(net.minecraft.client.model.geom.ModelLayers.PLAYER).render(pose,output,0,0);
        return output.draft;
    }

    static TechProjection mesh(Resource[] files) throws IOException {
        var output = new TechBlueprintVertices();
        var pose = new PoseStack();
        if (files.length == 1) pose.mulPose(Axis.XP.rotationDegrees(-90));
        for (int i=0; i<files.length; i++) {
            // Match SeaRamItemRenderer's base / yaw / pitch assembly at rest.
            if (i == 2) pose.translate(0,SeaRamGeometry.PIVOT_Y,0);
            try (var reader = files[i].openAsReader()) {
                var nodes = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("nodes");
                for (var node : nodes) {
                    new SamNode(node.getAsJsonObject()).draw(pose,output,0,0,-1,null);
                }
            }
        }
        return output.draft;
    }

    @Override public VertexConsumer vertex(double x,double y,double z) {
        xyz[cursor] = (float)x*16;
        xyz[cursor+1] = (float)y*16;
        xyz[cursor+2] = (float)z*16;
        return this;
    }

    @Override public void endVertex() {
        cursor += 3;
        if (cursor == 12) {
            draft.quad(xyz);
            cursor = 0;
        }
    }

    @Override public VertexConsumer color(int r,int g,int b,int a) { return this; }
    @Override public VertexConsumer uv(float u,float v) { return this; }
    @Override public VertexConsumer overlayCoords(int u,int v) { return this; }
    @Override public VertexConsumer uv2(int u,int v) { return this; }
    @Override public VertexConsumer normal(float x,float y,float z) { return this; }
    @Override public void defaultColor(int r,int g,int b,int a) {}
    @Override public void unsetDefaultColor() {}
}
