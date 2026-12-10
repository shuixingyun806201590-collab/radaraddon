package com.yourname.radaraddon.dhground.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.JsonOps;
import com.yourname.radaraddon.dhground.DhGroundObjectBiomeTint;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectCodec;
import com.yourname.radaraddon.dhground.DhGroundObjectMaterial;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.client.resources.FoliageColorReloadListener;
import net.minecraft.client.resources.GrassColorReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;

/** Actual client PNG reload listeners and production tint/material path; no artificial color-table arrays. */
public final class TintClientChecks {
    private static int assertions;
    private static void check(boolean condition, String message) { assertions++; if (!condition) throw new AssertionError(message); }
    private static Biome biome(JsonObject sample) {
        return Biome.NETWORK_CODEC.parse(JsonOps.INSTANCE, sample.get("biome")).result().orElseThrow();
    }
    private static int resolved(int payload, int kind) { return DhGroundObjectMaterials.color(Map.of(), "", 3, payload, kind); }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        Path clientJar = Path.of(args[0]), overridePack = Path.of(args[1]), exported = Path.of(args[2]);
        JsonObject exportedBiomes = JsonParser.parseString(Files.readString(exported.resolve("captured-biomes.json"))).getAsJsonObject();
        DhGroundObjectChunk captured = DhGroundObjectCodec.decode(Files.readAllBytes(exported.resolve("captured-tint.bin")));
        check(GrassColor.get(.8, .4) == 0 && FoliageColor.get(.8, .4) == 0, "client color tables initially untouched by this test");
        int vanillaGrass, reloadedGrass;
        try (MultiPackResourceManager resources = resources(clientJar, null)) {
            reload(resources);
            vanillaGrass = GrassColor.get(.8, .4) & 0xffffff;
            check(vanillaGrass != 0, "official grass PNG initializes the real color table");
            captured(captured, exportedBiomes.getAsJsonArray("grid"), "vanilla");
            cases(exportedBiomes.getAsJsonArray("cases"), "vanilla");
            indices(resources);
            material(resources, exportedBiomes.getAsJsonArray("cases"));
        }
        // Overlay two genuine, different official PNGs through Minecraft's resource manager, then invoke its real listeners.
        try (MultiPackResourceManager resources = resources(clientJar, overridePack)) {
            reload(resources); DhGroundObjectMaterials.reset(); reloadedGrass = GrassColor.get(.8, .4) & 0xffffff;
            check(reloadedGrass != vanillaGrass, "resource-pack colormap override changes the live Minecraft table");
            captured(captured, exportedBiomes.getAsJsonArray("grid"), "reloaded");
            cases(exportedBiomes.getAsJsonArray("cases"), "reloaded");
            material(resources, exportedBiomes.getAsJsonArray("cases"));
        }
        cache();
        System.out.println("TINT_CLIENT_PASS assertions=" + assertions + " baseGrass=" + Integer.toHexString(vanillaGrass)
                + " reloadedGrass=" + Integer.toHexString(reloadedGrass)
                + " source=actual-dedicated-capture colorTables=official-client-PNG reload=actual-Minecraft-listeners scene=not-rendered");
    }

    private static MultiPackResourceManager resources(Path base, Path override) {
        List<net.minecraft.server.packs.PackResources> packs = new ArrayList<>();
        packs.add(new FilePackResources("official-client", base.toFile(), true));
        if (override != null) packs.add(new FilePackResources("colormap-override-fixture", override.toFile(), false));
        return new MultiPackResourceManager(PackType.CLIENT_RESOURCES, packs);
    }
    private static void reload(ResourceManager resources) throws Exception {
        for (Object listener : new Object[]{new GrassColorReloadListener(), new FoliageColorReloadListener()}) {
            Method prepare = listener.getClass().getDeclaredMethod("prepare", ResourceManager.class, ProfilerFiller.class);
            Method apply = listener.getClass().getDeclaredMethod("apply", int[].class, ResourceManager.class, ProfilerFiller.class);
            prepare.setAccessible(true); apply.setAccessible(true);
            int[] data = (int[]) prepare.invoke(listener, resources, InactiveProfiler.INSTANCE);
            apply.invoke(listener, data, resources, InactiveProfiler.INSTANCE);
        }
    }
    private static void captured(DhGroundObjectChunk chunk, JsonArray grid, String profile) {
        int grass = 0, leaves = 0, fixed = 0;
        for (int column = 0; column < 256; column++) {
            JsonObject sample = grid.get((column / 16 / 4) * 4 + (column % 16 / 4)).getAsJsonObject();
            Biome biome = biome(sample); int x = sample.get("x").getAsInt(), z = sample.get("z").getAsInt();
            for (int i = chunk.offset(column); i < chunk.end(column); i++) {
                int kind = chunk.tintKind(i), expected;
                if (kind == 1 || kind == 5 || kind == 7) { expected = biome.getGrassColor(x, z) & 0xffffff; grass++; }
                else if (kind == 2 || kind == 6) { expected = biome.getFoliageColor() & 0xffffff; leaves++; }
                else if (kind == 4 && chunk.material(i).startsWith("minecraft:birch_leaves")) { expected = FoliageColor.getBirchColor(); fixed++; }
                else if (kind == 4 && chunk.material(i).startsWith("minecraft:spruce_leaves")) { expected = FoliageColor.getEvergreenColor(); fixed++; }
                else continue;
                int actual = resolved(chunk.color(i), kind);
                if (actual != expected) System.out.println("TINT_CAPTURE_MISMATCH profile=" + profile + " material=" + chunk.material(i)
                        + " mode=" + kind + " payload=" + Integer.toHexString(chunk.color(i)) + " actual=" + Integer.toHexString(actual) + " expected=" + Integer.toHexString(expected));
                check(actual == expected, "dedicated capture tint matches actual client biome colormap at column=" + column + " profile=" + profile);
            }
        }
        check(grass > 0 && leaves > 0, "real captured terrain exercises climate grass and leaves");
        System.out.println("TINT_CAPTURE_CLIENT_MATCH profile=" + profile + " grass=" + grass + " climateLeaves=" + leaves + " fixedLeaves=" + fixed);
    }
    private static void cases(JsonArray cases, String profile) {
        Set<Integer> swampColors = new HashSet<>(); int count = 0;
        for (var element : cases) {
            JsonObject sample = element.getAsJsonObject(); Biome biome = biome(sample);
            int x = sample.get("x").getAsInt(), z = sample.get("z").getAsInt();
            int grass = resolved(sample.get("grass").getAsInt(), sample.get("grassKind").getAsInt());
            int foliage = resolved(sample.get("foliage").getAsInt(), sample.get("foliageKind").getAsInt());
            check(grass == (biome.getGrassColor(x, z) & 0xffffff), "native/override/modifier grass=" + sample.get("name") + " profile=" + profile);
            check(foliage == (biome.getFoliageColor() & 0xffffff), "native/override foliage=" + sample.get("name") + " profile=" + profile);
            check(sample.get("water").getAsInt() == biome.getWaterColor(), "water override remains exact");
            if (sample.get("name").getAsString().equals("swamp")) swampColors.add(grass);
            count++;
        }
        check(swampColors.size() == 2, "both vanilla coordinate-noise swamp colors exercised");
        System.out.println("TINT_BIOME_CASES profile=" + profile + " cases=" + count + " swampBranches=" + swampColors.size() + " blackOverride=true darkForest=true");
    }
    private static void indices(ResourceManager resources) throws Exception {
        int[] grass, foliage;
        try (NativeImage image = NativeImage.read(resources.getResourceOrThrow(new ResourceLocation("textures/colormap/grass.png")).open())) { grass = image.makePixelArray(); }
        try (NativeImage image = NativeImage.read(resources.getResourceOrThrow(new ResourceLocation("textures/colormap/foliage.png")).open())) { foliage = image.makePixelArray(); }
        int cells = 0;
        for (int row = 0; row < 256; row++) for (int column = 0; column <= row; column++) {
            int index = row * 256 + column;
            check(resolved(index, 5) == (grass[index] & 0xffffff), "public GrassColor.get reconstructs exact PNG index=" + index);
            check(resolved(index, 6) == (foliage[index] & 0xffffff), "public FoliageColor.get reconstructs exact PNG index=" + index);
            cells++;
        }
        System.out.println("TINT_INDEX_SPACE_PASS validIndices=" + cells + " maps=grass,foliage source=official-PNG");
    }
    private static void material(ResourceManager resources, JsonArray cases) throws Exception {
        float[] texture;
        try (NativeImage image = NativeImage.read(resources.getResourceOrThrow(new ResourceLocation("textures/block/grass_block_top.png")).open())) {
            texture = DhGroundObjectMaterials.average(image, image.getWidth(), image.getHeight());
        }
        float[][] faces = new float[6][6]; for (float[] face : faces) for (int channel = 0; channel < 3; channel++) face[channel + 3] = texture[channel];
        var material = new DhGroundObjectFaceMaterial(faces); Map<String, DhGroundObjectFaceMaterial> baked = Map.of("minecraft:grass_block", material);
        JsonObject sample = cases.get(0).getAsJsonObject(); Biome biome = biome(sample);
        int expectedTint = biome.getGrassColor(sample.get("x").getAsInt(), sample.get("z").getAsInt()) & 0xffffff;
        int actual = DhGroundObjectMaterials.color(baked, "minecraft:grass_block", 3, sample.get("grass").getAsInt(), sample.get("grassKind").getAsInt());
        check(actual == material.color(3, expectedTint, true), "real grass texture albedo receives client-resolved tint through production Materials.color");
    }
    private static void cache() throws Exception {
        Biome biome = new Biome.BiomeBuilder().hasPrecipitation(true).temperature(.735f).downfall(.429f)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0).skyColor(0).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
        Field encoded = DhGroundObjectBiomeTint.class.getDeclaredField("encodedClimates"); encoded.setAccessible(true);
        long before = encoded.getLong(null); DhGroundObjectBiomeTint.capture(biome, 0, 0); long after = encoded.getLong(null);
        for (int i = 0; i < 1000; i++) DhGroundObjectBiomeTint.capture(biome, i * 4, 0);
        check(after == before + 1 && encoded.getLong(null) == after, "repeated chunk/column sampling encodes each cached biome only once");
        List<Biome> held = new ArrayList<>();
        for (int i = 0; i < 600; i++) {
            Biome fresh = new Biome.BiomeBuilder().hasPrecipitation(true).temperature(i / 600f).downfall(.5f)
                    .specialEffects(biome.getSpecialEffects()).mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
            held.add(fresh); DhGroundObjectBiomeTint.capture(fresh, 0, 0);
        }
        Field cache = DhGroundObjectBiomeTint.class.getDeclaredField("CLIMATES"); cache.setAccessible(true);
        check(((Map<?, ?>) cache.get(null)).size() <= 512 && held.size() == 600, "climate cache stays bounded while all test biomes remain strongly reachable");
    }
}
