package com.yourname.radaraddon.dhground;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;

/** Detached tint payloads. Climate entries are exact colormap indices, never colors sampled from a dedicated server. */
public record DhGroundObjectBiomeTint(int grass, int foliage, int water, int grassKind, int foliageKind) {
    private static final int MAX_CLIMATES = 512;
    // Weak keys cannot retain a previous world's registry; serialization occurs once per cached immutable Biome.
    private static final Map<Biome, Integer> CLIMATES = new WeakHashMap<>();
    private static long encodedClimates;

    public static DhGroundObjectBiomeTint capture(Biome biome, double x, double z) {
        var effects = biome.getSpecialEffects();
        var modifier = effects.getGrassColorModifier();
        boolean climateGrass = effects.getGrassColorOverride().isEmpty() && modifier != BiomeSpecialEffects.GrassColorModifier.SWAMP;
        boolean climateFoliage = effects.getFoliageColorOverride().isEmpty();
        int index = climateGrass || climateFoliage ? climateIndex(biome) : 0;
        int grassKind = climateGrass ? (modifier == BiomeSpecialEffects.GrassColorModifier.DARK_FOREST
                ? DhGroundObjectMaterial.CLIMATE_DARK_FOREST : DhGroundObjectMaterial.CLIMATE_GRASS) : DhGroundObjectMaterial.GRASS;
        int grass = climateGrass ? index : modifier.modifyColor(x, z, effects.getGrassColorOverride().orElse(0));
        int foliage = climateFoliage ? index : effects.getFoliageColorOverride().orElseThrow();
        return new DhGroundObjectBiomeTint(grass, foliage, biome.getWaterColor(), grassKind,
                climateFoliage ? DhGroundObjectMaterial.CLIMATE_FOLIAGE : DhGroundObjectMaterial.FOLIAGE);
    }

    private static synchronized int climateIndex(Biome biome) {
        Integer cached = CLIMATES.get(biome);
        if (cached != null) return cached;
        // 1.20.1 has no public downfall getter. Its public network codec exposes the immutable climate settings
        // without private-field reflection, registry lookup, client classes, resource loading or disk I/O.
        JsonElement encoded = Biome.NETWORK_CODEC.encodeStart(JsonOps.INSTANCE, biome).result()
                .orElseThrow(() -> new IllegalArgumentException("Biome climate cannot be represented by its public codec"));
        float temperature = biome.getBaseTemperature(), downfall = encoded.getAsJsonObject().get("downfall").getAsFloat();
        if (!Float.isFinite(temperature) || !Float.isFinite(downfall)) throw new IllegalArgumentException("Non-finite biome climate");
        double t = Mth.clamp(temperature, 0.0F, 1.0F), rain = Mth.clamp(downfall, 0.0F, 1.0F);
        int index = ((int) ((1.0D - t * rain) * 255.0D) << 8) | (int) ((1.0D - t) * 255.0D);
        if (CLIMATES.size() >= MAX_CLIMATES) {
            var iterator = CLIMATES.keySet().iterator();
            if (iterator.hasNext()) { iterator.next(); iterator.remove(); }
        }
        CLIMATES.put(biome, index); encodedClimates++;
        return index;
    }

    public static boolean isClimate(int kind) {
        return kind == DhGroundObjectMaterial.CLIMATE_GRASS || kind == DhGroundObjectMaterial.CLIMATE_FOLIAGE
                || kind == DhGroundObjectMaterial.CLIMATE_DARK_FOREST;
    }

    public static boolean valid(int payload, int kind) {
        return !isClimate(kind) || ((payload & ~0xffff) == 0 && (payload >>> 8) >= (payload & 255));
    }

    /** Called by client material processing after the normal resource reload has initialized Minecraft's color tables. */
    public static int resolve(int payload, int kind) {
        if (!isClimate(kind)) return payload;
        if (!valid(payload, kind)) throw new IllegalArgumentException("Invalid climate colormap index");
        int column = payload & 255, row = payload >>> 8;
        // Aim at the center of the original integer cell, so the public get(t,rain) returns exactly that index.
        double temperature = column == 255 ? 0 : 1.0D - (column + 0.5D) / 255.0D;
        double humidity = row == 255 ? 0 : 1.0D - (row + 0.5D) / 255.0D;
        double rain = temperature == 0 ? 0 : humidity / temperature;
        int color = kind == DhGroundObjectMaterial.CLIMATE_FOLIAGE
                ? FoliageColor.get(temperature, rain) : GrassColor.get(temperature, rain);
        if (kind == DhGroundObjectMaterial.CLIMATE_DARK_FOREST)
            color = BiomeSpecialEffects.GrassColorModifier.DARK_FOREST.modifyColor(0, 0, color);
        return color & 0xffffff;
    }
}
