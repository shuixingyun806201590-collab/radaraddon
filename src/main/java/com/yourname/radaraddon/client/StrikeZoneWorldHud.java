package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.client.worldmap.RadioCopChrome;
import com.yourname.radaraddon.client.worldmap.WorldMapStrikeOverlay;
import com.yourname.radaraddon.strike.StrikeZoneSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 水平 2000 格内：战区上空红色准星标 + 剩余血量。近大远小。HUD 投影，不碰 FAR_MESH。禁止内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class StrikeZoneWorldHud {

	public static final double RANGE_M = 2000.0;
	private static final double SKY_LIFT = 72.0;
	private static final int RING = 0xE0E02020;
	private static final int CORE = 0xFFE04030;
	private static final int TEXT = 0xFFFFE8E0;
	private static final ResourceLocation MARK_SMOKE_ID =
			new ResourceLocation(RadarAddonMod.MOD_ID, "firesurpportsmoke_1");

	private StrikeZoneWorldHud() {}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		try {
			WorldMapStrikeOverlay.clear();
		} catch (Throwable ignored) {
		}
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		if (mc.level.dimension() != Level.OVERWORLD) return;
		for (StrikeZoneSnap s : WorldMapStrikeOverlay.all()) {
			if (s == null || !s.active) continue;
			Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
			double dx = s.x - cam.x;
			double dz = s.z - cam.z;
			if (dx * dx + dz * dz > RANGE_M * RANGE_M) continue;
			if (mc.level.getGameTime() % 8L != 0L) continue;
			puffMarkSmoke(mc, s);
		}
	}

	@SubscribeEvent
	public static void onOverlay(RenderGuiOverlayEvent.Post event) {
		if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.options.hideGui) return;
		if (mc.screen != null) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		if (mc.level.dimension() != Level.OVERWORLD) return;
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		for (StrikeZoneSnap s : WorldMapStrikeOverlay.all()) {
			if (s == null || !s.active) continue;
			double dx = s.x - cam.x;
			double dz = s.z - cam.z;
			double horiz = Math.sqrt(dx * dx + dz * dz);
			if (horiz > RANGE_M) continue;
			double my = s.y + SKY_LIFT;
			if (!Double.isFinite(my)) my = 136.0;
			int[] p = HudWorldProjector.projectOnScreen(mc, new Vec3(s.x, my, s.z), sw, sh);
			if (p == null) continue;
			drawPin(event.getGuiGraphics(), mc.font, p[0], p[1], s, horiz);
		}
	}

	private static void puffMarkSmoke(Minecraft mc, StrikeZoneSnap s) {
		SimpleParticleType smoke = markSmoke();
		if (smoke == null || mc.level == null) return;
		double y = Double.isFinite(s.y) ? s.y + 2.0 : mc.level.getSeaLevel() + 2.0;
		var rng = mc.level.random;
		for (int i = 0; i < 3; i++) {
			double ox = Mth.nextDouble(rng, -2.4, 2.4);
			double oz = Mth.nextDouble(rng, -2.4, 2.4);
			double oy = Mth.nextDouble(rng, 0.4, 10.0);
			double vx = Mth.nextDouble(rng, -0.95, 0.95);
			double vy = Mth.nextDouble(rng, 2.4, 3.6);
			double vz = Mth.nextDouble(rng, -0.95, 0.95);
			mc.level.addParticle(smoke, true, s.x + ox, y + oy, s.z + oz, vx, vy, vz);
		}
	}

	private static SimpleParticleType markSmoke() {
		try {
			ParticleType<?> t = ForgeRegistries.PARTICLE_TYPES.getValue(MARK_SMOKE_ID);
			return t instanceof SimpleParticleType p ? p : null;
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static float pinScale(double horiz) {
		return (float) Mth.clamp(160.0 / Math.max(horiz, 72.0), 0.30, 1.12);
	}

	private static void drawPin(GuiGraphics g, Font font, int cx, int cy, StrikeZoneSnap s, double horiz) {
		float sc = pinScale(horiz);
		var pose = g.pose();
		pose.pushPose();
		pose.translate(cx, cy, 0);
		pose.scale(sc, sc, 1f);
		int rOut = 16;
		int rIn = 11;
		RadioCopChrome.fillAnnulus(g, 0, 0, rIn, rOut, RING);
		RadioCopChrome.fillAnnulus(g, 0, 0, 6, 8, RING);
		RadioCopChrome.fillDisc(g, 0, 0, 2, CORE);
		g.fill(-1, -rOut - 5, 1, -rIn + 1, CORE);
		g.fill(-1, rIn - 1, 1, rOut + 3, CORE);
		g.fill(-rOut - 5, -1, -rIn + 1, 1, CORE);
		g.fill(rIn - 1, -1, rOut + 5, 1, CORE);
		int pinY = rOut + 2;
		for (int i = 0; i < 9; i++) {
			int hw = 7 - i;
			if (hw < 1) break;
			g.fill(-hw, pinY + i, hw + 1, pinY + i + 1, CORE);
		}
		int barY = pinY + 12;
		int bw = 52;
		int bh = 4;
		int x0 = -bw / 2;
		g.fill(x0 - 1, barY - 1, x0 + bw + 1, barY + bh + 1, 0xE01A1010);
		float pct = s.maxHp <= 0.01f ? 0f : Mth.clamp(s.hp / s.maxHp, 0f, 1f);
		int fill = Math.max(0, Math.round(bw * pct));
		int col = pct > 0.45f ? 0xFFE8C040 : 0xFFE04030;
		if (fill > 0) g.fill(x0, barY, x0 + fill, barY + bh, col);
		String hp = String.format("战区  %.0f/%.0f", s.hp, s.maxHp);
		g.drawString(font, hp, -font.width(hp) / 2, barY + 7, TEXT, false);
		String dist = String.format("%.0fm", horiz);
		g.drawString(font, dist, -font.width(dist) / 2, barY + 17, 0xFFD0B0A8, false);
		pose.popPose();
	}
}
