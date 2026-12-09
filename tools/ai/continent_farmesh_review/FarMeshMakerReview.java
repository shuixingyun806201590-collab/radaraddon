import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.dhground.*;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Entire production Maker tiles plus actual Minecraft/Netty packet encoding. No copied height or water algorithms. */
public final class FarMeshMakerReview {
    private static int checks, channelColumns, elevatedWater, highestActual, highestMesh;
    private static ContinentTransitionSampler transition;
    private static final List<Integer> errors = new ArrayList<>();
    private static void require(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private static DhGroundMaker maker(ContinentBench.Gen g, Registry<Biome> biomes, TerrainWorldSnapshot snapshot, int mode) throws Exception {
        Constructor<DhGroundMaker> c = DhGroundMaker.class.getDeclaredConstructor(NoiseBasedChunkGenerator.class,
                RandomState.class, Registry.class, LevelHeightAccessor.class, boolean.class, TerrainWorldSnapshot.class, int.class);
        c.setAccessible(true);
        return c.newInstance(g.gen(), g.rs(), biomes, ContinentBench.H, true, snapshot, mode);
    }

    private static Registry<Biome> biomes() {
        MappedRegistry<Biome> registry = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        ContinentBench.VANILLA.lookupOrThrow(Registries.BIOME).listElements()
                .sorted(Comparator.comparing(h -> h.key().location().toString()))
                .forEach(h -> registry.register(h.key(), h.value(), Lifecycle.stable()));
        return registry.freeze();
    }

    /** Deliberately non-vanilla original terrain, not a copy or claim about the user's unavailable islands pack. */
    private static ContinentBench.Gen alternateOriginal(long seed) throws Exception {
        ContinentBench.Gen vanilla = ContinentBench.gen(seed, false); // A fresh registry; no shared holders with TERR2.
        NoiseGeneratorSettings s = vanilla.gen().generatorSettings().value();
        NoiseRouter r = s.noiseRouter();
        NoiseRouter alternate = new NoiseRouter(r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                DensityFunctions.add(r.temperature(), DensityFunctions.constant(0.21)),
                DensityFunctions.add(r.vegetation(), DensityFunctions.constant(0.11)),
                DensityFunctions.constant(-0.63), r.erosion(), r.depth(), r.ridges(),
                DensityFunctions.add(r.initialDensityWithoutJaggedness(), DensityFunctions.constant(-0.2)),
                DensityFunctions.add(r.finalDensity(), DensityFunctions.constant(-0.02)),
                r.veinToggle(), r.veinRidged(), r.veinGap());
        NoiseGeneratorSettings changed = new NoiseGeneratorSettings(s.noiseSettings(), s.defaultBlock(), s.defaultFluid(), alternate,
                s.surfaceRule(), s.spawnTarget(), s.seaLevel(), s.disableMobGeneration(), s.aquifersEnabled(), s.oreVeinsEnabled(), s.useLegacyRandomSource());
        return generator(changed, vanilla, seed);
    }

    /** Call the production settings composer; no copied regional blend or seeded-router substitution. */
    private static ContinentBench.Gen regional(ContinentBench.Gen original, ContinentBench.Gen continent, long seed, TerrainWorldSnapshot snapshot) {
        NoiseGeneratorSettings a = original.gen().generatorSettings().value();
        NoiseGeneratorSettings inner = continent.gen().generatorSettings().value();
        transition = new ContinentTransitionSampler(a, inner, original.bs(), ContinentBench.VANILLA.lookupOrThrow(Registries.NOISE), seed, snapshot);
        NoiseGeneratorSettings mixed = ContinentWorldOverlay.combine(a, inner, transition);
        require(mixed.noiseSettings().equals(a.noiseSettings()) && mixed.defaultBlock() == a.defaultBlock()
                && mixed.defaultFluid() == a.defaultFluid() && mixed.surfaceRule() == a.surfaceRule()
                && mixed.spawnTarget().equals(a.spawnTarget()) && mixed.seaLevel() == a.seaLevel()
                && mixed.disableMobGeneration() == a.disableMobGeneration() && mixed.aquifersEnabled() == a.aquifersEnabled()
                && mixed.oreVeinsEnabled() == a.oreVeinsEnabled() && mixed.useLegacyRandomSource() == a.useLegacyRandomSource(),
                "regional composer changed original non-router world settings");
        return generator(mixed, original, seed);
    }

    private static ContinentBench.Gen generator(NoiseGeneratorSettings settings, ContinentBench.Gen source, long seed) {
        RandomState state = RandomState.create(settings, ContinentBench.VANILLA.lookupOrThrow(Registries.NOISE), seed);
        return new ContinentBench.Gen(new NoiseBasedChunkGenerator(source.bs(), Holder.direct(settings)), state, source.bs());
    }

    private static void checkTile(DhGroundTile tile, ContinentBench.Gen nativeGen, ContinentGuide guide) {
        require(tile.corners != null && tile.colours != null, "production make omitted mesh samples/colours");
        require(tile.colours.length == 1024 && tile.palette.length > 0, "invalid colour payload");
        for (byte code : tile.colours) require(DhGroundColours.palette(code) < tile.palette.length, "colour palette index out of range");
        int size = tile.size(), cell = tile.cell();
        DhGroundContinent bridge = new DhGroundContinent(TerrainWorldSnapshot.bound(), true, nativeGen.rs().router().finalDensity());
        for (int i = -1; i <= DhGroundTile.N + 1; i++) for (int j = -1; j <= DhGroundTile.N + 1; j++) {
            int x = tile.tx * size + i * cell, z = tile.tz * size + j * cell;
            checkColumn(tile.corner(i, j), DhGroundWater.cornerTop(tile, i, j), x, z, nativeGen, bridge);
        }
        for (int i = -1; i <= DhGroundTile.N; i++) for (int j = -1; j <= DhGroundTile.N; j++) {
            int x = DhGroundTile.middle(tile.tier, tile.tx, i), z = DhGroundTile.middle(tile.tier, tile.tz, j);
            checkColumn(tile.height(i, j), DhGroundWater.middleTop(tile, i, j), x, z, nativeGen, bridge);
        }
    }

    private static void checkColumn(int mesh, int water, int x, int z, ContinentBench.Gen nativeGen, DhGroundContinent bridge) {
        int actual = nativeGen.top(x, z);
        require(mesh >= -56 && mesh < 320, "nonfinite/out of bounds overworld mesh sample");
        highestActual = Math.max(highestActual, actual);
        highestMesh = Math.max(highestMesh, mesh);
        errors.add(Math.abs(mesh - actual));
        int channel = bridge.channelBed(x, z);
        if (channel != DhGroundTile.NONE) {
            channelColumns++;
            require(mesh == actual, "integrated Maker channel differs from native generator at " + x + "," + z + ": " + mesh + "/" + actual);
            require(water == bridge.riverWater(x, z), "tile lost the river feature water level");
            if (water > 63) elevatedWater++;
        } else {
            require(mesh >= bridge.bankTop(x, z, DhGroundTile.NONE), "integrated Maker omitted the bank solid bound");
        }
    }

    private static void same(DhGroundTile a, DhGroundTile b, String why) {
        require(Arrays.equals(a.heights, b.heights), why + " middles");
        require(Arrays.equals(a.corners, b.corners), why + " corners");
        require(Arrays.equals(a.cornerWater, b.cornerWater), why + " corner water");
        require(Arrays.equals(a.heightWater, b.heightWater), why + " centre water");
    }

    private static void sameComplete(DhGroundTile a, DhGroundTile b, String why) {
        same(a, b, why);
        require(a.sea == b.sea && a.floor == b.floor, why + " world bounds");
        require(Arrays.equals(a.biomes, b.biomes) && Arrays.equals(a.palette, b.palette), why + " biome identities");
        require(Arrays.equals(a.colours, b.colours), why + " surface colours");
        require((a.fine == null) == (b.fine == null), why + " adaptive presence");
        if (a.fine != null) {
            require(Arrays.equals(a.fine.split, b.fine.split), why + " split flags");
            require(Arrays.equals(a.fine.edgeX, b.fine.edgeX) && Arrays.equals(a.fine.edgeZ, b.fine.edgeZ), why + " adaptive ground edges");
            require(Arrays.equals(a.fine.sub, b.fine.sub), why + " adaptive ground subcells");
            require(Arrays.equals(a.fine.waterX, b.fine.waterX) && Arrays.equals(a.fine.waterZ, b.fine.waterZ), why + " adaptive water edges");
        }
    }

    private static void originalColumns(ContinentBench.Gen original, ContinentBench.Gen regional, int x0, int z0) {
        for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
            int x = x0 + i, z = z0 + j;
            require(!ContinentRegion.affected(x, z), "original-column fixture lies inside regional terrain");
            require(original.top(x, z) == regional.top(x, z), "regional native generator lost original outside height");
            require(original.biome(x, original.top(x, z), z).equals(regional.biome(x, regional.top(x, z), z)),
                    "regional climate lost original outside biome");
            for (int y : new int[] {-56, 0, 48, 63, 96, 192, 296}) {
                var point = new DensityFunction.SinglePointContext(x, y, z);
                require(Double.doubleToLongBits(original.rs().router().finalDensity().compute(point))
                        == Double.doubleToLongBits(regional.rs().router().finalDensity().compute(point)), "outside final density is not the original function");
                require(Double.doubleToLongBits(original.rs().router().initialDensityWithoutJaggedness().compute(point))
                        == Double.doubleToLongBits(regional.rs().router().initialDensityWithoutJaggedness().compute(point)), "outside rough density is not the original function");
                require(original.rs().sampler().sample(x >> 2, y >> 2, z >> 2).equals(regional.rs().sampler().sample(x >> 2, y >> 2, z >> 2)),
                        "outside climate is not the original sampler");
            }
        }
    }

    private static void regionalColumnCache(ContinentGuide guide, ContinentBench.Gen original, ContinentBench.Gen continent, long seed) {
        double[] x = {1_000_000, 1_000_100, 1_000_100, 1_000_000};
        double[] z = {1_000_000, 1_000_000, 1_000_100, 1_000_100};
        ZoneDistanceTable small = ZoneDistanceTable.build(x, z, (a, b) -> CampaignSingleZone.signedDistance(x, z, a, b));
        Object owner = new Object();
        TerrainWorldSnapshot.begin(owner, seed);
        TerrainWorldSnapshot.publish(owner, seed, small, guide, x, z, 0xCA000001L);
        TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(owner, seed);
        ContinentTransitionSampler sampler = new ContinentTransitionSampler(original.gen().generatorSettings().value(),
                continent.gen().generatorSettings().value(), original.bs(), ContinentBench.VANILLA.lookupOrThrow(Registries.NOISE), seed, snapshot);
        try (TerrainWorldScope scope = TerrainWorldSnapshot.bind(snapshot)) {
            for (int k = 0; k < 16; k++) {
                int a = (k * 7919 % 64 - 32) * 997, b = (k * 104729 % 64 - 32) * 1013;
                require(!ContinentRegion.affected(a, b), "column-cache fixture must hide its vertical branch from the old probes");
            }
            DensityFunction field = DensityFunctions.flatCache(new ContinentRegionDensity(DensityFunctions.constant(3),
                    DensityFunctions.yClampedGradient(-64, 320, 1, -1), sampler, ContinentRegionDensity.Mode.SCALAR));
            DensityFunction cached = DhGroundColumnCache.wrap(field, -64, 320);
            var low = new DensityFunction.SinglePointContext(1_000_050, 0, 1_000_050);
            var high = new DensityFunction.SinglePointContext(1_000_050, 280, 1_000_050);
            require(field.compute(low) != field.compute(high), "regional fixture is not vertically dependent");
            require(cached.compute(low) == field.compute(low) && cached.compute(high) == field.compute(high),
                    "regional vertical branch was incorrectly cached as a whole two-dimensional column");
        } finally { TerrainWorldSnapshot.end(owner); }
    }

    private static void transitionTile(DhGroundMaker maker, ContinentBench.Gen nativeGen, ContinentGuide guide) {
        // The independent native-generator review found a one-block suspended cap here with direct final-density blending.
        // Exercise this same area through the actual production Maker after the monotone transition is installed.
        int tx = Math.floorDiv(-33175, 64), tz = Math.floorDiv(3825, 64);
        long started = System.nanoTime(), misses = transition.sampleMisses();
        DhGroundTile tile = maker.make(0, tx, tz, true);
        long made = System.nanoTime(), makerMisses = transition.sampleMisses() - misses;
        checkTile(tile, nativeGen, guide);
        int columns = 0, dryColumns = 0, maxError = 0, exact = 0, underwater = 0;
        for (int i = 0; i <= DhGroundTile.N; i++) for (int j = 0; j <= DhGroundTile.N; j++) {
            int x = tx * tile.size() + i * tile.cell(), z = tz * tile.size() + j * tile.cell();
            double weight = ContinentRegion.weightAt(x, z);
            if (weight <= 0 || weight >= 1) continue;
            columns++;
            int mesh = tile.corner(i, j), top = nativeGen.top(x, z), error = Math.abs(mesh - top);
            maxError = Math.max(maxError, error);
            var column = nativeGen.gen().getBaseColumn(x, z, ContinentBench.H, nativeGen.rs());
            int sea = nativeGen.gen().getSeaLevel();
            require(DhGroundColours.water(mesh, sea) == DhGroundColours.water(top, sea), "transition changed shore/water classification");
            if (mesh >= sea || top >= sea) require(error == 0, "exposed transition differs from native at " + x + "," + z);
            else require(error <= 2, "submerged transition exceeds the reviewed two-block aquifer difference at " + x + "," + z);
            if (error == 0) exact++;
            else {
                underwater++;
                double density = nativeGen.rs().router().finalDensity().compute(new DensityFunction.SinglePointContext(x, top, z));
                System.out.println("SUBMERGED_AQUIFER_DIFFERENCE x=" + x + " z=" + z + " mesh=" + mesh + " native=" + top
                        + " sea=" + sea + " final_at_native_top=" + density + " native_block=" + column.getBlock(top)
                        + " classification_unchanged=true");
            }
            if (top >= sea) dryColumns++;
            for (int y = sea; y <= top; y++) require(!column.getBlock(y).isAir(),
                    "native transition kept a suspended cap above air at " + x + "," + y + "," + z);
        }
        require(columns > 0 && dryColumns > 0, "transition fixture did not exercise dry land in the blended band");
        System.out.println("TRANSITION_TILE columns=" + columns + " above_sea_columns=" + dryColumns + " maker_native_max_error=" + maxError + " air_under_cap=0"
                + " exact_columns=" + exact + " underwater_differences=" + underwater
                + " maker_ms=" + (made - started) / 1_000_000.0 + " maker_native_pairs=" + makerMisses
                + " comparison_ms=" + (System.nanoTime() - made) / 1_000_000.0 + " cache_size=" + transition.cacheSize());
    }

    /** Focused single-run production-config timing, separate from the full validation and its native comparisons. */
    private static void timing(ContinentBench.Gen original, Registry<Biome> originalBiomes, ContinentBench.Gen continent,
                               Registry<Biome> continentBiomes, TerrainWorldSnapshot snapshot, long seed, boolean cacheKeys) throws Exception {
        DhGroundConfig.VERIFY = false;
        int[][] points = {{-33175, 3825}, {-40000, -40000}};
        for (int k = 0; k < (cacheKeys ? 1 : points.length); k++) {
            int tx = Math.floorDiv(points[k][0], 64), tz = Math.floorDiv(points[k][1], 64);
            ContinentBench.Gen reference = k == 0 ? continent : original;
            DhGroundMaker direct = maker(reference, k == 0 ? continentBiomes : originalBiomes, snapshot, DhGroundMaker.HEIGHTS_FINAL);
            long before = System.nanoTime();
            DhGroundTile prior = direct.make(0, tx, tz, true);
            double directMs = (System.nanoTime() - before) / 1_000_000.0;

            // A new detached sampler and new Maker for every location: neither native nor mesh caches are warmed by the reference.
            ContinentBench.Gen combined = regional(original, continent, seed, snapshot);
            DhGroundMaker maker = maker(combined, originalBiomes, snapshot, DhGroundMaker.HEIGHTS_FINAL);
            long misses = transition.sampleMisses();
            before = System.nanoTime();
            DhGroundTile current = maker.make(0, tx, tz, true);
            double regionalMs = (System.nanoTime() - before) / 1_000_000.0;
            if (k == 1) sameComplete(current, prior, "production-config outside timing changed original tile");
            long repeatMisses = transition.sampleMisses(), repeatBuilds = transition.nativeBufferBuilds();
            before = System.nanoTime();
            DhGroundTile repeated = maker.make(0, tx, tz, true);
            double repeatMs = (System.nanoTime() - before) / 1_000_000.0;
            sameComplete(current, repeated, "same Maker revisit changed the complete tile");
            require(transition.sampleMisses() == repeatMisses && transition.nativeBufferBuilds() == repeatBuilds,
                    "same tile revisit repeated native branch sampling");
            System.out.println("COLD_TIMING area=" + (k == 0 ? "transition" : "outside") + " tx=" + tx + " tz=" + tz
                    + " verify=false adaptive=2 mode=final colours=true direct_reference=" + (k == 0 ? "existing_TERR2" : "alternate_original")
                    + " direct_make_ms=" + directMs + " regional_make_ms=" + regionalMs
                    + " native_pairs_before=" + misses + " native_pairs_during=" + (transition.sampleMisses() - misses)
                    + " cache_size=" + transition.cacheSize() + " native_buffer_builds=" + transition.nativeBufferBuilds()
                    + " current_thread_buffers=" + transition.nativeBufferCount()
                    + " revisit_make_ms=" + repeatMs + " revisit_height_pair_misses=" + (transition.sampleMisses() - repeatMisses)
                    + " revisit_buffer_builds=" + (transition.nativeBufferBuilds() - repeatBuilds));
            if (cacheKeys) cacheKeys(transition);
        }
        System.out.println("TIMING_LIMITS: one cold tile per area, default verification disabled, same production Maker/official Minecraft;");
        System.out.println("TIMING_LIMITS: detached sampler and Maker recreated for each regional run; no feature/GPU/flight FPS or repeated benchmark; alternate original is NOT the user's islands pack.");
    }

    /** Read the production cache after the one timed tile; this diagnostic neither changes it nor approximates heights. */
    private static void cacheKeys(ContinentTransitionSampler sampler) throws Exception {
        var field = ContinentTransitionSampler.class.getDeclaredField("cache");
        field.setAccessible(true);
        Map<?, ?> cache = (Map<?, ?>) field.get(sampler);
        List<Long> keys = new ArrayList<>();
        synchronized (cache) { for (Object key : cache.keySet()) keys.add((Long) key); }
        for (int step : new int[] {4, 8, 16}) {
            int[] xs = new int[step], zs = new int[step];
            Set<Long> cells = new HashSet<>(), grid = new HashSet<>();
            int onGrid = 0;
            for (long key : keys) {
                int x = (int) (key >> 32), z = (int) key;
                int mx = Math.floorMod(x, step), mz = Math.floorMod(z, step);
                xs[mx]++; zs[mz]++;
                if (mx == 0 && mz == 0) onGrid++;
                int ix = Math.floorDiv(x, step), iz = Math.floorDiv(z, step);
                cells.add(((long) ix << 32) | (iz & 0xffffffffL));
                for (int dx = 0; dx <= (mx == 0 ? 0 : 1); dx++) for (int dz = 0; dz <= (mz == 0 ? 0 : 1); dz++)
                    grid.add(((long) (ix + dx) << 32) | ((iz + dz) & 0xffffffffL));
            }
            System.out.println("CACHED_COLUMN_PHASE step=" + step + " columns=" + keys.size() + " x_mod=" + Arrays.toString(xs)
                    + " z_mod=" + Arrays.toString(zs) + " on_grid=" + onGrid + " distinct_cells=" + cells.size()
                    + " unique_grid_points_for_bilinear=" + grid.size());
        }
    }

    private static void point(ContinentBench.Gen original, ContinentBench.Gen continent, Registry<Biome> biomes,
                              TerrainWorldSnapshot snapshot, long seed) throws Exception {
        ContinentBench.Gen combined = regional(original, continent, seed, snapshot);
        DhGroundMaker maker = maker(combined, biomes, snapshot, DhGroundMaker.HEIGHTS_FINAL);
        int x = -33152, z = 3800;
        var fresh = DhGroundMaker.class.getDeclaredMethod("groundFresh", int.class, int.class);
        fresh.setAccessible(true);
        int mesh = (Integer) fresh.invoke(maker, x, z);
        var column = combined.gen().getBaseColumn(x, z, ContinentBench.H, combined.rs());
        System.out.println("TRANSITION_POINT x=" + x + " z=" + z + " distance=" + snapshot.table().distance(x, z)
                + " weight=" + transition.weightAt(x, z) + " original_top=" + original.top(x, z) + " inner_top=" + continent.top(x, z)
                + " target=" + transition.height(x, z) + " native_top=" + combined.top(x, z) + " maker_top=" + mesh);
        NoiseGeneratorSettings s = combined.gen().generatorSettings().value();
        NoiseGeneratorSettings noAquifers = new NoiseGeneratorSettings(s.noiseSettings(), s.defaultBlock(), s.defaultFluid(), s.noiseRouter(),
                s.surfaceRule(), s.spawnTarget(), s.seaLevel(), s.disableMobGeneration(), false, s.oreVeinsEnabled(), s.useLegacyRandomSource());
        System.out.println("TRANSITION_POINT_CONTROL aquifers_disabled_native_top=" + generator(noAquifers, combined, seed).top(x, z)
                + " production_settings_unchanged=true");
        for (int y = 55; y <= 65; y++) {
            var at = new DensityFunction.SinglePointContext(x, y, z);
            System.out.println("TRANSITION_POINT_BLOCK y=" + y + " final=" + combined.rs().router().finalDensity().compute(at)
                    + " initial=" + combined.rs().router().initialDensityWithoutJaggedness().compute(at)
                    + " native=" + column.getBlock(y));
        }
    }

    /** Diagnostic table only: retain the full suite's existing assertion until the owner reviews all sampled errors. */
    private static void transitionTable(ContinentBench.Gen original, ContinentBench.Gen continent, Registry<Biome> biomes,
                                        TerrainWorldSnapshot snapshot, long seed) throws Exception {
        DhGroundConfig.VERIFY = false;
        ContinentBench.Gen combined = regional(original, continent, seed, snapshot);
        DhGroundMaker maker = maker(combined, biomes, snapshot, DhGroundMaker.HEIGHTS_FINAL);
        int tx = Math.floorDiv(-33175, 64), tz = Math.floorDiv(3825, 64), sea = combined.gen().getSeaLevel();
        DhGroundTile tile = maker.make(0, tx, tz, true);
        int changed = 0, maxError = 0, emerged = 0, changedSea = 0, columns = 0;
        System.out.println("TRANSITION_TABLE_HEADER x z weight mesh native delta mesh_below_sea native_below_sea mesh_water_rule native_water_rule native_fluid_top");
        for (int i = 0; i <= DhGroundTile.N; i++) for (int j = 0; j <= DhGroundTile.N; j++) {
            int x = tx * tile.size() + i * tile.cell(), z = tz * tile.size() + j * tile.cell();
            double weight = transition.weightAt(x, z);
            if (weight <= 0 || weight >= 1) continue;
            columns++;
            int mesh = tile.corner(i, j), actual = combined.top(x, z), delta = mesh - actual;
            boolean meshWater = DhGroundColours.water(mesh, sea), nativeWater = DhGroundColours.water(actual, sea);
            var column = combined.gen().getBaseColumn(x, z, ContinentBench.H, combined.rs());
            int fluid = DhGroundTile.NO_WATER;
            for (int y = actual + 1; y < ContinentBench.H.getMaxBuildHeight(); y++)
                if (!column.getBlock(y).getFluidState().isEmpty()) fluid = y;
            if (delta != 0) {
                changed++;
                maxError = Math.max(maxError, Math.abs(delta));
                if (mesh >= sea || actual >= sea) emerged++;
                if (meshWater != nativeWater) changedSea++;
            }
            System.out.println("TRANSITION_TABLE " + x + " " + z + " " + weight + " " + mesh + " " + actual + " " + delta
                    + " " + (mesh < sea) + " " + (actual < sea) + " " + meshWater + " " + nativeWater + " "
                    + (fluid == DhGroundTile.NO_WATER ? "none" : fluid));
        }
        System.out.println("TRANSITION_TABLE_SUMMARY columns=" + columns + " ground_differences=" + changed + " max_abs_error=" + maxError
                + " differences_at_or_above_sea=" + emerged + " changed_legacy_sea_class=" + changedSea + " sea=" + sea);
    }

    private static void packet(DhGroundTile... tiles) {
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DhGroundTilesPacket.encode(new DhGroundTilesPacket(789, tiles), wire);
            int size = wire.readableBytes();
            DhGroundTilesPacket back = DhGroundTilesPacket.decode(wire);
            require(back.world == 789 && back.tiles.length == tiles.length && wire.readableBytes() == 0, "packet frame mismatch/trailing bytes");
            for (int k = 0; k < tiles.length; k++) {
                same(tiles[k], back.tiles[k], "actual FriendlyByteBuf packet round trip");
                require(Arrays.equals(tiles[k].cornerFrom, back.tiles[k].cornerFrom), "packet lost corner provenance");
                require(Arrays.equals(tiles[k].heightFrom, back.tiles[k].heightFrom), "packet lost middle provenance");
                require(Arrays.equals(tiles[k].colours, back.tiles[k].colours), "packet lost colours");
                require((tiles[k].fine == null) == (back.tiles[k].fine == null), "packet lost fine data presence");
                if (tiles[k].fine != null) {
                    require(Arrays.equals(tiles[k].fine.split, back.tiles[k].fine.split), "packet fine flags");
                    require(Arrays.equals(tiles[k].fine.sub, back.tiles[k].fine.sub), "packet fine sub-heights");
                    require(Arrays.equals(tiles[k].fine.waterX, back.tiles[k].fine.waterX), "packet fine edge-X water");
                    require(Arrays.equals(tiles[k].fine.waterZ, back.tiles[k].fine.waterZ), "packet fine edge-Z water");
                }
            }
            System.out.println("PACKET tiles=" + tiles.length + " bytes=" + size + " format=11 real_Minecraft_FriendlyByteBuf=true");
        } finally { wire.release(); }
    }

    /** Isolated exactness gate, run before the native buffer is connected to the regional sampler. */
    private static void nativeColumns(ContinentBench.Gen original, ContinentBench.Gen continent,
                                      TerrainWorldSnapshot snapshot) throws Exception {
        Constructor<ContinentNativeColumns> constructor = ContinentNativeColumns.class.getDeclaredConstructor(
                NoiseGeneratorSettings.class, RandomState.class, LevelHeightAccessor.class);
        constructor.setAccessible(true);
        var top = ContinentNativeColumns.class.getDeclaredMethod("top", int.class, int.class);
        var builds = ContinentNativeColumns.class.getDeclaredMethod("builds");
        var count = ContinentNativeColumns.class.getDeclaredMethod("bufferCount");
        top.setAccessible(true); builds.setAccessible(true); count.setAccessible(true);
        List<int[]> positions = new ArrayList<>();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) positions.add(new int[]{-33184 + x, 3808 + z});
        for (int x = -17; x <= 17; x += 2) for (int z : new int[]{-17, -1, 0, 15, 16}) positions.add(new int[]{x, z});
        for (int x = 0; x < 16; x++) for (int z : new int[]{0, 3, 7, 15}) positions.add(new int[]{-23152 + x, 13648 + z});
        Collections.shuffle(positions, new Random(73021));
        try (TerrainWorldScope ignored = TerrainWorldSnapshot.bind(snapshot)) {
            for (ContinentBench.Gen source : new ContinentBench.Gen[]{original, continent}) {
                int[] expected = new int[positions.size()];
                long before = System.nanoTime();
                for (int i = 0; i < positions.size(); i++) expected[i] = source.top(positions.get(i)[0], positions.get(i)[1]);
                double vanillaMs = (System.nanoTime() - before) / 1_000_000.0;
                ContinentNativeColumns columns = constructor.newInstance(source.gen().generatorSettings().value(), source.rs(), ContinentBench.H);
                before = System.nanoTime();
                for (int i = 0; i < positions.size(); i++) {
                    int[] p = positions.get(i);
                    int actual = (int) top.invoke(columns, p[0], p[1]);
                    require(actual == expected[i], "native buffer differs from vanilla at " + p[0] + "," + p[1] + ": " + actual + "/" + expected[i]);
                }
                double bufferedMs = (System.nanoTime() - before) / 1_000_000.0;
                // Return in reverse order, including repeated x-cell rewinds and negative-boundary transitions.
                for (int i = positions.size() - 1; i >= 0; i--) {
                    int[] p = positions.get(i);
                    require((int) top.invoke(columns, p[0], p[1]) == expected[i], "repeated native buffer changed a column");
                }
                System.out.println("NATIVE_COLUMNS branch=" + (source == original ? "alternate_original" : "continent")
                        + " unique_columns=" + positions.size() + " exact_queries=" + positions.size() * 2
                        + " vanilla_ms=" + vanillaMs + " buffered_ms=" + bufferedMs
                        + " buffers=" + count.invoke(columns) + " builds=" + builds.invoke(columns));
                // Deliberately sparse: one requested column in each of 16 different native buffers.
                // This measures the eager exact neighbours' cost instead of hiding it behind the dense fixture.
                int[] sparseExpected = new int[16];
                before = System.nanoTime();
                for (int k = 0; k < 16; k++) sparseExpected[k] = source.top(-33184 + k * 32, 3808 + (k * 7 % 11) * 32);
                double sparseVanillaMs = (System.nanoTime() - before) / 1_000_000.0;
                ContinentNativeColumns sparse = constructor.newInstance(source.gen().generatorSettings().value(), source.rs(), ContinentBench.H);
                before = System.nanoTime();
                for (int k = 0; k < 16; k++) require((int) top.invoke(sparse, -33184 + k * 32, 3808 + (k * 7 % 11) * 32)
                        == sparseExpected[k], "sparse exact native buffer differs from fresh vanilla");
                double sparseMs = (System.nanoTime() - before) / 1_000_000.0;
                System.out.println("NATIVE_SPARSE branch=" + (source == original ? "alternate_original" : "continent")
                        + " requested_columns=16 distinct_buffers=" + count.invoke(sparse) + " vanilla_ms=" + sparseVanillaMs
                        + " buffered_ms=" + sparseMs + " relative_cost=" + sparseMs / sparseVanillaMs);
            }
        }
        System.out.println("NATIVE_COLUMNS PASS checks=" + checks + " compared_direct_helper_not_regional_overlay=true");
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        long seed = 12345;
        ContinentGuide guide;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[0]))))) {
            guide = ContinentGuide.read(in);
        }
        var shape = CampaignSingleZone.shape(seed);
        double[] xs = shape.xs(), zs = shape.zs();
        require(guide != null && guide.matches(seed, xs, zs), "guide/seed mismatch");
        ZoneDistanceTable table = ZoneDistanceTable.build(xs, zs, (x, z) -> CampaignSingleZone.signedDistance(xs, zs, x, z));
        Object owner = new Object(); // Keep the weak snapshot owner alive throughout the run.
        TerrainWorldSnapshot.begin(owner, seed);
        TerrainWorldSnapshot.publish(owner, seed, table, guide, xs, zs, 0xA17E0001L);
        TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(owner, seed);
        ZoneTerrain.set(table);
        ContinentTerrain.set(guide);
        ContinentBench.Gen continent = ContinentBench.gen(seed, true);
        Registry<Biome> continentBiomes = biomes();
        ContinentBench.Gen original = alternateOriginal(seed);
        Registry<Biome> biomes = biomes();
        if (args.length > 1 && args[1].equals("native-columns")) {
            nativeColumns(original, continent, snapshot);
            require(snapshot.isCurrent(owner, seed), "native buffer diagnostic owner anchor");
            return;
        }
        if (args.length > 1 && args[1].equals("point")) {
            point(original, continent, biomes, snapshot, seed);
            require(snapshot.isCurrent(owner, seed), "point diagnostic owner anchor");
            return;
        }
        if (args.length > 1 && args[1].equals("transition-table")) {
            transitionTable(original, continent, biomes, snapshot, seed);
            require(snapshot.isCurrent(owner, seed), "transition table owner anchor");
            return;
        }
        if (args.length > 1 && (args[1].equals("timing") || args[1].equals("timing-keys"))) {
            timing(original, biomes, continent, continentBiomes, snapshot, seed, args[1].equals("timing-keys"));
            require(snapshot.isCurrent(owner, seed), "timing owner anchor");
            return;
        }
        ContinentBench.Gen nativeGen = regional(original, continent, seed, snapshot);
        DhGroundMaker finalMaker = maker(nativeGen, biomes, snapshot, DhGroundMaker.HEIGHTS_FINAL);
        DhGroundMaker roughMaker = maker(nativeGen, biomes, snapshot, DhGroundMaker.HEIGHTS_ROUGH);
        DhGroundMaker coastMaker = maker(nativeGen, biomes, snapshot, DhGroundMaker.HEIGHTS_COAST);
        DhGroundMaker originalMaker = maker(original, biomes, snapshot, DhGroundMaker.HEIGHTS_FINAL);
        DhGroundMaker continentMaker = maker(continent, continentBiomes, snapshot, DhGroundMaker.HEIGHTS_FINAL);
        List<DhGroundTile> tiles = new ArrayList<>();
        // Representative native terrain: high river/drop, a plain river, the landmark range, open sea, and negative x/z outside.
        int[][] points = {{-19650,12105}, {-25598,7123}, {-23137,13654}, {0,0}, {-40000,-40000}};
        try (TerrainWorldScope scope = TerrainWorldSnapshot.bind(snapshot)) {
            for (int[] point : points) {
                int tx = Math.floorDiv(point[0],64), tz = Math.floorDiv(point[1],64);
                DhGroundTile tile = finalMaker.make(0, tx, tz, true);
                tiles.add(tile);
                checkTile(tile,nativeGen,guide);
                if (table.distance(point[0],point[1]) < -256) {
                    same(tile,roughMaker.make(0,tx,tz,true),"rough setting ignored required TERR final-density correction");
                    same(tile,coastMaker.make(0,tx,tz,true),"coast-only setting ignored required TERR final-density correction");
                    sameComplete(tile,continentMaker.make(0,tx,tz,true),"full region changed the existing TERR2 continent");
                } else {
                    sameComplete(tile,originalMaker.make(0,tx,tz,true),"outside region did not retain alternate original terrain");
                    originalColumns(original, nativeGen, point[0], point[1]);
                }
                DhGroundTile east = finalMaker.make(0,tx+1,tz,true);
                for (int j=-1;j<=DhGroundTile.N+1;j++) {
                    require(tile.corner(DhGroundTile.N,j)==east.corner(0,j),"adjacent negative-coordinate corner seam");
                    require(DhGroundWater.cornerTop(tile,DhGroundTile.N,j)==DhGroundWater.cornerTop(east,0,j),"adjacent water seam");
                }
                System.out.println("TILE " + point[0] + "," + point[1] + " localWater=" + DhGroundWater.local(tile)
                        + " fine=" + (tile.fine != null ? tile.fine.splitCells() : 0));
            }
            transitionTile(finalMaker, nativeGen, guide);
        }
        require(channelColumns > 0 && elevatedWater > 0, "fixtures did not exercise elevated channels");
        require(highestActual > 255 && highestMesh > 255, "raised landmark was truncated at vanilla top_slide");
        require(DhGroundMaker.COLUMNS_CHECKED.get() > 0 && DhGroundMaker.COLUMNS_DIFFERENT.get() == 0,
                "production cached/plain terrain differs: " + DhGroundMaker.COLUMNS_DIFFERENT.get());

        ContinentBench.Gen vanilla = ContinentBench.gen(seed,false);
        DhGroundMaker vanillaMaker = maker(vanilla,biomes(),snapshot,DhGroundMaker.HEIGHTS_FINAL);
        DhGroundTile outside = tiles.get(tiles.size()-1);
        DhGroundTile vanillaOutside = vanillaMaker.make(0,outside.tx,outside.tz,true);
        require(!Arrays.equals(outside.heights,vanillaOutside.heights) || !Arrays.equals(outside.corners,vanillaOutside.corners),
                "alternate original fixture did not distinguish itself from vanilla terrain");
        DhGroundTile river = tiles.get(0);
        int x = river.tx*river.size(), z = river.tz*river.size();
        var dry = new DhGroundTruthApply.Column(x,z,40,DhGroundSurfaceRule.NO_WATER,DhGroundTruthApply.L0);
        var dryMiddle = new DhGroundTruthApply.Column(x+4,z+4,40,DhGroundSurfaceRule.NO_WATER,DhGroundTruthApply.L0);
        DhGroundTile corrected = DhGroundTruthApply.apply(List.of(dry,dryMiddle), k -> k==river.key()?river:null,0).get(river.key());
        require(corrected != null && corrected.fine == null,"true old terrain left predicted fine geometry");
        packet(river,tiles.get(1),tiles.get(2),tiles.get(3),outside,corrected);
        DhGroundTile retained = DhGroundTruthApply.retain(river,corrected);
        require(retained.corner(0,0)==40 && DhGroundWater.cornerTop(retained,0,0)==DhGroundTile.NO_WATER,"repeat prediction displaced true dry corner");
        DhGroundTile newer = DhGroundTruthApply.apply(List.of(new DhGroundTruthApply.Column(x,z,42,44,DhGroundTruthApply.L0)),
                k -> k==corrected.key()?corrected:null,0).get(corrected.key());
        require(DhGroundTruthApply.retain(newer,corrected)==newer && newer.corner(0,0)==42,"equal-source fresh incoming observation lost");

        Object next = new Object();
        TerrainWorldSnapshot.begin(next,seed);
        TerrainWorldSnapshot.publish(next,seed,null,null);
        boolean cancelled=false;
        try { finalMaker.make(0,0,0,true); } catch (java.util.concurrent.CancellationException expected) {cancelled=true;}
        require(cancelled,"obsolete maker published another world's tile");
        require(owner != next,"owner anchors");
        regionalColumnCache(guide, original, continent, seed);
        Collections.sort(errors);
        System.out.println("MAKER PASS checks="+checks+" channel_columns="+channelColumns+" elevated_water="+elevatedWater
                +" native_max="+highestActual+" mesh_max="+highestMesh+" existing_LOD_abs_error_p95="+errors.get(errors.size()*95/100)
                +" existing_LOD_abs_error_max="+errors.get(errors.size()-1)+" cached_plain_checked="+DhGroundMaker.COLUMNS_CHECKED.get());
        System.out.println("REGION: production settings composer, alternate non-vanilla original retained outside, existing TERR2 retained inside; original fixture is NOT the user's islands pack.");
        System.out.println("LIMITS: genuine Minecraft generator and full production Maker; config/server-budget/Forge tags/dispatch are fixtures; no Forge feature placement or GPU replay; source-target17 does not verify Java17 platform API.");
    }
}
