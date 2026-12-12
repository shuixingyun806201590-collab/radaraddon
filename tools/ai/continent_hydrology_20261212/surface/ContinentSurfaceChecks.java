package com.yourname.radaraddon.worldgen.continent;

import com.mojang.serialization.Lifecycle;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.FluidState;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Real 1.20.1 blocks, ProtoChunk, carving mask and Structure.generate; no Minecraft API stand-ins. */
public final class ContinentSurfaceChecks {
    static int checks;
    static final long SEED = 42L;
    static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);
    static final double[] XS = {-2048, 2048, 2048, -2048}, ZS = {-2048, -2048, 2048, 2048};
    static Object owner;
    static HolderLookup.Provider vanilla;
    static Registry<Biome> biomeRegistry;
    static BiomeSource biomes;
    static ZoneDistanceTable table;

    static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        for (Block block : BuiltInRegistries.BLOCK) for (BlockState state : block.getStateDefinition().getPossibleStates()) state.initCache();
        vanilla = VanillaRegistries.createLookup();
        Holder.Reference<Biome> plains = vanilla.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        MappedRegistry<Biome> mutableBiomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        mutableBiomes.register(Biomes.PLAINS, plains.value(), Lifecycle.stable());
        biomeRegistry = mutableBiomes.freeze();
        biomes = new FixedBiomeSource(plains);
        table = ZoneDistanceTable.build(XS, ZS, (x, z) -> {
            double ax = Math.abs(x) - 2048, az = Math.abs(z) - 2048;
            return ax > 0 || az > 0 ? Math.hypot(Math.max(0, ax), Math.max(0, az)) : Math.max(ax, az);
        });
        naturalColumns();
        carvingMasks();
        boundaryExcavation();
        liveLevelBoundary();
        waterAndPlacement();
        System.out.println("PASS real MC surface checks=" + checks);
    }

    static void naturalColumns() {
        MemoryColumn forest = new MemoryColumn(); forest.set(65, Blocks.GRASS_BLOCK); forest.set(72, Blocks.OAK_LEAVES);
        check(ContinentNaturalSurface.top(forest, 0, 0, 72, -64) == 65, "leaf canopy is not a terrain surface");
        check(!GapFill.fillColumn(forest, 72, -64), "leaf cap cannot authorize dirt fill");
        check(forest.changed == 0, "leaf air gap was not filled");
        for (int y = 66; y < 72; y++) check(forest.air(y), "canopy clearance remains air " + y);
        forest.set(72, Blocks.OAK_LOG);
        check(ContinentNaturalSurface.top(forest, 0, 0, 72, -64) == ContinentNaturalSurface.NO_GROUND, "log column protected");
        forest.set(72, Blocks.OAK_PLANKS);
        check(ContinentNaturalSurface.top(forest, 0, 0, 72, -64) == ContinentNaturalSurface.NO_GROUND, "roof column protected");
        forest.set(72, Blocks.WATER);
        check(ContinentNaturalSurface.top(forest, 0, 0, 72, -64) == ContinentNaturalSurface.NO_GROUND, "water is not fill ground");
        MemoryColumn rock = new MemoryColumn(); rock.set(65, Blocks.STONE); rock.set(72, Blocks.STONE);
        check(GapFill.fillColumn(rock, 72, -64), "natural stone ledge still filled");
        for (int y = 66; y < 72; y++) check(rock.states[y + 64].is(Blocks.STONE), "natural gap filled " + y);
        MemoryColumn artificial = new MemoryColumn(); artificial.set(65, Blocks.OAK_PLANKS); artificial.set(72, Blocks.STONE);
        check(!GapFill.fillColumn(artificial, 72, -64), "cannot copy building material into a void");
        for (Block block : List.of(Blocks.OAK_LEAVES, Blocks.BIRCH_LEAVES, Blocks.OAK_LOG, Blocks.OAK_PLANKS,
                Blocks.COBBLESTONE, Blocks.BRICKS, Blocks.GLASS, Blocks.CHEST, Blocks.IRON_BLOCK))
            check(!ContinentNaturalSurface.ground(block.defaultBlockState()), "manufactured/decorative block excluded " + block);
    }

    static void carvingMasks() {
        CarvingMask mask = new CarvingMask(384, -64);
        mask.setAdditionalMask((x, y, z) -> x == 15 && y == 70);
        mask.set(14, 65, 3);
        long[] oldBits = mask.toArray();
        boolean[] columns = new boolean[256]; columns[0] = true;
        ContinentGenerationSurface.protectCarvingMask(mask, columns);
        columns[1] = true; // caller cannot mutate the published mask's column ownership
        for (int y : new int[]{-64, -1, 65, 250, 319}) check(mask.get(0, y, 0), "inside column sealed at " + y);
        check(mask.get(15, 70, 2), "Blender/previous mask retained");
        check(!mask.get(15, 71, 2), "outside additional column unchanged");
        check(!mask.get(1, 65, 0), "copy owns its booleans");
        check(mask.get(14, 65, 3), "real carved bit retained");
        check(Arrays.equals(oldBits, mask.toArray()), "protected columns are not falsely recorded as carved cavities");
    }

    static void boundaryExcavation() {
        check(table.distance(-2117, 0) > ContinentRegion.INNER, "lake origin outside full continent");
        check(!ContinentPlacementGuards.excavationAllowed(table, -2117, 0, -2102, 15), "lake's inside footprint blocked");
        check(ContinentPlacementGuards.excavationAllowed(table, -2140, 0, -2125, 15), "fully outside lake preserved");
        check(!ContinentPlacementGuards.excavationAllowed(table, 0, 0, 0, 0), "inside spring blocked");
        check(ContinentPlacementGuards.excavationAllowed(table, 3000, 0, 3000, 0), "outside spring preserved");
    }

    static void liveLevelBoundary() throws Exception {
        // Actual native type; deliberately no server/world data exists. A generation-only type gate must return
        // before calling *any* live level method. This is a boundary unit check, not a booted-server simulation.
        java.lang.reflect.Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) field.get(null);
        ServerLevel live = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        java.lang.reflect.Field dimension = net.minecraft.world.level.Level.class.getDeclaredField("dimension");
        dimension.setAccessible(true); dimension.set(live, net.minecraft.world.level.Level.OVERWORLD);
        check(ContinentGenerationSurface.snapshot(live) == null, "ServerLevel bypasses generation policy before reading world data");
        FeaturePlaceContext<TreeConfiguration> context = new FeaturePlaceContext<>(Optional.empty(), live, null, null,
                new BlockPos(0, 100, 0), null);
        TreeFeature tree = new TreeFeature(TreeConfiguration.CODEC);
        check(ContinentPlacementGuards.allowFeature(tree, context), "player-grown tree placement bypasses worldgen water guard");
    }

    static ContinentGuide guide(int version) {
        int n = 129, cells = n * n;
        float[] coast = new float[cells], erosion = new float[cells], bias = new float[cells];
        Arrays.fill(coast, 3000); Arrays.fill(erosion, 0.3f);
        int points = 257; float[] x = new float[points], z = new float[points], width = new float[points], level = new float[points];
        for (int i = 0; i < points; i++) { x[i] = -512 + 4 * i; width[i] = 112; level[i] = 100; }
        ContinentLake[] lakes = version >= 3 ? new ContinentLake[]{new ContinentLake(1024, 1024, 300, 240, 0.3, 120, 40, 80, 8, 1.2, false)} : new ContinentLake[0];
        return new ContinentGuide(version, SEED, XS, ZS, -1024, -1024, n, n, 32, coast, erosion, bias.clone(), bias.clone(),
                bias.clone(), bias.clone(), x, z, width, level, new int[]{0, points}, lakes);
    }

    static TerrainWorldSnapshot publish(ContinentGuide guide) {
        owner = new Object(); TerrainWorldSnapshot.begin(owner, SEED); TerrainWorldSnapshot.publish(owner, SEED, table, guide);
        return TerrainWorldSnapshot.capture(owner, SEED);
    }

    static ProtoChunk chunk(int x, int z) {
        ProtoChunk chunk = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, HEIGHT, biomeRegistry, null);
        chunk.setStatus(ChunkStatus.SURFACE);
        return chunk;
    }

    static NoiseBasedChunkGenerator generator(TerrainWorldSnapshot snapshot, boolean regional) {
        NoiseGeneratorSettings base = vanilla.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        if (!regional) return new NoiseBasedChunkGenerator(biomes, Holder.direct(base));
        ContinentTransitionSampler sampler = new ContinentTransitionSampler(base, base, biomes,
                vanilla.lookupOrThrow(Registries.NOISE), SEED, snapshot);
        NoiseRouter r = base.noiseRouter();
        NoiseRouter router = new NoiseRouter(r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(), r.ridges(), r.initialDensityWithoutJaggedness(),
                new ContinentRegionDensity(r.finalDensity(), r.finalDensity(), sampler, ContinentRegionDensity.Mode.FINAL),
                r.veinToggle(), r.veinRidged(), r.veinGap());
        NoiseGeneratorSettings runtime = new NoiseGeneratorSettings(base.noiseSettings(), base.defaultBlock(), base.defaultFluid(), router,
                base.surfaceRule(), base.spawnTarget(), base.seaLevel(), base.disableMobGeneration(), base.isAquifersEnabled(), base.oreVeinsEnabled(), base.useLegacyRandomSource());
        return new NoiseBasedChunkGenerator(biomes, Holder.direct(runtime));
    }

    static void waterAndPlacement() {
        ContinentGuide guide = guide(3); TerrainWorldSnapshot snapshot = publish(guide);
        ProtoChunk chunk = chunk(0, 0);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double[] sample = new double[6];
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            check(guide.water(x, z, sample) && sample[0] < 0, "test chunk has planned river water");
            int bed = (int) Math.floor(sample[1]);
            for (int y = -64; y <= bed; y++) chunk.setBlockState(pos.set(x, y, z), Blocks.STONE.defaultBlockState(), false);
            // Expose real lava/ice/stone aquifer/interpolation remnants to the pre-decoration completion stage.
            chunk.setBlockState(pos.set(x, bed + 1, z), Blocks.LAVA.defaultBlockState(), false);
            chunk.setBlockState(pos.set(x, bed + 2, z), Blocks.ICE.defaultBlockState(), false);
            chunk.setBlockState(pos.set(x, bed + 3, z), Blocks.STONE.defaultBlockState(), false);
        }
        check(ContinentGenerationSurface.fillWater(chunk, snapshot), "early water populated");
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            guide.water(x, z, sample); int bed = (int) Math.floor(sample[1]), level = (int) sample[2];
            check(level - bed >= 20, "main channel at least twenty actual water blocks");
            check(chunk.getBlockState(pos.set(x, bed, z)).is(Blocks.GRAVEL), "solid gravel floor");
            for (int y = bed + 1; y <= level; y++) check(chunk.getBlockState(pos.set(x, y, z)).is(Blocks.WATER), "continuous real water column");
            check(chunk.getBlockState(pos.set(x, level + 1, z)).isAir(), "no water above guide surface");
            check(chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) == level, "structure/tree surface height sees water");
            check(chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) == bed, "ocean floor sees bed");
        }
        check(!ContinentGenerationSurface.fillWater(chunk, snapshot), "repeat early fill is idempotent");
        chunk.setStatus(ChunkStatus.FEATURES);
        chunk.setBlockState(pos.set(0, 99, 0), Blocks.OAK_PLANKS.defaultBlockState(), false);
        check(!ContinentGenerationSurface.fillWater(chunk, snapshot), "finished decoration never rewritten");
        check(chunk.getBlockState(pos).is(Blocks.OAK_PLANKS), "existing player/structure block preserved");
        check(!ContinentPlacementGuards.dryFootprint(guide, table, -8, -8, 8, 8, 4), "house in river rejected");
        check(!ContinentPlacementGuards.dryFootprint(guide, table, -100, -100, 100, 100, 4), "water across middle of broad footprint rejected");
        check(ContinentPlacementGuards.dryFootprint(guide, table, -8, 240, 8, 260, 4), "dry land village retained");
        check(!ContinentPlacementGuards.dryFootprint(guide, table, 1010, 1010, 1040, 1040, 4), "lake house rejected");
        ProtoChunk lake = chunk(64, 64);
        check(guide.water(1024, 1024, sample) && sample[5] == 2, "snow lake fixture uses lake water");
        int lakeBed = (int) Math.floor(sample[1]);
        lake.setBlockState(pos.set(1024, lakeBed, 1024), Blocks.POWDER_SNOW.defaultBlockState(), false);
        lake.setBlockState(pos.set(1024, lakeBed + 1, 1024), Blocks.POWDER_SNOW.defaultBlockState(), false);
        check(ContinentGenerationSurface.fillWater(lake, snapshot), "early snow lake filled");
        check(lake.getBlockState(pos.set(1024, lakeBed, 1024)).is(Blocks.GRAVEL), "powder snow floor becomes gravel");
        check(lake.getBlockState(pos.set(1024, lakeBed + 1, 1024)).is(Blocks.WATER), "powder snow remnant becomes water");
        check(!ContinentNaturalSurface.ground(Blocks.POWDER_SNOW.defaultBlockState()), "powder snow never authorizes legacy gap fill");
        structureEntry(snapshot, guide);
        ContinentGuide legacy = guide(2); TerrainWorldSnapshot oldSnapshot = publish(legacy);
        check(!ContinentGenerationSurface.fillWater(chunk(0, 0), oldSnapshot), "v2 uses legacy water order");
        check(ContinentPlacementGuards.dryFootprint(legacy, table, -8, -8, 8, 8, 4), "v2 village generation unchanged");
    }

    static void structureEntry(TerrainWorldSnapshot snapshot, ContinentGuide guide) {
        NoiseBasedChunkGenerator generator = generator(snapshot, true);
        Holder<Biome> plains = vanilla.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        TestStructure village = new TestStructure(plains, new BoundingBox(-8, 75, -8, 8, 88, 8));
        MappedRegistry<Structure> registry = new MappedRegistry<>(Registries.STRUCTURE, Lifecycle.stable());
        Holder.Reference<Structure> holder = registry.register(ResourceKey.create(Registries.STRUCTURE,
                new ResourceLocation("test", "dry_land_village")), village, Lifecycle.stable());
        registry.bindTags(Map.of(StructureTags.VILLAGE, List.of(holder))); registry.freeze();
        RegistryAccess access = new RegistryAccess.ImmutableRegistryAccess(List.of(registry));
        ProtoChunk heightAccessor = chunk(0, 0);
        check(!((Object) heightAccessor instanceof WorldGenLevel), "actual Structure.generate height argument is a ChunkAccess");
        RandomState random = RandomState.create(generator.generatorSettings().value(), vanilla.lookupOrThrow(Registries.NOISE), SEED);
        StructureStart nativePlan = village.generate(access, generator, biomes, random, null, SEED,
                heightAccessor.getPos(), 0, heightAccessor, biome -> true);
        check(nativePlan.isValid(), "native Structure.generate produced a complete test village plan");
        check(ContinentPlacementGuards.validateStructure(village, access, generator, SEED, nativePlan) == StructureStart.INVALID_START,
                "real generator-bound entry rejects a wet village despite ChunkAccess height argument");
        check(ContinentPlacementGuards.validateStructure(village, access, generator, SEED + 1, nativePlan) == nativePlan,
                "wrong seed cannot borrow another world's guide");
        check(ContinentPlacementGuards.validateStructure(village, access, generator(snapshot, false), SEED, nativePlan) == nativePlan,
                "generator without overworld overlay is unchanged");
        village.box = new BoundingBox(-8, 75, 240, 8, 88, 260);
        StructureStart dry = village.generate(access, generator, biomes, random, null, SEED,
                heightAccessor.getPos(), 0, heightAccessor, biome -> true);
        check(ContinentPlacementGuards.validateStructure(village, access, generator, SEED, dry) == dry, "dry entire village retained");
    }

    static final class TestStructure extends Structure {
        BoundingBox box;
        TestStructure(Holder<Biome> biome, BoundingBox box) {
            super(new StructureSettings(HolderSet.direct(biome), Map.of(), GenerationStep.Decoration.SURFACE_STRUCTURES, TerrainAdjustment.BEARD_THIN));
            this.box = box;
        }
        protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
            return Optional.of(new GenerationStub(new BlockPos(box.minX(), box.minY(), box.minZ()), builder -> builder.addPiece(new TestPiece(box))));
        }
        public net.minecraft.world.level.levelgen.structure.StructureType<?> type() { return net.minecraft.world.level.levelgen.structure.StructureType.JIGSAW; }
    }

    static final class TestPiece extends StructurePiece {
        TestPiece(BoundingBox box) { super(StructurePieceType.JIGSAW, 0, box); }
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {}
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                BoundingBox bounds, ChunkPos chunk, BlockPos pivot) {}
    }

    static final class MemoryColumn implements BlockGetter, GapFill.Column {
        final BlockState[] states = new BlockState[384]; int changed;
        MemoryColumn() { Arrays.fill(states, Blocks.AIR.defaultBlockState()); }
        void set(int y, Block block) { states[y + 64] = block.defaultBlockState(); }
        public BlockState getBlockState(BlockPos pos) { return pos.getY() < -64 || pos.getY() >= 320 ? Blocks.AIR.defaultBlockState() : states[pos.getY() + 64]; }
        public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        public int getHeight() { return 384; }
        public int getMinBuildHeight() { return -64; }
        public boolean air(int y) { return y >= -64 && y < 320 && states[y + 64].isAir(); }
        public boolean fillable(int y) { return y >= -64 && y < 320 && ContinentNaturalSurface.ground(states[y + 64]); }
        public void copy(int from, int to) { states[to + 64] = states[from + 64]; changed++; }
        public void clear(int y) { states[y + 64] = Blocks.AIR.defaultBlockState(); changed++; }
        public int neighbourMinTop() { return 65; }
    }
}
