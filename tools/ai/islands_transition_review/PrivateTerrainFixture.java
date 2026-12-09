import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.worldgen.continent.ContinentField;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.TreeMap;

/** Real Minecraft codec loading of the actual private pack. No terrain, registry-value, or generator substitute. */
final class PrivateTerrainFixture {
    record Loaded(NoiseGeneratorSettings settings, HolderLookup.Provider provider, int privateDensities) {}

    private static JsonElement json(Path path) throws Exception {
        try (var reader=Files.newBufferedReader(path)) { return JsonParser.parseReader(reader); }
    }

    @SuppressWarnings("unchecked")
    static Loaded load(Path pack) throws Exception {
        // Forge's real RegisterEvent is absent from this standalone module runtime. Register the production codec here;
        // no claim is made that this reflection verifies Forge event ordering or mixin application.
        ResourceLocation codecId=new ResourceLocation("radaraddon","continent_field");
        if (!BuiltInRegistries.DENSITY_FUNCTION_TYPE.containsKey(codecId)) {
            var frozen=MappedRegistry.class.getDeclaredField("frozen");
            frozen.setAccessible(true);
            boolean before=frozen.getBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE);
            try {
                frozen.setBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE,false);
                Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE,codecId,ContinentField.CODEC.codec());
                BuiltInRegistries.DENSITY_FUNCTION_TYPE.freeze();
            } finally { frozen.setBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE,before); }
        }
        var vanilla=VanillaRegistries.createLookup();
        MappedRegistry<DensityFunction> registry=new MappedRegistry<>(Registries.DENSITY_FUNCTION,Lifecycle.stable());
        TreeMap<ResourceLocation,JsonElement> files=new TreeMap<>();
        Path directory=pack.resolve("data/radaraddon/worldgen/density_function");
        try (var paths=Files.walk(directory)) {
            for (Path path:paths.filter(p->p.toString().endsWith(".json")).toList()) {
                String relative=directory.relativize(path).toString().replace('\\','/');
                ResourceLocation key=new ResourceLocation("radaraddon",relative.substring(0,relative.length()-5));
                files.put(key,json(path));
                registry.createRegistrationLookup().getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION,key));
            }
        }
        HolderLookup.Provider provider=new HolderLookup.Provider() {
            @Override public <T> Optional<HolderLookup.RegistryLookup<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) {
                if (key.equals(Registries.DENSITY_FUNCTION)) return Optional.of((HolderLookup.RegistryLookup<T>)registry.asLookup());
                return vanilla.lookup(key);
            }
        };
        RegistryOps<JsonElement> ops=RegistryOps.create(JsonOps.INSTANCE,provider);
        for (var file:files.entrySet()) {
            DensityFunction function=DensityFunction.DIRECT_CODEC.parse(ops,file.getValue()).getOrThrow(false,System.err::println);
            registry.register(ResourceKey.create(Registries.DENSITY_FUNCTION,file.getKey()),function,Lifecycle.stable());
        }
        registry.freeze();
        NoiseGeneratorSettings settings=NoiseGeneratorSettings.DIRECT_CODEC.parse(ops,
                json(pack.resolve("data/radaraddon/worldgen/noise_settings/continent_v2/overworld.json")))
                .getOrThrow(false,System.err::println);
        return new Loaded(settings,provider,files.size());
    }
}
