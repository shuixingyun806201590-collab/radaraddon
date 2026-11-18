package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreGround;
import com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * LIMB-7b: the new core's ground ({@link CoreGround}) in a server level, for one planner tick: a column's top is the top
 * of its highest solid block from a little above the walker's centre of mass down ({@link WheelLevelProbe}, as the old
 * feet's ground: an overhang higher up is not its ground); a cell is solid when its block has a collision shape. Only
 * loaded chunks are read (an unloaded column: NaN, an unloaded cell: not solid - LoadedBlocks, no chunk loading). Answers
 * are kept for the tick (the planner asks the same columns many times). Server main thread only. Top-level class.
 */
public final class LimbCoreGround implements CoreGround {
	/** A column's top is looked for from this far above the centre of mass (blocks) ... */
	public static final double ABOVE = 1.5;
	/** ... down to this far below it. */
	public static final double BELOW = 40.0;

	private final ServerLevel level;
	private final WheelLevelProbe probe;
	private final double yTop, yBottom;
	private final Map<Long, Double> tops = new HashMap<>();
	private final Map<Long, Boolean> solids = new HashMap<>();
	private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

	public LimbCoreGround(ServerLevel level, double comY) {
		this.level = level;
		this.probe = new WheelLevelProbe(level);
		this.yTop = comY + ABOVE;
		this.yBottom = comY - BELOW;
	}

	@Override
	public double top(int x, int z) {
		long key = ((long) x << 32) ^ (z & 0xffffffffL);
		Double t = tops.get(key);
		if (t == null) {
			t = probe.top(x + 0.5, z + 0.5, yTop, yBottom);
			tops.put(key, t);
		}
		return t;
	}

	@Override
	public boolean solid(int x, int y, int z) {
		long key = BlockPos.asLong(x, y, z);
		Boolean b = solids.get(key);
		if (b == null) {
			LevelChunk chunk = LoadedBlocks.chunk(level, x >> 4, z >> 4);
			if (chunk == null) {
				b = Boolean.FALSE;
			} else {
				at.set(x, y, z);
				BlockState st = chunk.getBlockState(at);
				b = !st.isAir() && !st.getCollisionShape(level, at).isEmpty();
			}
			solids.put(key, b);
		}
		return b;
	}
}
