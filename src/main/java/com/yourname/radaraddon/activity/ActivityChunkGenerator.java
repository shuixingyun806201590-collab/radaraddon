package com.yourname.radaraddon.activity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.stream.Stream;

/**
 * 活动维海床：平均约 Y=28（水面 128，水深约 100），噪声起伏 + 稀疏海沟。
 * 无结构、无雕刻。顶层类，禁止内部 record。
 */
public final class ActivityChunkGenerator extends ChunkGenerator {

	public static final Codec<ActivityChunkGenerator> CODEC = RecordCodecBuilder.create(i ->
			i.group(BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource))
					.apply(i, i.stable(ActivityChunkGenerator::new)));

	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();
	private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
	private static final BlockState STONE = Blocks.STONE.defaultBlockState();
	private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
	private static final BlockState SAND = Blocks.SAND.defaultBlockState();
	private static final BlockState WATER = Blocks.WATER.defaultBlockState();

	public ActivityChunkGenerator(BiomeSource biomeSource) {
		super(biomeSource);
	}

	@Override
	protected Codec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> lookup, RandomState random, long seed) {
		return ChunkGeneratorStructureState.createForFlat(random, seed, this.biomeSource, Stream.empty());
	}

	@Override
	public void createStructures(RegistryAccess registries, ChunkGeneratorStructureState state,
			StructureManager structures, ChunkAccess chunk, StructureTemplateManager templates) {
	}

	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
	}

	@Override
	public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomes,
			StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {
	}

	@Override
	public void buildSurface(WorldGenRegion level, StructureManager structures, RandomState random, ChunkAccess chunk) {
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion level) {
	}

	@Override
	public int getGenDepth() {
		return ActivityDim.HEIGHT;
	}

	@Override
	public int getSeaLevel() {
		return ActivityDim.SEA_Y;
	}

	@Override
	public int getMinY() {
		return ActivityDim.MIN_Y;
	}

	@Override
	public int getSpawnHeight(LevelHeightAccessor level) {
		return ActivityDim.SPAWN_Y;
	}

	@Override
	public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState random,
			StructureManager structures, ChunkAccess chunk) {
		paint(chunk);
		return CompletableFuture.completedFuture(chunk);
	}

	private static void paint(ChunkAccess chunk) {
		var pos = chunk.getPos();
		if (!ActivityDim.inChunkBounds(pos.x, pos.z)) {
			return;
		}
		Heightmap ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
		Heightmap world = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int sea = ActivityDim.SEA_Y;
		int min = ActivityDim.MIN_Y;
		for (int lx = 0; lx < 16; lx++) {
			for (int lz = 0; lz < 16; lz++) {
				int wx = (pos.x << 4) + lx;
				int wz = (pos.z << 4) + lz;
				int floor = floorY(wx, wz);
				for (int y = min; y < sea; y++) {
					cursor.set(wx, y, wz);
					chunk.setBlockState(cursor, columnState(y, floor, wx, wz), false);
				}
				ocean.update(lx, floor, lz, GRAVEL);
				world.update(lx, sea - 1, lz, WATER);
			}
		}
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
		if (!ActivityDim.inBlockBounds(x, z)) {
			return getMinY();
		}
		if (type == Heightmap.Types.OCEAN_FLOOR || type == Heightmap.Types.OCEAN_FLOOR_WG) {
			return floorY(x, z) + 1;
		}
		return ActivityDim.SEA_Y;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
		int min = getMinY();
		BlockState[] states = new BlockState[getGenDepth()];
		Arrays.fill(states, AIR);
		if (!ActivityDim.inBlockBounds(x, z)) {
			return new NoiseColumn(min, states);
		}
		int floor = floorY(x, z);
		int sea = ActivityDim.SEA_Y;
		for (int y = min; y < sea; y++) {
			states[y - min] = columnState(y, floor, x, z);
		}
		return new NoiseColumn(min, states);
	}

	@Override
	public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
		info.add("radaraddon:activity sea=" + ActivityDim.SEA_Y + " floor=" + floorY(pos.getX(), pos.getZ()));
	}

	static int floorY(int x, int z) {
		double roll = valueNoise(x / 48.0, z / 48.0, 0x51A7L);
		int floor = ActivityDim.AVG_FLOOR_Y + (int) Math.round((roll - 0.5) * 12.0);
		double trench = valueNoise(x / 112.0, z / 112.0, 0x7E0CL);
		if (trench < 0.11) {
			double t = (0.11 - trench) / 0.11;
			floor -= (int) Math.round(t * t * (ActivityDim.AVG_FLOOR_Y - ActivityDim.TRENCH_FLOOR_Y));
		}
		return Mth.clamp(floor, ActivityDim.TRENCH_FLOOR_Y, ActivityDim.SEA_Y - 8);
	}

	private static BlockState columnState(int y, int floor, int x, int z) {
		if (y <= 0) return BEDROCK;
		if (y < floor) {
			return y < 16 ? DEEPSLATE : STONE;
		}
		if (y == floor) {
			return (hash01(x, z, 0x5A11L) < 0.45) ? SAND : GRAVEL;
		}
		return WATER;
	}

	private static double valueNoise(double x, double z, long salt) {
		int x0 = Mth.floor(x);
		int z0 = Mth.floor(z);
		double fx = x - x0;
		double fz = z - z0;
		fx = fx * fx * (3.0 - 2.0 * fx);
		fz = fz * fz * (3.0 - 2.0 * fz);
		double n00 = hash01(x0, z0, salt);
		double n10 = hash01(x0 + 1, z0, salt);
		double n01 = hash01(x0, z0 + 1, salt);
		double n11 = hash01(x0 + 1, z0 + 1, salt);
		double nx0 = n00 + (n10 - n00) * fx;
		double nx1 = n01 + (n11 - n01) * fx;
		return nx0 + (nx1 - nx0) * fz;
	}

	private static double hash01(int x, int z, long salt) {
		long n = (long) x * 734287L + (long) z * 912931L + salt;
		n = (n ^ (n >>> 30)) * 0xbf58476d1ce4e5b9L;
		n = (n ^ (n >>> 27)) * 0x94d049bb133111ebL;
		n = n ^ (n >>> 31);
		return (n & 0xffffffL) / (double) 0xffffffL;
	}
}
