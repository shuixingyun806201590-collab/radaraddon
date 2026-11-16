package com.yourname.radaraddon.airc.game;

import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * AIRC-3: is a block of a hull watertight (a solid cell of the air-chamber bitmap)? A full cube is. So is a block that closes
 * its cell across one direction: a door, trapdoor or gate that is shut (open, it is not: shutting a door seals the compartment
 * behind it); a pane or bars reaching from side to side; and any shape at least half a block thick that reaches from side to
 * side in the two other directions (a slab, stairs, a wall). Thin things lying against a face do not count (a ladder in a
 * hatchway, a carpet, a fence). The answer depends on the block state alone and is remembered per state; one instance belongs
 * to one thread.
 */
public final class AircWatertight {
	private static final double SPAN = 0.999, THICK = 0.5;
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
			boolean shuts = state.hasProperty(BlockStateProperties.OPEN);
			if (shuts && state.getValue(BlockStateProperties.OPEN)) return false;
			VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			if (shape.isEmpty()) return false;
			if (Block.isShapeFullBlock(shape)) return true;
			AABB b = shape.bounds();
			boolean x = b.minX <= 1 - SPAN && b.maxX >= SPAN, y = b.minY <= 1 - SPAN && b.maxY >= SPAN, z = b.minZ <= 1 - SPAN && b.maxZ >= SPAN;
			boolean thin = shuts || state.getBlock() instanceof IronBarsBlock;
			if (x && y && (thin || b.maxZ - b.minZ >= THICK)) return true;
			if (y && z && (thin || b.maxX - b.minX >= THICK)) return true;
			return x && z && (thin || b.maxY - b.minY >= THICK);
		} catch (RuntimeException e) {
			// a block that cannot tell its shape without its world: taken as it blocks motion
			return state.blocksMotion();
		}
	}
}
