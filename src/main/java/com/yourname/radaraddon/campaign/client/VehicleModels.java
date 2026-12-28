package com.yourname.radaraddon.campaign.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** vehicle_models/<id>.json + textures/vehicle/<id>.png, decoded once per resource reload. */
public final class VehicleModels {
    private static final Map<String, List<VehicleNode>> MODELS = new HashMap<>();

    private VehicleModels() {}

    public static void reset() {
        MODELS.clear();
        if (com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) GroundGeometry.clear();
        else com.mojang.blaze3d.systems.RenderSystem.recordRenderCall(GroundGeometry::clear);
    }

    public static ResourceLocation texture(String id) {
        return new ResourceLocation("radaraddon", "textures/vehicle/" + id + ".png");
    }

    private static List<VehicleNode> load(String id) {
        var location = new ResourceLocation("radaraddon", "vehicle_models/" + id + ".json");
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(location)) {
            List<VehicleNode> nodes = new ArrayList<>();
            for (JsonElement e : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("nodes")) nodes.add(new VehicleNode(e.getAsJsonObject()));
            return nodes;
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot load " + location, ex);
        }
    }

    public static void draw(String id, VehiclePose pose, PoseStack p, MultiBufferSource b, int light, int overlay) {
        // LOD meshes (<id>_lod1/_lod2) share the base model's palette texture (user 10-21: they drew missing-texture).
        int lod = id.indexOf("_lod");
        var out = b.getBuffer(RenderType.entityCutoutNoCull(texture(lod < 0 ? id : id.substring(0, lod))));
        for (VehicleNode n : MODELS.computeIfAbsent(id, VehicleModels::load)) n.draw(p, out, light, overlay, pose);
    }
}
