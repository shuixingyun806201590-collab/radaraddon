package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.ops.OpsMapClient;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.network.OpsMapSyncPacket;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import com.yourname.radaraddon.network.OpsMapHot;

/** 运维 GPS 热点叠层：卡顿区块热力，与机载火控 GPS 分离。 */
public final class WorldMapOpsOverlay {

	private WorldMapOpsOverlay() {}

	public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h, WorldMapView view) {
		for (OpsMapHot hot : OpsMapClient.hot) {
			double wx0 = hot.cx() << 4;
			double wz0 = hot.cz() << 4;
			int[] a = view.worldToScreen(wx0, wz0, x, y, w, h);
			int[] b = view.worldToScreen(wx0 + 16, wz0 + 16, x, y, w, h);
			int x0 = Math.min(a[0], b[0]);
			int y0 = Math.min(a[1], b[1]);
			int x1 = Math.max(a[0], b[0]);
			int y1 = Math.max(a[1], b[1]);
			if (x1 < x || y1 < y || x0 > x + w || y0 > y + h) continue;
			x0 = Math.max(x, x0);
			y0 = Math.max(y, y0);
			x1 = Math.min(x + w, x1);
			y1 = Math.min(y + h, y1);
			if (x1 <= x0 || y1 <= y0) continue;
			int alpha = Math.min(180, 50 + hot.score());
			int fill = (alpha << 24) | (hot.score() > 120 ? 0xCC3322 : 0xE0A020);
			g.fill(x0, y0, x1, y1, fill);
			g.fill(x0, y0, x1, y0 + 1, 0xFFFFEE88);
			g.fill(x0, y0, x0 + 1, y1, 0xFFFFEE88);
			if (x1 - x0 >= 28) {
				String lab = hot.score() + " i" + hot.items() + " m" + hot.living();
				g.drawString(font, lab, x0 + 2, y0 + 2, RadarWorkstationUi.MIL_AMBER, false);
			}
		}
	}
}
