import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * TERR-0/1: writes the optional data pack from the real 1.20.1 registries (no third-party data). TERR-0 wrapped all 15 router
 * entries (floating crusts in the band, see card 6); now four overworld density functions are wrapped instead (see below).
 * Also writes the marker test pack (same, plus vanilla settings whose first surface rule makes in_zone tops red concrete).
 * Usage: java ZoneTerrainPackGen <packDir> <markerPackDir>
 */
public class ZoneTerrainPackGen {
    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider p = VanillaRegistries.createLookup();
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, p);
        var ns = p.lookupOrThrow(Registries.NOISE_SETTINGS);
        JsonObject ow = NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(ops, ns.getOrThrow(NoiseGeneratorSettings.OVERWORLD).value()).getOrThrow(false, System.err::println).getAsJsonObject();
        JsonObject amp = NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(ops, ns.getOrThrow(NoiseGeneratorSettings.AMPLIFIED).value()).getOrThrow(false, System.err::println).getAsJsonObject();
        System.out.println("overworld noise " + ow.get("noise") + "\namplified noise " + amp.get("noise"));
        if (!ow.get("noise").equals(amp.get("noise"))) throw new IllegalStateException("amplified height differs from the overworld");
        for (String k : ow.keySet()) if (!k.equals("noise_router") && !ow.get(k).equals(amp.get(k))) System.out.println("note: amplified differs in " + k);
        // TERR-1 (user 11-23, super-continent): the noise settings stay vanilla; four overworld density functions are
        // overridden. continents: lifted to inland inside the zone (no ocean); offset/factor/jaggedness: amplified inside.
        // Outer = the vanilla definition inline (a reference to itself would be circular).
        var df = p.lookupOrThrow(Registries.DENSITY_FUNCTION);
        java.util.function.Function<String, JsonElement> enc = k -> DensityFunction.DIRECT_CODEC.encodeStart(ops,
                df.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, new ResourceLocation(k))).value()).getOrThrow(false, System.err::println);
        Path pack = Path.of(a[0]), marker = Path.of(a[1]);
        for (Path dir : new Path[]{pack, marker}) {
            for (String k : new String[]{"continents", "offset", "factor", "jaggedness"}) {
                JsonObject b = new JsonObject();
                b.addProperty("type", "radaraddon:zone_blend");
                b.add("outer", enc.apply("overworld/" + k));
                if (k.equals("continents")) {
                    JsonObject lift = JsonParser.parseString("{\"type\":\"minecraft:clamp\",\"min\":0.03,\"max\":1.0,\"input\":{\"type\":\"minecraft:add\",\"argument1\":0.25,"
                            + "\"argument2\":{\"type\":\"minecraft:mul\",\"argument1\":0.5,\"argument2\":0}}}").getAsJsonObject();
                    lift.getAsJsonObject("input").getAsJsonObject("argument2").add("argument2", enc.apply("overworld/continents"));
                    b.add("inner", lift);
                } else b.addProperty("inner", "minecraft:overworld_amplified/" + k);
                if (k.equals("continents")) {   // review 8 2: border = deep-sea band (192 down, 2 x 64 flat, 192 up); -0.7 > -1.05 (no mushroom isles)
                    b.addProperty("band", 192.0);
                    b.addProperty("sea", -0.7);
                }
                b.addProperty("flat", 64.0);   // the splines switch inside the flat deep sea
                json(dir.resolve("data/minecraft/worldgen/density_function/overworld/" + k + ".json"), b);
            }
        }
        meta(pack, "RadarAddon TERR-1: zone terrain sample (super-continent with amplified relief inside the zone)");
        JsonObject m = ow.deepCopy();   // marker test pack: vanilla settings + in_zone top layer = red concrete
        JsonObject rule = JsonParser.parseString("{\"type\":\"minecraft:condition\",\"if_true\":{\"type\":\"radaraddon:in_zone\"},\"then_run\":"
                + "{\"type\":\"minecraft:condition\",\"if_true\":{\"type\":\"minecraft:stone_depth\",\"offset\":0,\"surface_type\":\"floor\",\"add_surface_depth\":false,\"secondary_depth_range\":0},\"then_run\":"
                + "{\"type\":\"minecraft:condition\",\"if_true\":{\"type\":\"minecraft:water\",\"offset\":-1,\"surface_depth_multiplier\":0,\"add_stone_depth\":false},\"then_run\":"
                + "{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:red_concrete\"}}}}}").getAsJsonObject();
        JsonObject seq = new JsonObject();
        seq.addProperty("type", "minecraft:sequence");
        JsonArray arr = new JsonArray();
        arr.add(rule);
        arr.add(m.get("surface_rule"));
        seq.add("sequence", arr);
        m.add("surface_rule", seq);
        json(marker.resolve("data/minecraft/worldgen/noise_settings/overworld.json"), m);
        meta(marker, "RadarAddon TERR-1 test only: zone terrain + red top layer where in_zone");
    }

    static void json(Path f, JsonElement e) throws Exception {
        Gson g = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        Files.createDirectories(f.getParent());
        Files.writeString(f, g.toJson(e) + "\n", StandardCharsets.UTF_8);
        System.out.println("wrote " + f + " (" + Files.size(f) + " bytes)");
    }

    static void meta(Path dir, String desc) throws Exception {
        JsonObject pack = new JsonObject(), meta = new JsonObject();
        pack.addProperty("pack_format", 15);
        pack.addProperty("description", desc);
        meta.add("pack", pack);
        json(dir.resolve("pack.mcmeta"), meta);
    }
}
