package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import com.yourname.radaraddon.vehicle.tree.TreeFall;
import com.yourname.radaraddon.vehicle.tree.TreeFell;
import com.yourname.radaraddon.vehicle.tree.TreeLimits;
import com.yourname.radaraddon.vehicle.tree.TreePart;
import com.yourname.radaraddon.vehicle.tree.TreeScan;
import com.yourname.radaraddon.vehicle.tree.TreeShape;
import com.yourname.radaraddon.vehicle.tree.TreeVerdict;
import com.yourname.radaraddon.vehicle.tree.TreeWorld;

/**
 * TR-6 G / G R1 / G R2 服务端主线程一艘船一 tick 的碾压安排（纯 Java：方块事实走 {@link TrackCrushWorld}，冷却记在
 * {@link TrackCrushQueue}；游戏里 {@link TrackCrushService} 照着拆，离线仿真同一份）。顶层类，结果不可变。
 * <ol>
 *   <li>候选（履带接地 / 车体正面）按朝墙速度 u 从快到慢；过期、未达到本档门槛的不看；</li>
 *   <li>候选 → 墙朝车那一层的那一格（{@link #resolve}）；</li>
 *   <li>G R2 墙段：同一层墙面上、车运动方向那一面（车体 + 两排履带，{@link TrackHullShape}）离这层墙不超过 {@link #SEGMENT_REACH}
 *       的每个横向位置，在车那一面的高度范围里找最低一格朝车露着的墙（{@link #segment}）——履带和中间车体前面那段是同一段；</li>
 *   <li>巨型档逐列破拆，受阻列仅禁止补速。普通档一段里<b>每一列都碾得动</b>才整段拆，有一列碾不动
 *       （太厚 / 天然土堆 / 黑曜石 / 方块实体 / 保护区 / 冷却中还立着）就整段都不拆（用户 10-30：两边碾开中间推不倒没有意义）；</li>
 *   <li>拆掉的总代价 ΣC 从最快那段扣速度 √(u² − 2ΣC/m)（扣光就停）；还有一段没拆动就不补速度（车还被它顶着）。</li>
 * </ol>
 * TC-1 碾树（用户 11-17）：世界实现了 {@link TreeWorld}（游戏里 {@link TrackCrushLevel}）时，墙脚是树干的那一列不当墙判：
 * {@link TreeScan} 认整棵树（天然树叶够数才算树；原木墙 / 原木房子照旧当墙），{@link TreeFell#decide} 按粗细 / 树干格数 / 车重 / 朝树速度判，
 * 推得倒就记进 {@link #fells}（整棵树进 gone，同一 tick 别的段不再碰它），代价一起从车速里扣；推不倒的树当这一段还被顶着（不拆半截树干）。
 * 每次至多认 {@code treeBudget} 棵（{@code TreeFellService.allowance}：全服每 tick 预算），没轮到的这一 tick 不判、不冷却。
 * 离线测试的世界不实现 {@link TreeWorld} 时行为与 TC-1 前逐位相同。
 */
public final class TrackCrushPlan {
	/**
	 * 墙段横向范围：车那一面的采样点离这层墙面（沿碾压方向）不超过这么多 m 的才算同一段（马克外形诱导轮伸出车体 1.4 m：履带先撞上时
	 * 车体那几列也一起判；斜着开过来时远端还没到的不提前拆）。
	 */
	public static final double SEGMENT_REACH = 1.6;
	/** 车那一面已经越过这层墙面多深 m 的采样点还算（贴着 / 稍微压进去）。 */
	public static final double SEGMENT_BEHIND = 1.0;

	/** 本 tick 要拆的格，前三项为坐标，巨型档另带标记。 */
	public final List<int[]> breaks;
	public boolean giantBreak(int[] cell) { return cell.length > 3 && cell[3] == 1; }
	/** 下一 tick 补的速度 {dx, dz, 接触点 x, y, z, 目标朝墙速度, 撞墙时朝墙速度}；null = 不补。 */
	public final double[] impulse;
	/** 判了几段、拆了几段。 */
	public final int segments, crushed;
	/** 有一段没拆动。 */
	public final boolean held;
	/** TC-1 本 tick 要推倒的树（{@code TreeFellService.start} 照着推）。 */
	public final List<TreeFall> fells;
	/** TC-1 每次判定默认至多认几棵树（没给预算时）。 */
	public static final int TREES_PER_PLAN = 3;

	private TrackCrushPlan(List<int[]> breaks, double[] impulse, int segments, int crushed, boolean held) {
		this(breaks, impulse, segments, crushed, held, new ArrayList<>());
	}

	private TrackCrushPlan(List<int[]> breaks, double[] impulse, int segments, int crushed, boolean held, List<TreeFall> fells) {
		this.fells = Collections.unmodifiableList(fells);
		this.breaks = Collections.unmodifiableList(breaks);
		this.impulse = impulse;
		this.segments = segments;
		this.crushed = crushed;
		this.held = held;
	}

	/**
	 * 一艘船这一 tick：{@code list} = 刚从队列取出的候选；{@code shipTop} = 船世界外框顶 y（NaN = 读不到，一列只看最下那格）；
	 * {@code shape} / {@code pose} = 车体前后面（null = 只按候选自己那一列，G 原式）。冷却在 q 上记（判过的墙脚、拆掉的每一格）。
	 */
	public static TrackCrushPlan plan(TrackCrushWorld w, TrackCrushQueue q, long tick, List<TrackCrushCandidate> list, long nowNanos,
			double shipTop, TrackHullShape shape, WheelBodyState pose) {
		return plan(w, q, tick, list, nowNanos, shipTop, shape, pose, TREES_PER_PLAN);
	}

	/** 同上，TC-1 {@code treeBudget} = 这次至多认几棵树（全服每 tick 预算），格数不限。 */
	public static TrackCrushPlan plan(TrackCrushWorld w, TrackCrushQueue q, long tick, List<TrackCrushCandidate> list, long nowNanos,
			double shipTop, TrackHullShape shape, WheelBodyState pose, int treeBudget) {
		return plan(w, q, tick, list, nowNanos, shipTop, shape, pose, treeBudget, Integer.MAX_VALUE);
	}

	/**
	 * 同上，TC-1 审查 L2 再加 {@code cellBudget} = 这次还能推多少格（{@code TreeFellService.cellAllowance}）：剩余 &gt; 0 才认下一棵，认了扣掉整棵格数
	 * （一次至多超出一棵）。
	 */
	public static TrackCrushPlan plan(TrackCrushWorld source, TrackCrushQueue q, long tick, List<TrackCrushCandidate> list, long nowNanos,
			double shipTop, TrackHullShape shape, WheelBodyState pose, int treeBudget, int cellBudget) {
		List<int[]> breaks = new ArrayList<>();
		List<TreeFall> fells = new ArrayList<>();
		int[] trees = {treeBudget, cellBudget};
		if (source == null || q == null || list == null || list.isEmpty()) return new TrackCrushPlan(breaks, null, 0, 0, false);
		TrackCrushWorld giantView = null;
		List<double[]> order = new ArrayList<>(list.size());
		for (int i = 0; i < list.size(); i++) {
			TrackCrushCandidate c = list.get(i);
			if (nowNanos - c.nanos() > TrackCrush.STALE_NANOS) continue;  // 主线程卡了：车早不在那儿了
			double u = TrackCrush.approach(c.vn(), c.velocity(), TrackCrush.axis(c.normal()));
			// 斜着擦过墙面（沿真墙面法线的分量不到门槛）不算撞：不判、不冷却、不算"还被顶着"
			if (TrackCrush.moving(u, c.giant(), c.pushing())) order.add(new double[]{u, i});
		}
		order.sort((a, b) -> a[0] != b[0] ? Double.compare(b[0], a[0]) : Long.compare(list.get((int) a[1]).key(), list.get((int) b[1]).key()));
		Set<Long> gone = new HashSet<>(), judged = new HashSet<>();
		double spent = 0.0, mass = 0.0;
		boolean held = false;
		double[] first = null;
		int segments = 0, crushed = 0;
		for (double[] e : order) {
			TrackCrushCandidate c = list.get((int) e[1]);
			if (c.giant() && giantView == null) giantView = source.giantView();
			TrackCrushWorld w = c.giant() ? giantView : source;
			double u = e[0];
			int[] d = TrackCrush.axis(c.normal());
			int[] cell = resolve(w, gone, c.x(), c.y(), c.z(), c.point().y, d);
			if (cell == null) continue;  // 那里已经没有挡着的东西了（同一 tick 前一段刚拆掉 / 接触点落在空处）
			List<int[]> bases = new ArrayList<>();
			for (int[] b : segment(w, gone, cell, c.point().y, d, shape, pose)) if (judged.add(TrackCrush.key(b[0], b[1], b[2]))) bases.add(b);
			if (bases.isEmpty()) continue;  // 同一段这一 tick 已经判过
			segments++;
			if (w instanceof TreeWorld tw) {
				// TC-1 碾树：墙脚是天然树的树干的那几列交给 TreeScan / TreeFell，不当墙判（不拆半截树干、不一票否决同段的墙）
				List<int[]> walls = new ArrayList<>(bases.size());
				int felled = 0;
				boolean treeHeld = false;
				for (int[] b : bases) {
					int r = tree(tw, w, gone, q, tick, c, u, b, trees, fells);
					if (r == TREE_WALL) walls.add(b);
					else if (r == TREE_FELL) felled++;
					else treeHeld = true;
				}
				if (felled > 0) {
					// 同一车头面可能覆盖 2×2 主干的两列，或先遇树叶后遇树干。整棵已移走的列不能再按墙判成顶住。
					walls.removeIf(b -> gone.contains(TrackCrush.key(b[0], b[1], b[2])));
					for (TreeFall f : fells.subList(fells.size() - felled, fells.size())) spent += f.cost();
					crushed++;
					if (first == null) {
						first = new double[]{d[0], d[1], c.point().x, c.point().y, c.point().z, 0.0, u};
						mass = c.mass();
					}
				}
				held |= treeHeld;
				bases = walls;
				if (bases.isEmpty()) continue;
			}
			if (c.giant()) {
				// GT-1 R4 巨型档：墙脚是天然地形、碾不动（两层以上的土坡 / 台阶）的那几列是地面，不是墙——车轮接地去爬，不算进这一段、也不一票否决
				// 整段（离线真实地形：一侧履带前面是 1–2 格土坡、甲板 / 另一侧前面是一棵树，整段被土坡否决、车停住以后不再有碾压候选，永远卡住）；
				// 土坡顶上立着的墙 / 树（这一列往上第一格朝车露着的非天然地形）照常当墙脚判。有地面列时不补速度（车还顶着土坡）。
				List<int[]> walls = new ArrayList<>(bases.size());
				for (int[] b : bases) {
					TrackCrushBlock base = w.block(b[0], b[1], b[2], thickness(w, gone, b[0], b[1], b[2], d, TrackCrushTier.GIANT));
					if (!base.terrain() || TrackCrush.eligible(base, TrackCrushTier.GIANT)) {
						walls.add(b);
						continue;
					}
					held = true;
					for (int y = b[1] + 1; y < shipTop && y <= b[1] + TrackCrushTier.GIANT.columnMax(); y++) {
						if (!solid(w, gone, b[0], y, b[2])) break;
						if (w.block(b[0], y, b[2], 1).terrain()) continue;
						if (!solid(w, gone, b[0] - d[0], y, b[2] - d[1]) && judged.add(TrackCrush.key(b[0], y, b[2]))) walls.add(new int[]{b[0], y, b[2]});
						break;
					}
				}
				bases = walls;
				if (bases.isEmpty()) continue;
			}
			boolean cooling = false;
			if (!c.giant()) for (int[] b : bases) cooling |= q.cooling(TrackCrush.key(b[0], b[1], b[2]), tick);
			if (cooling) {
				held = true;  // 刚判过没拆动、还立着（冷却不续期：顶着反复弹的小撞击不把它一直续下去）
				continue;
			}
			TrackCrushTier tier = c.giant() ? TrackCrushTier.GIANT : TrackCrushTier.NORMAL;
			boolean rejected = false;
			List<TrackCrushBlock[]> cols = new ArrayList<>(bases.size());
			List<TrackCrushVerdict> verdicts = new ArrayList<>(bases.size());
			for (int[] b : bases) {
				long baseKey = TrackCrush.key(b[0], b[1], b[2]);
				if (c.giant() && q.cooling(baseKey, tick)) {
					held = true;
					continue;
				}
				if (!c.giant() || u >= TrackCrush.GIANT_SPEED_MIN) q.cool(baseKey, tick);
				if (rejected) continue;
				TrackCrushBlock[] up = column(w, gone, b, d, shipTop, tier);
				TrackCrushVerdict v = TrackCrush.decide(c.mass(), u, up, tier, c.pushing());
				if (c.giant() && !v.crush()) {
					// A 2..6-block masonry foundation or well must never stall a giant tank at low speed: bite the front layer.
					TrackCrushBlock[] front = frontLayer(w, b, up);
					if (front != null) {
						TrackCrushVerdict bite = TrackCrush.decide(c.mass(), u, front, tier, c.pushing());
						if (bite.crush()) { up = front; v = bite; }
					}
				}
				boolean ok = v.crush();
                // Thickness alone says nothing about the material or protection of the rear layers.
                for (int k=0; ok && k<v.count(); k++) {
                    for (int j=1; j<up[k].thick(); j++) {
                        TrackCrushBlock back = w.block(b[0]+j*d[0],b[1]+k,b[2]+j*d[1],1);
                        if (!TrackCrush.eligible(back,tier) || c.giant() && back.terrain()) {
                            if (c.giant() && !up[k].terrain()) {
                                // Only bite the exposed front layer instead of letting backing dirt/water veto the whole column.
                                up[k] = w.block(b[0], b[1] + k, b[2], 1);
                                break;
                            }
                            ok=false; break;
                        }
                    }
                }
				if (!ok) {
					held = true;
					rejected = !c.giant();
					continue;
				}
				bases.set(cols.size(), b);
				cols.add(up);
				verdicts.add(v);
			}
			if (rejected || cols.isEmpty()) continue;
			// 合格列从上往下、每行从后往前。
			for (int i = 0; i < cols.size(); i++) {
				int[] b = bases.get(i);
				TrackCrushBlock[] up = cols.get(i);
				TrackCrushVerdict v = verdicts.get(i);
				for (int k = v.count() - 1; k >= 0; k--) {
					for (int j = up[k].thick() - 1; j >= 0; j--) {
						int x = b[0] + d[0] * j, y = b[1] + k, z = b[2] + d[1] * j;
						long key = TrackCrush.key(x, y, z);
						if (!gone.add(key)) continue;
						breaks.add(c.giant() ? new int[]{x, y, z, 1} : new int[]{x, y, z});
						q.cool(key, tick);
					}
				}
				if (c.giant() && v.count() > 0 && up[v.count() - 1].tree()) fell(w, gone, q, tick, b, up, v.count(), breaks);
				spent += v.cost();
			}
			crushed++;
			if (first == null) {
				first = new double[]{d[0], d[1], c.point().x, c.point().y, c.point().z, 0.0, u};
				mass = c.mass();
			}
		}
		double[] impulse = null;
		if (first != null && !held) {
			// 掉速按这一 tick 拆掉的总代价从最快那段扣：√(u² − 2ΣC/m)，不够扣就停（不会凭空多出速度）
			first[5] = TrackCrush.remaining(first[6], mass, spent);
			impulse = first;
		}
		return new TrackCrushPlan(breaks, impulse, segments, crushed, held, fells);
	}

	/** TC-1 {@link #tree} 的结果：这一列不是树（照墙判）/ 推倒 / 推不倒或没轮到（当还顶着）。 */
	public static final int TREE_WALL = 0, TREE_FELL = 1, TREE_HELD = 2;

	/**
	 * TC-1 墙脚 b 是不是一棵天然树的树干、推不推得倒。不是树干 / 不是天然树（原木墙）→ {@link #TREE_WALL}；推倒 → 整棵进 gone、记进
	 * fells、返回 {@link #TREE_FELL}；推不倒（太粗 / 太慢 / 受保护 / 半棵没加载 / 太大）/ 预算用完 / 冷却中 → {@link #TREE_HELD}。
	 * 倒向：接触点速度 + 接触点相对树干中心的横向偏移（{@link TreeFell#direction}）；朝树速度取接触点速度沿倒向的分量（不超过墙判的 u）。
	 */
	static int tree(TreeWorld tw, TrackCrushWorld w, Set<Long> gone, TrackCrushQueue q, long tick, TrackCrushCandidate c, double u, int[] b,
			int[] budget, List<TreeFall> fells) {
		if (gone.contains(TrackCrush.key(b[0], b[1], b[2])) || tw.part(b[0], b[1], b[2]) != TreePart.LOG) return TREE_WALL;
		long key = TrackCrush.key(b[0], b[1], b[2]);
		if (q.cooling(key, tick)) return TREE_HELD;
		if (budget[0] <= 0 || budget[1] <= 0) return TREE_HELD;   // 这一 tick 全服推树预算（棵数 / 格数）用完：下一 tick 再判（不冷却）
		TreeShape s = TreeScan.scan(tw, b[0], b[1], b[2], c.giant() ? TreeLimits.GIANT : TreeLimits.NORMAL);
		if (s.status == TreeShape.NOT_NATURAL || s.status == TreeShape.NOT_LOG) return TREE_WALL;
		budget[0]--;
		q.cool(key, tick);
		if (!s.ok()) return TREE_HELD;
		for (int i = 0; i + 3 < s.cells.length; i += 4) if (gone.contains(TrackCrush.key(s.cells[i], s.cells[i + 1], s.cells[i + 2]))) return TREE_HELD;
		WheelVec v = c.velocity();
		double[] dir = TreeFell.direction(v.x, v.z, c.point().x, c.point().z, s.cx, s.cz);
		if (dir == null) return TREE_HELD;
		double ut = Math.min(u, Math.max(0.0, v.x * dir[0] + v.z * dir[1]));
		TrackCrushTier tier = c.giant() ? TrackCrushTier.GIANT : TrackCrushTier.NORMAL;
		int girthMax = c.giant() ? TreeFell.GIRTH_MAX_GIANT : TreeFell.GIRTH_MAX;
		TreeVerdict verdict = TreeFell.decide(s, c.mass(), ut, tier.massMax(), girthMax);
		if (!verdict.fell()) return TREE_HELD;
		for (int i = 0; i + 3 < s.cells.length; i += 4) gone.add(TrackCrush.key(s.cells[i], s.cells[i + 1], s.cells[i + 2]));
		double push = TreeFell.omega0(ut, TreeFell.minSpeed(s, c.mass(), tier.massMax()));
		fells.add(new TreeFall(s, dir[0], dir[1], push, ut, verdict.cost(), c.giant()));
		budget[1] -= s.size();
		return TREE_FELL;
	}

	/** 巨型档接触树干后，向上下各延伸的最大格数。 */
	public static final int FELL_MAX = TrackCrush.FELL_MAX;

	/** 仅延伸连续树干。上下层建筑是否坍塌由承重检查决定，不能按墙面硬度直接删列。 */
	static void fell(TrackCrushWorld w, Set<Long> gone, TrackCrushQueue q, long tick, int[] b, TrackCrushBlock[] column, int count, List<int[]> breaks) {
		TrackCrushBlock top = column[count - 1];
		for (int k = 0; k < count; k++) {
			TrackCrushBlock part = column[k];
			if (!part.tree() || part.terrain() || part.fragile() || part.hardness() != top.hardness()) return;
		}
		for (int dir = 1; dir >= -1; dir -= 2) {
			for (int k = 0; k < FELL_MAX; k++) {
				int y = dir > 0 ? b[1] + count + k : b[1] - 1 - k;
				long key = TrackCrush.key(b[0], y, b[2]);
				if (gone.contains(key) || !w.solid(b[0], y, b[2])) break;
				TrackCrushBlock up = w.block(b[0], y, b[2], 1);
				if (!up.tree() || up.terrain() || up.fragile() || up.hardness() != top.hardness() || !TrackCrush.eligible(up, TrackCrushTier.GIANT)) break;
				gone.add(key);
				breaks.add(new int[]{b[0], y, b[2], 1});
				q.cool(key, tick);
			}
		}
	}

	/** 这一格挡路（本 tick 已安排拆掉的不算）。 */
	static boolean solid(TrackCrushWorld w, Set<Long> gone, int x, int y, int z) {
		return !gone.contains(TrackCrush.key(x, y, z)) && w.solid(x, y, z);
	}

	/**
	 * 这一格本身挡路 → 它；本身空、下面那格高过一格的碰撞箱（围墙 / 栅栏 1.5）够得着接触点高 contactY → 下面那格；否则 null。
	 */
	static int[] faceAt(TrackCrushWorld w, Set<Long> gone, int x, int y, int z, double contactY) {
		if (solid(w, gone, x, y, z)) return new int[]{x, y, z};
		if (!solid(w, gone, x, y - 1, z)) return null;
		double top = w.top(x, y - 1, z);
		return top > 1.0 && TrackCrush.touchesBelow(contactY, y, top) ? new int[]{x, y - 1, z} : null;
	}

	/**
	 * 候选 → 墙朝车那一层的那一格：沿碾压方向 d 从车那边（往回 {@link TrackCrush#FACE_BACK} 格）看到往前 {@link TrackCrush#FACE_AHEAD}
	 * 格，取第一格挡路的（{@link TrackCrush#firstFace}）。高速撞墙接触点压进墙里一格多、或提前记下时接触点还在墙外，都落回朝车那一层。
	 * 最靠车那格前面还有碰撞（整块实心里）/ 一路都空 / 碰到没加载的区块 → null。
	 */
	public static int[] resolve(TrackCrushWorld w, Set<Long> gone, int x, int y, int z, double contactY, int[] d) {
		int n = TrackCrush.FACE_BACK + TrackCrush.FACE_AHEAD + 1;
		int[][] faces = new int[n][];
		boolean[] has = new boolean[n];
		for (int i = 0; i < n; i++) {
			int j = i - TrackCrush.FACE_BACK, cx = x + d[0] * j, cz = z + d[1] * j;
			if (!w.loaded(cx, y, cz)) return null;
			faces[i] = faceAt(w, gone, cx, y, cz, contactY);
			has[i] = faces[i] != null;
		}
		boolean beforeSolid = false;
		if (has[0]) {
			int bx = x - d[0] * (TrackCrush.FACE_BACK + 1), bz = z - d[1] * (TrackCrush.FACE_BACK + 1);
			beforeSolid = !w.loaded(bx, y, bz) || solid(w, gone, bx, y, bz);
		}
		int i = TrackCrush.firstFace(has, beforeSolid);
		return i < 0 ? null : faces[i];
	}

	/**
	 * G R2 墙段的各列墙脚：这层墙（cell 所在、垂直于 d 的那一层）上，车运动方向那一面每个横向位置（离墙面 −{@link #SEGMENT_BEHIND}..
	 * {@link #SEGMENT_REACH} m 的采样点）在那一面的高度范围里从下往上第一格朝车露着（往车那边一格不挡路：不是从车底下连过来的地面）的墙；
	 * 加上 cell 自己那一列。没有船形 / 位姿 → 只有 cell 那一列（G 原式）。按横向位置排好序。
	 */
	public static List<int[]> segment(TrackCrushWorld w, Set<Long> gone, int[] cell, double contactY, int[] d, TrackHullShape shape,
			WheelBodyState pose) {
		boolean alongX = d[0] != 0;
		int sign = alongX ? d[0] : d[1];
		int layer = alongX ? cell[0] : cell[2];
		// 横向位置 → {最低格, 最高格, 最低采样点高 ×1000}
		TreeMap<Integer, double[]> lat = new TreeMap<>();
		lat.put(alongX ? cell[2] : cell[0], new double[]{cell[1], cell[1], contactY});
		if (shape != null && pose != null) {
			WheelVec fwd = shape.heading(pose, true);
			double toward = fwd.x * d[0] + fwd.z * d[1];
			if (Math.abs(toward) > 0.5) {
				double[] pts = shape.world(pose, toward > 0);
				double nearFace = sign > 0 ? layer : layer + 1.0;
				for (int i = 0; i + 2 < pts.length; i += 3) {
					double a = alongX ? pts[i] : pts[i + 2];
					double gap = (nearFace - a) * sign;
					if (gap < -SEGMENT_BEHIND || gap > SEGMENT_REACH) continue;
					// 采样点代表它那块面上下 SPAN：两行合起来盖住整块面（方块顶伸进上一格 0.15 m 也算那一格挡着）
					int l = (int) Math.floor(alongX ? pts[i + 2] : pts[i]);
					double ylo = pts[i + 1] - TrackHullShape.SPAN, yhi = pts[i + 1] + TrackHullShape.SPAN;
					double[] r = lat.get(l);
					if (r == null) lat.put(l, new double[]{Math.floor(ylo), Math.floor(yhi), ylo});
					else {
						r[0] = Math.min(r[0], Math.floor(ylo));
						r[1] = Math.max(r[1], Math.floor(yhi));
						r[2] = Math.min(r[2], ylo);
					}
				}
			}
		}
		List<int[]> out = new ArrayList<>();
		for (var en : lat.entrySet()) {
			int l = en.getKey();
			double[] r = en.getValue();
			for (int y = (int) r[0]; y <= (int) r[1]; y++) {
				int x = alongX ? layer : l, z = alongX ? l : layer;
				if (!w.loaded(x, y, z)) break;
				int[] f = faceAt(w, gone, x, y, z, y == (int) r[0] ? r[2] : y);
				if (f == null) continue;
				// 朝车露着：往车那边一格不挡路（地面从车底下连过来的不是墙）
				if (solid(w, gone, f[0] - d[0], f[1], f[2] - d[1])) continue;
				out.add(f);
				break;
			}
		}
		return out;
	}

	/** 墙在这一高度有几层：从 (x, y, z) 起沿 d 连续挡路的格数，量到 {@link TrackCrush#THICK_MAX} + 1；中途没加载 = 按太厚算。 */
	public static int thickness(TrackCrushWorld w, Set<Long> gone, int x, int y, int z, int[] d) {
		return thickness(w, gone, x, y, z, d, TrackCrushTier.NORMAL);
	}

	/** 同上，GT-1 R2 量到档次的最厚 + 1。 */
	public static int thickness(TrackCrushWorld w, Set<Long> gone, int x, int y, int z, int[] d, TrackCrushTier tier) {
		int n = 0;
		for (int k = 0; k <= tier.thickMax(); k++) {
			int cx = x + d[0] * k, cz = z + d[1] * k;
			if (!w.loaded(cx, y, cz)) return tier.thickMax() + 1;
			if (!solid(w, gone, cx, y, cz)) break;
			n++;
		}
		return n;
	}

	/** Re-wrap eligible non-terrain multi-layer masonry cells as single-layer bites for low-speed giant pushing. */
	private static TrackCrushBlock[] frontLayer(TrackCrushWorld w, int[] b, TrackCrushBlock[] up) {
		if (up == null || up.length == 0 || up[0] == null) return null;
		boolean changed = false;
		TrackCrushBlock[] out = new TrackCrushBlock[up.length];
		for (int k = 0; k < up.length; k++) {
			TrackCrushBlock cell = up[k];
			if (cell == null) break;
			if (cell.thick() > 1 && !cell.terrain() && !cell.tree() && TrackCrush.eligible(cell, TrackCrushTier.GIANT)) {
				out[k] = w.block(b[0], b[1] + k, b[2], 1);
				changed = true;
			} else {
				out[k] = cell;
			}
		}
		return changed ? out : null;
	}

	/** 从墙脚 b 往上的一列方块事实：至多 {@link TrackCrush#COLUMN_MAX} 格，船世界外框顶 shipTop 以上的不算（NaN = 只看墙脚）。 */
	public static TrackCrushBlock[] column(TrackCrushWorld w, Set<Long> gone, int[] b, int[] d, double shipTop) {
		return column(w, gone, b, d, shipTop, TrackCrushTier.NORMAL);
	}

	/** 同上，GT-1 R2 按档次（列高 / 墙厚）。 */
	public static TrackCrushBlock[] column(TrackCrushWorld w, Set<Long> gone, int[] b, int[] d, double shipTop, TrackCrushTier tier) {
		TrackCrushBlock[] up = new TrackCrushBlock[tier.columnMax()];
		for (int k = 0; k < up.length; k++) {
			int y = b[1] + k;
			if (k > 0 && !(y < shipTop)) break;
			if (gone.contains(TrackCrush.key(b[0], y, b[2]))) break;
			int depth = thickness(w, gone, b[0], y, b[2], d, tier);
			up[k] = w.block(b[0], y, b[2], depth);
			// A floor running into the wall can look infinitely thick. Only bite its exposed front cell.
			if (tier == TrackCrushTier.GIANT && depth > tier.thickMax() && !up[k].terrain() && !up[k].tree()
					&& w.loaded(b[0] + d[0] * tier.thickMax(), y, b[2] + d[1] * tier.thickMax())) {
				up[k] = w.block(b[0], y, b[2], 1);
			}
			if (!TrackCrush.eligible(up[k], tier)) break;  // 不合格这一列就到它下面为止，再往上不用读
		}
		return up;
	}
}
