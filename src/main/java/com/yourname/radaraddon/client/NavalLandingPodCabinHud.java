package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodOps;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.Locale;

/**
 * 登陆仓观察窗晕影 + 仪表。GuiShaderSafeMesh，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class NavalLandingPodCabinHud {

	private NavalLandingPodCabinHud() {}

	@SubscribeEvent
	public static void onOverlay(RenderGuiOverlayEvent.Post event) {
		if (!NavalLandingPodCabinClient.inside()) {
			return;
		}
		if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options == null || mc.options.hideGui) {
			return;
		}
		if (mc.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON) {
			return;
		}
		NavalLandingPodProjectile pod = NavalLandingPodCabinClient.pod();
		if (pod == null) {
			return;
		}
		GuiGraphics g = event.getGuiGraphics();
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		float cx = w * 0.5f;
		float cy = h * 0.5f;
		Matrix4f mat = g.pose().last().pose();
		VertexConsumer vc = GuiShaderSafeMesh.quads(g);
		int phase = NavalLandingPodCabinClient.phase();
		float dark = phase == NavalLandingPodCabinClient.PHASE_TUBE ? 0.40f : 0.22f;
		panel(vc, mat, 0, 0, w, 26, 0.02f, 0.02f, 0.02f, dark);
		panel(vc, mat, 0, h - 30, w, h, 0.02f, 0.02f, 0.02f, dark);
		panel(vc, mat, 0, 26, 14, h - 30, 0.02f, 0.02f, 0.02f, dark * 0.65f);
		panel(vc, mat, w - 14, 26, w, h - 30, 0.02f, 0.02f, 0.02f, dark * 0.65f);
		corner(vc, mat, 18, 30, 12, 2, true, true);
		corner(vc, mat, w - 18, 30, 12, 2, false, true);
		corner(vc, mat, 18, h - 34, 12, 2, true, false);
		corner(vc, mat, w - 18, h - 34, 12, 2, false, false);
		GuiShaderSafeMesh.restoreAfterGuiMesh();

		Font font = mc.font;
		int amber = 0xFFC8B070;
		int dim = 0xFF8A7A58;
		String phaseName = switch (phase) {
			case NavalLandingPodCabinClient.PHASE_TUBE -> "IN TUBE";
			case NavalLandingPodCabinClient.PHASE_LAND -> "LANDED";
			default -> "BALLISTIC";
		};
		int pw = font.width(phaseName);
		g.drawString(font, phaseName, (int) (cx - pw * 0.5f), 6, amber, false);

		float hdg = NavalLandingPodCabinClient.headingDeg();
		drawTape(g, font, cx, 16, w * 0.28f, hdg, dim, amber);

		String inst = String.format(Locale.ROOT,
				"HDG %03.0f°   ALT %.1f   VS %+.1f   SPD %.1f   G %.1f   PEN %d   %d/%d",
				hdg,
				NavalLandingPodCabinClient.altitude(),
				NavalLandingPodCabinClient.vsMps(),
				NavalLandingPodCabinClient.speedMps(),
				NavalLandingPodCabinClient.gLoad(),
				pod.getPen(),
				pod.getPassengers().size(),
				NavalLandingPodOps.MAX_SEATS);
		int iw = font.width(inst);
		g.drawString(font, inst, Math.max(8, (int) (cx - iw * 0.5f)), h - 26, amber, false);

		if (NavalLandingPodCabinClient.impactWarn()) {
			boolean flash = (mc.level != null && (mc.level.getGameTime() & 4L) == 0L);
			if (flash) {
				String warn = "IMPACT";
				int ww2 = font.width(warn);
				g.drawString(font, warn, (int) (cx - ww2 * 0.5f), (int) (cy - 8), 0xFFFFB040, true);
			}
		}
		if (phase == NavalLandingPodCabinClient.PHASE_LAND) {
			String hint = "RMB 出舱 · Shift 出舱";
			int hw = font.width(hint);
			g.drawString(font, hint, (int) (cx - hw * 0.5f), h - 42, 0xFFD8C898, false);
			if (pod.isLanded()) {
				int sec = (pod.landLeftTicks() + 19) / 20;
				String ttl = "TTL " + sec + "s";
				g.drawString(font, ttl, w - 10 - font.width(ttl), 6, sec <= 10 ? 0xFFFFB040 : amber, false);
			}
		}
		g.flush();
	}

	private static void drawTape(GuiGraphics g, Font font, float cx, float y, float half, float hdg, int dim, int amber) {
		for (int d = -40; d <= 40; d += 10) {
			float mark = wrap360(hdg + d);
			float x = cx + (d / 40.0f) * half;
			int tickH = (Math.round(mark) % 30 == 0) ? 5 : 3;
			g.fill((int) x, (int) y, (int) x + 1, (int) y + tickH, dim);
			if (Math.round(mark) % 30 == 0) {
				String lab = String.format(Locale.ROOT, "%03.0f", mark);
				g.drawString(font, lab, (int) x - font.width(lab) / 2, (int) y + 6, amber, false);
			}
		}
		g.fill((int) cx, (int) y - 1, (int) cx + 1, (int) y + 8, amber);
	}

	private static float wrap360(float deg) {
		float v = deg % 360.0f;
		if (v < 0.0f) {
			v += 360.0f;
		}
		return v;
	}

	private static void panel(VertexConsumer vc, Matrix4f mat,
			float x0, float y0, float x1, float y1,
			float r, float g, float b, float a) {
		GuiShaderSafeMesh.quad(vc, mat, x0, y0, x0, y1, x1, y1, x1, y0, r, g, b, a);
	}

	private static void corner(VertexConsumer vc, Matrix4f mat, float x, float y, float len, float t,
			boolean left, boolean top) {
		float dx = left ? len : -len;
		float dy = top ? len : -len;
		float x1 = x + dx;
		float y1 = y + dy;
		float xa = left ? x : x - t;
		float xb = left ? x + t : x;
		GuiShaderSafeMesh.quad(vc, mat, xa, y, xa, y1, xb, y1, xb, y, 0.72f, 0.62f, 0.42f, 0.95f);
		float ya = top ? y : y - t;
		float yb = top ? y + t : y;
		GuiShaderSafeMesh.quad(vc, mat, x, ya, x, yb, x1, yb, x1, ya, 0.72f, 0.62f, 0.42f, 0.95f);
	}
}
