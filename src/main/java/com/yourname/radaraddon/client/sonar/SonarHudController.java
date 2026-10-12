package com.yourname.radaraddon.client.sonar;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import com.yourname.radaraddon.client.CannonScopeClientController;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.PeriscopeClientController;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.screen.HudScaleScreen;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SonarActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * 声纳面罩：声纳 GUI 开 HUD 后，靠近该声纳就一直显示。
 * 不跟机载 HMD 抢键。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonarHudController {

	private static BlockPos activePos;
	private static float prevPingR = -1f;
	private static final Map<Long, Long> ECHO_FLASH = new HashMap<>();
	private static int flashTicks;

	private SonarHudController() {}

	public static void activate(BlockPos pos) {
		activePos = pos == null ? null : pos.immutable();
		prevPingR = -1f;
		ECHO_FLASH.clear();
	}

	public static void deactivate() {
		activePos = null;
		prevPingR = -1f;
		ECHO_FLASH.clear();
	}

	public static boolean isActive() {
		return activePos != null;
	}

	public static boolean isActive(BlockPos pos) {
		return activePos != null && pos != null && activePos.equals(pos);
	}

	public static BlockPos activePos() {
		return activePos;
	}

	public static void toggle(BlockPos pos) {
		if (isActive(pos)) deactivate();
		else activate(pos);
	}

	public static float echoStrength(SonarContact c, SensorFeedCache.SonarFeed feed) {
		if (c == null || feed == null) return 0f;
		float snr = c.shipId() == feed.lockedShipId ? Math.max(c.snr(), 0.7f) : c.snr();
		float near = 1f - Mth.clamp((float) (c.dist() / Math.max(32f, feed.range)), 0f, 1f);
		float echo = Mth.clamp(snr * 0.62f + near * 0.38f, 0f, 1f);
		if (flashing(c.shipId())) echo = Math.min(1f, echo + 0.5f);
		return echo;
	}

	public static boolean flashing(long shipId) {
		Long until = ECHO_FLASH.get(shipId);
		return until != null && System.currentTimeMillis() < until;
	}

	public static int flashTicks() {
		return flashTicks;
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || activePos == null) return;
		if (!NetworkGuards.isPlayerNear(mc.player, mc.level, activePos, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
			deactivate();
			return;
		}
		SensorFeedCache.SonarFeed feed = SensorFeedCache.getSonar(activePos);
		if (feed != null && feed.powered) {
			tickEchoFlash(feed);
		}
		if (flashTicks > 0) flashTicks--;
		if (mc.screen != null) return;
		if (HeadTrackRenderer.activeRadarPos != null || HeadTrackRenderer.activeFcrPos != null) return;
		if (LaserPodClientController.isActive()
				|| PeriscopeClientController.isActive
				|| CannonScopeClientController.isActive) {
			return;
		}
		while (KeyBindings.HEADTRACK_LOCK.consumeClick()) {
			lockLooked(mc, feed);
		}
		while (KeyBindings.HUD_CUE_LOCK.consumeClick()) {
			lockLooked(mc, feed);
		}
	}

	private static void tickEchoFlash(SensorFeedCache.SonarFeed feed) {
		if (feed.mode != SonarBlockEntity.Mode.ACTIVE) {
			prevPingR = feed.terrainPingR;
			return;
		}
		float ping = feed.terrainPingR;
		long now = System.currentTimeMillis();
		if (prevPingR >= 0f && ping + 0.5f < prevPingR) {
			prevPingR = ping;
			return;
		}
		if (feed.contacts != null) {
			for (SonarContact c : feed.contacts) {
				if (c.shipId() <= 0 || c.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
				if (feed.ownShipId > 0 && c.shipId() == feed.ownShipId) continue;
				boolean cross = prevPingR >= 0f && prevPingR < c.dist() && ping >= c.dist();
				if (cross) {
					ECHO_FLASH.put(c.shipId(), now + 520L);
				}
			}
		}
		prevPingR = ping;
		ECHO_FLASH.entrySet().removeIf(e -> e.getValue() < now);
	}

	private static void lockLooked(Minecraft mc, SensorFeedCache.SonarFeed feed) {
		if (feed == null || !feed.powered || activePos == null) return;
		long id = SonarHmdHud.pickUnderCrosshair(mc, feed);
		flashTicks = 8;
		if (id == 0) return;
		if (id == feed.lockedShipId) {
			RadarAddonNetwork.sendToServer(SonarActionPacket.untrack(activePos, id));
		} else {
			RadarAddonNetwork.sendToServer(SonarActionPacket.track(activePos, id));
		}
	}

	@SubscribeEvent
	public static void onRenderGui(RenderGuiOverlayEvent.Post event) {
		if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
		if (activePos == null) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		if (mc.screen != null && !HudScaleScreen.isOpen(mc)) return;
		if (mc.player.isDeadOrDying() || mc.isPaused()) return;
		if (LaserPodClientController.isActive()
				|| PeriscopeClientController.isActive
				|| CannonScopeClientController.isActive) {
			return;
		}
		SensorFeedCache.SonarFeed feed = SensorFeedCache.getSonar(activePos);
		if (feed == null || !feed.powered) return;
		if (SensorFeedCache.ageMs(feed.updatedAtMs) > 8000L) return;
		SonarHmdHud.render(event.getGuiGraphics(), mc, feed);
	}
}
