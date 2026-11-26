package com.yourname.radaraddon.vs2;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.material.FluidState;

/**
 * VSPEED-2: the ground of a column that is not there, worked out from the world's generator alone, on a thread of its
 * own. One per world; everything it holds is the generator's own unchanging data (what the game's own generation
 * threads read side by side), and it never asks the world for a chunk.
 * <p>
 * Two ways, the cheap one first. (1) Is there any ground at the height the hull can come down to? The generator makes
 * its ground by interpolating a density between corners 4 apart and 8 high; a cell whose corners are all not above
 * nought holds no ground. Asked at nine corners of the column at three heights there: a few milliseconds, whatever
 * the ground below is like. If there is none, everything from there up is empty, which is all a ship flying well over
 * the ground needs. (2) When the hull can come down to that height: the generator's own noise step is run
 * for a chunk of our own that belongs to no world (as the game runs it when it makes the chunk, without the
 * structures' shaping of the ground), for the heights between the hull's lowest and where the ground ends only, and
 * its blocks are read off: stone, water, lava, air. (Cut off below, the generator's springs and lakes inside a mountain
 * may come out as air: the stone is the same.) No surface,
 * no caves' carvers, no trees, no buildings: the shape of the ground, not its dress. Any other kind of generator
 * (a flat world, a mod's) is asked the second way only.
 */
public final class VsAheadProxy {
	private final ChunkGenerator generator;
	private final RandomState random;
	private final DensityFunction density;
	private final Registry<Biome> biomes;
	private final ServerLevel heights;
	private final VsNoStructures none;
	private final int minY, maxY, sea, top;
	private static final int SEEN_BITS = 17;
	private static volatile java.lang.reflect.Method doFill;
	private static volatile boolean noDoFill;
	private final java.util.concurrent.atomic.AtomicLongArray seen = new java.util.concurrent.atomic.AtomicLongArray(1 << SEEN_BITS);

	public VsAheadProxy(ServerLevel level) {
		generator = level.getChunkSource().getGenerator();
		random = level.getChunkSource().randomState();
		density = generator instanceof NoiseBasedChunkGenerator ? random.router().finalDensity() : null;
		biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
		// (only its heights are read: unchanging numbers of the dimension)
		heights = level;
		none = new VsNoStructures(level, level.getServer().getWorldData().worldGenOptions());
		minY = level.getMinBuildHeight();
		maxY = level.getMaxBuildHeight();
		sea = generator.getSeaLevel();
		top = (maxY - 1) >> 4;
	}

	public int topSection() {
		return top;
	}

	public int bottomSection() {
		return minY >> 4;
	}

	/** The sections of column (cx, cz) from `low` up, the sections from `have` up being held already (have > top: none). */
	public VsAheadColumn column(int cx, int cz, int low, int have, int margin) {
		long began = System.nanoTime();
		try {
			low = Math.max(low, minY >> 4);
			int upTo = Math.min(have - 1, top);
			if (density != null && clearFrom(cx, cz, (low << 4) - margin)) return new VsAheadColumn(cx, cz, low, low, new byte[0][], false, System.nanoTime() - began);
			// No higher than the ground goes: the first section from which the column is free of ground by the same nine corners,
			// and that one too (what the margin is for below is for here above). A mountain the hull passes within a section or
			// two of is a few cells of the generator's work then, not the whole column from bedrock to the sky: that was half a
			// second a column in the container, and a dozen ships' few such columns kept both threads from all the others.
			int high = top;
			if (density != null) for (int s = low + 1; s < top; s++) {
				if (clearFrom(cx, cz, s << 4)) {
					high = s;
					break;
				}
			}
			boolean part = density != null && doFillOk();
			ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, part ? new VsAheadHeights(low << 4, (high - low + 1) << 4) : heights, biomes, null);
			long fillStart=System.nanoTime();
			fill(chunk);
			long filled=System.nanoTime();
			// from the top down: the first section that holds anything ends the empty ones
			int firstEmpty = high + 1;
			while (firstEmpty - 1 >= low && chunk.getSection(chunk.getSectionIndexFromSectionY(firstEmpty - 1)).hasOnlyAir()) firstEmpty--;
			int n = Math.max(0, Math.min(firstEmpty - 1, upTo) - low + 1);
			byte[][] dense = new byte[n][];
			for (int i = 0; i < n; i++) dense[i] = kinds(chunk.getSection(chunk.getSectionIndexFromSectionY(low + i)));
			VsAheadColumn result=new VsAheadColumn(cx, cz, low, firstEmpty, dense, false, System.nanoTime() - began);
			result.fillNs=filled-fillStart;
			result.classifyNs=System.nanoTime()-filled;
			return result;
		} catch (Throwable t) {
			VsTerrainAhead.complain("working out the ground of column " + cx + " " + cz, t);
			return new VsAheadColumn(cx, cz, low, top + 1, new byte[0][], true, System.nanoTime() - began);
		}
	}

	/**
	 * The generator's bare ground into a chunk that belongs to no world, on this thread. Vanilla's own fillFromNoise does
	 * not run where it is called: it hands the work to the world generation's worker pool and the caller waits for it,
	 * behind every chunk that pool is making for the players (twelve ships low over the ground, the pool busy: the two
	 * threads here stood waiting and the ships ran into what was not worked out; 11-18, container). So, for the noise
	 * generator, what fillFromNoise does around its private doFill is done here and doFill called directly; any other
	 * generator, or a doFill that is not to be found, goes the vanilla way.
	 */
	private void fill(ProtoChunk chunk) throws Exception {
		if (!doFillOk() || !(generator instanceof NoiseBasedChunkGenerator noise)) {
			generator.fillFromNoise(Runnable::run, Blender.empty(), random, none, chunk).join();
			return;
		}
		net.minecraft.world.level.levelgen.NoiseSettings settings = noise.generatorSettings().value().noiseSettings().clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
		int minCell = net.minecraft.util.Mth.floorDiv(settings.minY(), settings.getCellHeight()), cells = net.minecraft.util.Mth.floorDiv(settings.height(), settings.getCellHeight());
		if (cells <= 0) return;
		int from = chunk.getSectionIndex(cells * settings.getCellHeight() - 1 + settings.minY()), to = chunk.getSectionIndex(settings.minY());
		for (int i = from; i >= to; i--) chunk.getSection(i).acquire();
		try {
			doFill.invoke(noise, Blender.empty(), none, random, chunk, minCell, cells);
		} finally {
			for (int i = from; i >= to; i--) chunk.getSection(i).release();
		}
	}

	/** Is the noise generator's own fill to be had (looked for once)? */
	private boolean doFillOk() {
		if (doFill == null && !noDoFill && generator instanceof NoiseBasedChunkGenerator) {
			for (String name : new String[]{"m_224284_", "doFill"}) {
				try {
					java.lang.reflect.Method m = NoiseBasedChunkGenerator.class.getDeclaredMethod(name, Blender.class, net.minecraft.world.level.StructureManager.class, RandomState.class,
							net.minecraft.world.level.chunk.ChunkAccess.class, int.class, int.class);
					m.setAccessible(true);
					doFill = m;
					break;
				} catch (ReflectiveOperationException | RuntimeException e) {
					// the other name
				}
			}
			if (doFill == null) {
				noDoFill = true;
				com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VsAhead] the noise generator's doFill was not found: ground near a fast ship is worked out the vanilla way, on the world generation's own workers (slower when they are busy)");
			}
		}
		return doFill != null;
	}

	/**
	 * Is the column free of ground from the height y up? (See the class.) Asked at nine corners, at the generator's own
	 * cell heights just under and over y, and one cell higher: ground stands on ground, so air at those three heights
	 * with air over it is air all the way up but for an overhang more than a cell thick that begins higher still, which
	 * the margin under y is for. The sea is ground here: a ship is borne by it.
	 */
	private boolean clearFrom(int cx, int cz, int y) {
		if (y <= sea) return false;
		int y0 = Math.max(minY, (y & ~7));
		for (int i = 0; i <= 2; i++) {
			for (int j = 0; j <= 2; j++) {
				int x = (cx << 4) + 8 * i, z = (cz << 4) + 8 * j;
				if (solid(x, y0, z) || solid(x, y0 + 8, z) || solid(x, y0 + 16, z)) return false;
			}
		}
		return true;
	}

	/**
	 * Ground at this point? Kept, whoever asked: a column shares its corners with the columns next to it, and a lane is
	 * two or three columns wide, so half of what one column asks was asked for its neighbours a moment ago. (x and z are
	 * multiples of 8 here, y is one of the generator's cell heights.) What is kept may be overwritten by another point's
	 * answer at any time, and is then worked out again; an entry is one number, so never half another's.
	 */
	private boolean solid(int x, int y, int z) {
		long key = ((long) (x >> 3) & 0xFFFFFFL) << 32 | ((long) (z >> 3) & 0xFFFFFFL) << 8 | (long) (y - minY >> 3 & 0xFF);
		int at = (int) (key * 0x9E3779B97F4A7C15L >>> 64 - SEEN_BITS);
		long was = seen.get(at);
		if (was >>> 2 == key && was != 0) return (was & 1) != 0;
		boolean is = density.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0;
		seen.set(at, key << 2 | 2 | (is ? 1 : 0));
		return is;
	}

	/** A section's 4096 kinds, or its one kind. No cross-section memo or change to generator output. */
	private static volatile boolean memoKinds = !Boolean.getBoolean("radar.vspeed.opt.noKindMemo");
	private static final java.util.concurrent.atomic.AtomicInteger kindChecks = new java.util.concurrent.atomic.AtomicInteger();
	private static byte[] kinds(LevelChunkSection section) {
		if (section.hasOnlyAir()) return new byte[]{VsAheadColumn.AIR};
		if (!memoKinds) return kindsOriginal(section);
		byte[] result=VsAheadKinds.classify(i -> section.getBlockState(i&15, i>>8, (i>>4)&15), VsAheadProxy::kind);
		if (kindChecks.get()<32 && kindChecks.getAndIncrement()<32) {
			byte[] reference=kindsOriginal(section);
			if (!java.util.Arrays.equals(reference,result)) {
				memoKinds=false;
				com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[VsAhead] state memo differs from original section; disabled");
				return reference;
			}
		}
		return result;
	}

	private static int kind(BlockState state) {
		if (state.isAir()) return VsAheadColumn.AIR;
		FluidState fluid=state.getFluidState();
		return fluid.isEmpty() || !state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO).isEmpty()
			? VsAheadColumn.SOLID : fluid.is(FluidTags.LAVA) ? VsAheadColumn.LAVA : VsAheadColumn.WATER;
	}

	private static byte[] kindsOriginal(LevelChunkSection section) {
		byte[] out=new byte[4096];
		byte first=-1;
		boolean same=true;
		for (int i=0;i<4096;i++) {
			byte k=(byte)kind(section.getBlockState(i&15,i>>8,(i>>4)&15));
			out[i]=k;
			if(i==0) first=k;
			else if(k!=first) same=false;
		}
		return same ? new byte[]{first} : out;
	}
}
