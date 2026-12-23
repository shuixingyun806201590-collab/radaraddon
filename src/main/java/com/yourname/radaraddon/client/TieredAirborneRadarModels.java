package com.yourname.radaraddon.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.block.AirborneRadarHardware;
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
import java.util.HashMap;
import java.util.Map;

/** Reloads the four approved meshes as one atomic resource snapshot. */
public final class TieredAirborneRadarModels extends SimplePreparableReloadListener<Map<AirborneRadarHardware, JsonObject>> {
    public static final TieredAirborneRadarModels INSTANCE = new TieredAirborneRadarModels();
    private volatile Map<AirborneRadarHardware, RadarMesh> models = Map.of();

    private TieredAirborneRadarModels() {}

    public static ResourceLocation resource(AirborneRadarHardware hardware) {
        return new ResourceLocation("radaraddon", "models/meshes/" + hardware.id + ".bbmodel");
    }

    @Override
    protected Map<AirborneRadarHardware, JsonObject> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<AirborneRadarHardware, JsonObject> data = new HashMap<>();
        for (AirborneRadarHardware hardware : AirborneRadarHardware.ALL) {
            ResourceLocation path = resource(hardware);
            try (Reader reader = resources.getResourceOrThrow(path).openAsReader()) {
                data.put(hardware, JsonParser.parseReader(reader).getAsJsonObject());
            } catch (IOException exception) {
                throw new IllegalStateException("Cannot load approved airborne radar mesh: " + path, exception);
            }
        }
        return data;
    }

    @Override
    protected void apply(Map<AirborneRadarHardware, JsonObject> data, ResourceManager resources, ProfilerFiller profiler) {
        Map<AirborneRadarHardware, RadarMesh> loaded = new HashMap<>();
        for (AirborneRadarHardware hardware : AirborneRadarHardware.ALL) {
            loaded.put(hardware, new RadarMesh(new BBModel(data.get(hardware), resource(hardware))));
        }
        models = Map.copyOf(loaded);
    }

    public boolean staticIcon(AirborneRadarHardware hardware) {
        RadarMesh mesh = models.get(hardware);
        return mesh != null && mesh.staticIcon();
    }

    public void render(AirborneRadarHardware hardware, PoseStack pose, MultiBufferSource buffers, int light, Direction facing) {
        render(hardware, pose, buffers, light, facing, null, 0);
    }

    public void render(AirborneRadarHardware hardware, PoseStack pose, MultiBufferSource buffers, int light, Direction facing,
                       AesaArrayBlockEntity be, float partialTick) {
        RadarMesh model = models.get(hardware);
        if (model == null) return;
        pose.pushPose();
        // BBMesh already converts 16 model units to one block. Keep the approved
        // coordinates, including N036 V1.1's local height edit; only seat the base.
        pose.translate(0.5, -hardware.minY / 16.0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - facing.toYRot()));
        model.render(pose, buffers, light, be, facing, partialTick);
        pose.popPose();
    }
}
