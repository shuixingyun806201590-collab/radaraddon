package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * GT-1 识别出来的一条巨型履带（主动轮主块存、同步给客户端画）：画面坐标系原点 = (沿 {@link #dir} 的格坐标 {@link #originAlong}、
 * 横向（{@link GiantGeom#lateralOf}）格坐标 {@link #originLat}、高 {@link #originY})；+z = 诱导轮 → 主动轮、+y 向上、+x 横向（4 格宽）。
 * 各部件：种类、沿履带起点 / 底（格，相对原点）、根格（世界）。
 */
public final class GiantLayout {
	public final Direction dir;
	public final int originAlong, originLat, originY;
	public final GiantKind[] kinds;
	public final int[] along, y;
	public final BlockPos[] roots;

	public GiantLayout(Direction dir, int originAlong, int originLat, int originY, GiantKind[] kinds, int[] along, int[] y, BlockPos[] roots) {
		this.dir = dir;
		this.originAlong = originAlong;
		this.originLat = originLat;
		this.originY = originY;
		this.kinds = kinds;
		this.along = along;
		this.y = y;
		this.roots = roots;
	}

	public int size() {
		return kinds.length;
	}

	/** 绕环带的圆（px，按 z 排好：诱导轮、负重轮……、主动轮）；{@code roadLift} = 各部件负重轮比静载抬高多少 px（非负重轮忽略；null = 0）。 */
	public double[][] circles(@Nullable double[] roadLift) {
		return circles(roadLift, null);
	}

	/** 同上；GT-1 R1 {@code skip} = 不绕的部件（打坏拿掉的负重轮；null = 都绕）。 */
	public double[][] circles(@Nullable double[] roadLift, @Nullable boolean[] skip) {
		Integer[] idx = new Integer[kinds.length];
		int n = 0;
		for (int i = 0; i < kinds.length; i++) if (kinds[i].wheel() && (skip == null || i >= skip.length || !skip[i])) idx[n++] = i;
		Integer[] w = Arrays.copyOf(idx, n);
		Arrays.sort(w, (p, q) -> Integer.compare(along[p], along[q]));
		double[] z = new double[n], yy = new double[n], r = new double[n];
		for (int j = 0; j < n; j++) {
			int i = w[j];
			GiantKind k = kinds[i];
			z[j] = (along[i] + k.along / 2.0) * 16.0;
			yy[j] = (y[i] + k.up / 2.0) * 16.0 + (k == GiantKind.ROAD && roadLift != null ? roadLift[i] : 0.0);
			r[j] = k.beltR();
		}
		return new double[][]{z, yy, r};
	}

	/** GT-1 R1 船坞坐标点 → 画面坐标 px {x 横向, y 向上, z 沿履带}（同渲染器 frame）。 */
	public double[] toFrame(Vec3 p) {
		Direction l = GiantGeom.lateralOf(dir);
		return new double[]{(p.x * l.getStepX() + p.z * l.getStepZ() - originLat) * 16.0, (p.y - originY) * 16.0,
				(p.x * dir.getStepX() + p.z * dir.getStepZ() - originAlong) * 16.0};
	}

	/** GT-1 R1 画面坐标 px → 船坞坐标点。 */
	public Vec3 fromFrame(double x, double y, double z) {
		Direction l = GiantGeom.lateralOf(dir);
		double a = originAlong + z / 16.0, b = originLat + x / 16.0;
		return new Vec3(dir.getStepX() * a + l.getStepX() * b, originY + y / 16.0, dir.getStepZ() * a + l.getStepZ() * b);
	}

	public boolean contains(BlockPos root) {
		for (BlockPos p : roots) if (p.equals(root)) return true;
		return false;
	}

	/** 世界坐标包围盒（画面剔除用）。 */
	public AABB bounds() {
		int a1 = 0, y1 = 0;
		for (int i = 0; i < kinds.length; i++) {
			a1 = Math.max(a1, along[i] + kinds[i].along);
			y1 = Math.max(y1, y[i] + kinds[i].up);
		}
		Direction l = GiantGeom.lateralOf(dir);
		double ax0 = GiantGeom.worldOf(originAlong, dir), ax1 = GiantGeom.worldOf(originAlong + a1, dir);
		double lx0 = GiantGeom.worldOf(originLat, l), lx1 = GiantGeom.worldOf(originLat + GiantKind.WIDTH, l);
		double x0, x1, z0, z1;
		if (dir.getAxis() == Direction.Axis.X) {
			x0 = ax0; x1 = ax1; z0 = lx0; z1 = lx1;
		} else {
			z0 = ax0; z1 = ax1; x0 = lx0; x1 = lx1;
		}
		return new AABB(Math.min(x0, x1), originY, Math.min(z0, z1), Math.max(x0, x1), originY + y1, Math.max(z0, z1)).inflate(1.0);
	}

	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putInt("Dir", dir.get2DDataValue());
		t.putInt("OA", originAlong);
		t.putInt("OL", originLat);
		t.putInt("OY", originY);
		ListTag list = new ListTag();
		for (int i = 0; i < kinds.length; i++) {
			CompoundTag c = new CompoundTag();
			c.putByte("K", (byte) kinds[i].ordinal());
			c.putInt("A", along[i]);
			c.putInt("Y", y[i]);
			c.putLong("R", roots[i].asLong());
			list.add(c);
		}
		t.put("Parts", list);
		return t;
	}

	@Nullable
	public static GiantLayout load(CompoundTag t) {
		if (!t.contains("Parts", Tag.TAG_LIST)) return null;
		ListTag list = t.getList("Parts", Tag.TAG_COMPOUND);
		int n = list.size();
		GiantKind[] kinds = new GiantKind[n];
		int[] along = new int[n], y = new int[n];
		BlockPos[] roots = new BlockPos[n];
		GiantKind[] all = GiantKind.values();
		for (int i = 0; i < n; i++) {
			CompoundTag c = list.getCompound(i);
			int k = c.getByte("K");
			if (k < 0 || k >= all.length) return null;
			kinds[i] = all[k];
			along[i] = c.getInt("A");
			y[i] = c.getInt("Y");
			roots[i] = BlockPos.of(c.getLong("R"));
		}
		return new GiantLayout(Direction.from2DDataValue(t.getInt("Dir")), t.getInt("OA"), t.getInt("OL"), t.getInt("OY"), kinds, along, y, roots);
	}

	@Override
	public boolean equals(Object o) {
		if (!(o instanceof GiantLayout g)) return false;
		return dir == g.dir && originAlong == g.originAlong && originLat == g.originLat && originY == g.originY && Arrays.equals(kinds, g.kinds)
				&& Arrays.equals(along, g.along) && Arrays.equals(y, g.y) && Arrays.equals(roots, g.roots);
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(along) * 31 + Arrays.hashCode(y);
	}
}
