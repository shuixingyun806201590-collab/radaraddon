package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapWingmanWeapons;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import com.yourname.radaraddon.wingman.DroneStationMenu;
import com.yourname.radaraddon.wingman.WingmanPodProfile;
import com.yourname.radaraddon.wingman.WingmanStripSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * 站台光电 MQ-9 TGP 符号。独立顶层类，禁止塞进 Screen / EventBus。
 */
public final class WingmanEoHud {

	private static final int COL = HmdSymbology.DEF_PHOS;
	private static final DateTimeFormatter CLK = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static int altX;
	private static int altY;
	private static int altW;
	private static int altH;

	private WingmanEoHud() {}

	public static int hitAltDelta(int mx, int my) {
		if (mx < altX || my < altY || mx >= altX + altW || my >= altY + altH) return 0;
		return my < altY + altH / 2 ? 4 : -4;
	}

	public static void draw(GuiGraphics g, Font font, int x, int y, int w, int h,
							@Nullable DroneStationMenu menu) {
		if (w < 40 || h < 40) return;
		int prev = HmdSymbology.pushPhos(COL);
		g.enableScissor(x, y, x + w, y + h);
		try {
			drawInner(g, font, x, y, w, h, menu);
		} finally {
			g.disableScissor();
			HmdSymbology.PHOS = prev;
		}
	}

	private static void drawInner(GuiGraphics g, Font font, int x, int y, int w, int h,
								  @Nullable DroneStationMenu menu) {
		int cx = x + w / 2;
		int cy = y + h / 2;
		int col = HmdSymbology.PHOS;
		int dim = HmdSymbology.withAlpha(col, 0.82f);
		boolean compact = w < 220 || h < 140;
		float lookYaw = WingmanEoFeedCapture.lookYaw();
		float lookPitch = WingmanEoFeedCapture.lookPitch();
		float acHdg = WingmanEoFeedCapture.acHdg();
		float ias = WingmanEoFeedCapture.acIas();
		float alt = WingmanEoFeedCapture.acAlt();
		float acX = WingmanEoFeedCapture.acX();
		float acZ = WingmanEoFeedCapture.acZ();
		boolean pose = WingmanEoFeedCapture.hasAcPose();
		if (!pose && menu != null) {
			WingmanStripSnap s = selected(menu);
			if (s != null && s.alive) {
				ias = s.ias;
				alt = s.alt;
				acHdg = s.hdg;
				acX = s.x;
				acZ = s.z;
				pose = true;
			}
		}

		int half = compact ? 18 : 28;
		HmdSymbology.corners(g, cx - half, cy - half, half * 2, half * 2, compact ? 8 : 12, col);
		HmdSymbology.drawDashedBox(g, cx, cy, Math.max(10, half - 8), HmdSymbology.withAlpha(col, 0.7f));
		HmdSymbology.drawLosCross(g, cx, cy, compact ? 10 : 16, false, true, 1f);
		HmdSymbology.drawWaterlineW(g, cx, cy, col);

		int tapeW = Math.min(w - 16, compact ? 150 : 240);
		HmdSymbology.drawHeadingTape(g, font, cx, y + 2, tapeW, lookYaw, acHdg, col);
		String hdgBox = String.format("%03.0f HDG", (double) Math.round(HmdSymbology.wrap360(lookYaw)));
		boxCentered(g, font, cx, y + 18, hdgBox, col);

		if (!compact && pose) {
			drawRoll(g, cx, y + 44, WingmanEoFeedCapture.acBank(), col);
			drawLadder(g, font, cx, cy, col);
			drawElScale(g, font, x + 5, y + 54, Math.max(36, h - 114), -lookPitch, col);
		}

		double cmd = menu != null && Double.isFinite(menu.cruiseAlt) ? menu.cruiseAlt : alt;
		String altS = pose ? String.format("%.0f", (double) alt) : "—";
		int boxTw = Math.max(font.width("00000"), font.width(altS));
		altW = boxTw + 10;
		altH = compact ? 16 : 22;
		altX = x + w - altW - 6;
		altY = cy - altH / 2;
		boxAt(g, font, altX, altY, altW, altH, altS, col);
		String cmdS = "CMD " + (Double.isFinite(cmd) ? String.format("%.0f", cmd) : "—");
		HmdSymbology.text(g, font, cmdS, altX, altY + altH + 2, HmdSymbology.AMBER);

		boolean flir = DroneStationTgpKeys.flirShown();
		boolean lase = DroneStationTgpKeys.lasing();
		boolean stab = WingmanEoFeedCapture.hasStab();
		boolean arm = menu != null && WingmanPodProfile.byOrdinal(menu.profileOrd).weaponsAllowed();
		float fov = WingmanEoFeedCapture.fovDeg();
		String sensor = flir ? "FLIR" : "CCD";
		String fovMode = fov <= 22f ? "NAR" : (fov >= 50f ? "WIDE" : "MED");
		String track = WingmanEoFeedCapture.followLock() ? "TRACK" : (stab ? "STAB" : "AREA");
		String mag = String.format("MAG %.1f", 70.0 / Math.max(12.0, (double) fov));
		int lx = compact ? x + 4 : x + 22;
		int ly = compact ? y + 20 : y + 20;
		HmdSymbology.text(g, font, sensor, lx, ly, flir ? HmdSymbology.AMBER : col);
		HmdSymbology.text(g, font, track + "  " + fovMode, lx, ly + 10, dim);
		if (!compact) {
			HmdSymbology.text(g, font, mag + String.format("  FOV %.0f", (double) fov), lx, ly + 20, dim);
			HmdSymbology.text(g, font, String.format("RATE %.2f", (double) WingmanEoFeedCapture.slewSens()),
					lx, ly + 30, dim);
		}

		int by = y + h - (compact ? 34 : 64);
		HmdSymbology.text(g, font, lase ? "LRD" : "LRD", lx, by, lase ? HmdSymbology.MISSILE : HmdSymbology.DIM);
		HmdSymbology.text(g, font, arm ? "ARM" : "SAFE", lx + 26, by,
				arm ? HmdSymbology.AMBER : HmdSymbology.DIM);
		HmdSymbology.text(g, font, stab ? "STAB" : "STAB", lx + 52, by,
				stab ? HmdSymbology.AMBER : HmdSymbology.DIM);
		if (menu != null) {
			HmdSymbology.text(g, font, String.format("IFF %03d", menu.iffCode), lx + 78, by, dim);
		}
		int prof = menu == null ? 0 : menu.profileOrd;
		String chip = DroneStationChrome.profileChip(prof);
		HmdSymbology.text(g, font, chip, lx, by + 10, DroneStationChrome.profileCol(prof));
		if (pose) {
			HmdSymbology.text(g, font, String.format("TAS %.0f", (double) ias), lx + 28, by + 10, dim);
			HmdSymbology.text(g, font, String.format("GS %.0f", (double) ias), lx + 72, by + 10, dim);
		}
		if (!compact) {
			HmdSymbology.text(g, font, "CLK " + LocalTime.now().format(CLK), lx, by + 20, dim);
		}

		if (pose) {
			int groundX = Mth.floor(acX), groundZ = Mth.floor(acZ);
			boolean groundKnown = WorldMapApi.heightKnownAt(groundX, groundZ);
			int hat = groundKnown ? Math.max(0, Math.round(alt) - WorldMapApi.heightAt(groundX, groundZ)) : 0;
			String ac1 = "ACFT";
			String ac2 = String.format("X %.0f  Z %.0f", (double) acX, (double) acZ);
			String ac3 = !groundKnown ? "HAT --" : "HAT " + hat
					+ (WorldMapApi.qualityAt(groundX, groundZ) < 4 ? " ~" : "");
			String ac4 = battLine(menu);
			int rx = x + w - 6;
			int ry = compact ? y + 20 : y + 22;
			HmdSymbology.text(g, font, ac1, rx - font.width(ac1), ry, dim);
			HmdSymbology.text(g, font, ac2, rx - font.width(ac2), ry + 10, dim);
			HmdSymbology.text(g, font, ac3, rx - font.width(ac3), ry + 20, dim);
			if (!compact) {
				HmdSymbology.text(g, font, ac4, rx - font.width(ac4), ry + 30, dim);
			}
		}

		String link = WingmanEoFeedCapture.failMsg();
		if (link == null || link.isEmpty()) {
			link = WingmanEoFeedCapture.hasFrame() ? "LINK" : "搜索中";
		}
		HmdSymbology.text(g, font, link, cx - font.width(link) / 2, y + h - 12,
				WingmanEoFeedCapture.hasFrame() ? dim : HmdSymbology.AMBER);

		drawCue(g, x, y, w, h, menu);
		drawTgt(g, font, x, y, w, h, compact, menu);
	}

	private static void drawCue(GuiGraphics g, int x, int y, int w, int h, @Nullable DroneStationMenu menu) {
		Vec3 cue = null;
		Minecraft mc = Minecraft.getInstance();
		if (menu != null && mc.level != null && VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) {
			long lock = WorldMapWingmanWeapons.lockId(menu.getBlockPos());
			if (lock != 0L) {
				Object ship = VS2ReflectionHelper.getShipById(mc.level, lock);
				cue = ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
			}
		}
		if (cue == null) cue = WingmanEoFeedCapture.stabWorld();
		if (cue == null && menu != null && menu.hasGps) {
			cue = new Vec3(menu.gpsX, menu.gpsY, menu.gpsZ);
		}
		if (cue == null) return;
		int[] pip = WingmanEoFeedCapture.worldToPip(cue, x, y, w, h);
		if (pip == null) return;
		int px = pip[0];
		int py = pip[1];
		int amber = HmdSymbology.CUE;
		HmdSymbology.drawCircle(g, px, py, 7, amber, 18);
		HmdSymbology.hLine(g, px - 4, px + 4, py, amber);
		HmdSymbology.vLine(g, px, py - 4, py + 4, amber);
	}

	private static void drawElScale(GuiGraphics g, Font font, int x, int y, int scaleH, float elDeg, int col) {
		int dim = HmdSymbology.withAlpha(col, 0.7f);
		float lo = -80f;
		float hi = 80f;
		HmdSymbology.vLine(g, x + 10, y, y + scaleH, dim);
		for (int t = 80; t >= -80; t -= 20) {
			float u = (hi - t) / (hi - lo);
			int yy = y + Math.round(u * scaleH);
			HmdSymbology.hLine(g, x + 6, x + 14, yy, dim);
			if (t % 40 == 0) {
				HmdSymbology.text(g, font, Integer.toString(t), x + 16, yy - 4, dim);
			}
		}
		float el = Mth.clamp(elDeg, lo, hi);
		float pu = (hi - el) / (hi - lo);
		int py = y + Math.round(pu * scaleH);
		HmdSymbology.drawCaret(g, x + 4, py, 1, 0, col);
		HmdSymbology.text(g, font, String.format("%+.0f", (double) el), x + 16, py + 6, col);
	}

	private static void drawRoll(GuiGraphics g, int cx, int topY, float bank, int col) {
		int dim = HmdSymbology.withAlpha(col, 0.65f);
		int r = 34;
		int cy = topY + r;
		for (int d = -30; d <= 30; d += 10) {
			float a = d - bank;
			double rad = Math.toRadians(a);
			int x0 = cx + (int) (Math.sin(rad) * (r - (d == 0 ? 10 : 5)));
			int y0 = cy - (int) (Math.cos(rad) * (r - (d == 0 ? 10 : 5)));
			int x1 = cx + (int) (Math.sin(rad) * r);
			int y1 = cy - (int) (Math.cos(rad) * r);
			HmdSymbology.line(g, x0, y0, x1, y1, d == 0 ? col : dim);
		}
		HmdSymbology.drawCaret(g, cx, topY + 2, 0, 1, col);
	}

	private static void drawLadder(GuiGraphics g, Font font, int cx, int cy, int col) {
		if (!WingmanEoFeedCapture.hasAcPose()) return;
		float pitch = WingmanEoFeedCapture.acPitch();
		float bank = WingmanEoFeedCapture.acBank();
		int dim = HmdSymbology.withAlpha(col, 0.5f);
		float px = 2.6f;
		int hy = cy - (int) (pitch * px);
		HmdSymbology.lineRot(g, cx, hy, bank, cx - 90, hy, cx + 90, hy, col);
		HmdSymbology.lineRot(g, cx, hy + 1, bank, cx - 90, hy + 1, cx + 90, hy + 1, HmdSymbology.withAlpha(col, 0.35f));
		for (int p = -20; p <= 20; p += 5) {
			if (p == 0) continue;
			int yy = cy - (int) ((pitch - p) * px);
			int arm = p % 10 == 0 ? 28 : 16;
			HmdSymbology.dashedRot(g, cx, yy, bank, cx - arm, yy, cx + arm, yy, dim);
			if (p % 10 == 0) {
				String lab = Integer.toString(p);
				int[] a = HmdSymbology.rot(cx, yy, bank, cx - arm - 12, yy - 4);
				HmdSymbology.text(g, font, lab, a[0], a[1], dim);
			}
		}
	}

	private static void drawTgt(GuiGraphics g, Font font, int x, int y, int w, int h, boolean compact,
								@Nullable DroneStationMenu menu) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		Vec3 tip = WingmanEoFeedCapture.tip();
		if (tip == null) return;
		Vec3 tgt = null;
		String src = null;
		if (menu != null) {
			long lock = WorldMapWingmanWeapons.lockId(menu.getBlockPos());
			if (lock != 0L) {
				Object ship = VS2ReflectionHelper.getShipById(mc.level, lock);
				Vec3 shipPos = ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
				if (shipPos != null) {
					tgt = shipPos;
					src = "TGT C  #" + lock;
				}
			}
			if (tgt == null && menu.hasGps) {
				tgt = new Vec3(menu.gpsX, menu.gpsY, menu.gpsZ);
				src = "TGT C  GPS";
			}
		}
		if (tgt == null) {
			Vec3 stab = WingmanEoFeedCapture.stabWorld();
			if (stab != null) {
				tgt = stab;
				src = "TGT C  STAB";
			}
		}
		if (tgt == null) {
			Vec3 look = WingmanEoFeedCapture.lookDir();
			WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, tip,
					tip.add(look.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE)), 0L);
			if (hit != null && !hit.miss()) {
				tgt = hit.location();
				src = hit.kind() == WorldShipRayKind.SHIP ? "TGT C  SHIP" : "TGT C  SPI";
			}
		}
		if (tgt == null) {
			int rng = WingmanEoFeedCapture.rangeM();
			if (rng >= 0) {
				HmdSymbology.text(g, font, "SLR " + distLabel(rng), x + w - 8 - font.width("SLR " + distLabel(rng)),
						y + h - (compact ? 22 : 14), HmdSymbology.AMBER);
			}
			return;
		}
		Vec3 d = tgt.subtract(tip);
		double slr = d.length();
		double gdr = Math.sqrt(d.x * d.x + d.z * d.z);
		float brg = CannonScopeAim.yawFromLook(d);
		int elv = (int) Math.round(tgt.y);
		float fov = WingmanEoFeedCapture.fovDeg();
		double tan = Math.tan(Math.toRadians(fov * 0.5));
		double fvh = 2.0 * slr * tan;
		double fvw = fvh * (w / (double) Math.max(1, h));
		int col = HmdSymbology.AMBER;
		if (src == null) src = "TGT C";
		if (compact) {
			String a = src;
			String b = String.format("BRG %03.0f  SLR %s", (double) HmdSymbology.wrap360(brg), distLabel(slr));
			int tx = x + w - 6 - Math.max(font.width(a), font.width(b));
			g.fill(tx - 3, y + h - 24, x + w - 3, y + h - 4, 0x99020406);
			HmdSymbology.text(g, font, a, tx, y + h - 22, col);
			HmdSymbology.text(g, font, b, tx, y + h - 12, col);
			return;
		}
		String[] lines = {
				src,
				String.format("X %.0f  Z %.0f", tgt.x, tgt.z),
				"ELV " + elv,
				String.format("BRG %03.0f HDG", (double) HmdSymbology.wrap360(brg)),
				"SLR " + distLabel(slr),
				"GDR " + distLabel(gdr),
				String.format("FVW %s  FVH %s", distLabel(fvw), distLabel(fvh))
		};
		int tw = 0;
		for (String s : lines) tw = Math.max(tw, font.width(s));
		int tx = x + w - 8 - tw;
		int ty = y + h - 8 - lines.length * 10;
		g.fill(tx - 4, ty - 3, x + w - 3, y + h - 4, 0x99020406);
		for (int i = 0; i < lines.length; i++) {
			HmdSymbology.text(g, font, lines[i], tx, ty + i * 10, col);
		}
	}

	private static String distLabel(double m) {
		if (m >= 1000.0) return String.format("%.2f KM", m / 1000.0);
		return String.format("%.0f M", m);
	}

	private static void boxCentered(GuiGraphics g, Font font, int cx, int y, String s, int col) {
		int tw = font.width(s);
		boxAt(g, font, cx - tw / 2 - 4, y, tw + 8, 11, s, col);
	}

	private static void boxAt(GuiGraphics g, Font font, int x, int y, int bw, int bh, String s, int col) {
		g.fill(x, y, x + bw, y + bh, 0xCC020406);
		HmdSymbology.hLine(g, x, x + bw - 1, y, col);
		HmdSymbology.hLine(g, x, x + bw - 1, y + bh - 1, col);
		HmdSymbology.vLine(g, x, y, y + bh - 1, col);
		HmdSymbology.vLine(g, x + bw - 1, y, y + bh - 1, col);
		HmdSymbology.text(g, font, s, x + (bw - font.width(s)) / 2, y + Math.max(1, (bh - 8) / 2), col);
	}

	private static String battLine(@Nullable DroneStationMenu menu) {
		if (menu == null) return "BAT —";
		WingmanStripSnap s = selected(menu);
		if (s == null || !s.alive) return "BAT —";
		if ((s.powerFlags & 1) == 0) return "NO BATT";
		if ((s.powerFlags & 2) == 0) return "NO DRV";
		return "FE " + s.energyPct + "%";
	}

	@Nullable
	private static WingmanStripSnap selected(DroneStationMenu menu) {
		int sel = menu.selected;
		if (sel < 0 || sel >= menu.strips.size()) return null;
		return menu.strips.get(sel);
	}
}
