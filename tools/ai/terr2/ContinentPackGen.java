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
import java.util.Set;

/**
 * TERR-2: writes src/main/resources/radaraddon_packs/continent_terrain from the real 1.20.1 registries (no third-party data).
 * Six overworld density functions are overridden with the vanilla definition wrapped in radaraddon:continent_field (inside the
 * cache markers, like TERR-1); noise_settings/overworld is vanilla except temperature, vegetation and final_density (wrapped).
 * Plus the two features (configured + placed) and their Forge biome modifiers. Usage: java ContinentPackGen <packDir>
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
        String[][] fns = {{"overworld/continents", "continents"}, {"overworld/erosion", "erosion"}, {"overworld/ridges", "ridges"},
                {"overworld/offset", "offset"}, {"overworld/base_3d_noise", "base_3d"}, {"overworld/caves/entrances", "entrances"}};
        for (String[] f : fns) {
            JsonElement w = wrap(enc.apply(f[0]), f[1]);
            json(pack.resolve("data/minecraft/worldgen/density_function/" + f[0] + ".json"), w);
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
        wrapClip(r.get("final_density"), -64.0);                     // card 3.6: column ceiling inside interpolated
        JsonElement noodle = enc.apply("overworld/caves/noodle");
        wrapClip(noodle, -64.0);
        json(pack.resolve("data/minecraft/worldgen/density_function/overworld/caves/noodle.json"), noodle);
        r.add("final_density", field(r.get("final_density"), "final"));
        json(pack.resolve("data/minecraft/worldgen/noise_settings/overworld.json"), ow);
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
        pk.addProperty("description", "RadarAddon TERR-2: campaign zone continent (guide map: coast, ranges, plateau, own rivers); replaces TERR-1's pack, new worlds only");
        meta.add("pack", pk);
        json(pack.resolve("pack.mcmeta"), meta);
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

    /** Card 3.6: the argument of every interpolated marker wrapped in radaraddon:continent_clip. */
    static void wrapClip(JsonElement e, double clipped) {
        if (e.isJsonArray()) { for (JsonElement c : e.getAsJsonArray()) wrapClip(c, clipped); return; }
        if (!e.isJsonObject()) return;
        JsonObject o = e.getAsJsonObject();
        if (o.has("type") && "minecraft:interpolated".equals(o.get("type").getAsString())) {
            JsonObject c = new JsonObject();
            c.addProperty("type", "radaraddon:continent_clip");
            c.add("input", o.get("argument"));
            c.addProperty("offset", "minecraft:overworld/offset");
            c.addProperty("factor", "minecraft:overworld/factor");
            c.addProperty("jaggedness", "minecraft:overworld/jaggedness");
            c.add("jagged", JsonParser.parseString("{\"type\":\"minecraft:noise\",\"noise\":\"minecraft:jagged\",\"xz_scale\":1500.0,\"y_scale\":0.0}"));
            c.addProperty("clipped", clipped);
            o.add("argument", c);
            System.out.println("clip wrapped");
            return;
        }
        for (String k : o.keySet()) wrapClip(o.get(k), clipped);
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
