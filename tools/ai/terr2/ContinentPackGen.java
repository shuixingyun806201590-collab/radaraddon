import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * TERR-2: writes src/main/resources/radaraddon_packs/continent_terrain from the real 1.20.1 registries (no third-party data).
 * Keeps the existing TERR-2 v2 graph in a private namespace, including every density-function dependency. The runtime overlay
 * takes the world's untouched generator as its outer branch; this pack must never override minecraft worldgen resources.
 * Only density references are renamed. NormalNoise resource keys stay unchanged because RandomState uses them as noise seeds.
 * Plus the existing two features and Forge biome modifiers. Usage: java ContinentPackGen <packDir>
 */
public class ContinentPackGen {
    static final Set<String> MARKERS = Set.of("minecraft:flat_cache", "minecraft:cache_2d", "minecraft:cache_once", "minecraft:cache_all_in_cell", "minecraft:interpolated");

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider p = VanillaRegistries.createLookup();
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, p);
        var df = p.lookupOrThrow(Registries.DENSITY_FUNCTION);
        java.util.function.Function<String, JsonElement> enc = k -> DensityFunction.DIRECT_CODEC.encodeStart(ops,
                df.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, new ResourceLocation(k))).value()).getOrThrow(false, System.err::println);
        Path pack = Path.of(a[0]);
        Map<String, JsonElement> definitions = new TreeMap<>();
        df.listElements().forEach(h -> definitions.put(h.key().location().toString(), enc.apply(h.key().location().toString())));
        String[][] fns = {{"overworld/continents", "continents"}, {"overworld/erosion", "erosion"}, {"overworld/ridges", "ridges"},
                {"overworld/offset", "offset"}, {"overworld/base_3d_noise", "base_3d"}, {"overworld/caves/entrances", "entrances"}};
        for (String[] f : fns) {
            JsonElement w = wrap(enc.apply(f[0]), f[1]);
            definitions.put("minecraft:" + f[0], w);
        }
        JsonObject ow = NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(ops, p.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value()).getOrThrow(false, System.err::println).getAsJsonObject();
        JsonObject r = ow.getAsJsonObject("noise_router");
        JsonObject temp = (JsonObject) wrap(r.get("temperature"), "temperature");
        temp.addProperty("erosion", "minecraft:overworld/erosion");   // windswept savanna guard reads the router's erosion and weirdness
        temp.addProperty("ridges", "minecraft:overworld/ridges");
        r.add("temperature", temp);
        r.add("vegetation", wrap(r.get("vegetation"), "vegetation"));
        wrapTopSlide(r.get("final_density"));
        r.add("final_density", field(r.get("final_density"), "final"));
        Set<String> needed = new LinkedHashSet<>();
        ow.add("noise_router", privateReferences(r, definitions, needed, ""));
        Map<String, JsonElement> closure = new TreeMap<>();
        while (closure.size() < needed.size()) {
            String key = needed.stream().filter(k -> !closure.containsKey(k)).findFirst().orElseThrow();
            closure.put(key, privateReferences(definitions.get(key), definitions, needed, ""));
        }
        for (var entry : closure.entrySet()) {
            ResourceLocation privateId = privateId(entry.getKey());
            json(pack.resolve("data/" + privateId.getNamespace() + "/worldgen/density_function/" + privateId.getPath() + ".json"), entry.getValue());
        }
        json(pack.resolve("data/radaraddon/worldgen/noise_settings/continent_v2/overworld.json"), ow);
        // v2 stays byte-for-byte reproducible. New worlds select this separate no-cave recipe; both versions keep
        // the same private noise keys and terrain inputs so old saved guides still use their complete old algorithm.
        JsonObject v3 = ow.deepCopy();
        JsonObject v3Final = v3.getAsJsonObject("noise_router").getAsJsonObject("final_density");
        JsonObject oldMin = v3Final.getAsJsonObject("input");
        if (!"minecraft:min".equals(oldMin.get("type").getAsString())
                || !"radaraddon:continent_v2/overworld/caves/noodle".equals(oldMin.get("argument2").getAsString()))
            throw new IllegalStateException("Unexpected v2 final density envelope");
        int[] replacements = {0};
        v3Final.add("input", closedSurface(oldMin.get("argument1"), replacements));
        if (replacements[0] != 1) throw new IllegalStateException("Expected one cave selector, got " + replacements[0]);
        json(pack.resolve("data/radaraddon/worldgen/noise_settings/continent_v3/overworld.json"), v3);
        // Remove only the seven legacy files owned by this generator, after the private graph was written successfully.
        for (String[] f : fns) Files.deleteIfExists(pack.resolve("data/minecraft/worldgen/density_function/" + f[0] + ".json"));
        Files.deleteIfExists(pack.resolve("data/minecraft/worldgen/noise_settings/overworld.json"));
        for (String[] f : new String[][]{{"continent_river_water", "fluid_springs"}, {"continent_fill_gaps", "raw_generation"}}) {
            JsonObject cf = new JsonObject();
            cf.addProperty("type", "radaraddon:" + f[0]);
            cf.add("config", new JsonObject());
            json(pack.resolve("data/radaraddon/worldgen/configured_feature/" + f[0] + ".json"), cf);
            JsonObject pf = new JsonObject();
            pf.addProperty("feature", "radaraddon:" + f[0]);
            pf.add("placement", new JsonArray());
            json(pack.resolve("data/radaraddon/worldgen/placed_feature/" + f[0] + ".json"), pf);
            JsonObject bm = new JsonObject();
            bm.addProperty("type", "forge:add_features");
            bm.addProperty("biomes", "#minecraft:is_overworld");
            bm.addProperty("features", "radaraddon:" + f[0]);
            bm.addProperty("step", f[1]);
            json(pack.resolve("data/radaraddon/forge/biome_modifier/" + f[0] + ".json"), bm);
        }
        JsonObject meta = new JsonObject(), pk = new JsonObject();
        pk.addProperty("pack_format", 15);
        pk.addProperty("description", "RadarAddon TERR-2: regional campaign continent; preserves the world's original terrain outside the transition band and all existing chunks");
        meta.add("pack", pk);
        json(pack.resolve("pack.mcmeta"), meta);
        System.out.println("PRIVATE_CONTINENT_PACK density_closure=" + closure.size() + " global_overrides=0 normal_noise_keys_preserved=true");
    }

    static ResourceLocation privateId(String original) {
        ResourceLocation key = new ResourceLocation(original);
        if (!"minecraft".equals(key.getNamespace())) throw new IllegalArgumentException("unexpected vanilla density namespace " + original);
        return new ResourceLocation("radaraddon", "continent_v2/" + key.getPath());
    }

    /** Keep the terrain envelope (slides, interpolation, blend and squeeze), remove only the cave branch. */
    static JsonElement closedSurface(JsonElement value, int[] replacements) {
        if (value.isJsonObject()) {
            JsonObject source = value.getAsJsonObject();
            if (source.has("type") && "minecraft:range_choice".equals(source.get("type").getAsString())
                    && source.has("input") && source.get("input").isJsonPrimitive()
                    && "radaraddon:continent_v2/overworld/sloped_cheese".equals(source.get("input").getAsString())) {
                replacements[0]++;
                return source.get("input").deepCopy();
            }
            JsonObject out = new JsonObject();
            source.entrySet().forEach(e -> out.add(e.getKey(), closedSurface(e.getValue(), replacements)));
            return out;
        }
        if (value.isJsonArray()) {
            JsonArray out = new JsonArray();
            value.getAsJsonArray().forEach(v -> out.add(closedSurface(v, replacements)));
            return out;
        }
        return value.deepCopy();
    }

    /** Density references occur in router entries, function arguments, and spline coordinates. Noise/type strings are not densities. */
    static JsonElement privateReferences(JsonElement value, Map<String, JsonElement> definitions, Set<String> needed, String field) {
        if ("noise".equals(field) || "type".equals(field)) return value.deepCopy();
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String name = value.getAsString();
            if (!definitions.containsKey(name)) return value.deepCopy();
            needed.add(name);
            return new JsonPrimitive(privateId(name).toString());
        }
        if (value.isJsonObject()) {
            JsonObject out = new JsonObject();
            value.getAsJsonObject().entrySet().forEach(e -> out.add(e.getKey(), privateReferences(e.getValue(), definitions, needed, e.getKey())));
            return out;
        }
        if (value.isJsonArray()) {
            JsonArray out = new JsonArray();
            value.getAsJsonArray().forEach(v -> out.add(privateReferences(v, definitions, needed, field)));
            return out;
        }
        return value.deepCopy();
    }

    /** The role wrapper goes inside the outer cache markers (they must stay outermost for the noise chunk). */
    static JsonElement wrap(JsonElement e, String role) {
        if (e.isJsonObject() && MARKERS.contains(e.getAsJsonObject().get("type").getAsString())) {
            JsonObject o = e.getAsJsonObject().deepCopy();
            o.add("argument", wrap(o.get("argument"), role));
            return o;
        }
        return field(e, role);
    }

    /** Card v2: the top slide gradient (y 240..256) inside final_density wrapped in role top_slide (moved up on the range). */
    static void wrapTopSlide(JsonElement e) {
        if (e.isJsonArray()) { for (JsonElement c : e.getAsJsonArray()) wrapTopSlide(c); return; }
        if (!e.isJsonObject()) return;
        JsonObject o = e.getAsJsonObject();
        for (String k : new java.util.ArrayList<>(o.keySet())) {
            JsonElement c = o.get(k);
            if (c.isJsonObject() && "minecraft:y_clamped_gradient".equals(c.getAsJsonObject().has("type") ? c.getAsJsonObject().get("type").getAsString() : "")
                    && c.getAsJsonObject().get("from_y").getAsInt() == 240) { o.add(k, field(c, "top_slide")); System.out.println("top slide wrapped at " + k); }
            else wrapTopSlide(c);
        }
    }

    /** The continent_field object inside the cache markers. */
    static JsonObject field(JsonElement e) {
        JsonObject o = e.getAsJsonObject();
        while (MARKERS.contains(o.get("type").getAsString())) o = o.getAsJsonObject("argument");
        return o;
    }

    static JsonObject field(JsonElement in, String role) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "radaraddon:continent_field");
        o.addProperty("role", role);
        o.add("input", in);
        return o;
    }

    static void json(Path f, JsonElement e) throws Exception {
        Gson g = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        Files.createDirectories(f.getParent());
        Files.writeString(f, g.toJson(e) + "\n", StandardCharsets.UTF_8);
        System.out.println("wrote " + f + " (" + Files.size(f) + " bytes)");
    }
}
