package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.limb.LimbCrawlPlan;
import com.yourname.radaraddon.limb.LimbStationRules;
import com.yourname.radaraddon.limb.LimbStationStatePacket;
import com.yourname.radaraddon.limb.LimbStationViewPacket;
import com.yourname.radaraddon.limb.LimbTentacle;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * LIMB-13 (user 11-19 「gui还需要一点可视化 你可以看反导系统站的gui他是怎么做可视化的 在此基础上需要创新」): the station
 * screen's tactical page, drawn from the server's view (LimbStationViewPacket) with the ECS station's drawing (fills only:
 * lines, rings - works under shaders; the same palette, RadarWorkstationUi). As the ECS plan position indicator: the own hull in the middle, range rings, bearing
 * ticks, a sweep with afterglow, what is round it as blips coloured by kind. New here: the scope is the hull's, nose up
 * (a north marker turns round the ring), each tentacle drawn from its base to its claw in its task's colour with its hold,
 * the crawl's support polygon under the centre of mass shaded by how stable it stands and its goal; a side elevation (nose
 * to the right) shows the arms and holds against the ground; a list of the arms with how far each is stretched - pointing
 * at one lights it up on both views with its reach. Top-level class.
 */
public final class LimbStationScope {
	public static final int CYAN = 0xFF4FE3E0, VIOLET = 0xFFB98CFF, IDLE = 0xFF2F9A50, SCOPE = 0xFF020805;
	static final int PHOS = RadarWorkstationUi.MIL_PHOS, PHOS_DIM = RadarWorkstationUi.MIL_PHOS_DIM, AMBER = RadarWorkstationUi.MIL_AMBER;
	static final int WARN = RadarWorkstationUi.MIL_WARN, TEXT = RadarWorkstationUi.MIL_TEXT, MUTED = RadarWorkstationUi.MIL_MUTED;
	static final int FRIEND = RadarWorkstationUi.MIL_FRIEND;
	/** List rows' height (px). */
	public static final int ROW = 11;

	private LimbStationScope() {}

	/** The page in {@code x, y, w, h}; {@code hover}: the arm under the mouse in the list (-1 none); {@code anim}: seconds. */
	public static void draw(GuiGraphics g, Font font, LimbStationViewPacket v, int x, int y, int w, int h, int hover, double anim) {
		int size = Math.min(h - 22, w / 2);
		if (v == null || !v.onShip) {
			RadarWorkstationUi.drawGroupBox(g, font, x, y, w, h - 18, tr("view.title"));
			String s = tr(v == null ? "view.waiting" : "view.off_ship");
			g.drawString(font, s, x + (w - font.width(s)) / 2, y + (h - 18) / 2, v == null ? MUTED : WARN, false);
			return;
		}
		double range = range(v);
		scope(g, font, v, x, y, size, range, hover, anim);
		int rx = x + size + 6, rw = w - size - 6;
		elevation(g, font, v, rx, y, rw, 70, range, hover);
		list(g, font, v, rx, y + 76, rw, size - 76, hover);
		status(g, font, v, x, y + size + 6, w);
	}

	/** The list row under the mouse (the arm's index, -1 none) - the same layout as {@link #draw}. */
	public static int armAt(LimbStationViewPacket v, int x, int y, int w, int h, double mx, double my) {
		if (v == null || !v.onShip) {
			return -1;
		}
		int size = Math.min(h - 22, w / 2);
		int rx = x + size + 6, rw = w - size - 6, ly = y + 76 + 12;
		if (mx < rx || mx >= rx + rw || my < ly) {
			return -1;
		}
		int i = (int) ((my - ly) / ROW);
		return i < v.armCount() && i < rows(size - 76) ? i : -1;
	}

	private static int rows(int listH) {
		return Math.max(0, (listH - 14) / ROW);
	}

	/** Blocks from the middle to the ring: the longest reach and a little, 8 to 48. */
	static double range(LimbStationViewPacket v) {
		double r = Float.isFinite(v.autoRange) ? v.autoRange : 0.0;
		return Math.max(8.0, Math.min(48.0, Math.ceil(r + 3.0)));
	}

	/** A task's colour: idle, crawling, holding things, striking, bracing / hanging, ships. */
	public static int taskColor(int task) {
		return switch (task) {
			case LimbTentacle.TASK_GRIP -> CYAN;
			case LimbTentacle.TASK_GRAB, LimbTentacle.TASK_HOLD, LimbTentacle.TASK_FLING, LimbTentacle.TASK_PLACE -> AMBER;
			case LimbTentacle.TASK_SLAM, LimbTentacle.TASK_SHIPSLAM, LimbTentacle.TASK_STING -> WARN;
			case LimbTentacle.TASK_BRACE, LimbTentacle.TASK_HANG -> VIOLET;
			case LimbTentacle.TASK_SHIPGRAB, LimbTentacle.TASK_SHIPHOLD -> FRIEND;
			default -> IDLE;
		};
	}

	/** How stable the hull stands: green past 0.75 inside its holds, amber past 0.25, red under; cyan hanging (infinite). */
	public static int marginColor(double m) {
		return m == Double.POSITIVE_INFINITY ? CYAN : m >= 0.75 ? PHOS : m >= LimbCrawlPlan.MARGIN ? AMBER : WARN;
	}

	/** Where arm {@code i}'s base sits on the hull: up, down, front, back, left, right (a lang suffix). */
	public static String side(float f, float r, float u) {
		double flat = Math.max(Math.abs(f), Math.abs(r));
		if (u > 0.8 * flat && u > 0.4) {
			return "up";
		}
		if (-u > 0.8 * flat && -u > 0.4) {
			return "down";
		}
		return Math.abs(f) >= Math.abs(r) ? f >= 0 ? "front" : "back" : r >= 0 ? "right" : "left";
	}

	// ---- the plan view: the hull nose up -------------------------------------------------------------------------------

	private static void scope(GuiGraphics g, Font font, LimbStationViewPacket v, int x, int y, int size, double range, int hover, double anim) {
		int cx = x + size / 2, cy = y + size / 2, r = size / 2 - 6;
		double s = r / range;
		g.fill(x, y, x + size, y + size, SCOPE);
		frame(g, x, y, size, size, PHOS_DIM);
		for (int pct : new int[] {25, 50, 75, 100}) {
			int rr = Math.max(2, r * pct / 100);
			circle(g, cx, cy, rr, pct == 100 ? 0x6630A050 : 0x3330A050);
			if (pct < 100) {
				g.drawString(font, fmt(range * pct / 100.0), cx + 3, cy - rr - 9, 0xFF2F5A3C, false);
			}
		}
		g.fill(cx, cy - r + 2, cx + 1, cy + r - 2, 0x2230A050);
		g.fill(cx - r + 2, cy, cx + r - 2, cy + 1, 0x2230A050);
		for (int deg = 0; deg < 360; deg += 10) {
			boolean major = deg % 90 == 0;
			double a = Math.toRadians(deg - 90);
			line(g, cx + (int) (Math.cos(a) * (r - 1)), cy + (int) (Math.sin(a) * (r - 1)), cx + (int) (Math.cos(a) * (r - (major ? 6 : 3))),
					cy + (int) (Math.sin(a) * (r - (major ? 6 : 3))), major ? 0xAA3CFF6A : 0x4430A050);
		}
		// north turns round the ring (the scope is the hull's, nose up)
		double h = Math.toRadians(v.heading);
		double nf = -Math.cos(h), nr = Math.sin(h);
		int nx = cx + (int) Math.round(nr * (r - 10)), ny = cy - (int) Math.round(nf * (r - 10));
		g.drawString(font, "N", nx - 2, ny - 4, AMBER, false);
		// the sweep with its afterglow (the ECS station's)
		for (int i = 7; i >= 0; i--) {
			double a = anim * 1.6 - i * 0.05;
			int col = i == 0 ? 0x993CFF6A : alpha(PHOS, 0x40 - i * 5);
			line(g, cx, cy, cx + (int) (Math.cos(a) * r), cy + (int) (Math.sin(a) * r), col);
		}
		// the automatic grab's reach
		boolean auto = (v.auto & (LimbStationRules.AUTO_MOBS | LimbStationRules.AUTO_PLAYERS | LimbStationRules.AUTO_CRAFT)) != 0;
		if (Float.isFinite(v.autoRange) && v.autoRange > 0) {
			dashedCircle(g, cx, cy, (int) Math.round(v.autoRange * s), auto ? alpha(AMBER, 0xB0) : 0x553A6A4A, 3, 3);
			if (auto) {
				g.drawString(font, tr("view.auto"), cx - (int) Math.round(v.autoRange * s * 0.7) - 4, cy + (int) Math.round(v.autoRange * s * 0.7), AMBER, false);
			}
		}
		supportPolygon(g, v, cx, cy, s);
		// the hull, nose up
		int hf = Math.max(2, (int) Math.round(v.halfF * s)), hr = Math.max(2, (int) Math.round(v.halfR * s));
		g.fill(cx - hr, cy - hf, cx + hr + 1, cy + hf + 1, 0x5530A050);
		frame(g, cx - hr, cy - hf, 2 * hr + 1, 2 * hf + 1, PHOS);
		line(g, cx - 3, cy - hf - 1, cx, cy - hf - 5, PHOS);
		line(g, cx + 3, cy - hf - 1, cx, cy - hf - 5, PHOS);
		// the goal
		if (Float.isFinite(v.goalF)) {
			double gx = v.goalR * s, gy = -v.goalF * s, gl = Math.hypot(gx, gy);
			double k = gl > r - 4 ? (r - 4) / gl : 1.0;
			int px = cx + (int) Math.round(gx * k), py = cy + (int) Math.round(gy * k);
			dashed(g, cx, cy, px, py, alpha(PHOS, 0xA0), 3, 3);
			brackets(g, px, py, 4, PHOS);
			if (Float.isFinite(v.left) && v.left > 0.05) {
				g.drawString(font, fmt(v.left), px + 6, py - 4, PHOS, false);   // there: only the brackets (the label sat on the centre)
			}
		}
		// the living things round it
		long blink = (long) (anim * 4);
		for (int i = 0; i < v.targetCount(); i++) {
			int px = cx + (int) Math.round(v.targets[3 * i + 1] * s), py = cy - (int) Math.round(v.targets[3 * i] * s);
			if (Math.hypot(px - cx, py - cy) > r) {
				continue;
			}
			int kind = v.kinds[i];
			boolean inReach = Math.hypot(v.targets[3 * i], v.targets[3 * i + 1]) <= v.autoRange;
			switch (kind) {
				case LimbStationViewPacket.HOSTILE -> {
					int c = inReach && auto && blink % 2 == 0 ? 0xFFFFD0C0 : WARN;
					line(g, px - 3, py + 2, px, py - 3, c);
					line(g, px, py - 3, px + 3, py + 2, c);
					line(g, px - 3, py + 2, px + 3, py + 2, c);
					if (inReach && auto) {
						brackets(g, px, py, 5, WARN);
					}
				}
				case LimbStationViewPacket.PLAYER -> frame(g, px - 2, py - 2, 5, 5, FRIEND);
				case LimbStationViewPacket.HELD -> {
					g.fill(px - 2, py - 2, px + 3, py + 3, AMBER);
					circle(g, px, py, 5, AMBER);
				}
				default -> g.fill(px - 1, py - 1, px + 2, py + 2, 0xFF7FD08F);
			}
		}
		// the arms: base to claw in the task's colour; the hold
		for (int i = 0; i < v.armCount(); i++) {
			arm(g, v, i, cx, cy, s, false, hover == i, anim);
		}
		// the centre of mass
		g.fill(cx - 3, cy, cx + 4, cy + 1, TEXT);
		g.fill(cx, cy - 3, cx + 1, cy + 4, TEXT);
		g.drawString(font, tr("view.scale") + " " + fmt(range), x + 3, y + size - 10, MUTED, false);
	}

	/** Arm {@code i} on the plan view ({@code side} false) or the elevation (true; x forward, y up). */
	private static void arm(GuiGraphics g, LimbStationViewPacket v, int i, int cx, int cy, double s, boolean side, boolean lit, double anim) {
		float[] a = v.arms;
		int o = 9 * i;
		int bx = px(a, o, cx, s, side), by = py(a, o, cy, s, side);
		int col = taskColor(v.task[i]);
		if (lit && Float.isFinite(v.reach[i])) {
			dashedCircle(g, bx, by, (int) Math.round(v.reach[i] * s), alpha(col, 0x90), 2, 2);
		}
		if (Float.isFinite(a[o + 3])) {
			int kx = px(a, o + 3, cx, s, side), ky = py(a, o + 3, cy, s, side);
			line(g, bx, by, kx, ky, lit ? 0xFFFFFFFF : col);
			g.fill(kx - 1, ky - 1, kx + 2, ky + 2, lit ? 0xFFFFFFFF : col);
			if (v.holding[i] != 0) {
				circle(g, kx, ky, 3, AMBER);
			}
			if (Float.isFinite(a[o + 6]) && v.crawl[i] == LimbCrawlPlan.REACHING && (long) (anim * 4) % 2 == 0) {
				dashed(g, kx, ky, px(a, o + 6, cx, s, side), py(a, o + 6, cy, s, side), alpha(CYAN, 0xA0), 2, 2);
			}
		}
		if (Float.isFinite(a[o + 6])) {
			int hx = px(a, o + 6, cx, s, side), hy = py(a, o + 6, cy, s, side);
			boolean held = v.crawl[i] == LimbCrawlPlan.GRIPPING;
			diamond(g, hx, hy, 3, held ? CYAN : alpha(CYAN, 0x90), held);
		}
		g.fill(bx - 1, by - 1, bx + 2, by + 2, lit ? 0xFFFFFFFF : PHOS);
	}

	private static int px(float[] a, int o, int cx, double s, boolean side) {
		return cx + (int) Math.round((side ? a[o] : a[o + 1]) * s);
	}

	private static int py(float[] a, int o, int cy, double s, boolean side) {
		return cy - (int) Math.round((side ? a[o + 2] : a[o]) * s);
	}

	private static void diamond(GuiGraphics g, int x, int y, int r, int color, boolean filled) {
		for (int k = -r; k <= r; k++) {
			int w = r - Math.abs(k);
			if (filled) {
				g.fill(x - w, y + k, x + w + 1, y + k + 1, color);
			} else {
				g.fill(x - w, y + k, x - w + 1, y + k + 1, color);
				g.fill(x + w, y + k, x + w + 1, y + k + 1, color);
			}
		}
	}

	/**
	 * The ground holds under the hull as a shaded polygon round the centre of mass (the crawl's support): green, amber or red
	 * by how far inside it stands.
	 */
	private static void supportPolygon(GuiGraphics g, LimbStationViewPacket v, int cx, int cy, double s) {
		int n = 0;
		double[][] pts = new double[v.armCount()][];
		for (int i = 0; i < v.armCount(); i++) {
			float[] a = v.arms;
			int o = 9 * i;
			if (v.crawl[i] == LimbCrawlPlan.GRIPPING && Float.isFinite(a[o + 6]) && a[o + 8] < -v.halfU + 0.6) {
				pts[n++] = new double[] {cx + a[o + 7] * s, cy - a[o + 6] * s};
			}
		}
		if (n < 3) {
			return;
		}
		int[] hull = hull(pts, n);
		if (hull.length < 3) {
			return;
		}
		int col = marginColor(v.margin);
		double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		for (int k : hull) {
			minY = Math.min(minY, pts[k][1]);
			maxY = Math.max(maxY, pts[k][1]);
		}
		// scan lines across the convex polygon
		for (int yy = (int) Math.ceil(minY); yy <= (int) Math.floor(maxY); yy++) {
			double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
			for (int e = 0; e < hull.length; e++) {
				double[] p = pts[hull[e]], q = pts[hull[(e + 1) % hull.length]];
				if (p[1] == q[1] || yy < Math.min(p[1], q[1]) || yy > Math.max(p[1], q[1])) {
					continue;
				}
				double t = (yy - p[1]) / (q[1] - p[1]), xx = p[0] + t * (q[0] - p[0]);
				lo = Math.min(lo, xx);
				hi = Math.max(hi, xx);
			}
			if (hi >= lo) {
				g.fill((int) Math.round(lo), yy, (int) Math.round(hi) + 1, yy + 1, alpha(col, 0x2C));
			}
		}
		for (int e = 0; e < hull.length; e++) {
			double[] p = pts[hull[e]], q = pts[hull[(e + 1) % hull.length]];
			line(g, (int) Math.round(p[0]), (int) Math.round(p[1]), (int) Math.round(q[0]), (int) Math.round(q[1]), alpha(col, 0xC0));
		}
	}

	/** The convex hull of the first {@code n} points (gift wrapping; indices, in order). */
	static int[] hull(double[][] pts, int n) {
		int start = 0;
		for (int k = 1; k < n; k++) {
			if (pts[k][0] < pts[start][0] || pts[k][0] == pts[start][0] && pts[k][1] < pts[start][1]) {
				start = k;
			}
		}
		int[] out = new int[n];
		int h = 0, p = start;
		do {
			out[h++] = p;
			int q = (p + 1) % n;
			for (int r = 0; r < n; r++) {
				double cr = (pts[q][0] - pts[p][0]) * (pts[r][1] - pts[p][1]) - (pts[q][1] - pts[p][1]) * (pts[r][0] - pts[p][0]);
				if (cr < 0) {
					q = r;
				}
			}
			p = q;
		} while (p != start && h < n);
		return java.util.Arrays.copyOf(out, h);
	}

	// ---- the side elevation: nose to the right -----------------------------------------------------------------------

	private static void elevation(GuiGraphics g, Font font, LimbStationViewPacket v, int x, int y, int w, int h, double range, int hover) {
		RadarWorkstationUi.drawGroupBox(g, font, x, y + 4, w, h - 4, tr("view.side"));
		int cx = x + w / 2, cy = y + 4 + (h - 4) / 2;
		double s = Math.min((w / 2.0 - 4) / range, (h - 10) / (2.0 * Math.max(v.halfU + 1.0, Float.isFinite(v.ground) ? v.ground : 0.0) + 2.0));
		if (Float.isFinite(v.ground)) {
			int gy = cy + (int) Math.round(v.ground * s);
			if (gy < y + h - 1) {
				g.fill(x + 1, gy, x + w - 1, gy + 1, 0xFF6A5A3A);
				for (int gx = x + 3; gx < x + w - 2; gx += 4) {
					g.fill(gx, gy + 1, gx + 1, Math.min(y + h - 1, gy + 3), 0x666A5A3A);
				}
			}
		}
		int hf = Math.max(2, (int) Math.round(v.halfF * s)), hu = Math.max(2, (int) Math.round(v.halfU * s));
		g.fill(cx - hf, cy - hu, cx + hf + 1, cy + hu + 1, 0x5530A050);
		frame(g, cx - hf, cy - hu, 2 * hf + 1, 2 * hu + 1, PHOS);
		line(g, cx + hf + 1, cy - 2, cx + hf + 4, cy, PHOS);
		line(g, cx + hf + 1, cy + 2, cx + hf + 4, cy, PHOS);
		g.enableScissor(x + 1, y + 5, x + w - 1, y + h - 1);
		for (int i = 0; i < v.armCount(); i++) {
			arm(g, v, i, cx, cy, s, true, hover == i, 0.0);
		}
		if (Float.isFinite(v.goalF)) {
			int gx = cx + (int) Math.round(Math.max(-range, Math.min(range, v.goalF)) * s), gy = cy - (int) Math.round(v.goalU * s);
			brackets(g, gx, gy, 3, PHOS);
		}
		g.disableScissor();
		String tilt = String.format(Locale.ROOT, "%s %.0f°", tr("view.tilt"), v.tilt);
		g.drawString(font, tilt, x + w - 4 - font.width(tilt), y + 8, v.tilt > 20 ? WARN : v.tilt > 10 ? AMBER : MUTED, false);
	}

	// ---- the arms' list ------------------------------------------------------------------------------------------------

	private static void list(GuiGraphics g, Font font, LimbStationViewPacket v, int x, int y, int w, int h, int hover) {
		RadarWorkstationUi.drawGroupBox(g, font, x, y + 4, w, h - 4, tr("view.arms"));
		int rows = rows(h), ly = y + 12;
		int[] seen = new int[6];
		String[] sides = {"up", "down", "front", "back", "left", "right"};
		for (int i = 0; i < Math.min(rows, v.armCount()); i++) {
			int o = 9 * i, ry = ly + i * ROW;
			float[] a = v.arms;
			String sd = side(a[o], a[o + 1], a[o + 2]);
			int si = java.util.Arrays.asList(sides).indexOf(sd);
			seen[si]++;
			String name = Component.translatable("message.radaraddon.limb_station.view.side." + sd).getString() + (seen[si] > 1 ? seen[si] : "");
			if (hover == i) {
				g.fill(x + 2, ry - 1, x + w - 2, ry + ROW - 1, 0x3330A050);
			}
			int col = taskColor(v.task[i]);
			g.fill(x + 5, ry + 2, x + 9, ry + 6, col);
			g.drawString(font, name, x + 12, ry, TEXT, false);
			String st = state(v, i);
			g.drawString(font, font.plainSubstrByWidth(st, w - 96), x + 34, ry, col, false);
			// how far it is stretched: claw from base over its reach
			double frac = Float.isFinite(a[o + 3]) && Float.isFinite(v.reach[i]) && v.reach[i] > 0
					? Math.sqrt(sq(a[o + 3] - a[o]) + sq(a[o + 4] - a[o + 1]) + sq(a[o + 5] - a[o + 2])) / v.reach[i] : 0.0;
			bar(g, x + w - 52, ry + 2, 46, 4, frac, frac >= 0.9 ? WARN : frac >= 0.7 ? AMBER : PHOS);
		}
		if (v.armCount() > rows) {
			g.drawString(font, "+" + (v.armCount() - rows), x + w - 18, y + h - 10, MUTED, false);
		}
		if (v.armCount() == 0) {
			g.drawString(font, tr("view.no_arms"), x + 8, ly, MUTED, false);
		}
	}

	/** An arm's line: its crawl state while crawling (reaching, gripping, spare), else its task. */
	static String state(LimbStationViewPacket v, int i) {
		int c = v.crawl[i];
		if (c == LimbCrawlPlan.REACHING || c == LimbCrawlPlan.GRIPPING || c == LimbCrawlPlan.SPARE) {
			return Component.translatable("message.radaraddon.limb_station.view.crawl." + c).getString();
		}
		return Component.translatable("message.radaraddon.limb_station.task." + Math.max(0, Math.min(LimbTentacle.TASK_GRIP, v.task[i]))).getString();
	}

	// ---- the status line ----------------------------------------------------------------------------------------------

	private static void status(GuiGraphics g, Font font, LimbStationViewPacket v, int x, int y, int w) {
		String s;
		int col;
		if (v.grips >= 0) {
			String m = v.margin == Float.POSITIVE_INFINITY ? tr("view.hanging") : Float.isFinite(v.margin) ? fmt(v.margin) : "-";
			s = Component.translatable("message.radaraddon.limb_station.view.crawl_line", v.grips, m, Float.isFinite(v.left) ? fmt(v.left) : "-").getString();
			String why = LimbStationStatePacket.WHY[Math.max(0, Math.min(LimbStationStatePacket.WHY.length - 1, v.why))];
			if (!why.isEmpty()) {
				s += "  " + Component.translatable("message.radaraddon.limb_crawl.hud." + why).getString();
			}
			col = marginColor(v.margin);
		} else {
			s = tr("view.not_crawling");
			col = MUTED;
		}
		g.drawString(font, font.plainSubstrByWidth(s, w - 70), x + 2, y, col, false);
		String gr = Float.isFinite(v.ground) ? tr("view.ground") + " " + fmt(v.ground) : "";
		g.drawString(font, gr, x + w - 2 - font.width(gr), y, MUTED, false);
	}

	// ---- drawing (fills only, as the ECS station's kit does) ---------------------------------------------------------------

	static int alpha(int argb, int a) {
		return (Math.max(0, Math.min(255, a)) << 24) | (argb & 0x00FFFFFF);
	}

	static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + 1, color);
		g.fill(x, y + h - 1, x + w, y + h, color);
		g.fill(x, y, x + 1, y + h, color);
		g.fill(x + w - 1, y, x + w, y + h, color);
	}

	static void bar(GuiGraphics g, int x, int y, int w, int h, double frac, int color) {
		g.fill(x, y, x + w, y + h, 0xFF0A1810);
		int f = (int) Math.round(Math.max(0, Math.min(1, frac)) * w);
		if (f > 0) {
			g.fill(x, y, x + f, y + h, color);
		}
	}

	static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
		dashed(g, x0, y0, x1, y1, color, 1, 0);
	}

	static void dashed(GuiGraphics g, int x0, int y0, int x1, int y1, int color, int on, int off) {
		int n = Math.min(768, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
		if (n == 0) {
			g.fill(x0, y0, x0 + 1, y0 + 1, color);
			return;
		}
		for (int i = 0; i <= n; i++) {
			if (i % (on + off) >= on) {
				continue;
			}
			int px = x0 + (int) Math.round((x1 - x0) * (i / (double) n)), py = y0 + (int) Math.round((y1 - y0) * (i / (double) n));
			g.fill(px, py, px + 1, py + 1, color);
		}
	}

	static void circle(GuiGraphics g, int cx, int cy, int r, int color) {
		dashedCircle(g, cx, cy, r, color, 1, 0);
	}

	static void dashedCircle(GuiGraphics g, int cx, int cy, int r, int color, int on, int off) {
		if (r <= 0 || r > 4096) {
			return;
		}
		int steps = Math.max(24, Math.min(720, (int) (r * 6.3)));
		for (int i = 0; i < steps; i++) {
			if (i % (on + off) >= on) {
				continue;
			}
			double a = i * Math.PI * 2 / steps;
			int px = cx + (int) Math.round(Math.cos(a) * r), py = cy + (int) Math.round(Math.sin(a) * r);
			g.fill(px, py, px + 1, py + 1, color);
		}
	}

	static void brackets(GuiGraphics g, int x, int y, int r, int color) {
		int l = Math.max(2, r / 2);
		g.fill(x - r, y - r, x - r + l, y - r + 1, color);
		g.fill(x - r, y - r, x - r + 1, y - r + l, color);
		g.fill(x + r - l + 1, y - r, x + r + 1, y - r + 1, color);
		g.fill(x + r, y - r, x + r + 1, y - r + l, color);
		g.fill(x - r, y + r, x - r + l, y + r + 1, color);
		g.fill(x - r, y + r - l + 1, x - r + 1, y + r + 1, color);
		g.fill(x + r - l + 1, y + r, x + r + 1, y + r + 1, color);
		g.fill(x + r, y + r - l + 1, x + r + 1, y + r + 1, color);
	}

	private static double sq(double d) {
		return d * d;
	}

	private static String fmt(double d) {
		return String.format(Locale.ROOT, d >= 10 || d <= -10 ? "%.0f" : "%.1f", d);
	}

	private static String tr(String key) {
		return Component.translatable("message.radaraddon.limb_station." + key).getString();
	}
}
