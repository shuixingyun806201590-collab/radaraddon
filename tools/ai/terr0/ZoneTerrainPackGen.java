import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * TERR-0: writes the optional data pack from the real 1.20.1 settings (no third-party data): the vanilla overworld noise
 * settings with each of the 15 noise router entries wrapped as zone_blend(outer = overworld entry, inner = amplified entry).
 * Also writes the marker test pack (same, plus a first surface rule: in_zone top layer above water = red concrete).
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
        JsonObject r = ow.getAsJsonObject("noise_router"), ra = amp.getAsJsonObject("noise_router"), out = new JsonObject();
        int same = 0;
        for (String k : r.keySet()) {
            JsonObject b = new JsonObject();
            b.addProperty("type", "radaraddon:zone_blend");
            b.add("outer", r.get(k));
            b.add("inner", ra.get(k));
            b.addProperty("band", 128.0);
            out.add(k, b);
            if (r.get(k).equals(ra.get(k))) same++;
        }
        System.out.println("router entries " + r.size() + ", identical in amplified " + same);
        JsonObject blended = ow.deepCopy();
        blended.add("noise_router", out);
        write(Path.of(a[0]), blended, "RadarAddon TERR-0: zone terrain sample (amplified inside the zone triangle)");
        JsonObject marker = blended.deepCopy();
        JsonObject rule = JsonParser.parseString("{\"type\":\"minecraft:condition\",\"if_true\":{\"type\":\"radaraddon:in_zone\"},\"then_run\":"
                + "{\"type\":\"minecraft:condition\",\"if_true\":{\"type\":\"minecraft:stone_depth\",\"offset\":0,\"surface_type\":\"floor\",\"add_surface_depth\":false,\"secondary_depth_range\":0},\"then_run\":"
                + "{\"type\":\"minecraft:condition\",\"if_true\":{\"type\":\"minecraft:water\",\"offset\":-1,\"surface_depth_multiplier\":0,\"add_stone_depth\":false},\"then_run\":"
                + "{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:red_concrete\"}}}}}").getAsJsonObject();
        JsonObject seq = new JsonObject();
        seq.addProperty("type", "minecraft:sequence");
        JsonArray arr = new JsonArray();
        arr.add(rule);
        arr.add(marker.get("surface_rule"));
        seq.add("sequence", arr);
        marker.add("surface_rule", seq);
        write(Path.of(a[1]), marker, "RadarAddon TERR-0 test only: zone terrain + red top layer where in_zone");
    }

    static void write(Path dir, JsonObject settings, String desc) throws Exception {
        Gson g = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        Path f = dir.resolve("data/minecraft/worldgen/noise_settings/overworld.json");
        Files.createDirectories(f.getParent());
        Files.writeString(f, g.toJson(settings) + "\n", StandardCharsets.UTF_8);
        JsonObject pack = new JsonObject(), meta = new JsonObject();
        pack.addProperty("pack_format", 15);
        pack.addProperty("description", desc);
        meta.add("pack", pack);
        Files.writeString(dir.resolve("pack.mcmeta"), g.toJson(meta) + "\n", StandardCharsets.UTF_8);
        System.out.println("wrote " + f + " (" + Files.size(f) + " bytes)");
    }
}
