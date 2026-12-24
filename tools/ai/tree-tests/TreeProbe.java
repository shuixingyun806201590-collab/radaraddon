package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vehicle.tree.*;
import java.util.*;

/**
 * TC-1 碾树离线检查（tools/ai/test_track_tree.py 编译运行）：调生产纯 Java 类 TreeScan / TreeFell / TreeFallSim / TrackCrushPlan。
 * 方块世界 = {@link TreeTestWorld}（同时实现 TrackCrushWorld 与 TreeWorld，叶子距离照原版规则算）。
 */
public class TreeProbe {
	static int total = 0, bad = 0;

	static void check(boolean ok, String label) {
		total++;
		if (!ok) bad++;
		System.out.println((ok ? "T OK " : "T FAIL ") + label);
	}

	static String f(double v) { return String.format(Locale.ROOT, "%.3f", v); }

	public static void main(String[] a) {
		scan();
		decide();
		direction();
		sim();
		plan();
		touch();
		continent();
		perf();
		System.out.println("DONE " + total + " " + bad);
	}

	// V6 大陆：车头横跨 2×2 树干，负坐标方向的长横枝和树顶也会同时碰到巨履。
	static void continent() {
		int[] leafReads = {0};
		TreeTestWorld w = new TreeTestWorld(48) {
			@Override public int leafDistance(int x, int y, int z) {
				leafReads[0]++;
				return super.leafDistance(x, y, z);
			}
		};
		w.bigTree(0, 1, 5, 2, 24);
		for (int i = 1; i <= 5; i++) w.set(-i, 10, 5, TreeTestWorld.LOG);
		w.set(-5, 11, 5, TreeTestWorld.LOG);
		w.ball(-5, 12, 5, 2);
		TreeTouch touch = TreeTouch.of(w, List.of(new int[]{1, 3, 6}, new int[]{-5, 11, 5}, new int[]{-6, 12, 5}));
		check(touch.trunks().size() == 1 && Arrays.equals(touch.owner(), new int[]{0, 0, 0}),
				"V6 横枝、树冠和粗干归到同一树根（" + touch.trunks().size() + "）");
		TrackHullShape hull = TrackHullShape.of(new int[]{0, 1, 4, 1, 1, 4}, 0, 1, null, 0);
		WheelBodyState pose = new WheelBodyState(WheelVec.ZERO, WheelVec.ZERO, WheelFrame.IDENTITY,
				new WheelVec(0, 0, 8), WheelVec.ZERO, 40000);
		TrackCrushPlan p = TrackCrushPlan.plan(w, TrackCrushQueue.forShip(9701), 100, List.of(hit(1, 4.95, 8, 40000)),
				1_000_000_000L, 4.0, hull, pose, 1, 300);
		TrackCrushQueue.forget(9701);
		check(p.breaks.isEmpty() && p.fells.size() == 1 && p.fells.get(0).shape().logs == 102
				&& p.crushed == 1 && !p.held && p.impulse != null,
				"V6 宽车头推倒 24 高分枝粗树，仅计一次（held=" + p.held + "）");
		TreeShape full = TreeScan.scan(w, 0, 1, 5, TreeLimits.GIANT);
		leafReads[0] = 0;
		double speed = TreeScan.routeSpeed(w, 0, 1, 5, true, 600000, 600000);
		check(speed == TreeFell.minSpeed(full, 600000, 600000) && speed <= 2.75 && leafReads[0] == TreeScan.NATURAL_LEAVES_MIN,
				"V6 巨履 AI 需速与实车一致（" + f(speed) + " m/s），只验 " + leafReads[0] + " / " + full.leaves + " 片叶");
		check(TreeScan.routeSpeed(w, 0, 1, 5, false, 40000, 60000) > 2.75
				&& Double.isInfinite(TreeScan.routeSpeed(w, -5, 10, 5, true, 600000, 600000)),
				"V6 普通履带 AI 不冒进，悬空横枝不是树根");
		w.guard(-5, 11, 5);
		check(Double.isInfinite(TreeScan.routeSpeed(w, 0, 1, 5, true, 600000, 600000))
				&& TreeScan.scan(w, 1, 1, 6, TreeLimits.NORMAL).status == TreeShape.BLOCKED,
				"V6 末端分枝受保护，AI 不规划穿越，实际碰撞不推倒");
		TreeTestWorld border = TreeTestWorld.flat(40);
		border.oak(14, 1, 5, 12);
		border.set(15, 8, 5, TreeTestWorld.LOG);
		border.unloadChunkAt(16, 5);
		check(Double.isInfinite(TreeScan.routeSpeed(border, 14, 1, 5, false, 40000, 60000))
				&& TreeScan.scan(border, 14, 1, 5, TreeLimits.NORMAL).status == TreeShape.UNLOADED,
				"V6 横枝进入未加载区块时不推、不通行");
	}

	// ---------------- 识别 ----------------
	static void scan() {
		TreeTestWorld w = TreeTestWorld.flat(40);
		w.oak(0, 1, 0, 5);
		TreeShape s = TreeScan.scan(w, 0, 2, 0, TreeLimits.NORMAL);
		check(s.ok() && s.logs == 5 && s.girth == 1 && s.baseY == 1, "S1 橡树：认出 5 格树干、粗 1、树根 y=1（" + TreeShape.statusName(s.status) + " logs " + s.logs + " girth " + s.girth + "）");
		check(s.leaves >= 40, "S1 橡树树冠都算进来（" + s.leaves + " 片）");
		check(s.cells.length == s.size() * 4 && s.cells[3] == TreePart.LOG, "S1 树干排在前面");

		TreeTestWorld w2 = TreeTestWorld.flat(40);
		w2.bigTree(0, 1, 0, 2, 14);
		TreeShape s2 = TreeScan.scan(w2, 1, 1, 0, TreeLimits.NORMAL);
		check(s2.ok() && s2.girth == 4 && s2.logs == 56, "S2 2×2 巨树：粗 4、56 格树干（" + s2.girth + " / " + s2.logs + "）");

		TreeTestWorld w3 = TreeTestWorld.flat(40);
		for (int x = -2; x <= 2; x++) for (int y = 1; y <= 3; y++) w3.set(x, y, 0, TreeTestWorld.LOG);
		check(TreeScan.scan(w3, 0, 1, 0, TreeLimits.NORMAL).status == TreeShape.NOT_NATURAL, "S3 原木墙（无树叶）：不是树，照碾墙");
		for (int x = -2; x <= 2; x++) w3.set(x, 4, 0, TreeTestWorld.LEAF_KEPT);
		check(TreeScan.scan(w3, 0, 1, 0, TreeLimits.NORMAL).status == TreeShape.NOT_NATURAL, "S3 原木墙顶上玩家放的树叶：仍不是树");

		// 两棵相邻橡树，树冠连在一起：各认各的叶子
		TreeTestWorld w4 = TreeTestWorld.flat(40);
		w4.oak(0, 1, 0, 5);
		w4.oak(4, 1, 0, 5);
		w4.updateLeafDistance();
		TreeShape a1 = TreeScan.scan(w4, 0, 1, 0, TreeLimits.NORMAL), b1 = TreeScan.scan(w4, 4, 1, 0, TreeLimits.NORMAL);
		boolean stole = false;
		for (int i = 0; i + 3 < a1.cells.length; i += 4) if (a1.cells[i] >= 3 && a1.cells[i + 3] == TreePart.LEAF) stole = true;
		check(a1.ok() && b1.ok() && a1.logs == 5 && b1.logs == 5 && !stole, "S4 两棵树冠相连：树干各 5 格，A 不拿离 B 更近的叶子");

		TreeTestWorld w5 = TreeTestWorld.flat(40);
		w5.oak(0, 1, 0, 5);
		w5.unloadChunkAt(0, 0);
		check(TreeScan.scan(w5, 0, 1, 0, TreeLimits.NORMAL).status == TreeShape.UNLOADED, "S5 树在没加载的区块：不认（不为它加载）");
		TreeTestWorld w5b = TreeTestWorld.flat(40);
		w5b.oak(14, 1, 0, 5);   // 树冠伸到 x = 16 的区块
		w5b.unloadChunkAt(16, 0);
		w5b.unloadChunkAt(16, -1);
		TreeShape s5b = TreeScan.scan(w5b, 14, 1, 0, TreeLimits.NORMAL);
		boolean outside = false;
		for (int i = 0; i + 3 < s5b.cells.length; i += 4) if (s5b.cells[i] >= 16) outside = true;
		check(s5b.ok() && !outside, "S5 树冠一部分在没加载的区块：那部分留着，树照倒（" + TreeShape.statusName(s5b.status) + " outside " + outside + "）");

		TreeTestWorld w6 = TreeTestWorld.flat(40);
		w6.oak(0, 1, 0, 5);
		w6.guard(0, 3, 0);
		check(TreeScan.scan(w6, 0, 1, 0, TreeLimits.NORMAL).status == TreeShape.BLOCKED, "S6 有一截树干受保护：整棵不动");

		TreeTestWorld w7 = TreeTestWorld.flat(40);
		for (int y = 1; y <= 30; y++) for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) w7.set(x, y, z, TreeTestWorld.LOG);
		w7.ball(1, 31, 1, 3);
		w7.updateLeafDistance();
		check(TreeScan.scan(w7, 0, 1, 0, TreeLimits.NORMAL).status == TreeShape.TOO_BIG, "S7 480 格树干的 4×4 巨树：普通档超上限");
		check(TreeScan.scan(w7, 0, 1, 0, TreeLimits.GIANT).ok(), "S7 同一棵：巨型档认得出");

		TreeTestWorld w8 = TreeTestWorld.flat(40);
		w8.oak(0, 1, 0, 5);
		w8.set(1, 2, 0, TreeTestWorld.VINE);
		w8.set(1, 1, 0, TreeTestWorld.VINE);
		TreeShape s8 = TreeScan.scan(w8, 0, 1, 0, TreeLimits.NORMAL);
		check(s8.ok() && s8.attached == 2, "S8 树干上的藤蔓（一串 2 格）随树走（" + s8.attached + "）");

		// 林子里树枝搭到邻树：各自只认自己树根那一棵（真机 3 格间距林子：几棵连成一块、粗细超限推不动）
		TreeTestWorld w11 = TreeTestWorld.flat(40);
		w11.oak(0, 1, 0, 6);
		w11.oak(4, 1, 0, 6);
		for (int x = 1; x <= 3; x++) w11.set(x, 5, 0, TreeTestWorld.LOG);
		w11.updateLeafDistance();
		TreeShape a11 = TreeScan.scan(w11, 0, 1, 0, TreeLimits.NORMAL), b11 = TreeScan.scan(w11, 4, 1, 0, TreeLimits.NORMAL);
		boolean overlap = false;
		for (int i = 0; i + 3 < a11.cells.length; i += 4) if (a11.cells[i + 3] == TreePart.LOG && b11.contains(a11.cells[i], a11.cells[i + 1], a11.cells[i + 2])) overlap = true;
		check(a11.ok() && b11.ok() && a11.girth == 1 && b11.girth == 1 && a11.logs + b11.logs == 15 && !overlap && !a11.contains(4, 1, 0) && !b11.contains(0, 1, 0),
				"S11 树枝把两棵树连成一块：各认各的（粗 " + a11.girth + " / " + b11.girth + "，树干 " + a11.logs + " + " + b11.logs + " = 15，不重叠）");

		// 审查 H1：人造原木结构贴着天然树叶不是树（原版树叶距离对任何原木都算）
		TreeTestWorld w12 = TreeTestWorld.flat(40);
		w12.oak(0, 1, 0, 5);
		for (int x = 2; x <= 9; x++) for (int y = 1; y <= 3; y++) w12.set(x, y, 2, TreeTestWorld.LOG);   // 8×3 栅栏，树冠 (2, 3..4, 2) 一带贴着
		w12.updateLeafDistance();
		TreeShape f12 = TreeScan.scan(w12, 5, 1, 2, TreeLimits.NORMAL), g12 = TreeScan.scan(w12, 5, 1, 2, TreeLimits.GIANT);
		check(f12.status == TreeShape.NOT_NATURAL && g12.status == TreeShape.NOT_NATURAL,
				"S12 8×3 原木栅栏贴着橡树树冠：普通 / 巨型档都不是树（" + TreeShape.statusName(f12.status) + " / " + TreeShape.statusName(g12.status) + "）");
		check(TreeScan.scan(w12, 0, 1, 0, TreeLimits.NORMAL).ok(), "S12 旁边那棵橡树照样是树");
		TreeTestWorld w13 = TreeTestWorld.flat(40);
		for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) for (int y = 1; y <= 3; y++)
			if (x == 0 || x == 4 || z == 0 || z == 4) w13.set(x, y, z, TreeTestWorld.LOG);   // 5×5 空心木屋
		w13.ball(2, 5, 2, 3);
		w13.updateLeafDistance();
		check(TreeScan.scan(w13, 0, 1, 2, TreeLimits.GIANT).status == TreeShape.NOT_NATURAL, "S13 空心原木屋顶上一团天然树叶：巨型档也不是树");
		TreeTestWorld w14 = TreeTestWorld.flat(40);
		w14.oak(0, 1, 0, 5);
		for (int x = 3; x <= 6; x++) w14.set(x, 1, 0, TreeTestWorld.LOG);   // 横放的原木（倒木装饰）贴着树冠下
		w14.set(3, 2, 0, TreeTestWorld.LEAF);
		w14.set(4, 2, 0, TreeTestWorld.LEAF);
		w14.set(5, 2, 0, TreeTestWorld.LEAF);
		w14.set(6, 2, 0, TreeTestWorld.LEAF);
		w14.updateLeafDistance();
		check(TreeScan.scan(w14, 4, 1, 0, TreeLimits.NORMAL).status == TreeShape.NOT_NATURAL, "S14 横放 4 格原木上盖着天然树叶：不是树");

		check(TreeScan.scan(w, 0, 0, 0, TreeLimits.NORMAL).status == TreeShape.NOT_LOG, "S9 碰到的不是树干：not_log");
		int[] tr = TreeScan.trunkOf(w, 2, 4, 0);
		check(tr != null && tr[0] == 0 && tr[2] == 0, "S10 树叶 → 它挂的树干（巨型履带车身先碰树冠）");
		check(TreeScan.trunkOf(w, 0, 0, 0) == null, "S10 不是树叶 → null");
	}

	// ---------------- 判定 ----------------
	static TreeShape shapeOf(int girth, int logs) {
		TreeTestWorld w = TreeTestWorld.flat(60);
		if (girth == 1) w.oak(0, 1, 0, logs);
		else {
			int side = (int) Math.round(Math.sqrt(girth));
			w.bigTree(0, 1, 0, side, logs / girth);
		}
		return TreeScan.scan(w, 0, 1, 0, TreeLimits.GIANT);
	}

	static void decide() {
		TreeShape oak = shapeOf(1, 5);
		double c = TreeFell.cost(oak);
		check(Math.abs(c - 4000 * 1 * (1 + 5 / 8.0)) < 1e-6, "D1 橡树代价 6.5 kJ（" + f(c) + "）");
		double m = 20000;
		check(!TreeFell.decide(oak, m, 0.7, 60000, 4).fell(), "D1 20 t 橡树 0.7 m/s 推不倒");
		TreeVerdict v = TreeFell.decide(oak, m, 1.0, 60000, 4);
		check(v.fell() && Math.abs(v.remaining() - Math.sqrt(1.0 - 2 * c / m)) < 1e-9, "D1 20 t 橡树 1.0 m/s 推倒，剩 √(u² − 2C/m) = " + f(v.remaining()));
		check(!TreeFell.decide(oak, m, 0.5, 60000, 4).fell() && !TreeFell.decide(oak, 1e9, 0.5, 60000, 4).fell(), "D2 0.5 m/s（门槛）多重都不推");
		TreeShape dark = shapeOf(4, 32);
		check(dark.girth == 4, "D3 2×2 树粗 4");
		check(!TreeFell.decide(dark, m, 3.0, 60000, 4).fell() && TreeFell.decide(dark, m, 4.5, 60000, 4).fell(),
				"D3 20 t 2×2 深色橡木：3 m/s 不倒、4.5 m/s 倒（门槛 " + f(TreeFell.minSpeed(dark, m, 60000)) + "）");
		check(TreeFell.decide(dark, 60000, 2.6, 60000, 4).fell() && !TreeFell.decide(dark, 60000, 2.0, 60000, 4).fell(),
				"D3 60 t 同一棵 2.6 m/s 就倒（重车）");
		check(!TreeFell.decide(dark, 200000, 2.2, 60000, 4).fell(), "D3 车重按档次上限 60 t 算（200 t 2.2 m/s 不倒）");
		TreeShape jungle = shapeOf(4, 152);
		check(!TreeFell.decide(jungle, m, 7.0, 60000, 4).fell() && TreeFell.decide(jungle, m, 8.5, 60000, 4).fell(),
				"D4 20 t 丛林巨树（152 格）7 m/s 不倒、8.5 倒（门槛 " + f(TreeFell.minSpeed(jungle, m, 60000)) + "）");
		check(TreeFell.decide(jungle, 728000, 1.6, 600000, 16).fell(), "D4 巨型履带 728 t 1.6 m/s 推倒丛林巨树");
		TreeShape fat = shapeOf(9, 90);
		check(fat.girth == 9 && !TreeFell.decide(fat, 60000, 100, 60000, TreeFell.GIRTH_MAX).fell(), "D5 3×3 粗的树普通履带永远推不倒");
		check(TreeFell.decide(fat, 728000, 3.0, 600000, TreeFell.GIRTH_MAX_GIANT).fell(), "D5 同一棵巨型履带 3 m/s 推倒");
		check(TreeFell.decide(null, m, 9, 60000, 4).reason().startsWith("shape_"), "D6 没认出树：不倒");
		double big = TreeFell.cost(shapeOf(1, 25));
		check(big > c && TreeFell.cost(dark) > big, "D7 代价随树干格数 / 粗细单调涨");
	}

	// ---------------- 倒向 / 支点 ----------------
	static void direction() {
		double[] d = TreeFell.direction(0, 3, 0.5, 4.95, 0.5, 5.5);
		check(Math.abs(d[0]) < 1e-12 && Math.abs(d[1] - 1) < 1e-12, "R1 正撞：顺着车速倒（+z）");
		double[] l = TreeFell.direction(0, 3, 0.1, 4.95, 0.5, 5.5);   // 接触点在树干左边（x 小）→ 树往 +x 偏
		double ang = Math.toDegrees(Math.atan2(l[0], l[1]));
		check(l[0] > 0 && ang > 5 && ang <= 25.0, "R2 擦着树干一侧：往另一侧偏 " + f(ang) + "°（≤ 25°）");
		double[] far = TreeFell.direction(0, 3, -3.0, 4.95, 0.5, 5.5);
		check(Math.toDegrees(Math.atan2(far[0], far[1])) <= 24.3, "R2 偏移封顶 1 格（≤ 24.3°）");
		check(TreeFell.direction(0, 0, 0, 0, 0, 0) == null, "R3 速度 0：没有倒向");
		TreeShape oak = shapeOf(1, 5);
		double[] p = TreeFell.pivot(oak, 0, 1);
		check(Math.abs(p[2] - (oak.cz + 0.5)) < 1e-9 && Math.abs(p[0] - oak.cx) < 1e-9 && p[1] == oak.baseY, "R4 支点 = 树根朝倒向那侧的底边");
		TreeShape dark = shapeOf(4, 32);
		double[] p2 = TreeFell.pivot(dark, 1, 0);
		check(Math.abs(p2[0] - (dark.cx + 1.0)) < 1e-9, "R4 2×2 树支点在外侧底边（中心 + 1）");
	}

	// ---------------- 倒下的动力学 / 落地 ----------------
	static TreeFallSim simOf(TreeTestWorld w, TreeShape s, double dx, double dz, double push, int[] originOut) {
		double[] pv = TreeFell.pivot(s, dx, dz);
		int ox = (int) Math.floor(pv[0]), oy = (int) Math.floor(pv[1]), oz = (int) Math.floor(pv[2]);
		int[] rel = new int[s.cells.length];
		for (int i = 0; i + 3 < s.cells.length; i += 4) {
			rel[i] = s.cells[i] - ox;
			rel[i + 1] = s.cells[i + 1] - oy;
			rel[i + 2] = s.cells[i + 2] - oz;
			rel[i + 3] = s.cells[i + 3];
		}
		originOut[0] = ox;
		originOut[1] = oy;
		originOut[2] = oz;
		return new TreeFallSim(rel, pv[0] - ox, pv[1] - oy, pv[2] - oz, dx, dz, push);
	}

	/** 照服务端实体那样逐 tick 判落地，返回 {落地 tick, 落地角}；树从世界里拿掉后再判。 */
	static double[] land(TreeTestWorld w, TreeShape s, TreeFallSim sim, int[] o) {
		for (int i = 0; i + 3 < s.cells.length; i += 4) w.set(s.cells[i], s.cells[i + 1], s.cells[i + 2], TreeTestWorld.AIR);
		for (int t = 1; t <= TreeFallSim.MAX_TICKS; t++) {
			double th = sim.thetaAt(t), prev = sim.thetaAt(t - 1);
			if (sim.hits(w, o[0], o[1], o[2], th)) return new double[]{t, sim.landAngle(w, o[0], o[1], o[2], prev, th)};
			if (t >= sim.fallTicks()) return new double[]{t, th};
		}
		return new double[]{-1, Double.NaN};
	}

	static void sim() {
		TreeTestWorld w = TreeTestWorld.flat(40);
		w.oak(0, 1, 0, 5);
		TreeShape s = TreeScan.scan(w, 0, 1, 0, TreeLimits.NORMAL);
		int[] o = new int[3];
		TreeFallSim sim = simOf(w, s, 0, 1, TreeFell.omega0(1.5, 0.8), o);
		boolean mono = true;
		for (int t = 1; t <= sim.fallTicks(); t++) if (sim.thetaAt(t) < sim.thetaAt(t - 1)) mono = false;
		check(mono, "F1 角度逐 tick 单调增（倒的过程中不回弹）");
		double[] l = land(w, s, sim, o);
		double sec = l[0] * 0.05, deg = Math.toDegrees(l[1]);
		check(l[0] > 0 && sec >= 1.0 && sec <= 4.0, "F2 橡树平地上 " + f(sec) + " s 倒地（1–4 s）");
		check(deg >= 86 && deg <= 96, "F2 平地落地角 " + f(deg) + "°（≈ 90°，不插进地）");
		double[] tip = sim.at(0, 0, new double[3]);
		int top = 0;
		for (int i = 0; i < sim.size(); i++) if (sim.part(i) == TreePart.LOG && s.cells[i * 4 + 1] > s.cells[top * 4 + 1]) top = i;
		double[] p = sim.at(top, l[1], new double[3]);
		check(p[2] > 3.5 && Math.abs(p[0] - 0.5) < 0.6, "F3 树梢倒在倒向（+z）那边（树干顶落在 z " + f(p[2] + o[2]) + "）");
		check(p[1] + o[1] >= 0.95 && p[1] + o[1] <= 1.6, "F3 躺在地面上（树干顶格中心 y " + f(p[1] + o[1]) + "）");
		TreeFallSim again = simOf(w, s, 0, 1, TreeFell.omega0(1.5, 0.8), new int[3]);
		boolean same = again.fallTicks() == sim.fallTicks();
		for (int t = 0; t <= sim.fallTicks() && same; t++) same = again.thetaAt(t) == sim.thetaAt(t);
		check(same, "F4 同一份输入角度表逐 tick 完全相同（服务端 / 客户端各算一遍对得上）");

		// 前面 3 格处一堵 3 格高的石墙：砸在墙上，落地角小于 60°
		TreeTestWorld wb = TreeTestWorld.flat(40);
		wb.oak(0, 1, 0, 5);
		for (int x = -3; x <= 3; x++) for (int y = 1; y <= 3; y++) wb.set(x, y, 3, TreeTestWorld.STONE);
		TreeShape sb = TreeScan.scan(wb, 0, 1, 0, TreeLimits.NORMAL);
		TreeFallSim simb = simOf(wb, sb, 0, 1, 0.5, o);
		double[] lb = land(wb, sb, simb, o);
		check(Math.toDegrees(lb[1]) < 60 && Math.toDegrees(lb[1]) > 15, "F5 砸在 3 格外的石墙上：落地角 " + f(Math.toDegrees(lb[1])) + "°");
		// 前面是另一棵树的树冠（只有树叶）：穿过去，照样倒到地上
		TreeTestWorld wl = TreeTestWorld.flat(40);
		wl.oak(0, 1, 0, 5);
		wl.ball(0, 4, 7, 2);
		TreeShape sl = TreeScan.scan(wl, 0, 1, 0, TreeLimits.NORMAL);
		TreeFallSim siml = simOf(wl, sl, 0, 1, 0.5, o);
		double[] ll = land(wl, sl, siml, o);
		check(Math.toDegrees(ll[1]) > 85, "F6 树叶挡不住倒下的树（穿过邻树树冠，落地角 " + f(Math.toDegrees(ll[1])) + "°）");
		// 往下坡倒：落地角 > 90°，封顶 112°
		TreeTestWorld wd = TreeTestWorld.flat(40);
		for (int x = -8; x <= 8; x++) for (int z = 1; z <= 20; z++) for (int y = 0; y >= -10; y--) wd.set(x, y, z, TreeTestWorld.AIR);
		wd.oak(0, 1, 0, 5);
		TreeShape sd = TreeScan.scan(wd, 0, 1, 0, TreeLimits.NORMAL);
		TreeFallSim simd = simOf(wd, sd, 0, 1, 0.5, o);
		double[] ld = land(wd, sd, simd, o);
		check(Math.toDegrees(ld[1]) > 95 && Math.toDegrees(ld[1]) <= 112.0001, "F7 朝坑倒：倒过 90°（" + f(Math.toDegrees(ld[1])) + "°），封顶 112°");
		// 质心在支点后面、车推得很慢：也能翻过去（不立着卡住）
		TreeTestWorld wk = TreeTestWorld.flat(40);
		wk.bigTree(0, 1, 0, 2, 12);
		TreeShape sk = TreeScan.scan(wk, 0, 1, 0, TreeLimits.NORMAL);
		TreeFallSim simk = simOf(wk, sk, -1, 0, 0.0, o);
		double[] lk = land(wk, sk, simk, o);
		check(lk[0] > 0 && Math.toDegrees(lk[1]) > 85 && lk[0] * 0.05 < 8, "F8 2×2 巨树初速 0：照样翻过去（" + f(lk[0] * 0.05) + " s，"
				+ f(Math.toDegrees(lk[1])) + "°）");
		check(TreeFallSim.bounce(2.0, 0) == 0 && TreeFallSim.bounce(2.0, 3) > 0 && TreeFallSim.bounce(2.0, 20) == 0
				&& TreeFallSim.bounce(100, 3) <= Math.toRadians(4.0) + 1e-12, "F9 落地回弹：起落一下、封顶 4°、14 tick 内结束");
	}

	// ---------------- 碾压判定接线（TrackCrushPlan） ----------------
	static TrackCrushCandidate hit(double x, double z, double u, double mass) {
		WheelVec p = new WheelVec(x, 1.3, z), n = new WheelVec(0, 0, -1), v = new WheelVec(0, 0, u);
		int[] c = TrackCrush.cell(p, n);
		return new TrackCrushCandidate(c[0], c[1], c[2], p, n, v, u, mass, 1_000_000_000L);
	}

	static void plan() {
		long ship = 9001;
		TreeTestWorld w = TreeTestWorld.flat(40);
		w.oak(0, 1, 5, 5);
		TrackCrushQueue q = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p = TrackCrushPlan.plan(w, q, 100, List.of(hit(0.5, 4.95, 3.0, 20000)), 1_000_000_000L, 4.0, null, null, 3);
		check(p.breaks.isEmpty() && p.fells.size() == 1, "P1 履带 3 m/s 撞橡树：不拆半截树干（breaks " + p.breaks.size() + "），整棵进倒树（fells " + p.fells.size() + "）");
		if (!p.fells.isEmpty()) {
			TreeFall f = p.fells.get(0);
			check(f.shape().logs == 5 && Math.abs(f.dirZ() - 1) < 1e-9, "P1 倒向 = 车速方向（+z），整棵 5 格树干");
			double want = Math.sqrt(9.0 - 2 * f.cost() / 20000);
			check(p.impulse != null && Math.abs(p.impulse[5] - want) < 1e-9, "P1 车速扣掉推树的能量：剩 " + f(p.impulse == null ? -1 : p.impulse[5]) + " = " + f(want));
			check(p.crushed == 1 && !p.held, "P1 算作碾开（下一 tick 车轮重采地形条带）");
		}
		TrackCrushQueue.forget(ship);

		TreeTestWorld w2 = TreeTestWorld.flat(40);
		w2.bigTree(0, 1, 5, 2, 8);
		TrackCrushQueue q2 = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p2 = TrackCrushPlan.plan(w2, q2, 100, List.of(hit(0.5, 4.95, 1.5, 20000)), 1_000_000_000L, 4.0, null, null, 3);
		check(p2.breaks.isEmpty() && p2.fells.isEmpty() && p2.held && p2.impulse == null, "P2 1.5 m/s 撞 2×2 巨树：推不倒、也不拆树干（被顶住）");
		TrackCrushPlan p2b = TrackCrushPlan.plan(w2, q2, 101, List.of(hit(0.5, 4.95, 6.0, 20000)), 1_000_000_000L, 4.0, null, null, 3);
		check(p2b.fells.isEmpty() && p2b.held, "P2 同一棵刚判过（冷却 20 tick 内）不再判");
		TrackCrushPlan p2c = TrackCrushPlan.plan(w2, q2, 130, List.of(hit(0.5, 4.95, 6.0, 20000)), 1_000_000_000L, 4.0, null, null, 3);
		check(p2c.fells.size() == 1, "P2 冷却过后 6 m/s 推倒");
		TrackCrushQueue.forget(ship);

		TreeTestWorld w3 = TreeTestWorld.flat(40);
		for (int y = 1; y <= 2; y++) w3.set(0, y, 5, TreeTestWorld.LOG);
		TrackCrushQueue q3 = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p3 = TrackCrushPlan.plan(w3, q3, 100, List.of(hit(0.5, 4.95, 3.0, 20000)), 1_000_000_000L, 4.0, null, null, 3);
		check(p3.fells.isEmpty() && p3.breaks.size() == 2, "P3 两格高原木桩（没有树叶）：照碾墙规则拆（" + p3.breaks.size() + " 格）");
		TrackCrushQueue.forget(ship);

		TreeTestWorld w4 = TreeTestWorld.flat(40);
		w4.oak(0, 1, 5, 5);
		TrackCrushQueue q4 = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p4 = TrackCrushPlan.plan(w4, q4, 100, List.of(hit(0.5, 4.95, 3.0, 20000)), 1_000_000_000L, 4.0, null, null, 0);
		check(p4.fells.isEmpty() && p4.breaks.isEmpty() && p4.held, "P4 全服推树预算用完：这一 tick 不推、不拆树干");
		TrackCrushPlan p4b = TrackCrushPlan.plan(w4, q4, 101, List.of(hit(0.5, 4.95, 3.0, 20000)), 1_000_000_000L, 4.0, null, null, 3);
		check(p4b.fells.size() == 1, "P4 预算回来的下一 tick 照推（预算不够时不冷却）");
		TrackCrushQueue.forget(ship);

		// 同一 tick 两条履带各撞一棵树、外加一段单层石砖墙
		TreeTestWorld w5 = TreeTestWorld.flat(40);
		w5.oak(-3, 1, 5, 5);
		w5.oak(4, 1, 5, 5);
		w5.set(1, 1, 5, TreeTestWorld.BRICK);
		w5.set(1, 2, 5, TreeTestWorld.BRICK);
		TrackCrushQueue q5 = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p5 = TrackCrushPlan.plan(w5, q5, 100, List.of(hit(-2.5, 4.95, 3.0, 20000), hit(4.5, 4.95, 3.0, 20000), hit(1.5, 4.95, 3.0, 20000)),
				1_000_000_000L, 4.0, null, null, 3);
		check(p5.fells.size() == 2 && p5.breaks.size() == 2, "P5 两棵树 + 一段薄墙同 tick：两棵倒、墙照碾（fells " + p5.fells.size() + " breaks " + p5.breaks.size() + "）");
		TrackCrushQueue.forget(ship);

		// 审查 M3：墙规则会碾开、树规则推不倒 → 不拆（"推不倒当墙"的改动会被抓住）
		TreeTestWorld w7 = TreeTestWorld.flat(60);
		w7.bigTree(0, 1, 5, 2, 20);
		TrackCrushQueue q7 = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p7 = TrackCrushPlan.plan(w7, q7, 100, List.of(hit(0.5, 4.95, 3.0, 60000)), 1_000_000_000L, 4.0, null, null, 3);
		double wallNeed = Math.sqrt(2 * 3 * 2.0 * 1.0 * TrackCrush.J_PER_KG * TrackCrush.REF_MASS / 60000);
		check(p7.fells.isEmpty() && p7.breaks.isEmpty() && p7.held, "P7 60 t 3 m/s 撞 80 格 2×2 巨树：墙规则 " + f(wallNeed) + " m/s 就碾得开，树要 "
				+ f(TreeFell.minSpeed(TreeScan.scan(w7, 0, 1, 5, TreeLimits.NORMAL), 60000, 60000)) + " → 不倒也不拆（breaks " + p7.breaks.size() + "）");
		TrackCrushQueue.forget(ship);
		// 审查 M3：一次判定里三棵树、预算 2 → 只推两棵，第三棵不冷却、下一 tick 推
		TreeTestWorld w8 = TreeTestWorld.flat(60);
		w8.oak(-6, 1, 5, 5);
		w8.oak(0, 1, 5, 5);
		w8.oak(6, 1, 5, 5);
		TrackCrushQueue q8 = TrackCrushQueue.forShip(ship);
		List<TrackCrushCandidate> three = List.of(hit(-5.5, 4.95, 3.0, 20000), hit(0.5, 4.95, 3.0, 20000), hit(6.5, 4.95, 3.0, 20000));
		TrackCrushPlan p8 = TrackCrushPlan.plan(w8, q8, 100, three, 1_000_000_000L, 4.0, null, null, 2);
		check(p8.fells.size() == 2 && p8.held && p8.breaks.isEmpty(), "P8 三棵树预算 2：推两棵、第三棵这一 tick 顶着（fells " + p8.fells.size() + "）");
		Set<Long> gone8 = new HashSet<>();
		for (TreeFall f8 : p8.fells) for (int i = 0; i + 3 < f8.shape().cells.length; i += 4) {
			w8.set(f8.shape().cells[i], f8.shape().cells[i + 1], f8.shape().cells[i + 2], TreeTestWorld.AIR);
		}
		TrackCrushPlan p8b = TrackCrushPlan.plan(w8, q8, 101, three, 1_000_000_000L, 4.0, null, null, 2);
		check(p8b.fells.size() == 1, "P8 下一 tick 第三棵照推（没被冷却）");
		TrackCrushQueue.forget(ship);
		// 审查 L2：格数预算——剩余 > 0 才认下一棵，认了扣整棵（一次至多超一棵）
		TreeTestWorld w10 = TreeTestWorld.flat(60);
		w10.oak(-6, 1, 5, 5);
		w10.oak(0, 1, 5, 5);
		w10.oak(6, 1, 5, 5);
		TrackCrushQueue q10 = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p10 = TrackCrushPlan.plan(w10, q10, 100, three, 1_000_000_000L, 4.0, null, null, 3, 10);
		check(p10.fells.size() == 1 && p10.held, "P10 格数预算 10（不到一棵）：照推第一棵、后两棵这一 tick 顶着（fells " + p10.fells.size() + "）");
		TrackCrushPlan p10b = TrackCrushPlan.plan(w10, q10, 101, three, 1_000_000_000L, 4.0, null, null, 3, 0);
		check(p10b.fells.isEmpty() && p10b.breaks.isEmpty(), "P10 格数预算 0：一棵也不认、也不拆树干");
		TrackCrushQueue.forget(ship);
		// 审查 H1：贴着树冠的原木栅栏照碾墙（基线行为），不当成推不倒的树
		TreeTestWorld w9 = TreeTestWorld.flat(40);
		w9.oak(-3, 1, 7, 5);
		for (int x = -1; x <= 6; x++) for (int y = 1; y <= 3; y++) w9.set(x, y, 5, TreeTestWorld.LOG);
		w9.updateLeafDistance();
		TrackCrushQueue q9 = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p9 = TrackCrushPlan.plan(w9, q9, 100, List.of(hit(0.5, 4.95, 3.0, 20000)), 1_000_000_000L, 4.0, null, null, 3);
		check(p9.fells.isEmpty() && p9.breaks.size() == 3 && !p9.held, "P9 8×3 原木栅栏挨着树冠：照碾墙拆 3 格（基线同），不当树（breaks " + p9.breaks.size() + "）");
		TrackCrushQueue.forget(ship);

		TreeTestWorld w6 = TreeTestWorld.flat(40);
		w6.oak(0, 1, 5, 5);
		w6.guard(0, 4, 5);
		TrackCrushQueue q6 = TrackCrushQueue.forShip(ship);
		TrackCrushPlan p6 = TrackCrushPlan.plan(w6, q6, 100, List.of(hit(0.5, 4.95, 3.0, 20000)), 1_000_000_000L, 4.0, null, null, 3);
		check(p6.fells.isEmpty() && p6.breaks.isEmpty() && p6.held, "P6 树干有一截受保护：整棵不动、不拆");
		TrackCrushQueue.forget(ship);
	}

	// ---------------- 巨型履带：碰到的格按树去重（审查 M2 / M3） ----------------
	static void touch() {
		TreeTestWorld w = TreeTestWorld.flat(40);
		w.oak(0, 1, 0, 5);
		w.oak(10, 1, 0, 5);
		w.ball(0, 3, 20, 1);   // 孤叶（附近没有原木）
		w.updateLeafDistance();
		List<int[]> cells = new ArrayList<>();
		cells.add(new int[]{0, 2, 0});          // A 树干
		for (int x = -2; x <= 2; x++) cells.add(new int[]{x, 3, 1});   // A 树叶（含 1 格贴树干的）
		cells.add(new int[]{11, 4, 0});         // B 树叶
		cells.add(new int[]{0, 3, 20});         // 孤叶
		cells.add(new int[]{5, 0, 5});          // 泥土
		TreeTouch t = TreeTouch.of(w, cells);
		int n = cells.size();
		boolean aOk = true;
		for (int i = 0; i < 6; i++) aOk &= t.owner()[i] == 0;
		check(t.trunks().size() == 2 && aOk && t.owner()[6] == 1 && t.owner()[n - 2] == -1 && t.owner()[n - 1] == -1,
				"G1 巨型车身碰到 A 的树干 + 5 片叶、B 的 1 片叶、孤叶、泥土：只认 2 棵（每棵识别一次），孤叶 / 泥土不属于树（" + t.trunks().size() + "）");
		int[] tb = t.trunks().get(1);
		check(tb[0] == 10 && tb[1] == 1 && tb[2] == 0, "G1 B 的树叶找到 B 的树根格 (10, 1, 0)");
		TreeTestWorld w2 = TreeTestWorld.flat(40);
		w2.bigTree(0, 1, 0, 2, 8);
		w2.updateLeafDistance();
		TreeTouch t2 = TreeTouch.of(w2, List.of(new int[]{1, 5, 1}, new int[]{0, 3, 0}, new int[]{1, 9, 1}, new int[]{-2, 9, 1}));
		check(t2.trunks().size() == 1 && Arrays.equals(t2.trunks().get(0), new int[]{0, 1, 0}), "G2 2×2 巨树四列 / 树冠碰到的格都归同一个树根格 (0, 1, 0)");
	}

	// ---------------- 性能（识别 + 判定 + 角度表，纯 Java 部分） ----------------
	static void perf() {
		TreeTestWorld w = TreeTestWorld.flat(200);
		int n = 0;
		for (int x = -90; x <= 90; x += 6) for (int z = -90; z <= 90; z += 6) {
			if (((x + z) / 6 & 3) == 0) w.bigTree(x, 1, z, 2, 10);
			else w.oak(x, 1, z, 4 + Math.floorMod(x * 7 + z * 13, 4));
			n++;
		}
		w.updateLeafDistance();
		long t0 = System.nanoTime();
		int cells = 0, ok = 0;
		for (int rep = 0; rep < 3; rep++) for (int x = -90; x <= 90; x += 6) for (int z = -90; z <= 90; z += 6) {
			TreeShape s = TreeScan.scan(w, x, 1, z, TreeLimits.NORMAL);
			if (!s.ok()) continue;
			ok++;
			cells += s.size();
			double[] pv = TreeFell.pivot(s, 0, 1);
			int[] rel = new int[s.cells.length];
			for (int i = 0; i < rel.length; i++) rel[i] = s.cells[i];
			new TreeFallSim(rel, pv[0], pv[1], pv[2], 0, 1, 0.5);
		}
		double per = (System.nanoTime() - t0) / 1e6 / Math.max(1, ok);
		System.out.println("M perf trees " + ok + " cells " + cells + " msPerTree " + f(per));
		check(ok == 3 * n && per < 2.0, "M1 识别 + 判定 + 角度表平均每棵 " + f(per) + " ms（< 2 ms；" + n + " 棵林子 ×3）");
	}
}
