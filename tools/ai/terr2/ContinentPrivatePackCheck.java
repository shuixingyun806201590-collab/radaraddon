import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.ContinentField;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

/** Parses the real private JSON graph using Minecraft's codecs and compares it with the unchanged v2 production bench.
 * The density lookup contains ONLY the private keys: an accidentally retained vanilla density reference cannot parse.
 * No replacement Minecraft/noise implementation, live server, Forge bootstrap or user archipelago pack is involved. */
public final class ContinentPrivatePackCheck {
    private static int checks;

    private static void check(boolean pass, String why) {
        checks++;
        if (!pass) throw new AssertionError(why);
    }

    private static JsonElement json(Path path) throws Exception {
        try (var in = Files.newBufferedReader(path)) { return JsonParser.parseReader(in); }
    }

    private static DensityFunction[] parts(NoiseRouter r) {
        return new DensityFunction[]{r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(), r.ridges(),
                r.initialDensityWithoutJaggedness(), r.finalDensity(), r.veinToggle(), r.veinRidged(), r.veinGap()};
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Vanilla bootstrap freezes this registry; Forge normally opens it for the mod's RegisterEvent. In this standalone
        // codec check only, temporarily open that one registry to register the real production codec, then restore its flag.
        var frozen = MappedRegistry.class.getDeclaredField("frozen");
        frozen.setAccessible(true);
        boolean wasFrozen = frozen.getBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE);
        try {
            frozen.setBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE, false);
            Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, new ResourceLocation("radaraddon", "continent_field"), ContinentField.CODEC.codec());
            BuiltInRegistries.DENSITY_FUNCTION_TYPE.freeze();
        } finally { frozen.setBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE, wasFrozen); }
        Path pack = Path.of(args[0]);
        var vanilla = VanillaRegistries.createLookup();
        MappedRegistry<DensityFunction> densities = new MappedRegistry<>(Registries.DENSITY_FUNCTION, Lifecycle.stable());
        var values = new TreeMap<ResourceLocation, JsonElement>();
        Path densityDir = pack.resolve("data/radaraddon/worldgen/density_function");
        try (var paths = Files.walk(densityDir)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
                String relative = densityDir.relativize(path).toString().replace('\\', '/');
                ResourceLocation id = new ResourceLocation("radaraddon", relative.substring(0, relative.length() - 5));
                values.put(id, json(path));
                densities.createRegistrationLookup().getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, id));
            }
        }
        HolderLookup.Provider provider = new HolderLookup.Provider() {
            public <T> Optional<HolderLookup.RegistryLookup<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) {
                if (key.equals(Registries.DENSITY_FUNCTION)) return Optional.of((HolderLookup.RegistryLookup<T>) densities.asLookup());
                return vanilla.lookup(key);
            }
        };
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, provider);
        for (var entry : values.entrySet()) {
            DensityFunction value = DensityFunction.DIRECT_CODEC.parse(ops, entry.getValue()).getOrThrow(false, System.err::println);
            densities.register(ResourceKey.create(Registries.DENSITY_FUNCTION, entry.getKey()), value, Lifecycle.stable());
        }
        densities.freeze();
        check(values.size() == 19 && densities.size() == 19, "private graph must contain exactly its complete 19-node dependency closure");
        NoiseGeneratorSettings settings = NoiseGeneratorSettings.DIRECT_CODEC.parse(ops,
                json(pack.resolve("data/radaraddon/worldgen/noise_settings/continent_v2/overworld.json")))
                .getOrThrow(false, System.err::println);
        check(Files.notExists(pack.resolve("data/minecraft/worldgen/noise_settings/overworld.json")), "global overworld override remains");
        Path globalDensity = pack.resolve("data/minecraft/worldgen/density_function");
        if (Files.exists(globalDensity)) try (var paths = Files.walk(globalDensity)) {
            check(paths.noneMatch(p -> p.toString().endsWith(".json")), "global density override remains");
        }

        long seed = 12345;
        var shape = CampaignSingleZone.shape(seed);
        ZoneTerrain.set(ZoneDistanceTable.build(shape.xs(), shape.zs(),
                (x, z) -> CampaignSingleZone.signedDistance(shape.xs(), shape.zs(), x, z)));
        ContinentGuide guide;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[1]))))) {
            guide = ContinentGuide.read(in);
        }
        check(guide != null && guide.matches(seed, shape.xs(), shape.zs()), "saved v2 guide fixture mismatch");
        ContinentTerrain.set(guide);
        var old = ContinentBench.gen(seed, true);
        NoiseBasedChunkGenerator migrated = new NoiseBasedChunkGenerator(old.bs(), Holder.direct(settings));
        RandomState state = RandomState.create(settings, vanilla.lookupOrThrow(Registries.NOISE), seed);
        DensityFunction[] before = parts(old.rs().router()), after = parts(state.router());
        List<int[]> points = new ArrayList<>();
        for (int k = 0; k < guide.riverPoints() && points.size() < 12; k += 2000)
            points.add(new int[]{Math.round(guide.pointX(k)), Math.round(guide.pointZ(k))});
        for (int dx : new int[]{-512, -256, 0, 256, 512})
            points.add(new int[]{-22689 + dx, 13142});
        points.add(new int[]{0, 0});
        points.add(new int[]{-40000, -40000});
        for (int[] point : points) {
            for (int y : new int[]{-64, 0, 48, 63, 96, 160, 248, 280, 319}) {
                var ctx = new DensityFunction.SinglePointContext(point[0], y, point[1]);
                for (int k = 0; k < before.length; k++) {
                    double a = before[k].compute(ctx), b = after[k].compute(ctx);
                    check(Double.doubleToLongBits(a) == Double.doubleToLongBits(b), "router part " + k + " changed at "
                            + point[0] + "," + y + "," + point[1] + ": " + a + " / " + b);
                }
            }
            for (Heightmap.Types type : new Heightmap.Types[]{Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG}) {
                int a = old.gen().getBaseHeight(point[0], point[1], type, ContinentBench.H, old.rs());
                int b = migrated.getBaseHeight(point[0], point[1], type, ContinentBench.H, state);
                check(a == b, "native " + type + " height changed at " + point[0] + "," + point[1]);
            }
            var a = old.gen().getBaseColumn(point[0], point[1], ContinentBench.H, old.rs());
            var b = migrated.getBaseColumn(point[0], point[1], ContinentBench.H, state);
            boolean equal = true;
            for (int y = -64; y < 320; y++) equal &= a.getBlock(y).equals(b.getBlock(y));
            check(equal, "complete native block column changed at " + point[0] + "," + point[1]);
        }
        System.out.println("PRIVATE_PACK PASS checks=" + checks + " density_closure=" + values.size() + " native_columns=" + points.size()
                + " router_parts=15; actual JSON codecs, actual Minecraft generation, unchanged saved v2 guide; no Forge or user-pack claim");
    }
}
