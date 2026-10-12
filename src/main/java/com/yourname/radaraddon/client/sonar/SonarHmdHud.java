package com.yourname.radaraddon.client.sonar;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 声纳面罩绘制：罗盘、脉冲圈、接触框、小 PPI。没有飞控梯/挂架。
 */
public final class SonarHmdHud {

	private static final int PHOS = 0xFF3DFF9A;
	private static final int AMBER = 0xFFFFE066;
	private static final int DIM = 0xFF4A8870;

	private SonarHmdHud() {}

	public static void render(GuiGraphics g, Minecraft mc, SensorFeedCache.SonarFeed feed) {
		Font font = mc.font;
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		int cx = sw / 2;
		int cy = sh / 2;
		float alpha = 0.92f;
		boolean flash = SonarHudController.flashTicks() > 0 && (SonarHudController.flashTicks() / 2) % 2 == 0;
		HmdSymbology.applyHudPalette();
		int prev = HmdSymbology.pushPhos(PHOS);

		int arm = 8;
		HmdSymbology.drawLosCross(g, cx, cy, arm, flash, feed.lockedShipId != 0, alpha);

		if (feed.mode == SonarBlockEntity.Mode.ACTIVE) {
			float nd = Mth.clamp(feed.terrainPingR / Math.max(40f, feed.range), 0f, 1f);
			int rr = Math.max(10, (int) (Math.min(sw, sh) * 0.36f * nd));
			float fade = 1f - nd * 0.55f;
			int col = HmdSymbology.withAlpha(PHOS, alpha * fade);
			HmdSymbology.drawCircle(g, cx, cy, rr, col, 10);
			HmdSymbology.drawCircle(g, cx, cy, Math.max(6, rr - 3), HmdSymbology.withAlpha(PHOS, alpha * fade * 0.45f), 14);
		} else {
			HmdSymbology.drawArc(g, cx, cy, 28, feed.hydroYaw - 18f, 36f,
					HmdSymbology.withAlpha(0xFFFF4050, alpha * 0.7f));
		}

		drawContacts(g, font, mc, feed, cx, cy, sw, sh, alpha);
		drawMiniPpi(g, feed, sw, sh, alpha);
		drawFooter(g, font, feed, cx, sh, alpha);

		HmdSymbology.PHOS = prev;
		HmdSymbology.restoreHudPalette();
	}

	public static long pickUnderCrosshair(Minecraft mc, SensorFeedCache.SonarFeed feed) {
		if (mc == null || feed == null || feed.contacts == null) return 0;
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		int cx = sw / 2;
		int cy = sh / 2;
		long best = 0;
		double bestD = 42;
		for (SonarContact c : feed.contacts) {
			if (c.shipId() <= 0 || c.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
			if (feed.ownShipId > 0 && c.shipId() == feed.ownShipId) continue;
			if (c.snr() < 0.06f && c.shipId() != feed.lockedShipId) continue;
			Vec3 pin = pin(mc, c);
			if (pin == null) continue;
			int[] p = HudWorldProjector.project(mc, pin, cx, cy, sw, sh);
			if (p[2] == 0) continue;
			double d = Math.hypot(p[0] - cx, p[1] - cy);
			if (d < bestD) {
				bestD = d;
				best = c.shipId();
			}
		}
		return best;
	}

	private static void drawContacts(GuiGraphics g, Font font, Minecraft mc, SensorFeedCache.SonarFeed feed,
	                                 int cx, int cy, int sw, int sh, float alpha) {
		if (feed.contacts == null) return;
		for (SonarContact c : feed.contacts) {
			boolean torp = com.yourname.radaraddon.torpedo.TorpedoAcousticIndex.isContact(c.shipId());
			if (!torp && (c.shipId() <= 0 || c.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID)) continue;
			if (feed.ownShipId > 0 && c.shipId() == feed.ownShipId) continue;
			boolean locked = c.shipId() == feed.lockedShipId;
			float snr = locked ? Math.max(c.snr(), 0.7f) : c.snr();
			if (!locked && !torp && snr < 0.06f) continue;
			float echo = SonarHudController.echoStrength(c, feed);
			Vec3 pin = pin(mc, c);
			if (pin == null) continue;
			int[] p = HudWorldProjector.project(mc, pin, cx, cy, sw, sh);
			boolean on = p[2] != 0;
			int col = HmdSymbology.withAlpha(torp ? 0xFFFF8844 : (locked ? AMBER : PHOS),
					alpha * (0.45f + echo * 0.55f));
			int half = torp ? 5 : Math.max(6, Math.round(7 + echo * 10));
			if (on) {
				HmdSymbology.drawTdBox(g, p[0], p[1], half, col, locked, false);
				if (!torp && SonarHudController.flashing(c.shipId())) {
					HmdSymbology.drawCircle(g, p[0], p[1], half + 6, col, 20);
				}
				HmdSymbology.textCentered(g, font, String.format("%.0fm", c.dist()), p[0], p[1] + half + 2, col);
				HmdSymbology.text(g, font, torp ? "TORP" : (locked ? "LCK" : String.format("S%.0f", snr * 100)),
						p[0] + half + 2, p[1] - 4, col);
			} else {
				HmdSymbology.drawCaret(g, p[0], p[1], p[0] - cx, p[1] - cy, col);
			}
		}
	}

	private static void drawMiniPpi(GuiGraphics g, SensorFeedCache.SonarFeed feed, int sw, int sh, float alpha) {
		int size = 78;
		int x = sw - size - 10;
		int y = sh - size - 28;
		int cx = x + size / 2;
		int cy = y + size / 2;
		int r = size / 2 - 4;
		g.fill(x, y, x + size, y + size, 0x88020C0A);
		HmdSymbology.drawCircle(g, cx, cy, r, HmdSymbology.withAlpha(DIM, alpha * 0.7f), 18);
		HmdSymbology.drawCircle(g, cx, cy, r / 2, HmdSymbology.withAlpha(DIM, alpha * 0.35f), 24);
		if (feed.mode == SonarBlockEntity.Mode.ACTIVE) {
			float nd = Mth.clamp(feed.terrainPingR / Math.max(40f, feed.range), 0f, 1f);
			HmdSymbology.drawCircle(g, cx, cy, Math.max(3, (int) (r * nd)),
					HmdSymbology.withAlpha(PHOS, alpha * 0.55f), 12);
		}
		g.fill(cx - 1, cy - 1, cx + 2, cy + 2, HmdSymbology.withAlpha(PHOS, alpha));
		if (feed.contacts == null) return;
		for (SonarContact c : feed.contacts) {
			boolean torp = com.yourname.radaraddon.torpedo.TorpedoAcousticIndex.isContact(c.shipId());
			if (!torp && (c.shipId() <= 0 || c.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID)) continue;
			if (feed.ownShipId > 0 && c.shipId() == feed.ownShipId) continue;
			var pix = SonarPpiMap.worldToScope(c.x(), c.z(), feed.originX, feed.originZ, feed.range, cx, cy, r - 3);
			if (pix == null) continue;
			boolean locked = c.shipId() == feed.lockedShipId;
			float echo = SonarHudController.echoStrength(c, feed);
			int col = HmdSymbology.withAlpha(torp ? 0xFFFF8844 : (locked ? AMBER : PHOS), alpha * (0.35f + echo * 0.65f));
			int s = (locked || torp) ? 2 : 1;
			g.fill(pix.x() - s, pix.y() - s, pix.x() + s + 1, pix.y() + s + 1, col);
		}
	}

	private static void drawFooter(GuiGraphics g, Font font, SensorFeedCache.SonarFeed feed, int cx, int sh, float alpha) {
		boolean active = feed.mode == SonarBlockEntity.Mode.ACTIVE;
		String mode = active ? "SONAR ACT" : "SONAR PAS";
		int n = 0;
		if (feed.contacts != null) {
			for (SonarContact c : feed.contacts) {
				if (feed.ownShipId > 0 && c.shipId() == feed.ownShipId) continue;
				if (c.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
				if (c.snr() >= 0.06f || c.shipId() == feed.lockedShipId) n++;
			}
		}
		String line = String.format("%s  %.0fM  N%d", mode, feed.range, n);
		if (feed.lockedShipId != 0) line += "  LCK";
		if (active) line += String.format("  PING %.0f", feed.terrainPingR);
		int col = HmdSymbology.withAlpha(active ? 0xFFFF6A4A : PHOS, alpha);
		HmdSymbology.textCentered(g, font, line, cx, sh - 18, col);
		HmdSymbology.textCentered(g, font, "B/F LOCK", cx, sh - 9, HmdSymbology.withAlpha(DIM, alpha * 0.8f));
	}

	private static Vec3 pin(Minecraft mc, SonarContact c) {
		if (mc.level != null && c.shipId() > 0 && VS2ReflectionHelper.isVS2Present()) {
			Object ship = VS2ReflectionHelper.getShipById(mc.level, c.shipId());
			if (ship != null) {
				Vec3 live = VS2ReflectionHelper.getShipPos(ship);
				if (live != null) return live;
				AABB box = VS2ReflectionHelper.getShipAABB(ship);
				if (box != null) return box.getCenter();
			}
		}
		return new Vec3(c.x(), c.y(), c.z());
	}
}
