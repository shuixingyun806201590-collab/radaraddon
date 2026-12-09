import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** Genuine Minecraft codecs/registries/resources. Only the two vanilla Mixin methods are simulated by a subclass. */
public final class RuntimeOverlayReview {
    private static int checks;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    /** No change to the inherited private settings field, codec or any generation method. Not a Forge injection test. */
    public static final class HookedGenerator extends NoiseBasedChunkGenerator {
        private Holder<NoiseGeneratorSettings> runtime;
        public HookedGenerator(BiomeSource source, Holder<NoiseGeneratorSettings> original) { super(source, original); }
        @Override public Holder<NoiseGeneratorSettings> generatorSettings() {
            return runtime == null ? super.generatorSettings() : runtime;
        }
        public void radaraddon$setRegionalTerrainSettings(Holder<NoiseGeneratorSettings> value) { runtime = value; }
    }

    /**
     * RegistryOps retains each genuine vanilla lookup/holder owner. Fingerprint enumeration uses independently copied,
     * frozen MappedRegistry payloads so the same resource key can be changed without mutating the vanilla source graph.
     */
    private static final class RegistryView implements RegistryAccess {
        final HolderLookup.Provider provider;
        final Map<ResourceKey<?>, Object> replacements;
        final Map<ResourceKey<?>, Registry<?>> copies = new LinkedHashMap<>();
        RegistryView(HolderLookup.Provider provider) { this(provider, Map.of()); }
        RegistryView(HolderLookup.Provider provider, Map<ResourceKey<?>, Object> replacements) {
            this.provider = provider; this.replacements = replacements;
        }
        @Override public <T> Optional<HolderLookup.RegistryLookup<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) {
            return provider.lookup(key);
        }
        @Override @SuppressWarnings("unchecked")
        public <T> Optional<Registry<T>> registry(ResourceKey<? extends Registry<? extends T>> key) {
            var lookup = provider.lookup(key);
            if (lookup.isEmpty()) return Optional.empty();
            Registry<?> existing = copies.get(key);
            if (existing != null) return Optional.of((Registry<T>) existing);
            MappedRegistry<T> copy = new MappedRegistry<>((ResourceKey<? extends Registry<T>>) key, Lifecycle.stable());
            lookup.orElseThrow().listElements().forEach(holder -> copy.register(holder.key(),
                    (T) replacements.getOrDefault(holder.key(), holder.value()), Lifecycle.stable()));
            copy.freeze(); copies.put(key, copy);
            return Optional.of(copy);
        }
        @Override @SuppressWarnings({"rawtypes", "unchecked"})
        public Stream<RegistryEntry<?>> registries() {
            return copies.entrySet().stream().map(e -> new RegistryEntry((ResourceKey) e.getKey(), e.getValue()));
        }
    }

    private static BiomeSource biomes(HolderLookup.Provider provider) {
        return MultiNoiseBiomeSource.createFromPreset(provider.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
    }

    private static NoiseGeneratorSettings copy(NoiseGeneratorSettings s, NoiseRouter router, int sea,
            boolean disableMobs, boolean aquifers, boolean ores) {
        return new NoiseGeneratorSettings(s.noiseSettings(), s.defaultBlock(), s.defaultFluid(), router,
                s.surfaceRule(), s.spawnTarget(), sea, disableMobs, aquifers, ores, s.useLegacyRandomSource());
    }

    private static NoiseRouter finalDensity(NoiseRouter r, DensityFunction f) {
        return new NoiseRouter(r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(), r.ridges(),
                r.initialDensityWithoutJaggedness(), f, r.veinToggle(), r.veinRidged(), r.veinGap());
    }

    private static JsonElement encode(ChunkGenerator generator, HolderLookup.Provider provider) {
        return ChunkGenerator.CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, provider), generator)
                .getOrThrow(false, message -> { throw new AssertionError(message); });
    }

    private static void originalFields(NoiseGeneratorSettings a, NoiseGeneratorSettings b) {
        check(a != b && a.noiseRouter() != b.noiseRouter(), "overlay did not install a new router/settings value");
        check(a.noiseSettings() == b.noiseSettings(), "noise dimensions or cell settings changed");
        check(a.defaultBlock() == b.defaultBlock() && a.defaultFluid() == b.defaultFluid(), "block/fluid identity changed");
        check(a.surfaceRule() == b.surfaceRule() && a.spawnTarget() == b.spawnTarget(), "surface/spawn source changed");
        check(a.seaLevel() == b.seaLevel() && a.disableMobGeneration() == b.disableMobGeneration(), "sea or spawn flag changed");
        check(a.isAquifersEnabled() == b.isAquifersEnabled() && a.oreVeinsEnabled() == b.oreVeinsEnabled()
                && a.useLegacyRandomSource() == b.useLegacyRandomSource(), "original aquifer/ore/random flags changed");
    }

    private static void install(HolderLookup.Provider provider, ContinentTransitionSampler sampler,
            NoiseGeneratorSettings inner) {
        Holder<NoiseGeneratorSettings> original = provider.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        BiomeSource biomes = biomes(provider);
        HookedGenerator generator = new HookedGenerator(biomes, original);
        NoiseBasedChunkGenerator otherDimension = new NoiseBasedChunkGenerator(biomes, original);
        JsonElement before = encode(generator, provider);
        check(ContinentWorldOverlay.originalSettings(generator) == original, "uninstalled original identity changed");
        ContinentWorldOverlay.install(generator, inner, sampler);
        Holder<NoiseGeneratorSettings> runtime = generator.generatorSettings();
        check(runtime != original && runtime.unwrapKey().isEmpty(), "runtime getter did not return the direct override");
        check(ContinentWorldOverlay.originalSettings(generator) == original, "original settings metadata was lost");
        check(otherDimension.generatorSettings() == original, "shared holder leaked the overlay to another generator");
        check(generator.getBiomeSource() == biomes, "original biome source changed");
        originalFields(original.value(), runtime.value());
        JsonElement during = encode(generator, provider);
        check(before.equals(during), "real ChunkGenerator CODEC serialized the runtime getter instead of original field");
        check(!during.toString().contains("continent") && during.toString().contains("minecraft:overworld"),
                "save unexpectedly contains a runtime/private recipe");
        ChunkGenerator restored = ChunkGenerator.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, provider), during)
                .getOrThrow(false, message -> { throw new AssertionError(message); });
        check(restored instanceof NoiseBasedChunkGenerator n && n.generatorSettings().unwrapKey().orElseThrow()
                .equals(NoiseGeneratorSettings.OVERWORLD), "saved generator did not restore its original registry key");
        boolean duplicate = false;
        try { ContinentWorldOverlay.install(generator, inner, sampler); }
        catch (IllegalStateException expected) { duplicate = true; }
        check(duplicate && generator.generatorSettings() == runtime, "duplicate install mutated the active overlay");
        ContinentWorldOverlay.clear(generator);
        check(generator.generatorSettings() == original && ContinentWorldOverlay.originalSettings(generator) == original,
                "clear did not restore the original getter/identity");
        check(encode(generator, provider).equals(before), "clear changed serialized settings");
        ContinentWorldOverlay.clear(generator);
        check(otherDimension.generatorSettings() == original, "clear touched another dimension's shared holder");

        NoiseGeneratorSettings flags = copy(original.value(), original.value().noiseRouter(), original.value().seaLevel(),
                !original.value().disableMobGeneration(), !original.value().isAquifersEnabled(), !original.value().oreVeinsEnabled());
        originalFields(flags, ContinentWorldOverlay.combine(flags, inner, sampler));
        check(!ContinentWorldOverlay.compatibleBase(copy(original.value(), original.value().noiseRouter(),
                original.value().seaLevel() + 1, false, true, true), inner), "unsupported sea level was accepted");
        check(!ContinentWorldOverlay.compatibleBase(provider.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.NETHER).value(), inner), "unsupported vertical/fluid preset was accepted");
        System.out.println("RUNTIME_HOOK actual_codec_original_holder=true shared_holder_isolation=true clear=true fixture_only=true");
    }

    private record UnsupportedDensity() implements DensityFunction {
        @Override public double compute(FunctionContext c) { return 0; }
        @Override public void fillArray(double[] a, ContextProvider p) { Arrays.fill(a, 0); }
        @Override public DensityFunction mapAll(Visitor visitor) { return visitor.apply(this); }
        @Override public double minValue() { return 0; }
        @Override public double maxValue() { return 0; }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            throw new UnsupportedOperationException("Intentional unavailable third-party codec fixture");
        }
    }

    private static MultiPackResourceManager resources(Path lower, Path upper) {
        return new MultiPackResourceManager(PackType.SERVER_DATA, List.of(
                new PathPackResources("fixture/lower", lower, false), new PathPackResources("fixture/upper", upper, false)));
    }

    private static void fingerprint(Path folder, HolderLookup.Provider provider) throws Exception {
        Path lower = folder.resolve("lower"), upper = folder.resolve("upper");
        String relative = "data/testpack/worldgen/density_function/payload.json";
        Files.createDirectories(lower.resolve(relative).getParent());
        Files.createDirectories(upper.resolve(relative).getParent());
        Files.writeString(lower.resolve(relative), "{\"payload\":1}\n");
        Files.writeString(upper.resolve(relative), "{\"payload\":2}\n");
        NoiseGeneratorSettings settings = provider.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        BiomeSource biomes = biomes(provider);
        long baseline;
        try (var rm = resources(lower, upper)) {
            baseline = TerrainBaseFingerprint.compute(new RegistryView(provider), rm, settings, biomes);
            check(baseline != 0, "real vanilla settings/registries could not be fingerprinted");
            check(TerrainBaseFingerprint.compute(new RegistryView(provider), rm, settings, biomes) == baseline,
                    "same effective inputs produced different fingerprints");
            NoiseGeneratorSettings changed = copy(settings, settings.noiseRouter(), settings.seaLevel() + 1,
                    settings.disableMobGeneration(), settings.isAquifersEnabled(), settings.oreVeinsEnabled());
            check(TerrainBaseFingerprint.compute(new RegistryView(provider), rm, changed, biomes) != baseline,
                    "same settings key with a changed payload retained its fingerprint");
            var densityKey = ResourceKey.create(Registries.DENSITY_FUNCTION, new ResourceLocation("minecraft", "zero"));
            check(provider.lookupOrThrow(Registries.DENSITY_FUNCTION).get(densityKey).isPresent(), "density mutation key absent");
            var densityView = new RegistryView(provider, Map.of(densityKey, DensityFunctions.constant(.25)));
            long density = TerrainBaseFingerprint.compute(densityView, rm, settings, biomes);
            check(density != 0 && density != baseline, "same density key with a changed registry payload was missed");
            var noise = provider.lookupOrThrow(Registries.NOISE).listElements().findFirst().orElseThrow();
            var replacement = new NormalNoise.NoiseParameters(noise.value().firstOctave() + 1, noise.value().amplitudes());
            var noiseView = new RegistryView(provider, Map.of(noise.key(), replacement));
            long noiseHash = TerrainBaseFingerprint.compute(noiseView, rm, settings, biomes);
            check(noiseHash != 0 && noiseHash != baseline, "same noise key with a changed registry payload was missed");
            NoiseGeneratorSettings unencodable = copy(settings, finalDensity(settings.noiseRouter(), new UnsupportedDensity()),
                    settings.seaLevel(), settings.disableMobGeneration(), settings.isAquifersEnabled(), settings.oreVeinsEnabled());
            check(TerrainBaseFingerprint.compute(new RegistryView(provider), rm, unencodable, biomes) == 0,
                    "unsupported original codec did not disable persistent prediction");
            check(TerrainBaseFingerprint.compute(new RegistryView(provider, Map.of(densityKey, new UnsupportedDensity())),
                    rm, settings, biomes) == 0, "unsupported registry codec did not disable persistent prediction");
        }
        HolderLookup.Provider restart = VanillaRegistries.createLookup();
        try (var rm = resources(lower, upper)) {
            check(TerrainBaseFingerprint.compute(new RegistryView(restart), rm,
                    restart.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value(),
                    biomes(restart)) == baseline, "fresh native registries/resources changed stable restart identity");
        }
        Files.writeString(lower.resolve(relative), "{\"payload\":999}\n");
        try (var rm = resources(lower, upper)) {
            check(TerrainBaseFingerprint.compute(new RegistryView(provider), rm, settings, biomes) == baseline,
                    "a shadowed lower-pack file changed effective-resource identity");
        }
        Files.writeString(upper.resolve(relative), "{\"payload\":3}\n");
        try (var rm = resources(lower, upper)) {
            long changed = TerrainBaseFingerprint.compute(new RegistryView(provider), rm, settings, biomes);
            check(changed != 0 && changed != baseline, "effective worldgen file change did not invalidate the fingerprint");
        }
        System.out.println("TERRAIN_FINGERPRINT stable_restart=true settings=true density_same_key=true noise_same_key=true effective_resource=true unsupported_codec=0");
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        HolderLookup.Provider provider = VanillaRegistries.createLookup();
        fingerprint(Path.of(args[1]), provider);
        ContinentGuide guide;
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[0]))))) {
            guide = ContinentGuide.read(in);
        }
        long seed = 12345;
        var shape = CampaignSingleZone.shape(seed);
        ZoneDistanceTable table = ZoneDistanceTable.build(shape.xs(), shape.zs(),
                (x, z) -> CampaignSingleZone.signedDistance(shape.xs(), shape.zs(), x, z));
        Object owner = new Object();
        TerrainWorldSnapshot.begin(owner, seed);
        TerrainWorldSnapshot.publish(owner, seed, table, guide);
        TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(owner, seed);
        NoiseGeneratorSettings inner = ContinentBench.gen(seed, true).gen().generatorSettings().value();
        NoiseGeneratorSettings original = provider.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        ContinentTransitionSampler sampler = new ContinentTransitionSampler(original, inner, biomes(provider),
                provider.lookupOrThrow(Registries.NOISE), seed, snapshot);
        install(provider, sampler, inner);
        TerrainWorldSnapshot.end(owner);
        check(TerrainWorldSnapshot.bound() == null, "runtime verification leaked a snapshot binding");
        System.out.println("RUNTIME_REVIEW PASS checks=" + checks
                + "; actual production helper/MC codec/registries/resources; getter-setter fixture only, no Forge injection or user-pack claim");
    }
}
