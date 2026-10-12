package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * 一格拆成 16 份。整格仍记成一块；楼梯、斜面、伪装狐记各自的小盒子。
 */
public final class DsFigurineShape {

	public static final int UNIT = 16;
	public static final int MAX_BOX = 32;
	public static final int FULL = pack(0, 0, 0, UNIT, UNIT, UNIT);

	private DsFigurineShape() {
	}

	public static int pack(int ox, int oy, int oz, int sx, int sy, int sz) {
		ox = clamp(ox, 0, UNIT - 1);
		oy = clamp(oy, 0, UNIT - 1);
		oz = clamp(oz, 0, UNIT - 1);
		sx = clamp(sx, 1, UNIT);
		sy = clamp(sy, 1, UNIT);
		sz = clamp(sz, 1, UNIT);
		if (ox + sx > UNIT) {
			sx = UNIT - ox;
		}
		if (oy + sy > UNIT) {
			sy = UNIT - oy;
		}
		if (oz + sz > UNIT) {
			sz = UNIT - oz;
		}
		return (ox & 31) | ((oy & 31) << 5) | ((oz & 31) << 10)
				| ((sx & 31) << 15) | ((sy & 31) << 20) | ((sz & 31) << 25);
	}

	public static int ox(int packed) {
		return sign5(packed & 31);
	}

	public static int oy(int packed) {
		return sign5((packed >> 5) & 31);
	}

	public static int oz(int packed) {
		return sign5((packed >> 10) & 31);
	}

	public static int sx(int packed) {
		int v = (packed >> 15) & 31;
		return v < 1 ? UNIT : v;
	}

	public static int sy(int packed) {
		int v = (packed >> 20) & 31;
		return v < 1 ? UNIT : v;
	}

	public static int sz(int packed) {
		int v = (packed >> 25) & 31;
		return v < 1 ? UNIT : v;
	}

	/** 宽双联炮管。碰撞是整格，模型是两根伸出格子的方管。 */
	public static boolean wideDualBarrel(BlockState state) {
		if (state == null) {
			return false;
		}
		try {
			ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
			if (id == null || !"cbcmoreshells".equals(id.getNamespace())) {
				return false;
			}
			String path = id.getPath();
			return path.contains("wide_") && path.endsWith("dual_cannon_barrel");
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** 写入 {@code out}，返回盒子数。失败或整格时只有 {@link #FULL}。 */
	public static int boxes(BlockState state, BlockPos pos, int[] out) {
		if (out == null || out.length < 1) {
			return 0;
		}
		if (state == null || state.isAir()) {
			out[0] = FULL;
			return 1;
		}
		if (wideDualBarrel(state)) {
			return wideDualBoxes(state, out);
		}
		VoxelShape shape;
		try {
			shape = state.getShape(DsFigurineAirReader.IT, pos, CollisionContext.empty());
		} catch (Throwable ignored) {
			out[0] = FULL;
			return 1;
		}
		if (shape == null || shape.isEmpty() || Block.isShapeFullBlock(shape)) {
			out[0] = FULL;
			return 1;
		}
		List<AABB> parts;
		try {
			parts = shape.toAabbs();
		} catch (Throwable ignored) {
			out[0] = FULL;
			return 1;
		}
		if (parts == null || parts.isEmpty()) {
			out[0] = FULL;
			return 1;
		}
		int n = 0;
		int limit = Math.min(MAX_BOX, out.length);
		for (int i = 0; i < parts.size() && n < limit; i++) {
			AABB box = parts.get(i);
			if (box == null) {
				continue;
			}
			int packed = quantize(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
			if (packed == 0) {
				continue;
			}
			out[n++] = packed;
		}
		if (n <= 0) {
			out[0] = FULL;
			return 1;
		}
		return n;
	}

	private static int wideDualBoxes(BlockState state, int[] out) {
		int yRot = 0;
		int xRot = 0;
		switch (facingOf(state)) {
			case SOUTH -> yRot = 180;
			case WEST -> yRot = 270;
			case EAST -> yRot = 90;
			case UP, DOWN -> xRot = 90;
			default -> yRot = 0;
		}
		int n = 0;
		n = putTube(out, n, -4, 4, 0, 4, 12, 16, xRot, yRot);
		n = putTube(out, n, 12, 4, 0, 20, 12, 16, xRot, yRot);
		if (n <= 0) {
			out[0] = FULL;
			return 1;
		}
		return n;
	}

	private static Direction facingOf(BlockState state) {
		for (Property<?> property : state.getProperties()) {
			if (property == null || !"facing".equals(property.getName())) {
				continue;
			}
			Comparable<?> value = state.getValue(property);
			if (value instanceof Direction dir) {
				return dir;
			}
		}
		return Direction.NORTH;
	}

	/** 模型像素，可伸出本格。绕方块中心转，和方块状态的 x/y 旋转一致。 */
	private static int putTube(int[] out, int n, int x0, int y0, int z0, int x1, int y1, int z1, int xRot, int yRot) {
		if (n >= out.length) {
			return n;
		}
		double minX = 99;
		double minY = 99;
		double minZ = 99;
		double maxX = -99;
		double maxY = -99;
		double maxZ = -99;
		int[] xs = {x0, x1};
		int[] ys = {y0, y1};
		int[] zs = {z0, z1};
		double[] p = new double[3];
		for (int ix : xs) {
			for (int iy : ys) {
				for (int iz : zs) {
					p[0] = ix;
					p[1] = iy;
					p[2] = iz;
					spin(p, xRot, yRot);
					minX = Math.min(minX, p[0]);
					minY = Math.min(minY, p[1]);
					minZ = Math.min(minZ, p[2]);
					maxX = Math.max(maxX, p[0]);
					maxY = Math.max(maxY, p[1]);
					maxZ = Math.max(maxZ, p[2]);
				}
			}
		}
		int ix0 = clamp((int) Math.floor(minX + 1.0e-4), -16, 15);
		int iy0 = clamp((int) Math.floor(minY + 1.0e-4), -16, 15);
		int iz0 = clamp((int) Math.floor(minZ + 1.0e-4), -16, 15);
		int ix1 = clamp((int) Math.ceil(maxX - 1.0e-4), ix0 + 1, 31);
		int iy1 = clamp((int) Math.ceil(maxY - 1.0e-4), iy0 + 1, 31);
		int iz1 = clamp((int) Math.ceil(maxZ - 1.0e-4), iz0 + 1, 31);
		out[n] = packLoose(ix0, iy0, iz0, ix1 - ix0, iy1 - iy0, iz1 - iz0);
		return n + 1;
	}

	private static void spin(double[] p, int xRot, int yRot) {
		double x = p[0] - 8.0;
		double y = p[1] - 8.0;
		double z = p[2] - 8.0;
		if (xRot == 90) {
			double ny = z;
			double nz = -y;
			y = ny;
			z = nz;
		}
		if (yRot == 90) {
			double nx = -z;
			double nz = x;
			x = nx;
			z = nz;
		} else if (yRot == 180) {
			x = -x;
			z = -z;
		} else if (yRot == 270) {
			double nx = z;
			double nz = -x;
			x = nx;
			z = nz;
		}
		p[0] = x + 8.0;
		p[1] = y + 8.0;
		p[2] = z + 8.0;
	}

	private static int packLoose(int ox, int oy, int oz, int sx, int sy, int sz) {
		ox = clamp(ox, -16, 15);
		oy = clamp(oy, -16, 15);
		oz = clamp(oz, -16, 15);
		sx = clamp(sx, 1, 31);
		sy = clamp(sy, 1, 31);
		sz = clamp(sz, 1, 31);
		return (ox & 31) | ((oy & 31) << 5) | ((oz & 31) << 10)
				| ((sx & 31) << 15) | ((sy & 31) << 20) | ((sz & 31) << 25);
	}

	private static int sign5(int v) {
		return v >= 16 ? v - 32 : v;
	}

	private static int quantize(double x0, double y0, double z0, double x1, double y1, double z1) {
		if (x1 - x0 < 1.0e-4 || y1 - y0 < 1.0e-4 || z1 - z0 < 1.0e-4) {
			return 0;
		}
		int ix0 = clamp((int) Math.floor(x0 * UNIT + 1.0e-4), 0, UNIT - 1);
		int iy0 = clamp((int) Math.floor(y0 * UNIT + 1.0e-4), 0, UNIT - 1);
		int iz0 = clamp((int) Math.floor(z0 * UNIT + 1.0e-4), 0, UNIT - 1);
		int ix1 = clamp((int) Math.ceil(x1 * UNIT - 1.0e-4), 0, UNIT);
		int iy1 = clamp((int) Math.ceil(y1 * UNIT - 1.0e-4), 0, UNIT);
		int iz1 = clamp((int) Math.ceil(z1 * UNIT - 1.0e-4), 0, UNIT);
		if (ix1 <= ix0) {
			ix1 = Math.min(UNIT, ix0 + 1);
		}
		if (iy1 <= iy0) {
			iy1 = Math.min(UNIT, iy0 + 1);
		}
		if (iz1 <= iz0) {
			iz1 = Math.min(UNIT, iz0 + 1);
		}
		return pack(ix0, iy0, iz0, ix1 - ix0, iy1 - iy0, iz1 - iz0);
	}

	private static int clamp(int v, int lo, int hi) {
		if (v < lo) {
			return lo;
		}
		return v > hi ? hi : v;
	}
}
