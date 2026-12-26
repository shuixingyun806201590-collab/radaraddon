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
            case "rgm84_harpoon" -> FleetVisual.HARPOON;
            case "mk41_essm_vls" -> FleetVisual.MK41_EIGHT;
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
        if (model == FleetVisual.CONTACT_MINE) pose.mulPose(Axis.XP.rotationDegrees(180));
        else if (model != FleetVisual.MK41_EIGHT) pose.mulPose(Axis.XP.rotationDegrees(-90));
        mc.getEntityModels().bakeLayer(model.layer).render(pose,output,0,0);
        return output.draft.faces() > 0 ? output.draft : null;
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
