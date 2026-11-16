package com.yourname.radaraddon.airc.game;

import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * AIRC-3: is a block of a hull watertight (a solid cell of the air-chamber bitmap)? A full cube is (a barrel stays one while
 * someone looks into it). Otherwise the block must close its cell across one direction: seen along that direction its shape
 * covers the whole cell, and it is at least three sixteenths thick there (a slab, stairs, a chest, a panel: Create's copycat
 * panels and other mods' plating were taken for holes while the bound was half a block, seen in the user's game), or it is a
 * pane of glass (thinner still). A door or trapdoor holds water when shut (open, it does not: shutting a door seals the
 * compartment behind it). Railings do not hold water: fences, their gates, walls and iron bars; nor do a ladder in a hatchway
 * or the thinnest things lying against a face (a carpet, a layer of snow, a repeater). The answer depends on the block state alone and is remembered per state; one
 * instance belongs to one thread.
 */
public final class AircWatertight {
	/** A block closes its cell when it covers the cell's whole section and is at least this thick there: three sixteenths, a panel. */
	private static final double THICK = 0.18;
	private static final int LINES = 4;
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
			VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			if (shape.isEmpty()) return false;
			if (Block.isShapeFullBlock(shape)) return true;
			Block block = state.getBlock();
			if (block instanceof FenceBlock || block instanceof FenceGateBlock || block instanceof WallBlock || state.is(Blocks.IRON_BARS) || block instanceof net.minecraft.world.level.block.LadderBlock) return false;
			boolean shuts = block instanceof DoorBlock || block instanceof TrapDoorBlock;
			if (state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN)) return false;
			boolean thin = shuts || block instanceof IronBarsBlock || plating(block);
			List<AABB> boxes = shape.toAabbs();
			for (int axis = 0; axis < 3; axis++) if (closes(boxes, axis, thin ? 0 : THICK)) return true;
			// Plating of other shapes: the variable cubes, slopes and prisms of the copycat family that hulls and bulwarks are
			// built of fill only a part of their cell and cover its section in no direction, so each was an opening (the user,
			// in game, twice: "still not fitted to the copycat blocks"). Such a block holds water when it reaches from side to
			// side of its cell in two directions at least: a slope, a wedge, a slab-like piece do; a step, a beam, a post or a
			// small cube in a corner do not.
			if (plating(block)) {
				double[] lo = { 1, 1, 1 }, hi = { 0, 0, 0 };
				for (AABB b : boxes) {
					lo[0] = Math.min(lo[0], b.minX);
					lo[1] = Math.min(lo[1], b.minY);
					lo[2] = Math.min(lo[2], b.minZ);
					hi[0] = Math.max(hi[0], b.maxX);
					hi[1] = Math.max(hi[1], b.maxY);
					hi[2] = Math.max(hi[2], b.maxZ);
				}
				int across = 0;
				for (int axis = 0; axis < 3; axis++) if (lo[axis] <= 0.01 && hi[axis] >= 0.99) across++;
				return across >= 2;
			}
			return false;
		} catch (RuntimeException e) {
			// a block that cannot tell its shape without its world: taken as it blocks motion
			return state.blocksMotion();
		}
	}

	/**
	 * Is the block one of the copycat family (Create's own, Copycats+, Copyfoxies)? Those are what hulls are plated with:
	 * boards and flat panes a sixteenth thick, slopes that taper to nothing. They hold water whenever they cover their cell's
	 * whole section, however thin (probed in a server with Create 0.5.1.j and Copycats 2.2.1: by the general bound a board
	 * held water in none of its 128 states). Not the family's ladders, buttons, plates, fences, walls, shafts and pipes.
	 */
	private static boolean plating(Block block) {
		net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(block);
		if (id == null) return false;
		String ns = id.getNamespace(), path = id.getPath();
		if (!(ns.equals("copycats") || ns.equals("copyfoxies") || path.contains("copycat") || path.contains("copyfox"))) return false;
		for (String not : new String[]{"ladder", "button", "pressure_plate", "fence", "wall", "shaft", "pipe", "ghost", "bars"}) if (path.contains(not)) return false;
		return true;
	}

	/** Does the shape cover the cell seen along the axis: every one of 16 lines through the cell meets it, over at least `thick`? */
	private static boolean closes(List<AABB> boxes, int axis, double thick) {
		for (int i = 0; i < LINES; i++) for (int j = 0; j < LINES; j++) {
			double u = (i + 0.5) / LINES, v = (j + 0.5) / LINES, met = 0;
			boolean any = false;
			for (AABB b : boxes) {
				boolean on = axis == 0 ? u >= b.minY && u <= b.maxY && v >= b.minZ && v <= b.maxZ : axis == 1 ? u >= b.minX && u <= b.maxX && v >= b.minZ && v <= b.maxZ : u >= b.minX && u <= b.maxX && v >= b.minY && v <= b.maxY;
				if (!on) continue;
				any = true;
				met += axis == 0 ? b.maxX - b.minX : axis == 1 ? b.maxY - b.minY : b.maxZ - b.minZ;
			}
			if (!any || met < thick - 1.0e-6) return false;
		}
		return true;
	}
}
