package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.StrikeZoneXaeroOverlay;
import com.yourname.radaraddon.network.StrikeZoneSyncPacket;
import com.yourname.radaraddon.strike.BomberRaidSnap;
import com.yourname.radaraddon.strike.StrikeZoneSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * GPS / COP / 机载地图上的炸战区红圈。只挂 {@link WorldMapApi#paint}。
 */
public final class WorldMapStrikeOverlay {

	private static List<StrikeZoneSnap> snaps = List.of();
	private static BomberRaidSnap raid = BomberRaidSnap.inactive();

	private WorldMapStrikeOverlay() {}

	public static void accept(StrikeZoneSyncPacket pkt) {
		if (pkt == null || pkt.snaps == null || pkt.snaps.isEmpty()) {
			snaps = List.of();
		} else {
			List<StrikeZoneSnap> copy = new ArrayList<>(pkt.snaps.size());
			for (StrikeZoneSnap s : pkt.snaps) {
				if (s != null && s.active) copy.add(s);
			}
			snaps = Collections.unmodifiableList(copy);
		}
		raid = pkt == null || pkt.raid == null ? BomberRaidSnap.inactive() : pkt.raid;
		try {
			StrikeZoneXaeroOverlay.sync(snaps);
			StrikeZoneXaeroOverlay.syncRaid(raid);
		} catch (Throwable ignored) {}
	}

	public static StrikeZoneSnap current() {
		return snaps.isEmpty() ? StrikeZoneSnap.inactive() : snaps.get(0);
	}

	public static List<StrikeZoneSnap> all() {
		return snaps == null ? List.of() : snaps;
	}

	public static void clear() {
		snaps = List.of();
		raid = BomberRaidSnap.inactive();
		try {
			StrikeZoneXaeroOverlay.clear();
		} catch (Throwable ignored) {}
	}

	public static void draw(GuiGraphics g, int x, int y, int w, int h, WorldMapView view) {
		boolean zones = snaps != null && !snaps.isEmpty();
		boolean raids = raid != null && raid.active && raid.count > 0;
		if (g == null || view == null || (!zones && !raids)) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		g.enableScissor(x, y, x + w, y + h);
		try {
			if (zones) {
				for (StrikeZoneSnap snap : snaps) {
					if (snap == null || !snap.active) continue;
					int[] s = view.worldToScreen(snap.x, snap.z, x, y, w, h);
					int r = Math.max(4, (int) Math.round(snap.radius * view.pxPerBlock));
					RadioCopChrome.fillAnnulus(g, s[0], s[1], Math.max(1, r - 3), r + 1, 0xCCE02020);
					RadioCopChrome.fillDisc(g, s[0], s[1], Math.max(2, r - 4), 0x33E02020);
					drawHp(g, s[0], s[1] - r - 10, snap);
					Font font = mc.font;
					String t = String.format("战区  %ds  %.0f/%.0f", Math.max(0, snap.remainSec), snap.hp, snap.maxHp);
					g.drawString(font, t, s[0] - font.width(t) / 2, s[1] - r - 22, 0xFFFFE8E0, false);
				}
			}
			if (raids) {
				int n = Math.min(BomberRaidSnap.MAX, raid.count);
				int[] sx = new int[n];
				int[] sy = new int[n];
				for (int i = 0; i < n; i++) {
					int[] s = view.worldToScreen(raid.x[i], raid.z[i], x, y, w, h);
					sx[i] = s[0];
					sy[i] = s[1];
				}
				com.yourname.radaraddon.client.BomberRaidMapPaint.paint(
						g, mc.font, sx, sy, n, raid.heading, raid.live);
			}
		} finally {
			g.disableScissor();
		}
	}

	private static void drawHp(GuiGraphics g, int cx, int cy, StrikeZoneSnap s) {
		int bw = 52;
		int bh = 4;
		int x0 = cx - bw / 2;
		g.fill(x0 - 1, cy - 1, x0 + bw + 1, cy + bh + 1, 0xFF1A1010);
		float pct = s.maxHp <= 0.01f ? 0f : Mth.clamp(s.hp / s.maxHp, 0f, 1f);
		int fill = Math.max(0, Math.round(bw * pct));
		int col = pct > 0.45f ? 0xFFE8C040 : 0xFFE04030;
		if (fill > 0) g.fill(x0, cy, x0 + fill, cy + bh, col);
	}
}
