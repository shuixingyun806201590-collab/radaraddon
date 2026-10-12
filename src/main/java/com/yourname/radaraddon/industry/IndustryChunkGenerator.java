package com.yourname.radaraddon.industry;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.WorldGenRegion;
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

/** 仅在 9×9 内铺基岩+平台；圈外全空气、无结构、无方块实体。 */
public final class IndustryChunkGenerator extends ChunkGenerator {

	public static final Codec<IndustryChunkGenerator> CODEC = RecordCodecBuilder.create(i ->
			i.group(BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource))
					.apply(i, i.stable(IndustryChunkGenerator::new)));

	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();

	public IndustryChunkGenerator(BiomeSource biomeSource) {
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
		return 384;
	}

	@Override
	public int getSeaLevel() {
		return 0;
	}

	@Override
	public int getMinY() {
		return 0;
	}

	@Override
	public int getSpawnHeight(LevelHeightAccessor level) {
		return IndustryDim.SPAWN_Y;
	}

	@Override
	public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState random,
			StructureManager structures, ChunkAccess chunk) {
		paint(chunk);
		return CompletableFuture.completedFuture(chunk);
	}

	private static void paint(ChunkAccess chunk) {
		var pos = chunk.getPos();
		if (!IndustryDim.inChunkBounds(pos.x, pos.z)) {
			return;
		}
		Heightmap ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
		Heightmap world = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int lx = 0; lx < 16; lx++) {
			for (int lz = 0; lz < 16; lz++) {
				int wx = (pos.x << 4) + lx;
				int wz = (pos.z << 4) + lz;
				cursor.set(wx, IndustryDim.BEDROCK_Y, wz);
				chunk.setBlockState(cursor, BEDROCK, false);
				BlockState top = IndustryDim.platformBlock(wx, wz);
				cursor.setY(IndustryDim.PLATFORM_Y);
				chunk.setBlockState(cursor, top, false);
				ocean.update(lx, IndustryDim.PLATFORM_Y, lz, top);
				world.update(lx, IndustryDim.PLATFORM_Y, lz, top);
			}
		}
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
		return IndustryDim.inBlockBounds(x, z) ? IndustryDim.SPAWN_Y : getMinY();
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
		int min = getMinY();
		BlockState[] states = new BlockState[getGenDepth()];
		Arrays.fill(states, AIR);
		if (IndustryDim.inBlockBounds(x, z)) {
			states[IndustryDim.BEDROCK_Y - min] = BEDROCK;
			states[IndustryDim.PLATFORM_Y - min] = IndustryDim.platformBlock(x, z);
		}
		return new NoiseColumn(min, states);
	}

	@Override
	public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
		info.add("radaraddon:industry 9x9");
	}
}
