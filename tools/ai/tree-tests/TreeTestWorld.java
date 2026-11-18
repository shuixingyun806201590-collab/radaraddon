package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vehicle.tree.TreePart;
import com.yourname.radaraddon.vehicle.tree.TreeWorld;
import java.util.*;

/** TC-1 离线方块世界：y ≤ 0 是泥土地面（半径 r 内），其余按表；同时是 TrackCrushWorld 与 TreeWorld。叶子距离照原版（到原木走几格树叶，封顶 7）。 */
public class TreeTestWorld implements TrackCrushWorld, TreeWorld {
	public static final int AIR = 0, DIRT = 1, LOG = 2, LEAF = 3, LEAF_KEPT = 4, VINE = 5, STONE = 6, BRICK = 7;
	final Map<Long, Integer> cells = new HashMap<>();
	final Set<Long> unloaded = new HashSet<>(), guarded = new HashSet<>();
	final Map<Long, Integer> dist = new HashMap<>();
	boolean dirty = true;
	final int r;

	TreeTestWorld(int r) { this.r = r; }

	static TreeTestWorld flat(int r) { return new TreeTestWorld(r); }

	static long key(int x, int y, int z) { return TrackCrush.key(x, y, z); }

	int get(int x, int y, int z) {
		Integer v = cells.get(key(x, y, z));
		if (v != null) return v;
		return y <= 0 && Math.abs(x) <= r && Math.abs(z) <= r ? DIRT : AIR;
	}

	void set(int x, int y, int z, int k) { cells.put(key(x, y, z), k); dirty = true; }

	void setIfAir(int x, int y, int z, int k) { if (get(x, y, z) == AIR) set(x, y, z, k); }

	void guard(int x, int y, int z) { guarded.add(key(x, y, z)); }

	void unloadChunkAt(int x, int z) { unloaded.add(((long) (x >> 4) << 32) ^ (z >> 4 & 0xffffffffL)); }

	/** 原版橡树样：树干 h 格，顶下两层 5×5 去角、顶层 3×3、再上一层十字。 */
	void oak(int x, int y, int z, int h) {
		int top = y + h - 1;
		for (int k = 0; k < h; k++) set(x, y + k, z, LOG);
		for (int dy = -2; dy <= 1; dy++) {
			int rad = dy < 0 ? 2 : 1;
			for (int dx = -rad; dx <= rad; dx++) for (int dz = -rad; dz <= rad; dz++) {
				if (Math.abs(dx) == rad && Math.abs(dz) == rad && (dy < 0 || dy == 1)) continue;
				setIfAir(x + dx, top + dy, z + dz, LEAF);
			}
		}
	}

	/** side × side 粗、h 高的巨树，顶上一团半径 side + 2 的树冠。 */
	void bigTree(int x, int y, int z, int side, int h) {
		for (int k = 0; k < h; k++) for (int a = 0; a < side; a++) for (int b = 0; b < side; b++) set(x + a, y + k, z + b, LOG);
		ball(x + side / 2, y + h, z + side / 2, side + 2);
	}

	void ball(int cx, int cy, int cz, int rad) {
		for (int dx = -rad; dx <= rad; dx++) for (int dy = -rad; dy <= rad; dy++) for (int dz = -rad; dz <= rad; dz++)
			if (dx * dx + dy * dy + dz * dz <= rad * rad) setIfAir(cx + dx, cy + dy, cz + dz, LEAF);
	}

	void updateLeafDistance() {
		dist.clear();
		ArrayDeque<int[]> q = new ArrayDeque<>();
		for (Map.Entry<Long, Integer> e : cells.entrySet()) if (e.getValue() == LOG) {
			long k = e.getKey();
			int x = (int) (k >> 38), z = (int) (k << 26 >> 38), y = (int) (k << 52 >> 52);
			q.add(new int[]{x, y, z, 0});
		}
		int[][] n6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		while (!q.isEmpty()) {
			int[] c = q.poll();
			if (c[3] >= 6) continue;
			for (int[] d : n6) {
				int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
				int k = get(x, y, z);
				if (k != LEAF && k != LEAF_KEPT) continue;
				long kk = key(x, y, z);
				if (dist.containsKey(kk)) continue;
				dist.put(kk, c[3] + 1);
				q.add(new int[]{x, y, z, c[3] + 1});
			}
		}
		dirty = false;
	}

	@Override public boolean loaded(int x, int y, int z) { return !unloaded.contains(((long) (x >> 4) << 32) ^ (z >> 4 & 0xffffffffL)); }

	boolean solidKind(int k) { return k != AIR && k != VINE; }

	@Override public boolean solid(int x, int y, int z) { return loaded(x, y, z) && solidKind(get(x, y, z)); }

	@Override public double top(int x, int y, int z) { return solid(x, y, z) ? 1.0 : 0.0; }

	static double hardness(int k) {
		return switch (k) { case DIRT -> 0.5; case LOG -> 2.0; case LEAF, LEAF_KEPT -> 0.2; case STONE, BRICK -> 1.5; default -> 0.0; };
	}

	@Override public TrackCrushBlock block(int x, int y, int z, int thick) {
		if (!loaded(x, y, z)) return new TrackCrushBlock(false, false, false, false, false, false, -1.0, TrackCrush.THICK_MAX + 1, false, true);
		int k = get(x, y, z);
		return new TrackCrushBlock(true, false, k == AIR, false, false, solidKind(k), hardness(k), thick, k == DIRT || k == STONE,
				guarded.contains(key(x, y, z)), k == LOG);
	}

	@Override public int part(int x, int y, int z) {
		if (!loaded(x, y, z)) return TreePart.NONE;
		return switch (get(x, y, z)) {
			case AIR -> TreePart.NONE;
			case LOG -> TreePart.LOG;
			case LEAF -> TreePart.LEAF;
			case LEAF_KEPT -> TreePart.LEAF_KEPT;
			case VINE -> TreePart.ATTACHED;
			default -> TreePart.OTHER;
		};
	}

	@Override public int leafDistance(int x, int y, int z) {
		if (dirty) updateLeafDistance();
		return dist.getOrDefault(key(x, y, z), 7);
	}

	@Override public boolean blocked(int x, int y, int z) { return guarded.contains(key(x, y, z)); }

	@Override public boolean ground(int x, int y, int z) {
		if (!loaded(x, y, z)) return false;
		int k = get(x, y, z);
		return solidKind(k) && k != LEAF && k != LEAF_KEPT;
	}
}
