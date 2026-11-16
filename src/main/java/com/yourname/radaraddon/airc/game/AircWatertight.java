package com.yourname.radaraddon.airc.game;

import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * AIRC-3: is a block of a hull watertight (a solid cell of the air-chamber bitmap)? A full cube is. So is anything that closes
 * its cell across one direction: a shape that reaches from side to side in two of the three directions (a closed door, a
 * trapdoor, a pane or bars joined to both neighbours, a slab, a wall of stairs). A door, trapdoor or gate standing open is not:
 * shutting a door seals the compartment behind it. The answer depends on the block state alone and is remembered per state;
 * one instance belongs to one thread.
 */
public final class AircWatertight {
	private static final double SPAN = 0.999;
	private final Reference2ByteOpenHashMap<BlockState> known = new Reference2ByteOpenHashMap<>();

	public boolean solid(BlockState state) {
		byte k = known.getByte(state);
		if (k != 0) return k == 1;
		boolean s = decide(state);
		known.put(state, (byte) (s ? 1 : 2));
		return s;
	}

	private static boolean decide(BlockState state) {
		if (state.isAir()) return false;
		try {
			if (state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN)) return false;
			VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			if (shape.isEmpty()) return false;
			AABB b = shape.bounds();
			boolean x = b.minX <= 1 - SPAN && b.maxX >= SPAN, y = b.minY <= 1 - SPAN && b.maxY >= SPAN, z = b.minZ <= 1 - SPAN && b.maxZ >= SPAN;
			return (x && y) || (y && z) || (x && z);
		} catch (RuntimeException e) {
			// a block that cannot tell its shape without its world: taken as it blocks motion
			return state.blocksMotion();
		}
	}
}
