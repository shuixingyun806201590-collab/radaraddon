package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.worldmap.RadioCopChrome;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 轰炸机编队地图标：菱形连线 + 机头三角 + 右侧一块铭牌。
 * 顶层类，禁止塞进 EventBus / Screen。
 */
public final class BomberRaidMapPaint {

	private static final int LINE = 0xD0C8A24A;
	private static final int PLANE = 0xFFE8C860;
	private static final int NOSE = 0xFFF8F0C8;
	private static final int PLATE = 0xD0181008;
	private static final int EDGE = 0xFFE8C040;

	private BomberRaidMapPaint() {
	}

	public static void paint(GuiGraphics g, Font font, int[] sx, int[] sy, int n,
			float headingDeg, boolean live) {
		if (g == null || sx == null || sy == null || n <= 0) {
			return;
		}
		n = Math.min(n, Math.min(sx.length, sy.length));
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		int cx = 0;
		int cy = 0;
		int seen = 0;
		for (int i = 0; i < n; i++) {
			if (!onMap(sx[i], sy[i])) {
				continue;
			}
			minX = Math.min(minX, sx[i]);
			minY = Math.min(minY, sy[i]);
			maxX = Math.max(maxX, sx[i]);
			maxY = Math.max(maxY, sy[i]);
			cx += sx[i];
			cy += sy[i];
			seen++;
		}
		if (seen <= 0) {
			return;
		}
		cx /= seen;
		cy /= seen;
		link(g, sx, sy, n, 0, 1);
		link(g, sx, sy, n, 1, 3);
		link(g, sx, sy, n, 3, 2);
		link(g, sx, sy, n, 2, 0);
		double rad = Math.toRadians(headingDeg);
		double hx = -Math.sin(rad);
		double hz = Math.cos(rad);
		int arrow = Math.max(10, Math.min(28, (maxX - minX + maxY - minY) / 4 + 12));
		int ax = cx + (int) Math.round(hx * arrow);
		int ay = cy + (int) Math.round(hz * arrow);
		RadioCopChrome.thickLine(g, cx, cy, ax, ay, 1, LINE);
		int rx = (int) Math.round(-hz * 4);
		int ry = (int) Math.round(hx * 4);
		RadioCopChrome.line(g, ax, ay, ax - (int) Math.round(hx * 6) + rx, ay - (int) Math.round(hz * 6) + ry, NOSE);
		RadioCopChrome.line(g, ax, ay, ax - (int) Math.round(hx * 6) - rx, ay - (int) Math.round(hz * 6) - ry, NOSE);
		for (int i = 0; i < n; i++) {
			if (!onMap(sx[i], sy[i])) {
				continue;
			}
			plane(g, sx[i], sy[i], hx, hz);
		}
		if (font != null) {
			String t = live ? "IL-28 编队  " + seen + "架" : "IL-28 编队  远距";
			int tw = font.width(t);
			int px = maxX + 10;
			int py = Math.max(4, (minY + maxY) / 2 - 6);
			g.fill(px - 2, py - 3, px + tw + 6, py + 12, PLATE);
			g.fill(px - 2, py - 3, px, py + 12, EDGE);
			g.drawString(font, t, px + 2, py, 0xFFFFE8B0, false);
		}
	}

	private static void link(GuiGraphics g, int[] sx, int[] sy, int n, int a, int b) {
		if (a >= n || b >= n) {
			return;
		}
		if (!onMap(sx[a], sy[a]) || !onMap(sx[b], sy[b])) {
			return;
		}
		RadioCopChrome.dashedLine(g, sx[a], sy[a], sx[b], sy[b], LINE);
	}

	private static void plane(GuiGraphics g, int x, int y, double hx, double hz) {
		int nx = x + (int) Math.round(hx * 5);
		int ny = y + (int) Math.round(hz * 5);
		int wx = (int) Math.round(-hz * 3);
		int wy = (int) Math.round(hx * 3);
		RadioCopChrome.thickLine(g, x - wx, y - wy, x + wx, y + wy, 1, PLANE);
		RadioCopChrome.thickLine(g, x - wx, y - wy, nx, ny, 1, PLANE);
		RadioCopChrome.thickLine(g, x + wx, y + wy, nx, ny, 1, PLANE);
		g.fill(nx - 1, ny - 1, nx + 2, ny + 2, NOSE);
	}

	private static boolean onMap(int x, int y) {
		return x > -40 && y > -40 && x < 4000 && y < 2400;
	}

}
