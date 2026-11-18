package com.yourname.radaraddon.vehicle.wheel;

import java.lang.reflect.*;
import java.util.*;

/**
 * TC-1 回归（只用 TC-1 前就有的 API，能对旧代码编译）：20 t 履带 3 m/s 正撞一棵天然橡树（5 格树干 + 树冠）。
 * 要求：碾压判定不拆半截树干（拆了上面的树干和树冠就悬在半空），整棵树交倒树（TrackCrushPlan.fells 一棵）。
 * 世界用 Proxy 实现 TrackCrushWorld（有 TreeWorld 接口时一起实现），旧代码没有 TreeWorld 也能编译运行。
 */
public class TreeRegressionProbe {
	static final Map<Long, Integer> W = new HashMap<>();   // 1 = 原木 2 = 树叶 3 = 泥土
	static int get(int x, int y, int z) {
		Integer v = W.get(TrackCrush.key(x, y, z));
		return v != null ? v : y <= 0 ? 3 : 0;
	}

	public static void main(String[] a) throws Exception {
		for (int y = 1; y <= 5; y++) W.put(TrackCrush.key(0, y, 5), 1);
		for (int dy = 3; dy <= 6; dy++) for (int dx = -2; dx <= 2; dx++) for (int dz = 3; dz <= 7; dz++)
			if (get(dx, dy, dz) == 0 && Math.abs(dx) + Math.abs(dz - 5) <= (dy < 5 ? 3 : 1)) W.put(TrackCrush.key(dx, dy, dz), 2);
		List<Class<?>> ifs = new ArrayList<>(List.of(TrackCrushWorld.class));
		try { ifs.add(Class.forName("com.yourname.radaraddon.vehicle.tree.TreeWorld")); } catch (ClassNotFoundException e) { System.out.println("（旧代码：没有 TreeWorld）"); }
		InvocationHandler h = (proxy, m, args) -> {
			int x = args == null ? 0 : (Integer) args[0], y = args == null ? 0 : (Integer) args[1], z = args == null ? 0 : (Integer) args[2];
			int k = get(x, y, z);
			switch (m.getName()) {
				case "loaded": return true;
				case "solid": case "ground": return k != 0 && !(m.getName().equals("ground") && k == 2);
				case "top": return k != 0 ? 1.0 : 0.0;
				case "block": return new TrackCrushBlock(true, false, k == 0, false, false, k != 0, k == 1 ? 2.0 : k == 2 ? 0.2 : 0.5, (Integer) args[3], k == 3, false, k == 1);
				case "part": return k == 0 ? 0 : k == 1 ? 1 : k == 2 ? 2 : 5;
				case "leafDistance": return k == 2 ? 1 + Math.min(5, Math.abs(x) + Math.abs(z - 5) + Math.max(0, y - 5)) : 7;
				case "blocked": return false;
				default: throw new UnsupportedOperationException(m.getName());
			}
		};
		TrackCrushWorld w = (TrackCrushWorld) Proxy.newProxyInstance(TreeRegressionProbe.class.getClassLoader(), ifs.toArray(new Class<?>[0]), h);
		int bad = 0;
		for (double u : new double[]{3.0, 6.0}) {
			WheelVec p = new WheelVec(0.5, 1.3, 4.95), n = new WheelVec(0, 0, -1), v = new WheelVec(0, 0, u);
			int[] c = TrackCrush.cell(p, n);
			TrackCrushCandidate cand = new TrackCrushCandidate(c[0], c[1], c[2], p, n, v, u, 20000.0, 1_000_000_000L);
			TrackCrushPlan plan = TrackCrushPlan.plan(w, TrackCrushQueue.forShip(77 + (long) u), 100, List.of(cand), 1_000_000_000L, 4.0, null, null);
			int logsBroken = 0;
			for (int[] b : plan.breaks) if (get(b[0], b[1], b[2]) == 1) logsBroken++;
			int fells = -1;
			try { fells = ((List<?>) TrackCrushPlan.class.getField("fells").get(plan)).size(); } catch (NoSuchFieldException e) { }
			boolean ok1 = logsBroken == 0, ok2 = fells == 1 && !plan.held;
			if (!ok1) bad++;
			if (!ok2) bad++;
			System.out.println((ok1 ? "T OK " : "T FAIL ") + "REG " + u + " m/s 撞细橡树：不拆半截树干（拆了 " + logsBroken + " 格原木"
					+ (logsBroken > 0 ? "，上面 " + (5 - logsBroken) + " 格树干 + 树冠悬空" : "") + "）");
			System.out.println((ok2 ? "T OK " : "T FAIL ") + "REG " + u + " m/s 撞细橡树：整棵倒、车不被挡住（fells = " + fells + "，held = " + plan.held + "）");
		}
		System.out.println("DONE 4 " + bad);
	}
}
