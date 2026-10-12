package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticPylonBlock;
import com.yourname.radaraddon.ordnance.OrdinanceLayout;
import com.yourname.radaraddon.ordnance.OrdinanceRailBlock;
import com.yourname.radaraddon.ordnance.OrdinanceScan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * CBC 组装：导轨只吞导轨+这一根弹；挂架把邻接挂架/尾架+这一根弹并进同一座。禁止整船 BFS，不靠强力胶。
 */
public final class OrdinanceRailAssembly {

	private static final int MAX_PYLONS = OrdinanceScan.MAX_LEN + 4;

	private OrdinanceRailAssembly() {}

	public static boolean isRail(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof OrdinanceRailBlock;
	}

	public static boolean isPylon(@Nullable BlockState state) {
		return OrdinanceBallisticPylonBlock.isPylon(state);
	}

	public static boolean canAssemble(BlockState state) {
		return isRail(state) || isPylon(state);
	}

	@Nullable
	public static OrdinanceLayout layoutAt(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		return OrdinanceScan.scanFromSupport(level, pos, level.getBlockState(pos));
	}

	public static boolean fillBlocks(Contraption contraption, Level level, BlockPos origin,
			BiFunction<Level, BlockPos, CompoundTag> nbtGetter) {
		BlockState start = level.getBlockState(origin);
		if (isRail(start)) {
			return fillRail(contraption, level, origin, nbtGetter);
		}
		if (isPylon(start)) {
			return fillPylon(contraption, level, origin, nbtGetter);
		}
		return false;
	}

	private static boolean fillRail(Contraption contraption, Level level, BlockPos railPos,
			BiFunction<Level, BlockPos, CompoundTag> nbtGetter) {
		OrdinanceLayout layout = layoutAt(level, railPos);
		if (layout == null) {
			return false;
		}
		List<BlockPos> worldPositions = new ArrayList<>();
		worldPositions.add(railPos);
		worldPositions.addAll(layout.fromTail);
		return writeBlocks(contraption, level, railPos, worldPositions, nbtGetter);
	}

	private static boolean fillPylon(Contraption contraption, Level level, BlockPos origin,
			BiFunction<Level, BlockPos, CompoundTag> nbtGetter) {
		List<BlockPos> pylons = collectPylons(level, origin);
		if (pylons.isEmpty()) {
			return false;
		}
		OrdinanceLayout layout = bestMissile(level, pylons);
		List<BlockPos> worldPositions = new ArrayList<>(pylons);
		if (layout != null && layout.fromTail != null) {
			for (BlockPos p : layout.fromTail) {
				if (!worldPositions.contains(p)) {
					worldPositions.add(p);
				}
			}
		}
		return writeBlocks(contraption, level, origin, worldPositions, nbtGetter);
	}

	private static List<BlockPos> collectPylons(Level level, BlockPos origin) {
		List<BlockPos> out = new ArrayList<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		q.add(origin);
		seen.add(origin);
		while (!q.isEmpty() && out.size() < MAX_PYLONS) {
			BlockPos cur = q.poll();
			if (!isPylon(level.getBlockState(cur))) {
				continue;
			}
			out.add(cur);
			for (Direction d : Direction.values()) {
				BlockPos n = cur.relative(d);
				if (!seen.add(n)) {
					continue;
				}
				if (isPylon(level.getBlockState(n))) {
					q.add(n);
				}
			}
		}
		return out;
	}

	@Nullable
	private static OrdinanceLayout bestMissile(Level level, List<BlockPos> pylons) {
		OrdinanceLayout best = null;
		for (BlockPos pylon : pylons) {
			OrdinanceLayout next = OrdinanceScan.scanFromSupport(level, pylon, level.getBlockState(pylon));
			if (next == null) {
				continue;
			}
			if (best == null || next.length() > best.length()) {
				best = next;
			}
		}
		return best;
	}

	private static boolean writeBlocks(Contraption contraption, Level level, BlockPos origin,
			List<BlockPos> worldPositions, BiFunction<Level, BlockPos, CompoundTag> nbtGetter) {
		contraption.getBlocks().clear();
		contraption.presentBlockEntities.clear();
		for (BlockPos worldPos : worldPositions) {
			BlockState state = level.getBlockState(worldPos);
			CompoundTag nbt = nbtGetter.apply(level, worldPos);
			BlockPos localPos = worldPos.subtract(origin);
			StructureBlockInfo info = new StructureBlockInfo(localPos, state, nbt);
			contraption.getBlocks().put(localPos, info);
			if (nbt != null) {
				BlockEntity be = BlockEntity.loadStatic(localPos, state, nbt);
				if (be != null) {
					be.setLevel(level);
					contraption.presentBlockEntities.put(localPos, be);
				}
			}
		}
		return !contraption.getBlocks().isEmpty();
	}

	public static AABB boundsOf(Contraption contraption) {
		AABB bb = new AABB(BlockPos.ZERO);
		for (BlockPos p : contraption.getBlocks().keySet()) {
			bb = bb.minmax(new AABB(p));
		}
		return bb;
	}

	public static Direction facing(Level level, BlockPos pos) {
		BlockState st = level.getBlockState(pos);
		OrdinanceLayout layout = isPylon(st)
				? bestMissile(level, collectPylons(level, pos))
				: layoutAt(level, pos);
		if (layout != null) {
			return layout.axis;
		}
		if (st.hasProperty(HorizontalDirectionalBlock.FACING)) {
			return st.getValue(HorizontalDirectionalBlock.FACING);
		}
		return Direction.UP;
	}
}
