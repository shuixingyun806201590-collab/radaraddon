package com.yourname.radaraddon.vehicle.tree;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

/**
 * TC-1 碾树：从车碰到的那格树干认出整棵树（顶层类，纯 Java，无状态；服务端主线程在碾压判定里调一次，不在 tick 里大范围扫）。
 * <ol>
 *   <li>树干：从碰到那格起 26 邻接走 {@link TreePart#LOG}（连通块里有几个扎根的树根簇时，每格归最近的那簇，只要被撞那棵的），横向离碰到那格 ≤ {@link TreeLimits#radius}、往下 ≤ {@link #DOWN_MAX}、往上
 *       ≤ {@link TreeLimits#up}；超过 {@link TreeLimits#logs} 格 = {@link TreeShape#TOO_BIG}；碰到没加载的区块 = {@link TreeShape#UNLOADED}；
 *       有一格 {@link TreeWorld#blocked} = {@link TreeShape#BLOCKED}（整棵都不动，不倒半棵）。</li>
 *   <li>树叶：从全部树干同时 6 邻接走天然树叶，走到第 d 格（d ≤ {@link #LEAF_REACH}）的那片只在 d ≤ 它自己的原版距离属性时算这棵树的
 *       （= 这棵树是离它最近的原木之一；挨着的邻树树冠留给邻树），至多 {@link TreeLimits#leaves} 片；树叶在没加载的区块里就留着（随原版凋落）。</li>
 *   <li>挂件（藤蔓、可可果、蜂巢……）：贴着这棵树（或贴着已经算进来的挂件，藤蔓一串）的，至多 {@link #ATTACHED_MAX} 个。</li>
 *   <li>天然树：树根那层是实心紧凑方块（{@link #compactRoot}，边长 ≤ {@link TreeLimits#rootSide}）、树叶 ≥ {@link #NATURAL_LEAVES_MIN}；
 *       不是 = {@link TreeShape#NOT_NATURAL}（原木墙 / 栅栏 / 原木房子照碾墙规则走，旁边贴着天然树叶也一样）。</li>
 * </ol>
 * 只读 {@link TreeWorld}（游戏里只读已加载区块）。
 */
public final class TreeScan {
	/** 往下最多走几格树干（车碰到的是树腰时找树根）。 */
	public static final int DOWN_MAX = 24;
	/** 树叶离树干最多几格（原版树叶距离属性上限 7 = 凋落）。 */
	public static final int LEAF_REACH = 6;
	/** 挂件上限。 */
	public static final int ATTACHED_MAX = 256;
	/** 天然树至少几片天然树叶。 */
	public static final int NATURAL_LEAVES_MIN = 4;
	/** 树干连通块（几棵树被树枝连在一起）最多扫上限的几倍。 */
	public static final int COMPONENT_FACTOR = 4;
	/** 量粗细看树根往上几层。 */
	public static final int GIRTH_LAYERS = 3;

	private static final int[][] N6 = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
	private static final int[][] N26;

	static {
		N26 = new int[26][];
		int k = 0;
		for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			if (dx == 0 && dy == 0 && dz == 0) continue;
			N26[k++] = new int[]{dx, dy, dz};
		}
	}

	private TreeScan() {}

	/** 与 BlockPos.asLong 同一种打包（x 26 位、z 26 位、y 12 位）。 */
	public static long key(int x, int y, int z) {
		return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | (long) y & 0xFFFL;
	}

	/** 从 (hx, hy, hz) 那格树干认整棵树。 */
	public static TreeShape scan(TreeWorld w, int hx, int hy, int hz, TreeLimits lim) {
		return scan(w, hx, hy, hz, lim, false);
	}

	/** AI 估速只需要原木、粗细和足够证明是天然树的叶片。不能把导航用的局部树冠交给倒树执行。 */
	public static double routeSpeed(TreeWorld w, int x, int baseY, int z, boolean giant, double mass, double massMax) {
		TreeShape s = scan(w, x, baseY, z, giant ? TreeLimits.GIANT : TreeLimits.NORMAL, true);
		if (!s.ok() || s.baseY != baseY || s.girth > (giant ? TreeFell.GIRTH_MAX_GIANT : TreeFell.GIRTH_MAX)) {
			return Double.POSITIVE_INFINITY;
		}
		return TreeFell.minSpeed(s, mass, massMax);
	}

	private static TreeShape scan(TreeWorld w, int hx, int hy, int hz, TreeLimits lim, boolean route) {
		if (w == null || lim == null) return TreeShape.fail(TreeShape.NOT_LOG);
		if (!w.loaded(hx, hy, hz)) return TreeShape.fail(TreeShape.UNLOADED);
		if (w.part(hx, hy, hz) != TreePart.LOG) return TreeShape.fail(TreeShape.NOT_LOG);
		// 1 树干连通块：26 邻接（至多 COMPONENT_FACTOR × 上限；再大 = 一片原木建筑 / 超大林冠连成一片）
		TreeIntList comp = new TreeIntList();
		Set<Long> seen = new HashSet<>();
		ArrayDeque<int[]> open = new ArrayDeque<>();
		seen.add(key(hx, hy, hz));
		open.add(new int[]{hx, hy, hz});
		while (!open.isEmpty()) {
			int[] c = open.poll();
			comp.add3(c[0], c[1], c[2]);
			if (comp.size() / 3 > lim.logs() * COMPONENT_FACTOR) return TreeShape.fail(TreeShape.TOO_BIG);
			for (int[] d : N26) {
				int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
				if (Math.abs(x - hx) > lim.radius() || Math.abs(z - hz) > lim.radius() || y < hy - DOWN_MAX || y > hy + lim.up()) continue;
				long k = key(x, y, z);
				if (seen.contains(k)) continue;
				if (!w.loaded(x, y, z)) return TreeShape.fail(TreeShape.UNLOADED);
				if (w.part(x, y, z) != TreePart.LOG) continue;
				seen.add(k);
				open.add(new int[]{x, y, z});
			}
		}
		// 1b 林子里相邻的树常被树枝连成一块（大橡树的枝搭到邻树树干上；离线 / 真机 3 格间距林子实测几棵连成一块、粗细超限推不动）：
		// 每格树干归到最近的扎根树根簇（下面一格是地面的树干；同一层 8 邻接的算同一簇：2×2 巨树一簇），只要被撞那棵的
		HashMap<Long, Integer> owner = new HashMap<>();
		ArrayDeque<int[]> front0 = new ArrayDeque<>();
		int clusters = 0;
		// 扎根的树干按坐标排序再分簇：同样远的树枝格归谁与从哪棵树撞进来无关（两次识别结果一致）
		java.util.List<int[]> rooted = new java.util.ArrayList<>();
		for (int i = 0; i < comp.size(); i += 3) {
			int x = comp.get(i), y = comp.get(i + 1), z = comp.get(i + 2);
			if (w.part(x, y - 1, z) == TreePart.OTHER) rooted.add(new int[]{x, y, z});
		}
		rooted.sort((p1, p2) -> Long.compare(key(p1[0], p1[1], p1[2]), key(p2[0], p2[1], p2[2])));
		for (int[] rc : rooted) {
			int x = rc[0], y = rc[1], z = rc[2];
			if (owner.containsKey(key(x, y, z))) continue;
			// 新树根簇：同层 8 邻接、同样扎根的树干
			int id = clusters++;
			ArrayDeque<int[]> root = new ArrayDeque<>();
			root.add(new int[]{x, y, z});
			owner.put(key(x, y, z), id);
			while (!root.isEmpty()) {
				int[] r = root.poll();
				front0.add(new int[]{r[0], r[1], r[2], id});
				for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
					int nx = r[0] + dx, nz = r[2] + dz;
					long k = key(nx, r[1], nz);
					if (owner.containsKey(k) || !seen.contains(k) || w.part(nx, r[1], nz) != TreePart.LOG || w.part(nx, r[1] - 1, nz) != TreePart.OTHER) continue;
					owner.put(k, id);
					root.add(new int[]{nx, r[1], nz});
				}
			}
		}
		while (clusters > 1 && !front0.isEmpty()) {   // 多源广度优先：只在有多个树根簇时分配归属
			int[] c = front0.poll();
			for (int[] d : N26) {
				int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
				long k = key(x, y, z);
				if (!seen.contains(k) || owner.containsKey(k) || w.part(x, y, z) != TreePart.LOG) continue;
				owner.put(k, c[3]);
				front0.add(new int[]{x, y, z, c[3]});
			}
		}
		Integer mine = clusters > 1 ? owner.get(key(hx, hy, hz)) : null;
		TreeIntList logs = new TreeIntList();
		for (int i = 0; i < comp.size(); i += 3) {
			int x = comp.get(i), y = comp.get(i + 1), z = comp.get(i + 2);
			if (mine != null && !mine.equals(owner.get(key(x, y, z)))) {
				seen.remove(key(x, y, z));   // 别的树的：树叶 / 挂件阶段也不当成这棵的
				continue;
			}
			if (w.blocked(x, y, z)) return TreeShape.fail(TreeShape.BLOCKED);
			logs.add3(x, y, z);
		}
		if (logs.size() / 3 > lim.logs()) return TreeShape.fail(TreeShape.TOO_BIG);
		if (!compactRoot(logs, lim.rootSide())) return TreeShape.fail(TreeShape.NOT_NATURAL);
		int nLogs = logs.size() / 3;
		// 2 树叶：全部树干一起出发的广度优先（距离 = 走过几片树叶）
		TreeIntList leaves = new TreeIntList();
		HashMap<Long, Integer> dist = new HashMap<>();
		ArrayDeque<int[]> front = new ArrayDeque<>();
		for (int i = 0; i < logs.size(); i += 3) front.add(new int[]{logs.get(i), logs.get(i + 1), logs.get(i + 2), 0});
		boolean full = false;
		while (!front.isEmpty() && !full) {
			int[] c = front.poll();
			if (c[3] >= LEAF_REACH) continue;
			for (int[] d : N6) {
				int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
				long k = key(x, y, z);
				if (seen.contains(k) || dist.containsKey(k)) continue;
				if (!w.loaded(x, y, z) || w.part(x, y, z) != TreePart.LEAF) continue;
				int nd = c[3] + 1;
				dist.put(k, nd);
				// 这片叶子离别的树更近（原版距离属性比这条路短）：留给别的树
				if (nd > Math.max(1, w.leafDistance(x, y, z)) || w.blocked(x, y, z)) continue;
				seen.add(k);
				leaves.add3(x, y, z);
				if (leaves.size() / 3 >= (route ? NATURAL_LEAVES_MIN : lim.leaves())) {
					full = true;
					break;
				}
				front.add(new int[]{x, y, z, nd});
			}
		}
		int nLeaves = leaves.size() / 3;
		if (nLeaves < NATURAL_LEAVES_MIN) return TreeShape.fail(TreeShape.NOT_NATURAL);
		// 3 挂件：贴着树干 / 树叶 / 已算进来的挂件
		TreeIntList att = new TreeIntList();
		ArrayDeque<int[]> hang = new ArrayDeque<>();
		if (!route) {
			for (int i = 0; i < logs.size(); i += 3) hang.add(new int[]{logs.get(i), logs.get(i + 1), logs.get(i + 2)});
			for (int i = 0; i < leaves.size(); i += 3) hang.add(new int[]{leaves.get(i), leaves.get(i + 1), leaves.get(i + 2)});
		}
		while (!hang.isEmpty() && att.size() / 3 < ATTACHED_MAX) {
			int[] c = hang.poll();
			for (int[] d : N6) {
				int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
				long k = key(x, y, z);
				if (seen.contains(k) || !w.loaded(x, y, z) || w.part(x, y, z) != TreePart.ATTACHED || w.blocked(x, y, z)) continue;
				seen.add(k);
				att.add3(x, y, z);
				hang.add(new int[]{x, y, z});
				if (att.size() / 3 >= ATTACHED_MAX) break;
			}
		}
		int nAtt = att.size() / 3;
		// 4 树根 / 粗细 / 树干中心
		int baseY = Integer.MAX_VALUE, topY = Integer.MIN_VALUE;
		for (int i = 0; i < logs.size(); i += 3) baseY = Math.min(baseY, logs.get(i + 1));
		for (int i = 1; i < logs.size(); i += 3) topY = Math.max(topY, logs.get(i));
		for (int i = 1; i < leaves.size(); i += 3) topY = Math.max(topY, leaves.get(i));
		int girth = 0;
		for (int layer = 0; layer < GIRTH_LAYERS; layer++) {
			int n = 0;
			for (int i = 0; i < logs.size(); i += 3) if (logs.get(i + 1) == baseY + layer) n++;
			girth = Math.max(girth, n);
		}
		double sx = 0, sz = 0;
		int nb = 0;
		for (int i = 0; i < logs.size(); i += 3) {
			if (logs.get(i + 1) != baseY) continue;
			sx += logs.get(i) + 0.5;
			sz += logs.get(i + 2) + 0.5;
			nb++;
		}
		int[] cells = new int[(nLogs + nLeaves + nAtt) * 4];
		int o = 0;
		o = pack(cells, o, logs, TreePart.LOG);
		o = pack(cells, o, leaves, TreePart.LEAF);
		pack(cells, o, att, TreePart.ATTACHED);
		return TreeShape.of(cells, nLogs, nLeaves, nAtt, baseY, topY, girth, sx / nb, sz / nb);
	}

	/**
	 * 一片天然树叶挂在哪棵树上：从 (x, y, z) 沿天然树叶 6 邻接走至多 {@link #LEAF_REACH} 步，返回最先碰到的树干 {x, y, z}；
	 * 不是天然树叶 / 走不到树干（孤叶）→ null。巨型履带车身先碰到树冠时用它找树干推倒整棵（不是把树冠一片片拆掉）。
	 */
	public static int[] trunkOf(TreeWorld w, int x, int y, int z) {
		if (w == null || !w.loaded(x, y, z) || w.part(x, y, z) != TreePart.LEAF) return null;
		Set<Long> seen = new HashSet<>();
		ArrayDeque<int[]> open = new ArrayDeque<>();
		seen.add(key(x, y, z));
		open.add(new int[]{x, y, z, 0});
		while (!open.isEmpty()) {
			int[] c = open.poll();
			for (int[] d : N6) {
				int nx = c[0] + d[0], ny = c[1] + d[1], nz = c[2] + d[2];
				long k = key(nx, ny, nz);
				if (seen.contains(k) || !w.loaded(nx, ny, nz)) continue;
				seen.add(k);
				int part = w.part(nx, ny, nz);
				if (part == TreePart.LOG) return new int[]{nx, ny, nz};
				if (part == TreePart.LEAF && c[3] + 1 < LEAF_REACH) open.add(new int[]{nx, ny, nz, c[3] + 1});
			}
		}
		return null;
	}

	/**
	 * TC-1 审查 H1：树根那层（这棵最低一层的树干）是实心紧凑方块——格数 = 外接框面积、边长 ≤ {@code side}（普通 2：原版 1×1 / 2×2；巨型 4）。
	 * 原木栅栏（8×1 长条）、木屋（空心一圈）、横放的原木都不是；原版树叶的距离属性对任何原木都算，旁边有天然树叶也不能当成树。
	 */
	static boolean compactRoot(TreeIntList logs, int side) {
		int base = Integer.MAX_VALUE;
		for (int i = 1; i < logs.size(); i += 3) base = Math.min(base, logs.get(i));
		int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, n = 0;
		for (int i = 0; i < logs.size(); i += 3) {
			if (logs.get(i + 1) != base) continue;
			n++;
			minX = Math.min(minX, logs.get(i));
			maxX = Math.max(maxX, logs.get(i));
			minZ = Math.min(minZ, logs.get(i + 2));
			maxZ = Math.max(maxZ, logs.get(i + 2));
		}
		int w = maxX - minX + 1, d = maxZ - minZ + 1;
		return n > 0 && w <= side && d <= side && n == w * d;
	}

	/**
	 * 一格树干所在那棵树的规范树根格（审查 M2 去重用）：沿树干往下走（正下方优先，其次斜下方）。悬空横枝沿同层找能继续往下的树干。
	 * 到底时取同层 8 邻接树干中坐标最小的一格（2×2 树干归到同一格）。各层合计最多查 64 个横向相连的格。
	 */
	public static int[] root(TreeWorld w, int x, int y, int z) {
		Set<Long> seen = new HashSet<>();
		ArrayDeque<int[]> open = new ArrayDeque<>();
		for (int steps = 0; steps < DOWN_MAX + 64; steps++) {
			if (w.part(x, y - 1, z) == TreePart.LOG) {
				y--;
				continue;
			}
			boolean moved = false;
			for (int dx = -1; dx <= 1 && !moved; dx++) for (int dz = -1; dz <= 1 && !moved; dz++) {
				if ((dx != 0 || dz != 0) && w.part(x + dx, y - 1, z + dz) == TreePart.LOG) {
					x += dx;
					z += dz;
					y--;
					moved = true;
				}
			}
			if (moved) continue;
			boolean branch = w.part(x, y - 1, z) != TreePart.OTHER;
			int bx = x, bz = z;
			open.clear();
			open.add(new int[]{x, z});
			seen.add(key(x, y, z));
			while (!open.isEmpty() && seen.size() < 64) {
				int[] c = open.poll();
				if (branch && w.part(c[0], y - 1, c[1]) == TreePart.LOG) {
					x = c[0];
					z = c[1];
					y--;
					moved = true;
					break;
				}
				if (c[0] < bx || (c[0] == bx && c[1] < bz)) {
					bx = c[0];
					bz = c[1];
				}
				for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
					int nx = c[0] + dx, nz = c[1] + dz;
					if (seen.size() >= 64 || seen.contains(key(nx, y, nz)) || w.part(nx, y, nz) != TreePart.LOG) continue;
					seen.add(key(nx, y, nz));
					open.add(new int[]{nx, nz});
				}
			}
			if (!moved) return new int[]{bx, y, bz};
		}
		return new int[]{x, y, z};
	}

	private static int pack(int[] out, int o, TreeIntList xyz, int part) {
		for (int i = 0; i < xyz.size(); i += 3) {
			out[o++] = xyz.get(i);
			out[o++] = xyz.get(i + 1);
			out[o++] = xyz.get(i + 2);
			out[o++] = part;
		}
		return o;
	}
}
