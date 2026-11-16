package com.yourname.radaraddon.vehicle.wheel;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * WP-1 P4 逐位相同对拍台架（离线，纯类；由 tools/ai/test_wheel_ground_exact.py 编译运行）：生产 {@link WheelGround} 对冻结的基线
 * {@link WheelGroundBase}（bd547ad0 原样，只改类名），同一输入下 WheelContact 的每个字段 / closest 的 4 个返回值 / 二分判据 / 采样结果逐个用
 * {@link Double#doubleToRawLongBits} 比。参数：seed、接触用例数（contact 调用次数）。
 */
public class WheelGroundExactProbe {
	static long nContact, nContactHit, nContactJam, nContactCap, nExc;
	static long nClosest, nTieSens, nWindowed, nGroundPairs, nUnordered, nSampleCmp, nHeightAt, nReal, nRealUnordered;
	static long nPred, nPredTrue, nPredBoundary;
	static long nMismatch, nBadContact, nBadPred, nBadClosest;
	static final List<String> firstBad = new ArrayList<>();

	static Method nClosest4, bClosest4, nClosest3, bClosest3, nGap, bGap, nClear, nHeight, bHeight;
	static Field nOrdered;
	static Method bShoeGap;

	// ------------------------------------------------------------------ 比较

	static boolean eq(double a, double b) { return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b); }

	static boolean eq(WheelVec a, WheelVec b) { return eq(a.x, b.x) && eq(a.y, b.y) && eq(a.z, b.z); }

	static boolean eq(WheelContact a, WheelContact b) {
		return a.hit() == b.hit() && eq(a.hubDistance(), b.hubDistance()) && eq(a.normal(), b.normal()) && eq(a.point(), b.point())
				&& eq(a.cap(), b.cap()) && eq(a.capGap(), b.capGap()) && eq(a.capPoint(), b.capPoint()) && eq(a.capNormal(), b.capNormal());
	}

	static boolean eq(double[] a, double[] b) {
		if (a == null || b == null) return a == b;
		if (a.length != b.length) return false;
		for (int i = 0; i < a.length; i++) if (!eq(a[i], b[i])) return false;
		return true;
	}

	static void bad(String what, String detail) {
		nMismatch++;
		if (what.startsWith("contact")) nBadContact++;
		else if (what.startsWith("shoeClear")) nBadPred++;
		else if (what.startsWith("closest") || what.startsWith("heightAt")) nBadClosest++;
		if (firstBad.size() < 12) firstBad.add(what + ": " + detail);
	}

	// ------------------------------------------------------------------ 地形

	interface Terr { double h(double x, double z); }

	static final double[] STEP_H = {0.0625, 0.125, 0.25, 0.4, 0.5, 0.75, 1.0, 1.0001, 1.5, 2.0, 3.0};

	static WheelHeightProbe probeOf(Terr t) {
		return (x, z, yT, yB) -> {
			double h = t.h(x, z);
			if (!(h >= yB)) return Double.NaN;
			return Math.min(h, yT);
		};
	}

	static double hash01(long a, long b, long salt) {
		long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
		h ^= h >>> 33;
		h *= 0xFF51AFD7ED558CCDL;
		h ^= h >>> 33;
		return (h >>> 11) / (double) (1L << 53);
	}

	/** 随机地形：1–2 个特征叠加；坐标在 (ox, oz) 附近，旋转 yaw（边相对行进方向斜着或垂直）。 */
	static Terr terrain(Random r, double ox, double oz, double yaw, double base, String[] name) {
		int nFeat = 1 + (r.nextInt(3) == 0 ? 1 : 0);
		List<Terr> feats = new ArrayList<>();
		StringBuilder nm = new StringBuilder();
		double cs = Math.cos(yaw), sn = Math.sin(yaw);
		for (int f = 0; f < nFeat; f++) {
			int type = r.nextInt(10);
			double u0 = (r.nextDouble() - 0.5) * 4.0, w = 0.2 + r.nextDouble() * 3.0, H = STEP_H[r.nextInt(STEP_H.length)] * (r.nextInt(4) == 0 ? -1 : 1);
			double slope = 0.3 + r.nextDouble() * 1.6, v0 = (r.nextDouble() - 0.5) * 1.5;
			boolean quant = r.nextBoolean();
			long salt = r.nextLong();
			switch (type) {
				case 0 -> { nm.append("flat "); feats.add((u, v) -> 0.0); }
				case 1 -> { nm.append("step "); feats.add((u, v) -> u > u0 ? H : 0.0); }
				case 2 -> { nm.append("curb "); feats.add((u, v) -> u > u0 && u < u0 + w ? H : 0.0); }
				case 3 -> { nm.append("pit "); final boolean deep = r.nextBoolean(); feats.add((u, v) -> u > u0 && u < u0 + w ? (deep ? -9.0 : Double.NaN) : 0.0); }
				case 4 -> { nm.append("stairs "); final double hs = r.nextBoolean() ? 0.5 : 0.0625 * (1 + r.nextInt(8)); feats.add((u, v) -> Math.max(0.0, Math.floor((u - u0) / 1.0 + 1.0)) * hs); }
				case 5 -> { nm.append("ramp "); final double a = (r.nextDouble() - 0.4) * 1.4; feats.add((u, v) -> a * (u - u0)); }
				case 6 -> {
					nm.append("ridge ");
					final double hr = 0.04 + r.nextDouble() * 0.35, hw = 0.05 + r.nextDouble() * 0.3;
					feats.add((u, v) -> Math.max(0.0, Math.min(hr, (hw + hr / slope - Math.abs(u - u0)) * slope)));
				}
				case 7 -> {
					nm.append("cells ");
					feats.add((u, v) -> {
						long a = (long) Math.floor(u), b = (long) Math.floor(v);
						double q = hash01(a, b, salt);
						if (q < 0.1) return Double.NaN;
						return Math.floor(q * 24.0) / 16.0;
					});
				}
				case 8 -> { nm.append("lateral "); feats.add((u, v) -> v > v0 ? H : 0.0); }
				default -> { nm.append("slab-edge "); feats.add((u, v) -> u > u0 ? (quant ? 0.5 : H) : (v > v0 ? 0.0625 : 0.0)); }
			}
		}
		name[0] = nm.toString().trim();
		final boolean q16 = r.nextInt(3) == 0;
		return (x, z) -> {
			double dxl = x - ox, dzl = z - oz;
			double u = dxl * cs + dzl * sn, v = -dxl * sn + dzl * cs;
			double h = base;
			for (Terr t : feats) h += t.h(u, v);
			return q16 ? Math.floor(h * 16.0 + 0.5) / 16.0 : h;
		};
	}

	// ------------------------------------------------------------------ 地面对象配对

	static boolean sameGround(WheelGround n, WheelGroundBase b) {
		if (!eq(n.ox, b.ox) || !eq(n.oz, b.oz) || !eq(n.dx, b.dx) || !eq(n.dz, b.dz) || !eq(n.s0, b.s0) || n.stampNanos != b.stampNanos) return false;
		if (!eq(n.heights, b.heights) || !eq(n.shoe, b.shoe) || !eq(n.shoeCap, b.shoeCap) || !eq(n.knotS, b.knotS) || !eq(n.knotY, b.knotY)) return false;
		if (java.util.Arrays.equals(n.knotOff, b.knotOff) == false) return false;
		if (!eq(n.halfWidth, b.halfWidth)) return false;
		if ((n.sides == null) != (b.sides == null)) return false;
		if (n.sides != null) return sameGround(n.sides[0], b.sides[0]) && sameGround(n.sides[1], b.sides[1]);
		return true;
	}

	static String whyUnordered(WheelGround g) {
		int n = g.heights.length;
		int first = -1, last = -1;
		for (int k = 0; k < n; k++) if (Double.isFinite(g.heights[k])) { if (first < 0) first = k; last = k; }
		if (first < 0) return "no sample point has ground (whole strip is a pit / unloaded)";
		double prev = Double.NEGATIVE_INFINITY;
		for (int k = -1; k <= n; k++) {
			double x = k == -1 ? g.s0 + first * WheelGround.SPACING + -50.0 : k == n ? g.s0 + last * WheelGround.SPACING + 50.0 : g.s0 + k * WheelGround.SPACING;
			if (!(x >= prev)) return "base k=" + k + " x=" + x + " prev=" + prev;
			prev = x;
			if (g.knotOff != null && k >= 0 && k < n - 1) {
				for (int i = g.knotOff[k]; i < g.knotOff[k + 1]; i++) {
					if (!(g.knotS[i] >= prev)) return "knot k=" + k + " i=" + i + " x=" + g.knotS[i] + " prev=" + prev + " baseK=" + (g.s0 + k * WheelGround.SPACING) + " baseK1=" + (g.s0 + (k + 1) * WheelGround.SPACING);
					prev = g.knotS[i];
				}
			}
		}
		return "?";
	}

	/** 构造时派生的量（withShoe / 宽度包装沿用的）必须和用公开构造函数从同样的数据重新算出的逐位相同。 */
	static boolean derivedSame(WheelGround g) {
		try {
			WheelGround f = new WheelGround(g.ox, g.oz, g.dx, g.dz, g.s0, g.heights, g.stampNanos, g.shoe, g.sides, g.halfWidth, g.shoeCap, g.knotOff, g.knotS, g.knotY);
			for (String name : new String[]{"firstFin", "lastFin", "ordered", "yLo", "yHi"}) {
				Field fl = WheelGround.class.getDeclaredField(name);
				fl.setAccessible(true);
				Object x = fl.get(g), y = fl.get(f);
				boolean same = x instanceof Double dx ? eq(dx, (Double) y) : x.equals(y);
				if (!same) return false;
			}
			if (g.sides != null) return derivedSame(g.sides[0]) && derivedSame(g.sides[1]);
			return true;
		} catch (Exception e) { throw new RuntimeException(e); }
	}

	static boolean ordered(WheelGround g) {
		try { return nOrdered.getBoolean(g); } catch (Exception e) { throw new RuntimeException(e); }
	}

	// ------------------------------------------------------------------ closest / heightAt 对拍

	static double[] callClosest(Method m, Object g, double s, double y, int from, int to) {
		try { return (double[]) m.invoke(g, s, y, from, to); } catch (Exception e) { throw new RuntimeException(e); }
	}

	static double[] callClosestReach(Method m, Object g, double s, double y, double reach) {
		try { return (double[]) m.invoke(g, s, y, reach); } catch (Exception e) { throw new RuntimeException(e); }
	}

	static double callHeight(Method m, Object g, double s) {
		try { return (double) m.invoke(g, s); } catch (Exception e) { throw new RuntimeException(e); }
	}

	/** 基线 closest 的逐字副本（用来数"先到先得 / 后到先得"结果不同的平局查询；先验证副本 == 基线）。 */
	static double[] refScan(WheelGround g, double s, double y, int from, int to, boolean lastWins) {
		double[] best = {Double.POSITIVE_INFINITY, s, Double.NEGATIVE_INFINITY, 1, 0};
		double prevS = Double.NaN, prevY = Double.NaN;
		boolean started = false;
		int n = g.heights.length;
		for (int k = from; k <= to; k++) {
			double ps, py;
			if (k == -1 || k == n) {
				int idx = -1;
				if (k == -1) { for (int i = 0; i < n; i++) if (Double.isFinite(g.heights[i])) { idx = i; break; } }
				else { for (int i = n - 1; i >= 0; i--) if (Double.isFinite(g.heights[i])) { idx = i; break; } }
				if (idx < 0) return new double[]{best[1], best[2], best[3], best[4]};
				ps = g.s0 + idx * WheelGround.SPACING + (k == -1 ? -50.0 : 50.0);
				py = g.heights[idx];
			} else {
				ps = g.s0 + k * WheelGround.SPACING;
				py = g.heights[k];
			}
			if (!Double.isFinite(py)) {
				started = false;
			} else {
				if (started) seg(s, y, prevS, prevY, ps, py, best, lastWins);
				prevS = ps;
				prevY = py;
				started = true;
			}
			if (g.knotOff != null && k >= 0 && k < n - 1) {
				for (int i = g.knotOff[k]; i < g.knotOff[k + 1]; i++) {
					double qs = g.knotS[i], qy = g.knotY[i];
					if (!Double.isFinite(qy)) { started = false; continue; }
					if (started) seg(s, y, prevS, prevY, qs, qy, best, lastWins);
					prevS = qs;
					prevY = qy;
					started = true;
				}
			}
		}
		return new double[]{best[1], best[2], best[3], best[4]};
	}

	static void seg(double s, double y, double ax, double ay, double bx, double by, double[] best, boolean lastWins) {
		double ex = bx - ax, ey = by - ay, len2 = ex * ex + ey * ey;
		double u = len2 > 1e-12 ? ((s - ax) * ex + (y - ay) * ey) / len2 : 0;
		u = u < 0 ? 0 : (u > 1 ? 1 : u);
		double qx = ax + ex * u, qy = ay + ey * u;
		double d = (s - qx) * (s - qx) + (y - qy) * (y - qy);
		if (lastWins ? d <= best[0] : d < best[0]) {
			double el = Math.sqrt(len2);
			best[0] = d;
			best[1] = qx;
			best[2] = qy;
			best[3] = el > 1e-9 ? ex / el : 1;
			best[4] = el > 1e-9 ? ey / el : 0;
		}
	}

	static void checkClosest(WheelGround g, WheelGroundBase b, double s, double y, int from, int to, String tag) {
		double[] cn = callClosest(nClosest4, g, s, y, from, to), cb = callClosest(bClosest4, b, s, y, from, to);
		nClosest++;
		if (!eq(cn, cb)) bad("closest[" + tag + "]", "s=" + s + " y=" + y + " from=" + from + " to=" + to + " new=" + java.util.Arrays.toString(cn) + " base=" + java.util.Arrays.toString(cb));
		if (from <= to && from >= -1 && to <= g.heights.length) {
			double[] rf = refScan(g, s, y, from, to, false);
			if (!eq(rf, cb)) bad("replica-drift", "refScan != base closest s=" + s + " y=" + y);
			if (!eq(refScan(g, s, y, from, to, true), rf)) nTieSens++;
		}
	}

	static void checkReach(WheelGround g, WheelGroundBase b, double s, double y, double reach) {
		double[] cn = callClosestReach(nClosest3, g, s, y, reach), cb = callClosestReach(bClosest3, b, s, y, reach);
		nWindowed++;
		if (!eq(cn, cb)) bad("closest-reach", "s=" + s + " y=" + y + " reach=" + reach + " new=" + java.util.Arrays.toString(cn) + " base=" + java.util.Arrays.toString(cb));
	}

	static void closestQueries(Random r, WheelGround g, WheelGroundBase b, int count, String tag) {
		int n = g.heights.length;
		if (!ordered(g)) nUnordered++;
		nGroundPairs++;
		for (int q = 0; q < count; q++) {
			double s;
			int mode = r.nextInt(8);
			if (mode == 0 && n > 0) s = g.s0 + r.nextInt(n) * WheelGround.SPACING;                           // 恰在采样点
			else if (mode == 1 && g.knotS != null && g.knotS.length > 0) s = g.knotS[r.nextInt(g.knotS.length)];  // 恰在折点
			else if (mode == 2 && n > 1) s = g.s0 + (r.nextInt(n - 1) + 0.5) * WheelGround.SPACING;           // 恰在格中
			else if (mode == 3) s = g.s0 + (r.nextDouble() * (n + 2) - 1) * WheelGround.SPACING;
			else if (mode == 4) s = g.s0 + (r.nextDouble() * 400.0 - 150.0);                                 // 远在两端延长段外
			else if (mode == 5 && n > 0) s = g.s0 + (r.nextInt(n) + (r.nextInt(2) == 0 ? 1e-9 : -1e-9)) * WheelGround.SPACING;
			else s = g.s0 + (r.nextDouble() * n) * WheelGround.SPACING;
			double y;
			int ym = r.nextInt(6);
			double ref = 64.0;
			if (n > 0) {
				double hv = g.heights[r.nextInt(n)];
				if (Double.isFinite(hv)) ref = hv;
			}
			if (ym == 0) y = ref;
			else if (ym == 1) y = ref + (r.nextInt(33) - 16) / 16.0;
			else if (ym == 2) y = ref + (r.nextInt(9) - 4) / 8.0;
			else if (ym == 3) y = ref + (r.nextDouble() - 0.5) * 6.0;
			else if (ym == 4) y = ref + 1e-9 * (r.nextInt(5) - 2);
			else y = ref + (r.nextDouble() - 0.5) * 200.0;
			int w = r.nextInt(6);
			if (w == 0) {
				checkClosest(g, b, s, y, -1, n, tag);
			} else if (w == 1) {
				int f = r.nextInt(n + 2) - 1, t = r.nextInt(n + 2) - 1;
				checkClosest(g, b, s, y, f, t, tag + "-win");
			} else {
				checkReach(g, b, s, y, w == 2 ? 0.0 : (r.nextInt(2) == 0 ? r.nextDouble() * 1.5 : (r.nextInt(17)) / 16.0));
			}
			if ((q & 3) == 0) {
				double hs = s + (r.nextInt(3) == 0 ? 0.0 : (r.nextDouble() - 0.5) * 0.3);
				double hn = callHeight(nHeight, g, hs), hb = callHeight(bHeight, b, hs);
				nHeightAt++;
				if (!eq(hn, hb)) bad("heightAt[" + tag + "]", "s=" + hs + " new=" + hn + " base=" + hb);
			}
		}
	}

	// ------------------------------------------------------------------ contact 对拍

	static WheelContact run(java.util.concurrent.Callable<WheelContact> c, String[] exc) {
		try { return c.call(); } catch (Throwable e) { exc[0] = e.getClass().getName(); return null; }
	}

	static void checkContact(WheelGround g, WheelGroundBase b, int variant, WheelVec anchor, WheelVec strut, WheelVec fwd, double travel, double radius,
			double droop, String tag) {
		String[] en = {null}, eb = {null};
		WheelContact cn, cb;
		switch (variant) {
			case 0 -> { cn = run(() -> g.contact(anchor, strut, travel, radius), en); cb = run(() -> b.contact(anchor, strut, travel, radius), eb); }
			case 1 -> { cn = run(() -> g.contact(anchor, strut, travel, radius, droop), en); cb = run(() -> b.contact(anchor, strut, travel, radius, droop), eb); }
			case 2 -> { cn = run(() -> g.contact(anchor, strut, fwd, travel, radius), en); cb = run(() -> b.contact(anchor, strut, fwd, travel, radius), eb); }
			default -> { cn = run(() -> g.contact(anchor, strut, fwd, travel, radius, droop), en); cb = run(() -> b.contact(anchor, strut, fwd, travel, radius, droop), eb); }
		}
		nContact++;
		if (en[0] != null || eb[0] != null) {
			nExc++;
			if (en[0] == null ? eb[0] != null : !en[0].equals(eb[0])) bad("contact-exception[" + tag + "]", "new=" + en[0] + " base=" + eb[0]);
			return;
		}
		if (cb.hit()) nContactHit++;
		if (cb.capGap() < 0) nContactJam++;
		if (cb.cap() < Double.POSITIVE_INFINITY) nContactCap++;
		if (!eq(cn, cb)) bad("contact[" + tag + "]", "variant=" + variant + " anchor=" + anchor + " strut=" + strut + " new=" + cn + " base=" + cb);
	}

	/** 二分判据对拍：shoeClear(…, jam, tol) 必须等于基线的 shoeGap(…, null, travel) + jam >= -tol（含刚好在边界上的 ulp 级构造）。 */
	static void checkPredicate(Random r, WheelGround g, WheelGroundBase b, WheelVec anchor, WheelVec strut, WheelVec fwd, double travel, double t, String tag) {
		if (g.shoe == null || fwd == null) return;
		WheelVec up = strut.mul(-1.0);
		WheelVec f = fwd.reject(up).normalize(WheelVec.ZERO);
		if (f == WheelVec.ZERO) return;
		double gmin;
		try { gmin = (double) bShoeGap.invoke(b, anchor, strut, up, f, t, null, travel); } catch (Exception e) { throw new RuntimeException(e); }
		double[][] jt;
		int pick = r.nextInt(4);
		double jam = pick == 0 ? 0.0 : pick == 1 ? 0.003 : pick == 2 ? r.nextDouble() * 0.05 : (gmin < 0 ? -gmin : 0.0);
		double tol = jam > 0 && r.nextBoolean() ? 1e-6 : 0.0;
		double exactTol = -(gmin + jam);
		jt = new double[][]{{0.0, 0.0}, {jam, tol}, {jam, exactTol}, {jam, Math.nextUp(exactTol)}, {jam, Math.nextDown(exactTol)}, {jam, exactTol + 0.0}, {0.0, -gmin},
				{jam, -gmin}, {Double.POSITIVE_INFINITY, tol}, {jam, Double.NaN}, {Double.NaN, tol}, {-jam, tol},
				// 离边界几个 1e-15…4e-14（≈ 坐标 64 附近 1 ulp 的量级）：线段端点算出的最近点比顶点差 1 ulp 时，这个窗口里"必清捷径"没有余量就会错
				{jam, exactTol - 1e-15}, {jam, exactTol + 1e-15}, {jam, exactTol - 7e-15}, {jam, exactTol + 7e-15}, {jam, exactTol - 2e-14}, {jam, exactTol + 2e-14},
				{jam, exactTol - 4e-14}, {jam, exactTol + 4e-14}};
		for (int i = 0; i < jt.length; i++) {
			double j = jt[i][0], tl = jt[i][1];
			boolean expect = gmin + j >= -tl;
			boolean got;
			try { got = (boolean) nClear.invoke(g, anchor, strut, up, f, t, travel, j, tl, new double[5]); } catch (Exception e) { throw new RuntimeException(e); }
			nPred++;
			if (expect) nPredTrue++;
			if ((i >= 2 && i <= 5) || i >= 12) nPredBoundary++;
			if (got != expect) bad("shoeClear[" + tag + "]", "t=" + t + " gmin=" + gmin + " jam=" + j + " tol=" + tl + " expect=" + expect + " got=" + got);
		}
	}

	// ------------------------------------------------------------------ 家族 A：真实采样（sample()）的地面

	static WheelKind[] ROUND_KINDS = {WheelKind.STANDARD, WheelKind.NOSE_GEAR, WheelKind.MAIN_GEAR, WheelKind.TAIL_WHEEL, WheelKind.FLAT_GEAR, WheelKind.TANDEM_GEAR,
			WheelKind.POD_GEAR, WheelKind.NOSE_BIG, WheelKind.MAIN_BIG, WheelKind.TAIL_BIG, WheelKind.TIRE_SMALL, WheelKind.TIRE_MEDIUM, WheelKind.TIRE_LARGE};

	static double tilt(Random r) {
		int m = r.nextInt(10);
		return m < 6 ? r.nextGaussian() * 0.04 : m < 9 ? r.nextGaussian() * 0.15 : (r.nextDouble() - 0.5) * 1.6;
	}

	static void realisticGroup(Random r, int family) {
		double[] bases = {0.0, 1.0, 2.8e7, -1.9e5, 3.3e4, 29999872.5};
		double ox = bases[r.nextInt(bases.length)] + (r.nextInt(2) == 0 ? r.nextDouble() * 100 : r.nextInt(100) + 0.5), oz = bases[r.nextInt(bases.length)] + r.nextDouble() * 100;
		double yaw = r.nextInt(3) == 0 ? 0.0 : r.nextDouble() * Math.PI * 2;
		double base = 64.0 + (r.nextInt(2) == 0 ? 0.0 : (r.nextInt(8)) / 16.0);
		String[] nm = {""};
		boolean aligned = r.nextInt(3) == 0;
		double hyaw = aligned ? yaw : r.nextDouble() * Math.PI * 2;
		Terr terr = terrain(r, ox, oz, yaw, base, nm);
		WheelHeightProbe probe = probeOf(terr);
		WheelVec heading = new WheelVec(Math.cos(hyaw) * (0.5 + r.nextDouble()), 0, Math.sin(hyaw) * (0.5 + r.nextDouble()));
		double[] speeds = {0, 0, 3, -3, 8, 20, -12, 1};
		double speed = speeds[r.nextInt(speeds.length)];
		WheelKind kind;
		double[] shoe = null, caps = null;
		int type = TrackPose.SINGLE, dy = 0, dz = 0;
		double stepMax = WheelTuning.STEP_ASSIST_MAX, halfWidth = 0.0;
		boolean dilate = false, track = family == 0;
		String tag;
		if (track) {
			kind = r.nextBoolean() ? WheelKind.TRACK_HEAVY : WheelKind.TRACK_LIGHT;
			type = r.nextInt(5) == 0 ? TrackPose.SINGLE : r.nextInt(3);
			dy = r.nextInt(7) - 2;
			dz = r.nextInt(9) - 4;
			shoe = TrackPose.shoe(kind, type, dy, dz);
			caps = TrackPose.shoeCaps(kind, type, dy, dz, r.nextBoolean());
			stepMax = r.nextInt(3) == 0 ? TrackPose.climbBlocks(kind, r.nextBoolean(), dy) : 1.0;
			halfWidth = r.nextInt(10) == 0 ? 0.0 : TrackPose.sideHalf(kind);
			dilate = r.nextInt(8) != 0;
			tag = kind.id + "/t" + type + "/" + nm[0];
		} else {
			kind = family == 1 ? WheelKind.STANDARD : family == 2 ? ROUND_KINDS[10 + r.nextInt(3)] : ROUND_KINDS[1 + r.nextInt(9)];
			dilate = r.nextInt(6) == 0;
			halfWidth = r.nextInt(8) == 0 ? 0.3 + r.nextDouble() : 0.0;
			tag = kind.id + "/" + nm[0];
		}
		double reach = TrackPose.shoeReach(kind, shoe);
		double travel = kind.travel, radius = kind.radius;
		double anchorY0 = base + radius + travel * 0.5;
		WheelVec sampleAnchor = new WheelVec(ox, anchorY0, oz);
		WheelGround g;
		WheelGroundBase b;
		if (halfWidth > 0 || track) {
			g = WheelGround.sample(probe, sampleAnchor, heading, speed, reach, travel, 0L, stepMax, dilate, halfWidth);
			b = WheelGroundBase.sample(probe, sampleAnchor, heading, speed, reach, travel, 0L, stepMax, dilate, halfWidth);
		} else if (r.nextBoolean()) {
			g = WheelGround.sample(probe, sampleAnchor, heading, speed, reach, travel, 0L);
			b = WheelGroundBase.sample(probe, sampleAnchor, heading, speed, reach, travel, 0L);
		} else {
			g = WheelGround.sample(probe, sampleAnchor, heading, speed, reach, travel, 0L, stepMax, dilate);
			b = WheelGroundBase.sample(probe, sampleAnchor, heading, speed, reach, travel, 0L, stepMax, dilate);
		}
		if (track || r.nextInt(6) == 0) {
			if (shoe == null && !track) {
				// 圆轮也偶尔挂一条随机外形（起落架 / 轮胎不会，但台架要覆盖 withShoe 的所有形态）
				shoe = randShoe(r, false);
				caps = r.nextBoolean() ? randCaps(r, shoe.length / 3) : null;
			}
			g = g.withShoe(shoe, caps);
			b = b.withShoe(shoe, caps);
		}
		nSampleCmp++;
		nReal++;
		if (!ordered(g)) {
			nRealUnordered++;
			if (System.getProperty("wg.debug") != null) System.out.println("UNORDERED " + tag + " " + whyUnordered(g));
		}
		if (!sameGround(g, b)) bad("sample[" + tag + "]", "WheelGround.sample / withShoe differs from baseline");
		if (!derivedSame(g)) bad("sample[" + tag + "]", "derived fields carried by withShoe / wide wrapper differ from a fresh constructor");
		closestQueries(r, g, b, 14, "A");
		if (g.sides != null) {
			closestQueries(r, g.sides[0], b.sides[0], 6, "A-side");
			closestQueries(r, g.sides[1], b.sides[1], 6, "A-side");
		}
		int nq = 6;
		WheelVec heading1 = new WheelVec(heading.x, 0, heading.z).normalize(new WheelVec(1, 0, 0));
		for (int q = 0; q < nq; q++) {
			double along = (r.nextDouble() - 0.5) * (r.nextInt(3) == 0 ? 4.0 : 1.0), lat = (r.nextDouble() - 0.5) * 0.6;
			double ax = ox + heading1.x * along + -heading1.z * lat, az = oz + heading1.z * along + heading1.x * lat;
			double U = r.nextInt(8) == 0 ? (r.nextDouble() * 4 - 2.0) : (r.nextDouble() * 2.3 - 0.7);
			double ay = base + radius + travel * U + (r.nextInt(3) == 0 ? (r.nextInt(17) - 8) / 16.0 : 0.0);
			WheelVec anchor = new WheelVec(ax, ay, az);
			double tx = tilt(r), tz = tilt(r);
			WheelVec strut = new WheelVec(tx, -1.0, tz).normalize(new WheelVec(0, -1, 0));
			double pitch = tilt(r), roll = tilt(r);
			WheelVec fwd = new WheelVec(heading1.x * Math.cos(pitch), Math.sin(pitch), heading1.z * Math.cos(pitch));
			fwd = fwd.add(new WheelVec(-heading1.z * roll * 0.3, 0, heading1.x * roll * 0.3));
			double droop = r.nextInt(3) == 0 ? r.nextDouble() * 0.4 : 0.0;
			double tr = travel;
			int variant = track ? (r.nextInt(12) == 0 ? 1 : 3) : r.nextInt(4);
			if (r.nextInt(80) == 0) { anchor = new WheelVec(r.nextBoolean() ? Double.NaN : ax, r.nextBoolean() ? Double.NaN : ay, az); }
			if (r.nextInt(120) == 0) tr = Double.NaN;
			checkContact(g, b, variant, anchor, strut, variant >= 2 ? (r.nextInt(25) == 0 ? null : fwd) : null, tr, radius, droop, tag);
			if (track && r.nextInt(2) == 0) checkPredicate(r, g, b, anchor, strut, fwd, travel, -radius + r.nextDouble() * (travel + droop + radius), tag);
			// GT-1 R4：NaN 位姿（挂点 x 是 NaN）且整个外形高过剖面最高点——"必清捷径"不看 s 是否有限就会放行（原式间隙是 NaN = 没清）。
			// 原来靠 heightAt 在没地面那段水平延伸碰巧造出这类差异；R4 起 heightAt 只在条带外延伸，这里专门造
			if (track && r.nextInt(4) == 0) checkPredicate(r, g, b, new WheelVec(Double.NaN, base + 40.0, az), strut, fwd, travel, -radius, tag + "/nanHigh");
			if (g.sides != null && track && r.nextInt(3) == 0) {
				// 侧剖面自己的 contactLine（contactWide 里三条剖面各调一次）也直接对拍
				WheelVec right = fwd.cross(strut.mul(-1.0)).normalize(new WheelVec(-g.dz, 0, g.dx));
				checkContact(g.sides[0], b.sides[0], 3, anchor.addScaled(right, -g.halfWidth), strut, fwd, travel, radius, droop, tag + "/side");
			}
		}
	}

	// ------------------------------------------------------------------ 家族 B：手造剖面（dyadic 坐标，等距平局 / NaN 断开 / 折点 / 非单调）

	static double[] randShoe(Random r, boolean dyadic) {
		int k = 1 + r.nextInt(5);
		double[] sh = new double[3 * k];
		double s = -1.0 - r.nextInt(4) / 16.0;
		for (int i = 0; i < k; i++) {
			s += dyadic ? r.nextInt(18) / 16.0 : r.nextDouble() * 0.9;
			sh[3 * i] = s;
			sh[3 * i + 1] = dyadic ? (r.nextInt(17) - 8) / 16.0 : (r.nextDouble() - 0.4) * 0.8;
			sh[3 * i + 2] = dyadic ? (4 + r.nextInt(8)) / 16.0 : 0.1 + r.nextDouble() * 0.7;
		}
		return sh;
	}

	static double[] randCaps(Random r, int k) {
		double[] c = new double[k];
		for (int i = 0; i < k; i++) c[i] = r.nextInt(4) == 0 ? Double.POSITIVE_INFINITY : r.nextInt(20) / 32.0;
		return c;
	}

	static final class Raw {
		double s0;
		double[] heights;
		int[] knotOff;
		double[] knotS, knotY;
	}

	static Raw rawProfile(Random r, boolean dyadic, boolean allowBad) {
		Raw p = new Raw();
		int shape = r.nextInt(14);
		int n = shape == 0 ? 1 : shape == 1 ? 2 : shape == 2 ? 3 : 4 + r.nextInt(44);
		p.s0 = dyadic ? (r.nextInt(129) - 64) / 16.0 : (r.nextDouble() - 0.5) * 20.0;
		p.heights = new double[n];
		double h = 64.0 + (r.nextInt(9) - 4) / 8.0;
		double nanP = shape == 3 ? 0.5 : shape == 4 ? 0.0 : r.nextInt(3) == 0 ? 0.2 : 0.05;
		for (int k = 0; k < n; k++) {
			int m = r.nextInt(10);
			if (m < 4) { /* 平 / 延续 */ }
			else if (m < 7) h += dyadic ? (r.nextInt(5) - 2) / 8.0 : (r.nextDouble() - 0.5) * 0.4;     // 缓坡
			else if (m < 9) h = 64.0 + (dyadic ? (r.nextInt(17) - 8) / 8.0 : (r.nextDouble() - 0.5) * 3.0);
			else h += dyadic ? (r.nextInt(5) - 2) : (r.nextDouble() - 0.5) * 4.0;
			p.heights[k] = r.nextDouble() < nanP ? Double.NaN : h;
			if (shape == 5 && k > 0 && k < n - 1) p.heights[k] = Double.NaN;                              // 只剩两端
		}
		if (shape == 6) java.util.Arrays.fill(p.heights, Double.NaN);                                      // 全空
		if (shape == 7 && n > 0) { java.util.Arrays.fill(p.heights, Double.NaN); p.heights[r.nextInt(n)] = h; } // 单点
		if (shape == 8) for (int k = 0; k < n; k++) p.heights[k] = 64.5;                                   // 平台
		if (shape == 9) for (int k = 0; k < n; k++) p.heights[k] = 64.0 + (k % 2) * 0.5;                   // 锯齿（峰上平局）
		if (shape == 10) for (int k = 0; k < n; k++) p.heights[k] = 64.0 + Math.min(k, n - 1 - k) * 0.25;  // 对称屋顶
		if (n > 0 && shape == 11) p.heights[0] = Double.NaN;
		boolean withKnots = r.nextInt(5) != 0 && n >= 2;
		if (withKnots) {
			p.knotOff = new int[n];
			List<double[]> ks = new ArrayList<>();
			for (int k = 0; k < n; k++) {
				p.knotOff[k] = ks.size();
				if (k >= n - 1) break;
				if (r.nextInt(3) != 0) continue;
				int m = 1 + r.nextInt(3);
				double[] xs = new double[m];
				for (int i = 0; i < m; i++) xs[i] = p.s0 + k * WheelGround.SPACING + (dyadic ? r.nextInt(5) / 16.0 : r.nextDouble() * WheelGround.SPACING);
				java.util.Arrays.sort(xs);
				if (allowBad && r.nextInt(12) == 0 && m > 1) { double t = xs[0]; xs[0] = xs[m - 1]; xs[m - 1] = t; }   // 倒序 → 非单调，走原扫描
				for (int i = 0; i < m; i++) {
					double y = r.nextInt(14) == 0 ? Double.NaN : (dyadic ? 64.0 + (r.nextInt(33) - 16) / 8.0 : 64.0 + (r.nextDouble() - 0.5) * 4.0);
					if (i > 0 && r.nextInt(3) == 0) xs[i] = xs[i - 1];     // 竖直一面
					ks.add(new double[]{xs[i], y});
				}
			}
			p.knotOff[n - 1] = ks.size();
			p.knotS = new double[ks.size()];
			p.knotY = new double[ks.size()];
			for (int i = 0; i < ks.size(); i++) { p.knotS[i] = ks.get(i)[0]; p.knotY[i] = ks.get(i)[1]; }
			if (allowBad && r.nextInt(40) == 0 && ks.size() > 0) p.knotS[r.nextInt(ks.size())] = Double.NaN;
		}
		return p;
	}

	static WheelGround mkNew(Raw p, double[] shoe, double[] caps, WheelGround[] sides, double hw) {
		return new WheelGround(0, 0, 1, 0, p.s0, p.heights, 0L, shoe, sides, hw, caps, p.knotOff, p.knotS, p.knotY);
	}

	static WheelGroundBase mkBase(Raw p, double[] shoe, double[] caps, WheelGroundBase[] sides, double hw) {
		return new WheelGroundBase(0, 0, 1, 0, p.s0, p.heights, 0L, shoe, sides, hw, caps, p.knotOff, p.knotS, p.knotY);
	}

	static void syntheticGroup(Random r) {
		boolean dyadic = r.nextInt(4) != 0;
		Raw c = rawProfile(r, dyadic, true), l = rawProfile(r, dyadic, true), rr = rawProfile(r, dyadic, true);
		// 三条剖面共用一套 s0 / 长度，免得侧剖面离中线的横向对不上
		int n = c.heights.length;
		boolean wide = r.nextInt(3) == 0 && n >= 2;
		if (wide) {
			for (Raw o : new Raw[]{l, rr}) {
				o.s0 = c.s0;
				if (o.heights.length != n) { o.heights = java.util.Arrays.copyOf(c.heights, n); o.knotOff = c.knotOff; o.knotS = c.knotS; o.knotY = c.knotY; }
			}
		}
		double[] shoe = r.nextInt(12) == 0 ? null : randShoe(r, dyadic);
		double[] caps = shoe != null && r.nextBoolean() ? randCaps(r, shoe.length / 3) : null;
		double hw = 0.5 + r.nextInt(8) / 8.0;
		WheelGround g;
		WheelGroundBase b;
		if (wide) {
			g = mkNew(c, shoe, caps, new WheelGround[]{mkNew(l, shoe, caps, null, 0), mkNew(rr, shoe, caps, null, 0)}, hw);
			b = mkBase(c, shoe, caps, new WheelGroundBase[]{mkBase(l, shoe, caps, null, 0), mkBase(rr, shoe, caps, null, 0)}, hw);
		} else {
			g = mkNew(c, shoe, caps, null, 0.0);
			b = mkBase(c, shoe, caps, null, 0.0);
		}
		nSampleCmp++;
		if (!sameGround(g, b)) bad("synthetic-ctor", "constructor fields differ");
		closestQueries(r, g, b, 40, dyadic ? "B-dyadic" : "B");
		if (wide) { closestQueries(r, g.sides[0], b.sides[0], 8, "B-side"); closestQueries(r, g.sides[1], b.sides[1], 8, "B-side"); }
		double span = n * WheelGround.SPACING;
		for (int q = 0; q < 6; q++) {
			double ax = c.s0 + (r.nextDouble() * (span + 2.0) - 1.0);
			if (dyadic) ax = Math.floor(ax * 16.0) / 16.0;
			double ay = 64.0 + (dyadic ? (r.nextInt(41) - 12) / 16.0 : r.nextDouble() * 3.0 - 0.75);
			double travel = dyadic ? (4 + r.nextInt(16)) / 16.0 : 0.2 + r.nextDouble();
			double radius = dyadic ? (4 + r.nextInt(8)) / 16.0 : 0.2 + r.nextDouble() * 0.6;
			WheelVec anchor = new WheelVec(ax, ay, r.nextInt(2) * 0.5);
			WheelVec strut = r.nextInt(4) == 0 ? new WheelVec(tilt(r) * 0.3, -1.0, tilt(r) * 0.3).normalize(new WheelVec(0, -1, 0)) : new WheelVec(0, -1, 0);
			WheelVec fwd = r.nextInt(3) == 0 ? new WheelVec(Math.cos(tilt(r) * 0.3), Math.sin(tilt(r) * 0.3), 0) : new WheelVec(1, 0, 0);
			if (r.nextInt(8) == 0) fwd = new WheelVec(-fwd.x, fwd.y, fwd.z);   // 反向行驶
			double droop = r.nextInt(3) == 0 ? (dyadic ? r.nextInt(6) / 16.0 : r.nextDouble() * 0.3) : 0.0;
			int variant = shoe != null ? 3 : r.nextInt(4);
			checkContact(g, b, variant, anchor, strut, r.nextInt(30) == 0 ? null : fwd, travel, radius, droop, "B");
			if (shoe != null) checkPredicate(r, g, b, anchor, strut, fwd, travel, -radius + r.nextDouble() * (travel + droop + radius), "B");
		}
	}

	// ------------------------------------------------------------------ 家族 C：单圆外形压在山脊 / 尖顶上（必清捷径的 ulp 级边界）

	static void ridgeGroup(Random r) {
		Raw p = new Raw();
		int n = 6 + r.nextInt(8), m = 1 + r.nextInt(n - 2);
		p.s0 = (r.nextDouble() - 0.5) * 10.0;
		p.heights = new double[n];
		p.heights[m] = 64.0 + r.nextDouble() * 0.5;
		// 一半的山脊落差很大（落到负高度：yp − y0 比 yp 还大、不精确，y0 + (yp − y0) 算出的端点最近点可能比顶点多 1 ulp）
		double drop = r.nextBoolean() ? 0.45 : 250.0;
		for (int k = m - 1; k >= 0; k--) p.heights[k] = p.heights[k + 1] - (r.nextInt(5) == 0 ? 0.0 : 0.05 + r.nextDouble() * drop);
		for (int k = m + 1; k < n; k++) p.heights[k] = p.heights[k - 1] - (r.nextInt(5) == 0 ? 0.0 : 0.05 + r.nextDouble() * drop);
		double rr = 0.1 + r.nextDouble() * 0.6;
		double[] shoe = {0.0, 0.0, rr};
		WheelGround g = mkNew(p, shoe, null, null, 0.0);
		WheelGroundBase b = mkBase(p, shoe, null, null, 0.0);
		nGroundPairs++;
		if (!ordered(g)) nUnordered++;
		double peakX = p.s0 + m * WheelGround.SPACING, peakY = p.heights[m];
		double[] deltas = {0.0, 1e-9, -1e-9, 1e-12, -1e-12, 1e-15, -1e-15, 1e-6, -1e-6, 3e-4};
		for (int q = 0; q < 24; q++) {
			double t = r.nextDouble() * 0.5, travel = 0.5 + r.nextDouble() * 0.5;
			double d = deltas[r.nextInt(deltas.length)];
			double ax = peakX + (r.nextInt(3) == 0 ? 0.0 : (r.nextDouble() - 0.5) * 0.2);
			double cyWanted = peakY + rr + d;
			WheelVec anchor = new WheelVec(ax, cyWanted + t, r.nextInt(2) * 0.5);
			WheelVec strut = new WheelVec(0, -1, 0), fwd = new WheelVec(1, 0, 0);
			checkPredicate(r, g, b, anchor, strut, fwd, travel, t, "ridge");
			checkContact(g, b, 3, anchor, strut, fwd, travel, 0.3 + r.nextDouble() * 0.3, 0.0, "ridge");
		}
	}

	// ------------------------------------------------------------------ main

	public static void main(String[] a) throws Exception {
		long seed = Long.parseLong(a[0]);
		long contactBudget = Long.parseLong(a[1]);
		Class<?> gn = WheelGround.class, gb = WheelGroundBase.class;
		nClosest4 = gn.getDeclaredMethod("closest", double.class, double.class, int.class, int.class);
		bClosest4 = gb.getDeclaredMethod("closest", double.class, double.class, int.class, int.class);
		nClosest3 = gn.getDeclaredMethod("closest", double.class, double.class, double.class);
		bClosest3 = gb.getDeclaredMethod("closest", double.class, double.class, double.class);
		nHeight = gn.getDeclaredMethod("heightAt", double.class);
		bHeight = gb.getDeclaredMethod("heightAt", double.class);
		bShoeGap = gb.getDeclaredMethod("shoeGap", WheelVec.class, WheelVec.class, WheelVec.class, WheelVec.class, double.class, double[].class, double.class);
		nClear = gn.getDeclaredMethod("shoeClear", WheelVec.class, WheelVec.class, WheelVec.class, WheelVec.class, double.class, double.class, double.class, double.class, double[].class);
		nOrdered = gn.getDeclaredField("ordered");
		for (Method m : new Method[]{nClosest4, bClosest4, nClosest3, bClosest3, nHeight, bHeight, bShoeGap, nClear}) m.setAccessible(true);
		nOrdered.setAccessible(true);
		Random r = new Random(seed);
		long t0 = System.nanoTime();
		int iter = 0;
		while (nContact < contactBudget) {
			iter++;
			int m = r.nextInt(100);
			if (m < 40) realisticGroup(r, 0);                // 履带
			else if (m < 52) realisticGroup(r, 1);           // 标准轮
			else if (m < 62) realisticGroup(r, 2);           // 汽车胎
			else if (m < 72) realisticGroup(r, 3);           // 起落架
			else if (m < 82) ridgeGroup(r);
			else syntheticGroup(r);
		}
		// 刻意构造的等距平局（对称屋顶 / 峰顶 / 竖直折点）再来一批纯 closest（便宜）
		for (int i = 0; i < 4000; i++) {
			Raw p = rawProfile(r, true, false);
			WheelGround g = mkNew(p, null, null, null, 0.0);
			WheelGroundBase b = mkBase(p, null, null, null, 0.0);
			closestQueries(r, g, b, 60, "tie");
		}
		long ms = (System.nanoTime() - t0) / 1_000_000;
		System.out.println("STATS contact=" + nContact + " contactHit=" + nContactHit + " contactJam=" + nContactJam + " contactCap=" + nContactCap + " exc=" + nExc
				+ " closest=" + (nClosest + nWindowed) + " closestWindowed=" + nWindowed + " tieSensitive=" + nTieSens + " heightAt=" + nHeightAt + " predicate=" + nPred
				+ " predicateTrue=" + nPredTrue + " predicateBoundary=" + nPredBoundary + " grounds=" + nGroundPairs + " groundsUnordered=" + nUnordered + " realGrounds=" + nReal + " realUnordered=" + nRealUnordered
				+ " sampleCmp=" + nSampleCmp + " mismatch=" + nMismatch + " badContact=" + nBadContact + " badPredicate=" + nBadPred + " badClosest=" + nBadClosest + " ms=" + ms);
		for (String s : firstBad) System.out.println("BAD " + s);
		System.out.println("DONE");
	}
}
