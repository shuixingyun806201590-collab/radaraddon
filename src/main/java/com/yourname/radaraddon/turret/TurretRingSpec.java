package com.yourname.radaraddon.turret;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Geometry, footprint and hollow collision math for multi-size horizontal turret rings
 * ({@code 2x2}, {@code 3x3}, {@code 4x4}, {@code 5x5} in {@code half}=8px or {@code full}=16px height).
 * Coordinates match {@code tools/ai/build_turret_rings.py} and Forge OBJ {@code BlockModelRotation} Y-rotations.
 */
public final class TurretRingSpec {

	public static final int[] SIZES = {2, 3, 4, 5};
	private static final int SUB = 8;
	// Canonical footprint indices collapse all four rotations to 54 cells per layer.
	private static final VoxelShape[][] SHAPES = shapes();

	private static VoxelShape[][] shapes() {
		VoxelShape[][] all = new VoxelShape[3][54];
		int i = 0;
		for (int size : SIZES) {
			for (int x = 0; x < size; x++) {
				for (int z = 0; z < size; z++, i++) {
					for (int layer = 0; layer < 3; layer++) {
						all[layer][i] = buildShape(size, x - size*.5, z - size*.5, layer);
					}
				}
			}
		}
		return all;
	}

	private static VoxelShape shape(int size, Direction facing, int ox, int oz, int layer) {
		if (size == 1) return Shapes.block();
		int start = switch (size) { case 2 -> 0; case 3 -> 4; case 4 -> 13; case 5 -> 29; default -> -1; };
		int x = ox + size/2;
		int z = oz + size/2;
		if ((size & 1) == 0) {
			if (facing == Direction.EAST || facing == Direction.SOUTH) x--;
			if (facing == Direction.SOUTH || facing == Direction.WEST) z--;
		}
		if (start < 0 || x < 0 || x >= size || z < 0 || z >= size) return Shapes.empty();
		return SHAPES[layer][start + x*size + z];
	}

	private TurretRingSpec() {}

	/** Clear inner bore radius in blocks (matches {@code build_turret_rings.py} SPECS). */
	public static double boreRadius(int size) {
		return switch (size) {
			case 2 -> 0.56;
			case 3 -> 0.90;
			case 4 -> 1.24;
			case 5 -> 1.58;
			default -> 0.0;
		};
	}

	/** Height in blocks ({@code 0.5} for half, {@code 1.0} for full). */
	public static double heightBlocks(boolean halfHeight) {
		return halfHeight ? 0.5 : 1.0;
	}

	/**
	 * Horizontal center offset {@code [cx, cz]} relative to the master block's lower corner {@code (mx, my, mz)}.
	 * Odd sizes ({@code 3x3, 5x5}) have model translation {@code (0.5, 0, 0.5)}, so all facings center at {@code (0.5, 0.5)}.
	 * Even sizes ({@code 2x2, 4x4}) have model center {@code (0, 0)} rotated around {@code (0.5, 0.5)} by {@code BlockModelRotation}.
	 */
	public static double[] centerOffset(int size, Direction facing) {
		if (size <= 1 || (size & 1) == 1) {
			return new double[] {0.5, 0.5};
		}
		return switch (facing) {
			case EAST -> new double[] {1.0, 0.0};
			case SOUTH -> new double[] {1.0, 1.0};
			case WEST -> new double[] {0.0, 1.0};
			default -> new double[] {0.0, 0.0}; // NORTH
		};
	}

	/** World/shipyard pivot center at the layer directly above the ring ({@code y = master.y + 1.5}). */
	public static Vec3 pivotCenter(BlockPos master, int size, Direction facing) {
		double[] c = centerOffset(size, facing);
		return new Vec3(master.getX() + c[0], master.getY() + 1.5, master.getZ() + c[1]);
	}

	/** Minimum block offset {@code [minX, minZ]} of the {@code N x N} footprint relative to master. */
	public static int[] minCornerOffset(int size, Direction facing) {
		if (size <= 1) {
			return new int[] {0, 0};
		}
		double[] c = centerOffset(size, facing);
		int minX = (int) Math.round(c[0] - size * 0.5);
		int minZ = (int) Math.round(c[1] - size * 0.5);
		return new int[] {minX, minZ};
	}

	/** All {@code N x N} block positions occupied by this ring (master included). */
	public static List<BlockPos> footprint(BlockPos master, int size, Direction facing) {
		if (size <= 1) {
			return List.of(master.immutable());
		}
		int[] min = minCornerOffset(size, facing);
		List<BlockPos> out = new ArrayList<>(size * size);
		for (int dx = 0; dx < size; dx++) {
			for (int dz = 0; dz < size; dz++) {
				out.add(master.offset(min[0] + dx, 0, min[1] + dz));
			}
		}
		return out;
	}

	/**
	 * Hollow collision shape for the cell at offset {@code (ox, oz)} from master ({@code cell - master}).
	 * Any sub-voxel whose center lies inside {@code boreRadius(size)} is omitted so players can pass cleanly through the hole.
	 */
	public static VoxelShape cellCollisionShape(int size, boolean halfHeight, Direction facing, int ox, int oz) {
		return shape(size, facing, ox, oz, halfHeight ? 0 : 1);
	}

	private static VoxelShape buildShape(int size, double dx, double dz, int layer) {
		double bottom = layer == 2 ? 11.02 / 16 : 0;
		double top = layer == 0 ? .5 : 1;
		double bore = boreRadius(size);
		double radius = (size * .46 - .04 - .24 / 16) * Math.cos(Math.PI / 16) - .06 / 16;
		VoxelShape acc = Shapes.empty();
		for (int ix = 0; ix < SUB; ix++) {
			double x = dx + (ix + .5) / SUB;
			for (int iz = 0; iz < SUB; iz++) {
				double z = dz + (iz + .5) / SUB;
				double d2 = x*x + z*z;
				if (d2 < bore*bore || (layer == 2 && d2 > radius*radius)) continue;
				acc = Shapes.joinUnoptimized(acc, Shapes.box(ix/(double)SUB, bottom, iz/(double)SUB,
						(ix+1.)/SUB, top, (iz+1.)/SUB), net.minecraft.world.phys.shapes.BooleanOp.OR);
			}
		}
		return acc.optimize();
	}

	/** Selection/interaction outline shape for a cell (hollow where the bore is completely empty). */
	public static VoxelShape cellOutlineShape(int size, boolean halfHeight, Direction facing, int ox, int oz) {
		return cellCollisionShape(size, halfHeight, facing, ox, oz);
	}

	/** Hollow collision shape for an inner rotating turret ring ({@code y = 11/16 .. 1.0}). */
	public static VoxelShape cellRotorCollisionShape(int size, Direction facing, int ox, int oz) {
		return shape(size, facing, ox, oz, 2);
	}

	public static VoxelShape cellRotorOutlineShape(int size, Direction facing, int ox, int oz) {
		return cellRotorCollisionShape(size, facing, ox, oz);
	}
}
