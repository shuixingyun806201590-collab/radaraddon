package com.yourname.radaraddon.wreck;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.registries.ForgeRegistries;

/** 清掉状态已经对不上的栏杆、墙和栈桥，并把沙地上的水草补回去。顶层类。 */
public final class AiWreckClear {

	public static final int RADIUS = 80;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS;

	private AiWreckClear() {}

	public static int sweep(ServerLevel level, BlockPos focus, LongOpenHashSet cols) {
		int removed = 0;
		int r = RADIUS;
		int x0 = focus.getX() - r;
		int x1 = focus.getX() + r;
		int z0 = focus.getZ() - r;
		int z1 = focus.getZ() + r;
		int y0 = focus.getY() - 40;
		int y1 = focus.getY() + 24;
		long r2 = (long) r * r;
		for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
			for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				int lx0 = Math.max(x0, cx << 4);
				int lx1 = Math.min(x1, (cx << 4) + 15);
				int lz0 = Math.max(z0, cz << 4);
				int lz1 = Math.min(z1, (cz << 4) + 15);
				for (int x = lx0; x <= lx1; x++) {
					for (int z = lz0; z <= lz1; z++) {
						long dx = (long) x - focus.getX();
						long dz = (long) z - focus.getZ();
						if (dx * dx + dz * dz > r2) continue;
						int sand = topSoft(chunk, x, z, y0, y1);
						if (sand == Integer.MIN_VALUE) continue;
						int top = Math.min(y1, sand + 16);
						for (int y = sand; y <= top; y++) {
							BlockPos pos = new BlockPos(x, y, z);
							BlockState state = chunk.getBlockState(pos);
							if (!debris(state)) continue;
							BlockState below = y == sand ? state : chunk.getBlockState(pos.below());
							boolean onSoft = y == sand || AiWreckLayout.isSoftSolid(below);
							boolean floating = below.isAir() || !below.getFluidState().isEmpty()
									|| AiWreckLayout.isPlant(below) || debris(below);
							boolean wet = submerged(chunk, pos);
							if (!onSoft && !floating && !wet) continue;
							BlockState next = wet ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
							level.setBlock(pos, next, Block.UPDATE_CLIENTS);
							cols.add(columnKey(x, z));
							removed++;
						}
					}
				}
			}
		}
		return removed;
	}

	public static int regrow(ServerLevel level, LongOpenHashSet cols, int focusY) {
		if (level == null || cols == null || cols.isEmpty()) return 0;
		int plants = 0;
		LongIterator it = cols.iterator();
		while (it.hasNext()) {
			long col = it.nextLong();
			if (regrowColumn(level, colX(col), colZ(col), focusY)) plants++;
		}
		return plants;
	}

	/** 实心水草毯抽稀。八面都被水草围住的才动，边上原来就疏的留下。 */
	public static int thin(ServerLevel level, BlockPos focus) {
		if (level == null || focus == null) return 0;
		int r = 64;
		int x0 = focus.getX() - r;
		int x1 = focus.getX() + r;
		int z0 = focus.getZ() - r;
		int z1 = focus.getZ() + r;
		int y0 = focus.getY() - 40;
		int y1 = focus.getY() + 24;
		long r2 = (long) r * r;
		LongOpenHashSet drop = new LongOpenHashSet();
		for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
			for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				int lx0 = Math.max(x0, cx << 4);
				int lx1 = Math.min(x1, (cx << 4) + 15);
				int lz0 = Math.max(z0, cz << 4);
				int lz1 = Math.min(z1, (cz << 4) + 15);
				for (int x = lx0; x <= lx1; x++) {
					for (int z = lz0; z <= lz1; z++) {
						long dx = (long) x - focus.getX();
						long dz = (long) z - focus.getZ();
						if (dx * dx + dz * dz > r2) continue;
						if ((mix(x, z) & 3) == 0) continue;
						if (!packedGrass(level, chunk, x, z, y0, y1)) continue;
						drop.add(columnKey(x, z));
					}
				}
			}
		}
		int removed = 0;
		LongIterator it = drop.iterator();
		while (it.hasNext()) {
			long col = it.nextLong();
			if (removeGrass(level, colX(col), colZ(col), y0, y1)) removed++;
		}
		return removed;
	}

	public static long columnKey(int x, int z) {
		return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
	}

	private static boolean regrowColumn(ServerLevel level, int x, int z, int focusY) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return false;
		int sand = topSoft(chunk, x, z, focusY - 40, focusY + 24);
		if (sand == Integer.MIN_VALUE) return false;
		int higher = 0;
		BlockState upSkin = null;
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			int nx = x + dir.getStepX();
			int nz = z + dir.getStepZ();
			LevelChunk beside = level.getChunkSource().getChunkNow(nx >> 4, nz >> 4);
			if (beside == null) continue;
			int ny = topSoft(beside, nx, nz, focusY - 40, focusY + 24);
			if (ny != sand + 1) continue;
			BlockState skin = beside.getBlockState(new BlockPos(nx, ny, nz));
			if (!AiWreckLayout.isSoftSolid(skin)) continue;
			higher++;
			upSkin = skin;
		}
		if (higher >= 2 && upSkin != null) {
			BlockPos gap = new BlockPos(x, sand + 1, z);
			BlockState gapState = level.getBlockState(gap);
			if (gapState.isAir() || !gapState.getFluidState().isEmpty()) {
				level.setBlock(gap, upSkin, FLAGS);
				sand++;
			}
		}
		BlockPos plantPos = new BlockPos(x, sand + 1, z);
		BlockState at = level.getBlockState(plantPos);
		if (AiWreckLayout.isPlant(at)) return false;
		if (!at.isAir() && at.getFluidState().isEmpty()) return false;
		int hash = mix(x, z);
		if ((hash & 3) != 0) return false;
		BlockPos above = plantPos.above();
		BlockState over = level.getBlockState(above);
		boolean room = over.isAir() || !over.getFluidState().isEmpty();
		if (room && (hash & 7) == 0) {
			level.setBlock(plantPos, tall(DoubleBlockHalf.LOWER), FLAGS);
			level.setBlock(above, tall(DoubleBlockHalf.UPPER), FLAGS);
		} else {
			level.setBlock(plantPos, sea(), FLAGS);
		}
		return true;
	}

	private static boolean packedGrass(ServerLevel level, LevelChunk chunk, int x, int z, int y0, int y1) {
		int sand = topSoft(chunk, x, z, y0, y1);
		if (sand == Integer.MIN_VALUE) return false;
		if (!isSeaGrass(chunk.getBlockState(new BlockPos(x, sand + 1, z)))) return false;
		int around = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx == 0 && dz == 0) continue;
				int nx = x + dx;
				int nz = z + dz;
				LevelChunk beside = level.getChunkSource().getChunkNow(nx >> 4, nz >> 4);
				if (beside == null) return false;
				int ny = topSoft(beside, nx, nz, y0, y1);
				if (ny == Integer.MIN_VALUE) return false;
				if (!isSeaGrass(beside.getBlockState(new BlockPos(nx, ny + 1, nz)))) return false;
				around++;
			}
		}
		return around == 8;
	}

	private static boolean removeGrass(ServerLevel level, int x, int z, int y0, int y1) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return false;
		int sand = topSoft(chunk, x, z, y0, y1);
		if (sand == Integer.MIN_VALUE) return false;
		BlockPos pos = new BlockPos(x, sand + 1, z);
		BlockState at = level.getBlockState(pos);
		if (!isSeaGrass(at)) return false;
		BlockPos above = pos.above();
		BlockState over = level.getBlockState(above);
		boolean submerged = over.getBlock() == Blocks.WATER;
		BlockState repl = submerged ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
		level.setBlock(pos, repl, Block.UPDATE_CLIENTS);
		if (over.getBlock() == Blocks.TALL_SEAGRASS) {
			level.setBlock(above, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		return true;
	}

	private static boolean isSeaGrass(BlockState state) {
		if (state == null) return false;
		Block block = state.getBlock();
		return block == Blocks.SEAGRASS || block == Blocks.TALL_SEAGRASS;
	}

	private static int mix(int x, int z) {
		return (x * 73428767) ^ (z * 912931);
	}

	private static BlockState sea() {
		BlockState state = Blocks.SEAGRASS.defaultBlockState();
		if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
			state = state.setValue(BlockStateProperties.WATERLOGGED, Boolean.TRUE);
		}
		return state;
	}

	private static BlockState tall(DoubleBlockHalf half) {
		BlockState state = Blocks.TALL_SEAGRASS.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, half);
		if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
			state = state.setValue(BlockStateProperties.WATERLOGGED, Boolean.TRUE);
		}
		return state;
	}

	private static int topSoft(LevelChunk chunk, int x, int z, int y0, int y1) {
		int min = Math.max(y0, chunk.getMinBuildHeight());
		int max = Math.min(y1, chunk.getMaxBuildHeight() - 1);
		for (int y = max; y >= min; y--) {
			BlockState state = chunk.getBlockState(new BlockPos(x, y, z));
			if (AiWreckLayout.isSoftSolid(state)) return y;
		}
		return Integer.MIN_VALUE;
	}

	private static boolean debris(BlockState state) {
		if (state == null || state.isAir()) return false;
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
		if (id == null) return false;
		String ns = id.getNamespace();
		String path = id.getPath();
		if ("create".equals(ns)) {
			return path.contains("bars") || path.contains("girder") || path.contains("catwalk");
		}
		if ("engineersdecor".equals(ns)) {
			return path.contains("catwalk");
		}
		if ("minecraft".equals(ns)) {
			return path.endsWith("_wall") || path.endsWith("_bars");
		}
		if ("radaraddon".equals(ns) || "mianbaos_modernwarfare".equals(ns)) {
			return "weaponbox".equals(path) || "caisson".equals(path) || "gearbox".equals(path) || "gearbox_2".equals(path);
		}
		if ("taov_core".equals(ns)) {
			return "counterweight".equals(path) || "flammable_critical_area".equals(path);
		}
		return path.contains("locometal");
	}

	/** 同一区块里，这一格或紧挨着的格子是水。加载回调不能去碰旁边的区块。 */
	static boolean submerged(LevelChunk chunk, BlockPos pos) {
		if (chunk == null || pos == null) return false;
		BlockState self = chunk.getBlockState(pos);
		if (self.getFluidState().is(FluidTags.WATER)) return true;
		int cx = pos.getX() >> 4;
		int cz = pos.getZ() >> 4;
		for (Direction dir : Direction.values()) {
			BlockPos n = pos.relative(dir);
			if ((n.getX() >> 4) != cx || (n.getZ() >> 4) != cz) continue;
			if (chunk.getLevel() != null && chunk.getLevel().isOutsideBuildHeight(n)) continue;
			if (chunk.getBlockState(n).getFluidState().is(FluidTags.WATER)) return true;
		}
		return false;
	}

	/** 指令清残骸：这圈海里、底下是沙或石头、高度不超过 64 格的空气补成水。 */
	public static int floodBubbles(ServerLevel level, BlockPos focus) {
		if (level == null || focus == null) return 0;
		int filled = 0;
		int r = RADIUS;
		int x0 = focus.getX() - r;
		int x1 = focus.getX() + r;
		int z0 = focus.getZ() - r;
		int z1 = focus.getZ() + r;
		long r2 = (long) r * r;
		for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
			for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				int lx0 = Math.max(x0, cx << 4);
				int lx1 = Math.min(x1, (cx << 4) + 15);
				int lz0 = Math.max(z0, cz << 4);
				int lz1 = Math.min(z1, (cz << 4) + 15);
				for (int x = lx0; x <= lx1; x++) {
					for (int z = lz0; z <= lz1; z++) {
						long dx = (long) x - focus.getX();
						long dz = (long) z - focus.getZ();
						if (dx * dx + dz * dz > r2) continue;
						filled += fillBubble(level, chunk, x, z, true);
					}
				}
			}
		}
		return filled;
	}

	public static int floodColumns(ServerLevel level, LongOpenHashSet cols) {
		if (level == null || cols == null || cols.isEmpty()) return 0;
		int n = 0;
		LongIterator it = cols.iterator();
		while (it.hasNext()) {
			long col = it.nextLong();
			n += floodAt(level, colX(col), colZ(col));
		}
		return n;
	}

	public static int floodAt(ServerLevel level, int x, int z) {
		if (level == null) return 0;
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) return 0;
		return fillBubble(level, chunk, x, z, true);
	}

	/** 加载回调里只涂已经拿到的区块，不 setBlock。 */
	public static int floodLoaded(LevelChunk chunk, LongOpenHashSet cols) {
		if (chunk == null || cols == null || cols.isEmpty()) return 0;
		int n = 0;
		int cx = chunk.getPos().x;
		int cz = chunk.getPos().z;
		LongIterator it = cols.iterator();
		while (it.hasNext()) {
			long col = it.nextLong();
			int x = colX(col);
			int z = colZ(col);
			if ((x >> 4) != cx || (z >> 4) != cz) continue;
			n += fillBubble(null, chunk, x, z, false);
		}
		return n;
	}

	private static int fillBubble(ServerLevel level, LevelChunk chunk, int x, int z, boolean send) {
		if (chunk == null) return 0;
		if ((x >> 4) != chunk.getPos().x || (z >> 4) != chunk.getPos().z) {
			if (!send || level == null) return 0;
			chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
			if (chunk == null) return 0;
		}
		int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
		int max = Math.min(chunk.getMaxBuildHeight() - 1, surface + 2);
		int min = Math.max(chunk.getMinBuildHeight(), surface - 96);
		if (max <= min) {
			max = chunk.getMaxBuildHeight() - 1;
			min = Math.max(chunk.getMinBuildHeight(), max - 128);
		}
		boolean wet = false;
		boolean floored = false;
		int[] airY = new int[64];
		int airN = 0;
		for (int y = max; y >= min; y--) {
			BlockState state = chunk.getBlockState(new BlockPos(x, y, z));
			if (state.getFluidState().is(FluidTags.WATER)) {
				wet = true;
				continue;
			}
			if (!wet) continue;
			if (state.isAir()) {
				if (airN >= airY.length) return 0;
				airY[airN++] = y;
				continue;
			}
			if (AiWreckLayout.isPlant(state)) continue;
			if (AiWreckLayout.isSoftSolid(state) || AiWreckLayout.isBuriedStone(state)
					|| state.getBlock() == Blocks.BEDROCK) {
				floored = true;
				break;
			}
			return 0;
		}
		if (!floored || airN == 0) return 0;
		BlockState water = Blocks.WATER.defaultBlockState();
		for (int i = 0; i < airN; i++) {
			BlockPos pos = new BlockPos(x, airY[i], z);
			if (send) {
				if (level == null) return i;
				level.setBlock(pos, water, Block.UPDATE_CLIENTS);
			} else if (!AiWreckOps.paintLoaded(chunk, pos, water)) {
				return i;
			}
		}
		return airN;
	}

	private static int colX(long col) {
		return (int) (col >> 32);
	}

	private static int colZ(long col) {
		return (int) col;
	}
}
