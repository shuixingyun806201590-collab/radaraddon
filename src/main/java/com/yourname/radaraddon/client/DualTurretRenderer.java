package com.yourname.radaraddon.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.rcws.DualTurretEntity;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.inventory.InventoryMenu;

public final class DualTurretRenderer implements BlockEntityRenderer<DualTurretEntity> {
    private static final String ID = "amphibious_dual_turret";
    private BakedModel generation;
    private BakedModel[] parts;

    public DualTurretRenderer(BlockEntityRendererProvider.Context context) {}

    private static void group(JsonObject group, JsonArray all, JsonArray[] parts) {
        int index = switch (group.get("name").getAsString()) {
            case "base" -> 0;
            case "yaw" -> 1;
            case "pitch" -> 2;
            default -> throw new IllegalArgumentException("Unknown mount group");
        };
        for (JsonElement child : group.getAsJsonArray("children")) {
            if (child.isJsonObject()) {
                group(child.getAsJsonObject(), all, parts);
                continue;
            }
            JsonObject e = all.get(child.getAsInt()).getAsJsonObject();
            int slot = index;
            if (index == 2 && e.get("name").getAsString().startsWith("tube_")) {
                slot = e.getAsJsonArray("from").get(0).getAsDouble() > 8 ? 3 : 4;
            }
            parts[slot].add(e);
        }
    }

    private static BakedModel[] bake(Minecraft mc) {
        JsonObject root = RcwsGroupedModel.readJson("models/custom/" + ID + ".json");
        if (root == null) return null;
        JsonArray[] sections = new JsonArray[5];
        for (int i = 0; i < sections.length; i++) sections[i] = new JsonArray();
        for (JsonElement g : root.getAsJsonArray("groups"))
            group(g.getAsJsonObject(), root.getAsJsonArray("elements"), sections);
        Function<Material, TextureAtlasSprite> sprites = m -> mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(m.texture());
        RcwsPartBaker baker = new RcwsPartBaker(sprites);
        BakedModel[] result = new BakedModel[5];
        for (int i = 0; i < result.length; i++) {
            result[i] = RcwsGroupedModel.bake(baker, sprites, "radaraddon:block/" + ID, sections[i], ID + "_" + i);
            if (result[i] == null) return null;
        }
        return result;
    }

    @Override public void render(DualTurretEntity be, float partial, PoseStack pose, MultiBufferSource out, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel marker = mc.getModelManager().getMissingModel();
        if (marker != generation) {
            generation = marker;
            parts = null;
            try { parts = bake(mc); }
            catch (RuntimeException ex) { RadarAddonMod.LOGGER.warn("Unable to bake {}", ID, ex); }
        }
        if (parts == null) {
            RcwsGroupedModel.draw(mc.getBlockRenderer().getBlockModel(be.getBlockState()), pose, out, light);
            return;
        }
        RcwsGroupedModel.draw(parts[0], pose, out, light);
        pose.pushPose();
        var turn=com.yourname.radaraddon.turret.TurretFrames.renderTurn(be.getLevel(),be.getBlockPos(),partial);
        if(turn!=null)com.yourname.radaraddon.tank.client.GroupPose.apply(pose,turn);
        try {
            pose.translate(.5, DualTurretEntity.AXIS, .5);
            pose.mulPose(Axis.YP.rotationDegrees(-be.heading()));
            pose.translate(-.5, -DualTurretEntity.AXIS, -.5);
            RcwsGroupedModel.draw(parts[1], pose, out, light);
            pose.translate(.5, DualTurretEntity.AXIS, .5);
            pose.mulPose(Axis.XP.rotationDegrees(-be.pitch()));
            pose.translate(-.5, -DualTurretEntity.AXIS, -.5);
            RcwsGroupedModel.draw(parts[2], pose, out, light);
            double mg = be.mgRecoil(partial) / 16;
            pose.translate(0, 0, mg);
            RcwsGroupedModel.draw(parts[3], pose, out, light);
            pose.translate(0, 0, be.glRecoil(partial) / 16 - mg);
            RcwsGroupedModel.draw(parts[4], pose, out, light);
        } finally {
            pose.popPose();
        }
    }
}
