package com.yourname.radaraddon.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.rcws.DualTurretEntity;
import com.yourname.radaraddon.rcws.QuadTurretCycle;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.inventory.InventoryMenu;

public final class QuadTurretRenderer implements BlockEntityRenderer<DualTurretEntity> {
    private static final String ID = "quad_grenade_turret";
    private BakedModel generation;
    private BakedModel[] parts;

    public QuadTurretRenderer(BlockEntityRendererProvider.Context context) {}

    private static void split(JsonObject group, JsonArray all, JsonArray[] sections) {
        int part = switch (group.get("name").getAsString()) {
            case "base", "turret" -> 0;
            case "gun", "cradle" -> 1;
            case "barrel_tl" -> 2;
            case "barrel_tr" -> 3;
            case "barrel_bl" -> 4;
            case "barrel_br" -> 5;
            default -> throw new IllegalArgumentException("Unknown turret group");
        };
        for (JsonElement child : group.getAsJsonArray("children")) {
            if (child.isJsonObject()) split(child.getAsJsonObject(), all, sections);
            else sections[part].add(all.get(child.getAsInt()));
        }
    }

    private static BakedModel[] bake(Minecraft mc) {
        JsonObject root = RcwsGroupedModel.readJson("models/custom/" + ID + ".json");
        if (root == null) return null;
        JsonObject mechanism = root.getAsJsonObject("children").getAsJsonObject("mechanism");
        JsonArray[] sections = new JsonArray[6];
        for (int i = 0; i < sections.length; i++) sections[i] = new JsonArray();
        for (JsonElement group : mechanism.getAsJsonArray("groups"))
            split(group.getAsJsonObject(), mechanism.getAsJsonArray("elements"), sections);
        Function<Material, TextureAtlasSprite> sprites = m -> mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(m.texture());
        RcwsPartBaker baker = new RcwsPartBaker(sprites);
        BakedModel[] result = new BakedModel[sections.length];
        for (int i = 0; i < result.length; i++) {
            result[i] = RcwsGroupedModel.bake(baker, sprites, "radaraddon:block/" + ID, sections[i], ID + "_" + i);
            if (result[i] == null) throw new IllegalStateException("Missing turret part " + i);
        }
        return result;
    }

    @Override public void render(DualTurretEntity be, float partial, PoseStack pose, MultiBufferSource out,
                                 int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel marker = mc.getModelManager().getMissingModel();
        if (generation != marker) {
            generation = marker;
            parts = null;
            try { parts = bake(mc); }
            catch (RuntimeException ex) { RadarAddonMod.LOGGER.warn("Unable to bake {}", ID, ex); }
        }
        pose.pushPose();
        var turn=com.yourname.radaraddon.turret.TurretFrames.renderTurn(be.getLevel(),be.getBlockPos(),partial);
        if(turn!=null)com.yourname.radaraddon.tank.client.GroupPose.apply(pose,turn);
        try {
            pose.translate(.5, 0, .5);
            pose.mulPose(Axis.YP.rotationDegrees(-be.heading()));
            pose.translate(-.5, 0, -.5);
            RcwsGroupedModel.draw(mc.getBlockRenderer().getBlockModel(be.getBlockState()), pose, out, light);
            if (parts == null) return;
            RcwsGroupedModel.draw(parts[0], pose, out, light);
            pose.translate(.5, QuadTurretCycle.PIVOT_Y, QuadTurretCycle.PIVOT_Z);
            pose.mulPose(Axis.XP.rotationDegrees(-be.pitch()));
            pose.translate(-.5, -QuadTurretCycle.PIVOT_Y, -QuadTurretCycle.PIVOT_Z);
            RcwsGroupedModel.draw(parts[1], pose, out, light);
            for (int i = 0; i < 4; i++) {
                double offset = be.barrelRecoil(i, partial) / 16;
                pose.translate(0, 0, offset);
                RcwsGroupedModel.draw(parts[i+2], pose, out, light);
                pose.translate(0, 0, -offset);
            }
        } finally {
            pose.popPose();
        }
    }
}
