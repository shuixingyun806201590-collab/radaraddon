package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.hmd.StoresVisuals;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 站台 GPS：雷达接触点选 + 挂架条。顶层类，禁止塞进 Screen。
 */
public final class WorldMapWingmanWeapons {

	public static final int CONTACT_R = 10;
	public static final int STORE_TILE = 22;
	public static final int STORE_GAP = 4;
	public static final int FIRE_W = 40;

	private WorldMapWingmanWeapons() {}

	public static long pickContact(@Nullable BlockPos station, WorldMapView view,
								   int x, int y, int w, int h, double mx, double my) {
		if (station == null || view == null) return 0L;
		SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(station);
		if (feed == null || feed.targets == null) return 0L;
		long best = 0L;
		double bestD = CONTACT_R * (double) CONTACT_R;
		for (var t : feed.targets) {
			if (t == null || t.shipId() == 0L || t.iffFriend()) continue;
			Vec3 p = t.pos();
			if (p == null) continue;
			int[] s = view.worldToScreen(p.x, p.z, x, y, w, h);
			double d = (s[0] - mx) * (s[0] - mx) + (s[1] - my) * (s[1] - my);
			if (d < bestD) {
				bestD = d;
				best = t.shipId();
			}
		}
		return best;
	}

	public static long pickShip(@Nullable BlockPos station, WorldMapView view,
								int x, int y, int w, int h, double mx, double my) {
		return pickShip(station, view, x, y, w, h, mx, my, false);
	}

	public static long pickShip(@Nullable BlockPos station, WorldMapView view,
								int x, int y, int w, int h, double mx, double my, boolean generous) {
		if (!hasAesa(station)) return 0L;
		return pickContact(station, view, x, y, w, h, mx, my);
	}

	/** 站台 GPS：有 AESA 才认 VS 接触。条带 FLAG 或 feed 接触均可。 */
	public static boolean hasAesa(@Nullable BlockPos station) {
		if (station == null) return false;
		SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(station);
		return feed != null && feed.targets != null && !feed.targets.isEmpty();
	}

	public static void drawLock(GuiGraphics g, WorldMapView view,
								int x, int y, int w, int h, long lock) {
		if (g == null || view == null || lock == 0L) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Object ship = VS2ReflectionHelper.getShipById(mc.level, lock);
		Vec3 p = ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
		if (p == null) return;
		int[] s = view.worldToScreen(p.x, p.z, x, y, w, h);
		if (s[0] < x - 12 || s[1] < y - 12 || s[0] > x + w + 12 || s[1] > y + h + 12) return;
		int col = RadarWorkstationUi.MIL_AMBER;
		HmdSymbology.line(g, s[0] - 10, s[1] - 10, s[0] - 4, s[1] - 10, col);
		HmdSymbology.line(g, s[0] + 4, s[1] - 10, s[0] + 10, s[1] - 10, col);
		HmdSymbology.line(g, s[0] - 10, s[1] + 10, s[0] - 4, s[1] + 10, col);
		HmdSymbology.line(g, s[0] + 4, s[1] + 10, s[0] + 10, s[1] + 10, col);
		HmdSymbology.line(g, s[0] - 10, s[1] - 10, s[0] - 10, s[1] - 4, col);
		HmdSymbology.line(g, s[0] - 10, s[1] + 4, s[0] - 10, s[1] + 10, col);
		HmdSymbology.line(g, s[0] + 10, s[1] - 10, s[0] + 10, s[1] - 4, col);
		HmdSymbology.line(g, s[0] + 10, s[1] + 4, s[0] + 10, s[1] + 10, col);
	}

	public static void drawContacts(GuiGraphics g, Font font, WorldMapView view,
									int x, int y, int w, int h, @Nullable BlockPos station) {
		if (g == null || view == null || station == null) return;
		SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(station);
		if (feed == null) return;
		long lock = feed.primaryLockedId;
		g.enableScissor(x, y, x + w, y + h);
		try {
			if (feed.targets != null) {
				for (var t : feed.targets) {
					if (t == null || t.pos() == null || t.shipId() == 0L) continue;
					int[] s = view.worldToScreen(t.pos().x, t.pos().z, x, y, w, h);
					if (s[0] < x - 8 || s[1] < y - 8 || s[0] > x + w + 8 || s[1] > y + h + 8) continue;
					boolean locked = t.shipId() == lock;
					int col = t.iffFriend() ? HmdSymbology.FRIEND
							: (locked ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS);
					int r = locked ? 6 : 4;
					HmdSymbology.line(g, s[0] - r, s[1], s[0] + r, s[1], col);
					HmdSymbology.line(g, s[0], s[1] - r, s[0], s[1] + r, col);
					if (locked) {
						HmdSymbology.line(g, s[0] - 9, s[1] - 9, s[0] - 4, s[1] - 9, col);
						HmdSymbology.line(g, s[0] + 4, s[1] - 9, s[0] + 9, s[1] - 9, col);
						HmdSymbology.line(g, s[0] - 9, s[1] + 9, s[0] - 4, s[1] + 9, col);
						HmdSymbology.line(g, s[0] + 4, s[1] + 9, s[0] + 9, s[1] + 9, col);
						HmdSymbology.line(g, s[0] - 9, s[1] - 9, s[0] - 9, s[1] - 4, col);
						HmdSymbology.line(g, s[0] - 9, s[1] + 4, s[0] - 9, s[1] + 9, col);
						HmdSymbology.line(g, s[0] + 9, s[1] - 9, s[0] + 9, s[1] - 4, col);
						HmdSymbology.line(g, s[0] + 9, s[1] + 4, s[0] + 9, s[1] + 9, col);
					}
				}
			}
		} finally {
			g.disableScissor();
		}
	}

	public static void drawStores(GuiGraphics g, Font font, int x, int y, int w, int h,
								  @Nullable BlockPos station, int selected) {
		if (g == null || font == null || station == null) return;
		SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(station);
		List<AirbornePylonSnap> pylons = feed != null && feed.pylons != null ? feed.pylons : List.of();
		List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
		g.fill(x, y, x + w, y + h, 0xAA081018);
		g.drawString(font, "STORES  点选  滚轮", x + 4, y + 2, RadarWorkstationUi.MIL_MUTED, false);
		int fx = x + w - FIRE_W - 4;
		int fy = y + 12;
		g.fill(fx, fy, fx + FIRE_W, fy + STORE_TILE, 0xAA3A2A08);
		g.fill(fx, fy, fx + FIRE_W, fy + 1, RadarWorkstationUi.MIL_AMBER);
		g.drawString(font, "发射", fx + 8, fy + 7, RadarWorkstationUi.MIL_AMBER, false);
		if (groups.isEmpty()) {
			g.drawString(font, "NO STORES", x + 4, y + 14, RadarWorkstationUi.MIL_AMBER, false);
			return;
		}
		int tile = STORE_TILE;
		int rowY = y + 13;
		int cx = x + 4;
		int tileRight = x + w - FIRE_W - 10;
		for (int i = 0; i < groups.size(); i++) {
			StoresVisuals.Group gr = groups.get(i);
			if (cx + tile > tileRight) break;
			boolean sel = selected == gr.selectIndex() || gr.contains(selected);
			int bg = sel ? 0xAA3A2A08 : 0xFF0A0A0A;
			g.fill(cx, rowY, cx + tile, rowY + tile, bg);
			AirbornePylonSnap snap = pylons.get(Math.min(gr.selectIndex(), pylons.size() - 1));
			StoresVisuals.blitSlotIcon(g, StoresVisuals.icon(gr.kind(), snap != null ? snap.hudTag() : ""),
					cx, rowY, tile, !gr.loaded());
			if (sel) {
				g.fill(cx, rowY, cx + tile, rowY + 1, RadarWorkstationUi.MIL_AMBER);
				g.fill(cx, rowY + tile - 1, cx + tile, rowY + tile, RadarWorkstationUi.MIL_AMBER);
			}
			cx += tile + STORE_GAP;
		}
	}

	public static int hitStore(int mx, int my, int x, int y, int w, int h,
							   @Nullable BlockPos station) {
		if (station == null) return -1;
		SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(station);
		List<AirbornePylonSnap> pylons = feed != null && feed.pylons != null ? feed.pylons : List.of();
		List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
		int rowY = y + 13;
		int cx = x + 4;
		int tile = STORE_TILE;
		int tileRight = x + w - FIRE_W - 10;
		for (StoresVisuals.Group gr : groups) {
			if (cx + tile > tileRight) break;
			if (mx >= cx && mx < cx + tile && my >= rowY && my < rowY + tile) {
				return gr.selectIndex();
			}
			cx += tile + STORE_GAP;
		}
		return -1;
	}

	public static boolean hitFire(int mx, int my, int x, int y, int w, int h) {
		int fx = x + w - FIRE_W - 4;
		int fy = y + 12;
		return mx >= fx && mx < fx + FIRE_W && my >= fy && my < fy + STORE_TILE;
	}

	public static boolean inBar(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	public static int cycle(@Nullable BlockPos station, int selected, int delta) {
		if (station == null || delta == 0) return Math.max(0, selected);
		SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(station);
		int n = feed != null && feed.pylons != null ? feed.pylons.size() : 0;
		if (n <= 0) return 0;
		return Math.floorMod(selected + delta, n);
	}

	@Nullable
	public static AirbornePylonSnap selectedPylon(@Nullable BlockPos station, int selected) {
		if (station == null) return null;
		SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(station);
		if (feed == null || feed.pylons == null || feed.pylons.isEmpty()) return null;
		int i = Math.max(0, Math.min(selected, feed.pylons.size() - 1));
		if (i >= 0 && i < feed.pylons.size()) return feed.pylons.get(i);
		return feed.pylons.get(0);
	}

	public static long lockId(@Nullable BlockPos station) {
		if (station == null) return 0L;
		SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(station);
		if (feed == null) return 0L;
		return feed.primaryLockedId;
	}
}
