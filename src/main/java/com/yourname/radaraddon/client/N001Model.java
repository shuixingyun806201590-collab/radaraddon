package com.yourname.radaraddon.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.block.N001Block;
import com.yourname.radaraddon.client.bb.BBModel;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.IOException;
import java.io.Reader;

/** Loads the approved free-mesh asset without converting its geometry to cubes. */
public final class N001Model extends SimplePreparableReloadListener<JsonObject> {

    public static final N001Model INSTANCE = new N001Model();
    public static final ResourceLocation MODEL = new ResourceLocation("radaraddon", "models/meshes/n001.bbmodel");
    public static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/block/n001.png");
    private volatile RadarMesh model;

    private N001Model() {}

    @Override
    protected JsonObject prepare(ResourceManager resources, ProfilerFiller profiler) {
        try (Reader reader = resources.getResourceOrThrow(MODEL).openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot load approved N001 mesh: " + MODEL, exception);
        }
    }

    @Override
    protected void apply(JsonObject data, ResourceManager resources, ProfilerFiller profiler) {
        model = new RadarMesh(new BBModel(data, MODEL));
    }

    public void render(PoseStack pose, MultiBufferSource buffers, int light, Direction facing) {
        render(pose, buffers, light, facing, null, 0);
    }

    public void render(PoseStack pose, MultiBufferSource buffers, int light, Direction facing,
                       AesaArrayBlockEntity be, float partialTick) {
        RadarMesh loaded = model;
        if (loaded == null) return;
        pose.pushPose();
        // The artist permits a mounting translation only. BBMesh already divides
        // the approved 16-unit coordinates by 16; there is no additional scale.
        pose.translate(0.5, -N001Block.MODEL_BASE_Y, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - facing.toYRot()));
        loaded.render(pose, buffers, light, be, facing, partialTick);
        pose.popPose();
    }
}
