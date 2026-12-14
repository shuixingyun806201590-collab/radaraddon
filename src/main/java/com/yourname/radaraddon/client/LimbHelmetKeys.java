package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.LimbDriveNetwork;
import com.yourname.radaraddon.limb.LimbStationRules;
import com.yourname.radaraddon.limb.LimbTentaclePacket;
import com.yourname.radaraddon.limb.LimbTentacleWheel;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * LIMB-11 (user 11-18 「可以使用快捷键操控而不是轮盘了」): the control helmet's keys - Alt + 1 … 8 by default (Forge's Alt
 * modifier: no clash with the hotbar's 1 … 8 or the mod's other letter keys; rebindable in Controls). Each is one kind of
 * order, made concrete by what the crosshair is on and what the tentacles hold (LimbTentacleWheel#keyOrder: the same
 * rules as the wheel), sent as the wheel sends it (LimbTentaclePacket; the server checks the helmet's link). Only while a
 * linked helmet is worn and no screen is open. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LimbHelmetKeys {
	public static final KeyMapping[] KEYS = new KeyMapping[LimbTentacleWheel.KEY_COUNT];

	static {
		for (int i = 0; i < KEYS.length; i++) {
			KEYS[i] = new KeyMapping("key.radaraddon.limb_" + LimbTentacleWheel.KEY_NAMES[i], KeyConflictContext.IN_GAME, KeyModifier.ALT,
					InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_1 + i, "key.categories.radaraddon");
		}
	}

	private LimbHelmetKeys() {}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		var snapshot = LimbStationClient.state();
		boolean on = mc.player != null && mc.screen == null && !LimbTentacleOverlay.isOpen() && LimbStationClient.wearing()
				&& (snapshot == null || snapshot.status != LimbStationRules.OK || snapshot.tasks.length > 0);
		for (int i = 0; i < KEYS.length; i++) {
			while (KEYS[i].consumeClick()) {
				if (on) {
					press(i);
				}
			}
		}
	}

	/** Key {@code i} pressed (public: the real-game test presses it as the key would). */
	public static void press(int i) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		int st = LimbStationClient.status();
		if (st != LimbStationRules.OK) {
			mc.player.displayClientMessage(Component.translatable("message.radaraddon.limb_station.status." + LimbStationRules.KEYS[st]), true);
			return;
		}
		LimbAimHit a = LimbStationClient.aim();
		int aim = a == null ? LimbTentacleWheel.AIM_NONE : a.aim;
		int order = LimbTentacleWheel.keyOrder(i, aim, LimbStationClient.hold());
		if (order < 0) {
			mc.player.displayClientMessage(Component.translatable("message.radaraddon.limb_station.key_none",
					Component.translatable("key.radaraddon.limb_" + LimbTentacleWheel.KEY_NAMES[i]),
					Component.translatable("message.radaraddon.limb_tentacle.aim." + aim)), true);
			return;
		}
		Vec3 hit = a != null ? a.hit : mc.player.getEyePosition().add(mc.player.getViewVector(1.0F).scale(LimbTentacleWheel.RANGE));
		LimbDriveNetwork.CHANNEL.sendToServer(new LimbTentaclePacket(order, aim, hit.x, hit.y, hit.z, a == null ? 0L : a.block,
				a == null ? -1 : a.face, a == null ? -1 : a.entity));
	}
}
