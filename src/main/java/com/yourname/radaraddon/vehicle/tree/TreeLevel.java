package com.yourname.radaraddon.vehicle.tree;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * TC-1 {@link TreeWorld} 的游戏实现：一个真实世界（调用方先 {@code VsPhysics.isLiveLevel}），只读已加载区块（{@code getChunkNow}，
 * 不为查询去加载）。顶层类，用完即弃（不跨 tick 存）。{@code guard}：调用方给的"这一格不许动"（项目破坏保护 / 在船上），可为 null。
 */
public final class TreeLevel implements TreeWorld {
	private final Level level;
	private final Predicate<BlockPos> guard;
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

	public TreeLevel(Level level, Predicate<BlockPos> guard) {
		this.level = level;
		this.guard = guard;
	}

	/** 上一次查的区块（一棵树几乎都在一两个区块里：免得每格都走一遍区块表）。 */
	private LevelChunk chunk;
	private int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;

	private LevelChunk chunk(int x, int z) {
		int cx = x >> 4, cz = z >> 4;
		if (cx != chunkX || cz != chunkZ) {
			chunk = level.getChunkSource().getChunkNow(cx, cz);
			chunkX = cx;
			chunkZ = cz;
		}
		return chunk;
	}

	@Override
	public boolean loaded(int x, int y, int z) {
		return chunk(x, z) != null;
	}

	private BlockState state(int x, int y, int z) {
		LevelChunk c = chunk(x, z);
		if (c == null || level.isOutsideBuildHeight(y)) return null;
		cursor.set(x, y, z);
		return c.getBlockState(cursor);
	}

	@Override
	public int part(int x, int y, int z) {
		BlockState st = state(x, y, z);
		return st == null ? TreePart.NONE : classify(st, level, cursor);
	}

	/** 方块归类（{@link TreePart}）。 */
	public static int classify(BlockState st, Level level, BlockPos pos) {
		if (st.isAir()) return TreePart.NONE;
		if (st.is(BlockTags.LOGS)) return TreePart.LOG;
		if (st.is(BlockTags.LEAVES)) {
			return st.hasProperty(LeavesBlock.PERSISTENT) && st.getValue(LeavesBlock.PERSISTENT) ? TreePart.LEAF_KEPT : TreePart.LEAF;
		}
		if (st.is(Blocks.VINE) || st.is(Blocks.COCOA) || st.is(Blocks.BEE_NEST) || st.is(Blocks.MANGROVE_PROPAGULE)) return TreePart.ATTACHED;
		if (!st.getFluidState().isEmpty() && st.getCollisionShape(level, pos).isEmpty()) return TreePart.NONE;
		return st.getCollisionShape(level, pos).isEmpty() ? TreePart.NONE : TreePart.OTHER;
	}

	@Override
	public int leafDistance(int x, int y, int z) {
		BlockState st = state(x, y, z);
		return st != null && st.hasProperty(LeavesBlock.DISTANCE) ? st.getValue(LeavesBlock.DISTANCE) : 7;
	}

	@Override
	public boolean blocked(int x, int y, int z) {
		BlockState st = state(x, y, z);
		if (st == null) return true;
		if (st.hasBlockEntity() && !st.is(Blocks.BEE_NEST)) return true;
		return guard != null && guard.test(cursor.immutable());
	}

	@Override
	public boolean ground(int x, int y, int z) {
		BlockState st = state(x, y, z);
		if (st == null || st.isAir() || st.is(BlockTags.LEAVES)) return false;
		return !st.getCollisionShape(level, cursor).isEmpty();
	}
}
