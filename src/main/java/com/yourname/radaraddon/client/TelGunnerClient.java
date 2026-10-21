package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.TelGunnerActionPacket;
import com.yourname.radaraddon.ordnance.OrdinanceTelGunner;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Gunner seat on a turret structure (OrdinanceTelGunner): seated on the TEL or any level riding it, the view aims the
 * turret and holding attack fires - or, on a crane (a structure with a linear level), WASD / Space / Ctrl drive it and
 * an attack press grabs / releases cargo on the hook. O releases / takes the turret (released: normal attack and free
 * look). Right click stays normal, so blocks on the structure (racks, doors, levers) can still be used from the seat.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TelGunnerClient {

	private TelGunnerClient() {}

	private static boolean seated;
	private static boolean active;
	private static boolean crane;
	private static int lastMask = -1;
	private static long lastMaskSent = Long.MIN_VALUE;
	private static long lastFire = Long.MIN_VALUE;
	private static boolean attackWasDown;
	/** Re-send held crane keys this often; the server stops the crane after OrdinanceTelGunner.INPUT_TIMEOUT ticks. */
	private static final long KEEP_ALIVE = 8L;

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			seated = false;
			return;
		}
		boolean now = OrdinanceTelGunner.seated(mc.player);
		if (now && !seated) {
			active = true;
			crane = OrdinanceTelGunner.crane(OrdinanceTelGunner.root(mc.player.getVehicle()));
			lastMask = -1;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(OrdinanceTelGunner.TAKE));
			hint(mc);
		}
		seated = now;
		if (!seated) {
			while (KeyBindings.TEL_GUNNER.consumeClick()) {
				// not on a turret: swallow
			}
			return;
		}
		while (KeyBindings.TEL_GUNNER.consumeClick()) {
			active = !active;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(active ? OrdinanceTelGunner.TAKE : OrdinanceTelGunner.RELEASE));
			hint(mc);
		}
		long t = mc.level.getGameTime();
		// nested levels may arrive after the seated player: re-check every tick (a short tree walk)
		crane = OrdinanceTelGunner.crane(OrdinanceTelGunner.root(mc.player.getVehicle()));
		if (crane) {
			// seated movement keys do nothing else on a contraption seat; Space / Ctrl run the hoist
			int mask = !active || mc.screen != null ? 0
					: (mc.options.keyUp.isDown() ? OrdinanceTelGunner.KEY_FWD : 0)
					| (mc.options.keyDown.isDown() ? OrdinanceTelGunner.KEY_BACK : 0)
					| (mc.options.keyLeft.isDown() ? OrdinanceTelGunner.KEY_LEFT : 0)
					| (mc.options.keyRight.isDown() ? OrdinanceTelGunner.KEY_RIGHT : 0)
					| (mc.options.keyJump.isDown() ? OrdinanceTelGunner.KEY_UP : 0)
					| (mc.options.keySprint.isDown() ? OrdinanceTelGunner.KEY_DOWN : 0);
			if (mask != lastMask || (mask != 0 && t - lastMaskSent >= KEEP_ALIVE)) {
				lastMask = mask;
				lastMaskSent = t;
				ExtNetwork.sendToServer(new TelGunnerActionPacket(OrdinanceTelGunner.CRANE_INPUT, mask));
			}
		}
		boolean attack = active && mc.screen == null && mc.options.keyAttack.isDown();
		if (crane) {
			// one grab / release per press, never repeated while held
			if (attack && !attackWasDown) {
				ExtNetwork.sendToServer(new TelGunnerActionPacket(OrdinanceTelGunner.HOOK));
			}
		} else if (attack && t - lastFire >= 4) {
			lastFire = t;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(OrdinanceTelGunner.FIRE));
		}
		attackWasDown = attack;
	}

	/** Attack while gunning fires the turret instead of hitting blocks on the structure. */
	@SubscribeEvent
	public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
		if (!seated || !active || !event.isAttack()) return;
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	private static void hint(Minecraft mc) {
		String key = KeyBindings.TEL_GUNNER.getTranslatedKeyMessage().getString();
		mc.player.displayClientMessage(Component.translatable(!active ? "message.radaraddon.tel_gunner.off"
				: crane ? "message.radaraddon.tel_crane.on" : "message.radaraddon.tel_gunner.on", key), true);
	}
}
