package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.wingman.WingmanPodProfile;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 站台 GCS 灯箱。独立顶层类，禁止塞进 Screen / EventBus。
 */
public final class DroneStationChrome {

	public static final int PHOS = 0xFF3CFF6A;
	public static final int AMBER = 0xFFE8A830;
	public static final int CYAN = 0xFF48D0D8;

	private DroneStationChrome() {}

	public static int profileTint(int profileOrd) {
		return switch (Mth.clamp(profileOrd, 0, 2)) {
			case 1 -> 0x32E8A830;
			case 2 -> 0x283CFF6A;
			default -> 0x3048D0D8;
		};
	}

	public static int profileCol(int profileOrd) {
		return switch (Mth.clamp(profileOrd, 0, 2)) {
			case 1 -> AMBER;
			case 2 -> PHOS;
			default -> CYAN;
		};
	}

	public static String profileChip(int profileOrd) {
		return switch (Mth.clamp(profileOrd, 0, 2)) {
			case 1 -> "STK";
			case 2 -> "LOY";
			default -> "SIL";
		};
	}

	public static void drawWindow(GuiGraphics g, int x, int y, int w, int h) {
		g.fill(x + 5, y + 5, x + w + 5, y + h + 5, 0x80000000);
		g.fillGradient(x, y, x + w, y + h, 0xF0020806, 0xF0081410);
		g.fill(x, y, x + w, y + 20, 0xF0040C08);
		g.fill(x + 1, y + 19, x + w - 1, y + 20, 0xA03CFF6A);
		g.fill(x, y, x + w, y + 1, PHOS);
		g.fill(x, y + h - 1, x + w, y + h, 0xFF1A4030);
		g.fill(x, y, x + 1, y + h, 0xFF1A4030);
		g.fill(x + w - 1, y, x + w, y + h, 0xFF1A4030);
		RadarGuiTheme.drawCornerBrackets(g, x, y, w, h, PHOS, 16);
		RadarGuiTheme.drawScanlines(g, x + 2, y + 20, w - 4, Math.max(4, h - 22));
	}

	public static void drawTgpFrame(GuiGraphics g, int x, int y, int w, int h, int profileOrd) {
		int col = profileCol(profileOrd);
		g.fill(x - 2, y - 2, x + w + 2, y, col);
		g.fill(x - 2, y + h, x + w + 2, y + h + 2, col);
		g.fill(x - 2, y, x, y + h, col);
		g.fill(x + w, y, x + w + 2, y + h, col);
		g.fill(x, y, x + 12, y + 2, 0xAAFFFFFF);
		g.fill(x, y, x + 2, y + 12, 0xAAFFFFFF);
		g.fill(x + w - 12, y + h - 2, x + w, y + h, col);
		g.fill(x + w - 2, y + h - 12, x + w, y + h, col);
	}

	public static void drawCmdBox(GuiGraphics g, Font font, int x, int y, int w, int h, double cmd) {
		g.fill(x, y, x + w, y + h, 0xCC020806);
		g.fill(x, y, x + w, y + 1, PHOS);
		g.fill(x, y + h - 1, x + w, y + h, 0x663CFF6A);
		g.drawString(font, "CMD ALT", x + 4, y + 2, 0xFF4A7058, false);
		String n = Double.isFinite(cmd) ? String.format("%.0f", cmd) : "—";
		g.drawCenteredString(font, n, x + w / 2, y + h / 2 - 1, PHOS);
	}

	public static void drawBattBox(GuiGraphics g, Font font, int x, int y, int w, int h,
			int pct, int flags, boolean airborne) {
		g.fill(x, y, x + w, y + h, 0xCC020806);
		g.fill(x, y, x + w, y + 1, PHOS);
		g.fill(x, y + h - 1, x + w, y + h, 0x663CFF6A);
		g.drawString(font, "FE BATT", x + 4, y + 2, 0xFF4A7058, false);
		String status;
		int col = PHOS;
		if (!airborne) {
			status = "—";
			col = 0xFF4A7058;
		} else if ((flags & 1) == 0) {
			status = "NO BATT";
			col = 0xFFFF6060;
		} else if ((flags & 2) == 0) {
			status = "NO DRV";
			col = 0xFFFFC040;
		} else {
			status = pct + "%";
			col = pct <= 12 ? 0xFFFF6060 : (pct <= 35 ? AMBER : PHOS);
		}
		g.drawString(font, status, x + w - 4 - font.width(status), y + 2, col, false);
		int bx = x + 4;
		int by = y + h - 8;
		int bw = Math.max(8, w - 8);
		int bh = 4;
		g.fill(bx, by, bx + bw, by + bh, 0xFF102018);
		int fill = airborne && (flags & 1) != 0 ? Mth.clamp(pct, 0, 100) * bw / 100 : 0;
		if (fill > 0) {
			g.fill(bx, by, bx + fill, by + bh, col);
		}
	}

	public static int battBarCol(int pct, int flags) {
		if ((flags & 1) == 0) return 0xFF884040;
		if ((flags & 2) == 0) return 0xFF886020;
		if (pct <= 12) return 0xFFFF5050;
		if (pct <= 35) return AMBER;
		return PHOS;
	}

	public static void drawRail(GuiGraphics g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, 0x66020806);
		g.fill(x + w - 1, y, x + w, y + h, 0x443CFF6A);
	}

	public static WingmanPodProfile profile(int ord) {
		return WingmanPodProfile.byOrdinal(ord);
	}
}
