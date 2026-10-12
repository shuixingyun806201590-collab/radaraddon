package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.WingmanHudClient;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanContactRegistry;
import com.yourname.radaraddon.wingman.WingmanFormation;
import com.yourname.radaraddon.wingman.WingmanStripSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * GPS 图上的僚机菱形 + WM-n。用条带 x/z，不依赖客户端实体仍在范围。
 */
public final class WorldMapWingmen {

	private static final Map<Long, Vec3> POS_BY_ID = new HashMap<>();

	private WorldMapWingmen() {}

	@Nullable
	public static Vec3 cachedPos(long id) {
		return POS_BY_ID.get(id);
	}

	public static void clear() {
		POS_BY_ID.clear();
	}

	public static void draw(GuiGraphics g, int x, int y, int w, int h, WorldMapView view) {
		if (g == null || view == null) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Font font = mc.font;
		g.enableScissor(x, y, x + w, y + h);
		try {
			boolean[] seen = new boolean[WingmanFormation.MAX_SLOTS];
			var strips = WingmanHudClient.strips;
			for (int i = 0; i < WingmanFormation.MAX_SLOTS; i++) {
				WingmanStripSnap s = (strips != null && i < strips.size()) ? strips.get(i) : WingmanStripSnap.EMPTY;
				if (s == null || s.phase == WingmanStripSnap.PHASE_EMPTY) continue;
				seen[i] = true;
				long cid = contactIdOfEntity(mc, s.entityId);
				if (cid != 0L) POS_BY_ID.put(cid, new Vec3(s.x, s.alt, s.z));
				boolean sel = (WingmanHudClient.selectedMask & (1 << i)) != 0;
				paintOne(g, font, view, x, y, w, h, s.x, s.z, s.hdg, i, cid, sel, s.phase);
			}
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof LoyalWingmanEntity wm) || !wm.isAlive()) continue;
				boolean already = false;
				if (strips != null) {
					for (int i = 0; i < strips.size() && i < WingmanFormation.MAX_SLOTS; i++) {
						WingmanStripSnap s = strips.get(i);
						if (s != null && s.alive && s.entityId == wm.getId()) {
							already = true;
							break;
						}
					}
				}
				if (already) continue;
				int slot = Mth.clamp(wm.slotIndex, 0, WingmanFormation.MAX_SLOTS - 1);
				long cid = WingmanContactRegistry.idOf(wm.getUUID());
				POS_BY_ID.put(cid, wm.position());
				paintOne(g, font, view, x, y, w, h, (float) wm.getX(), (float) wm.getZ(),
						wm.getYRot(), slot, cid, false, WingmanStripSnap.PHASE_AIR);
			}
		} finally {
			g.disableScissor();
		}
	}

	public static int pickSlot(WorldMapView view, int x, int y, int w, int h, double mx, double my) {
		var strips = WingmanHudClient.strips;
		if (strips == null || view == null) return -1;
		int best = -1;
		double bestD = 8.0;
		for (int i = 0; i < strips.size() && i < WingmanFormation.MAX_SLOTS; i++) {
			WingmanStripSnap s = strips.get(i);
			if (s == null || !s.alive) continue;
			int[] p = view.worldToScreen(s.x, s.z, x, y, w, h);
			double d = Math.hypot(p[0] - mx, p[1] - my);
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		return best;
	}

	public static long pickId(WorldMapView view, int x, int y, int w, int h, double mx, double my) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || view == null) return 0L;
		long best = 0L;
		double bestD = 8.0;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof LoyalWingmanEntity wm) || !wm.isAlive()) continue;
			int[] p = view.worldToScreen(wm.getX(), wm.getZ(), x, y, w, h);
			double d = Math.hypot(p[0] - mx, p[1] - my);
			if (d < bestD) {
				bestD = d;
				best = WingmanContactRegistry.idOf(wm.getUUID());
			}
		}
		var strips = WingmanHudClient.strips;
		if (strips != null) {
			for (int i = 0; i < strips.size() && i < WingmanFormation.MAX_SLOTS; i++) {
				WingmanStripSnap s = strips.get(i);
				if (s == null || !s.alive) continue;
				int[] p = view.worldToScreen(s.x, s.z, x, y, w, h);
				double d = Math.hypot(p[0] - mx, p[1] - my);
				if (d < bestD) {
					long cid = contactIdOfEntity(mc, s.entityId);
					if (cid != 0L) {
						bestD = d;
						best = cid;
					}
				}
			}
		}
		return best;
	}

	private static void paintOne(GuiGraphics g, Font font, WorldMapView view, int x, int y, int w, int h,
								 float wx, float wz, float hdg, int slot, long contactId, boolean selected, int phase) {
		int[] s = view.worldToScreen(wx, wz, x, y, w, h);
		if (s[0] < x - 8 || s[1] < y - 8 || s[0] > x + w + 8 || s[1] > y + h + 8) return;
		int col = selected ? 0xFFFFD060 : switch (phase) {
			case WingmanStripSnap.PHASE_DECK, WingmanStripSnap.PHASE_RTB -> 0xFFFFC040;
			case WingmanStripSnap.PHASE_LOST -> 0xFFFF6060;
			default -> RadarWorkstationUi.MIL_PHOS;
		};
		HmdSymbology.drawDiamond(g, s[0], s[1], selected ? 6 : 5, col);
		float rad = hdg * ((float) Math.PI / 180f);
		int tx = s[0] + Math.round(Mth.sin(rad) * -8f);
		int tz = s[1] + Math.round(Mth.cos(rad) * 8f);
		g.fill(s[0], s[1], s[0] + 1, s[1] + 1, col);
		HmdSymbology.line(g, s[0], s[1], tx, tz, col);
		g.drawString(font, "WM-" + (slot + 1), s[0] + 7, s[1] - 10, col, false);
		if (contactId != 0L) POS_BY_ID.put(contactId, new Vec3(wx, 0, wz));
	}

	private static long contactIdOfEntity(Minecraft mc, int entityId) {
		if (mc.level == null || entityId == 0) return 0L;
		Entity e = mc.level.getEntity(entityId);
		if (e instanceof LoyalWingmanEntity wm) {
			return WingmanContactRegistry.idOf(wm.getUUID());
		}
		return 0L;
	}
}
