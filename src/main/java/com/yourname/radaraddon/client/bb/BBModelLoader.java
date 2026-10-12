package com.yourname.radaraddon.client.bb;

import com.google.common.collect.Maps;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public class BBModelLoader extends SimplePreparableReloadListener<Map<ResourceLocation, JsonElement>> {
    protected static final int PATH_SUFFIX_LENGTH = 8;
    protected static final int PATH_PREFIX_LENGTH = 8;
    public static final Map<ResourceLocation, BBModel> MODELS = new HashMap<>();
    private final Gson gson = new Gson();

    @Override
    protected Map<ResourceLocation, JsonElement> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        HashMap<ResourceLocation, JsonElement> map = Maps.newHashMap();

        for (Map.Entry<ResourceLocation, Resource> entry : resourceManager.listResources(
                "objects", path -> path.getPath().endsWith(".bbmodel")).entrySet()) {
            ResourceLocation location = entry.getKey();
            String name = location.getPath();
            ResourceLocation id = new ResourceLocation(location.getNamespace(), name.substring(PATH_PREFIX_LENGTH, name.length() - PATH_SUFFIX_LENGTH));

            try (BufferedReader reader = entry.getValue().openAsReader()) {
                JsonElement jsonElement = GsonHelper.fromJson(this.gson, reader, JsonElement.class);
                map.put(id, jsonElement);
            } catch (IOException | IllegalArgumentException | JsonParseException ex) {
                RadarAddonMod.LOGGER.error("Couldn't parse data file {} from {}", id, location, ex);
            }
        }

        return map;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager resourceManager, ProfilerFiller profiler) {
        MODELS.clear();
        jsonMap.forEach((identifier, jsonElement) ->
                MODELS.put(identifier, new BBModel(jsonElement.getAsJsonObject(), identifier)));
        RadarAddonMod.LOGGER.info("[Carrier/BB] loaded {} bundled bbmodels", MODELS.size());
    }
}
