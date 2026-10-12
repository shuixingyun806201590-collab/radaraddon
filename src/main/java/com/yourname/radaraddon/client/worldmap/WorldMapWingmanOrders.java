package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.WingmanHudClient;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanApproachPhase;
import com.yourname.radaraddon.wingman.WingmanMode;
import com.yourname.radaraddon.wingman.WingmanOrbit;
import com.yourname.radaraddon.wingman.WingmanStripSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 站台态势图航点叠层：GPS 叉、盘旋圆、进场虚线、光标坐标。
 * 只在 {@link WorldMapApi#paint} 之后画，不改 Painter。
 */
public final class WorldMapWingmanOrders {

	private WorldMapWingmanOrders() {}

	public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h, WorldMapView view,
							int mx, int my, WorldMapWingmanTool tool) {
		if (g == null || view == null || font == null) return;
		g.enableScissor(x, y, x + w, y + h);
		try {
			boolean orbit = tool == WorldMapWingmanTool.ORBIT
					|| modeOfSelected() == WingmanMode.ORBIT;
			if (WingmanHudClient.hasGps) {
				paintCross(g, font, view, x, y, w, h, WingmanHudClient.gpsX, WingmanHudClient.gpsZ);
				if (orbit) {
					paintCircle(g, view, x, y, w, h, WingmanHudClient.gpsX, WingmanHudClient.gpsZ,
							WingmanOrbit.RADIUS, RadarWorkstationUi.MIL_AMBER);
				}
			} else if (orbit) {
				WingmanStripSnap s = selectedStrip();
				if (s != null && s.alive) {
					paintCircle(g, view, x, y, w, h, s.x, s.z, WingmanOrbit.RADIUS,
							RadarWorkstationUi.MIL_AMBER);
				}
			}
			paintSelectedRing(g, view, x, y, w, h);
			paintApproach(g, view, x, y, w, h);
		} finally {
			g.disableScissor();
		}
		paintCursor(g, font, x, y, w, h, view, mx, my);
	}

	private static void paintCross(GuiGraphics g, Font font, WorldMapView view, int x, int y, int w, int h,
								   double wx, double wz) {
		int[] p = view.worldToScreen(wx, wz, x, y, w, h);
		if (p[0] < x - 12 || p[1] < y - 12 || p[0] > x + w + 12 || p[1] > y + h + 12) return;
		int col = RadarWorkstationUi.MIL_AMBER;
		HmdSymbology.line(g, p[0] - 7, p[1], p[0] + 7, p[1], col);
		HmdSymbology.line(g, p[0], p[1] - 7, p[0], p[1] + 7, col);
		g.drawString(font, "GPS", p[0] + 8, p[1] - 4, col, false);
	}

	private static void paintCircle(GuiGraphics g, WorldMapView view, int x, int y, int w, int h,
									double cx, double cz, double radius, int color) {
		int n = 36;
		int prevX = 0;
		int prevY = 0;
		for (int i = 0; i <= n; i++) {
			double a = (Math.PI * 2.0) * i / n;
			int[] p = view.worldToScreen(cx + Math.cos(a) * radius, cz + Math.sin(a) * radius, x, y, w, h);
			if (i > 0) {
				HmdSymbology.line(g, prevX, prevY, p[0], p[1], color);
			}
			prevX = p[0];
			prevY = p[1];
		}
	}

	private static void paintSelectedRing(GuiGraphics g, WorldMapView view, int x, int y, int w, int h) {
		WingmanStripSnap s = selectedStrip();
		if (s == null || !s.alive) return;
		int[] p = view.worldToScreen(s.x, s.z, x, y, w, h);
		if (p[0] < x - 10 || p[1] < y - 10 || p[0] > x + w + 10 || p[1] > y + h + 10) return;
		int col = 0xFFFFD060;
		g.fill(p[0] - 8, p[1] - 8, p[0] - 7, p[1] + 9, col);
		g.fill(p[0] + 7, p[1] - 8, p[0] + 8, p[1] + 9, col);
		g.fill(p[0] - 8, p[1] - 8, p[0] + 8, p[1] - 7, col);
		g.fill(p[0] - 8, p[1] + 7, p[0] + 8, p[1] + 8, col);
	}

	private static void paintApproach(GuiGraphics g, WorldMapView view, int x, int y, int w, int h) {
		if (modeOfSelected() != WingmanMode.RTB) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 home = stationWorld(mc);
		float yaw = 0f;
		Entity e = WingmanHudClient.selectedEntityId != 0
				? mc.level.getEntity(WingmanHudClient.selectedEntityId) : null;
		if (e instanceof LoyalWingmanEntity wm) {
			yaw = wm.getInitialYaw();
			BlockPos hp = wm.homeRack();
			if (hp != null && !hp.equals(BlockPos.ZERO)) {
				Vec3 hw = blockWorld(mc, hp);
				if (hw != null) home = hw;
			}
		}
		if (home == null) return;
		float rad = yaw * ((float) Math.PI / 180f);
		double bx = home.x + Mth.sin(rad) * 22.0;
		double bz = home.z - Mth.cos(rad) * 22.0;
		int[] a = view.worldToScreen(home.x, home.z, x, y, w, h);
		int[] b = view.worldToScreen(bx, bz, x, y, w, h);
		HmdSymbology.dashedLine(g, a[0], a[1], b[0], b[1], RadarWorkstationUi.MIL_AMBER);
		String ils = WingmanApproachPhase.fromStatus(WingmanHudClient.status);
		if (!ils.isEmpty()) {
			g.drawString(mc.font, ils, a[0] + 4, a[1] - 10, RadarWorkstationUi.MIL_AMBER, false);
		}
	}

	private static void paintCursor(GuiGraphics g, Font font, int x, int y, int w, int h,
									WorldMapView view, int mx, int my) {
		if (mx < x || my < y || mx >= x + w || my >= y + h) return;
		Vec3 hit = view.screenToWorld(mx, my, x, y, w, h);
		if (hit == null) return;
		String line = String.format("xz %.0f, %.0f", hit.x, hit.z);
		g.drawString(font, line, x + 4, y + h - 11, RadarWorkstationUi.MIL_TEXT, false);
	}

	private static WingmanStripSnap selectedStrip() {
		var strips = WingmanHudClient.strips;
		int i = WingmanHudClient.selected;
		if (strips == null || i < 0 || i >= strips.size()) return null;
		return strips.get(i);
	}

	private static WingmanMode modeOfSelected() {
		WingmanStripSnap s = selectedStrip();
		if (s == null || !s.alive) return WingmanMode.HOLD;
		return WingmanMode.byOrdinal(s.modeOrd);
	}

	private static Vec3 stationWorld(Minecraft mc) {
		return blockWorld(mc, WingmanHudClient.station);
	}

	private static Vec3 blockWorld(Minecraft mc, BlockPos p) {
		if (mc.level == null || p == null || p.equals(BlockPos.ZERO)) return null;
		Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, p);
		if (ship != null) {
			Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
			if (w != null) return w;
		}
		return Vec3.atCenterOf(p);
	}
}
