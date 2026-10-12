package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.cannon.ManpadsLauncherOps;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 右键（使用键）或 X 瞄准键按住 → use 抬枪；瞄准中左键挥手发射。禁止内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ManpadsLauncherClient {

	private static boolean aimHeld;
	private static boolean attackWasDown;

	private ManpadsLauncherClient() {}

	public static boolean isAimDriving() {
		return aimHeld;
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gameMode == null) {
			aimHeld = false;
			return;
		}
		if (mc.screen != null || LaserPodClientController.isActive()) {
			if (aimHeld && mc.player.isUsingItem() && ManpadsLauncherOps.isLauncher(mc.player.getUseItem())) {
				mc.gameMode.releaseUsingItem(mc.player);
			}
			aimHeld = false;
			return;
		}
		ItemStack held = mc.player.getMainHandItem();
		if (!ManpadsLauncherOps.isLauncher(held)) {
			if (aimHeld && mc.player.isUsingItem() && ManpadsLauncherOps.isLauncher(mc.player.getUseItem())) {
				mc.gameMode.releaseUsingItem(mc.player);
			}
			aimHeld = false;
			return;
		}
		// 潜行右键留给模式 GUI，不抢瞄准
		boolean wantAim = mc.options.keyUse.isDown() || KeyBindings.MANPADS_AIM.isDown();
		boolean attack = mc.options.keyAttack.isDown();
		if (wantAim && aimHeld && attack && !attackWasDown) {
			mc.player.swing(InteractionHand.MAIN_HAND);
		}
		attackWasDown = attack;
		if (wantAim && !aimHeld) {
			if (!mc.player.isUsingItem()) {
				mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
			}
			aimHeld = true;
		} else if (!wantAim && aimHeld) {
			if (mc.player.isUsingItem() && ManpadsLauncherOps.isLauncher(mc.player.getUseItem())) {
				mc.gameMode.releaseUsingItem(mc.player);
			}
			aimHeld = false;
		} else if (wantAim && aimHeld && !mc.player.isUsingItem()) {
			// 服务端打断 use 时再拉起
			mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onAttack(InputEvent.InteractionKeyMappingTriggered event) {
		if (!event.isAttack()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (player == null) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		if (!ManpadsLauncherOps.isLauncher(held)) {
			return;
		}
		boolean aiming = player.isUsingItem() && ManpadsLauncherOps.isLauncher(player.getUseItem());
		if (!aiming) {
			aiming = held.getOrCreateTag().getBoolean(ManpadsLauncherOps.NBT_AIMMING);
		}
		if (!aiming) {
			return;
		}
		player.swing(InteractionHand.MAIN_HAND);
		event.setCanceled(true);
		event.setSwingHand(false);
	}
}
