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
 * Gunner seat on a turret structure (OrdinanceTelGunner): seated on the TEL or its elevating child, the view aims the
 * turret and holding attack fires; O releases / takes the turret (released: normal attack and free look). Right click
 * stays normal, so blocks on the structure (racks, doors, levers) can still be used from the seat.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TelGunnerClient {

	private TelGunnerClient() {}

	private static boolean seated;
	private static boolean active;
	private static long lastFire = Long.MIN_VALUE;
	/** Boom keys (PL-011): -1 in, 0 none, +1 out; resent every BOOM_REFRESH ticks while held (server stops after 15). */
	private static int boomDir;
	private static long boomSent = Long.MIN_VALUE;
	static final long BOOM_REFRESH = 8L;
	/** Luff keys (PL-011 boom luff hinge): -1 lower, 0 none, +1 raise; same refresh / timeout as the boom keys. */
	private static int luffDir;
	private static long luffSent = Long.MIN_VALUE;
	/** Hoist keys (BOOM-3 crane hook): -1 lower, 0 none, +1 raise; same refresh / timeout as the boom keys. */
	private static int hoistDir;
	private static long hoistSent = Long.MIN_VALUE;

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			seated = false;
			return;
		}
		boolean now = OrdinanceTelGunner.seated(mc.player);
		if (!now && boomDir != 0) {
			boomDir = 0;
		}
		if (!now && luffDir != 0) {
			luffDir = 0;
		}
		if (!now && hoistDir != 0) {
			hoistDir = 0;
		}
		if (now && !seated) {
			active = true;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(OrdinanceTelGunner.TAKE));
			hint(mc);
		}
		seated = now;
		if (!seated) {
			while (KeyBindings.TEL_GUNNER.consumeClick()) {
				// not on a turret: swallow
			}
			while (KeyBindings.TEL_HOOK_TOGGLE.consumeClick()) {
				// same: a press made off the seat must not fire later
			}
			return;
		}
		while (KeyBindings.TEL_GUNNER.consumeClick()) {
			active = !active;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(active ? OrdinanceTelGunner.TAKE : OrdinanceTelGunner.RELEASE));
			hint(mc);
		}
		long t = mc.level.getGameTime();
		boom(mc, t);
		luff(mc, t);
		hoist(mc, t);
		while (KeyBindings.TEL_HOOK_TOGGLE.consumeClick()) {
			// one press, one grab / release (BOOM-3 C2)
			if (mc.screen == null) {
				ExtNetwork.sendToServer(new TelGunnerActionPacket(OrdinanceTelGunner.HOOK_TOGGLE));
			}
		}
		if (active && mc.screen == null && mc.options.keyAttack.isDown() && t - lastFire >= 4) {
			lastFire = t;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(OrdinanceTelGunner.FIRE));
		}
	}

	/** Attack while gunning fires the turret instead of hitting blocks on the structure. */
	@SubscribeEvent
	public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
		if (!seated || !active || !event.isAttack()) return;
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	/** Hold UP / DOWN (default): the booms of this turret extend / retract; release: they stop where they are. */
	private static void boom(Minecraft mc, long t) {
		boolean out = mc.screen == null && KeyBindings.TEL_BOOM_OUT.isDown();
		boolean in = mc.screen == null && KeyBindings.TEL_BOOM_IN.isDown();
		int dir = out == in ? 0 : out ? 1 : -1;
		if (dir != boomDir) {
			boomDir = dir;
			boomSent = t;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(dir > 0 ? OrdinanceTelGunner.BOOM_OUT
					: dir < 0 ? OrdinanceTelGunner.BOOM_IN : OrdinanceTelGunner.BOOM_HOLD));
		} else if (dir != 0 && t - boomSent >= BOOM_REFRESH) {
			boomSent = t;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(dir > 0 ? OrdinanceTelGunner.BOOM_OUT
					: OrdinanceTelGunner.BOOM_IN));
		}
	}

	/** Hold RIGHT / LEFT (default): the boom luff hinges of this turret raise / lower the boom; release: stop. */
	private static void luff(Minecraft mc, long t) {
		boolean up = mc.screen == null && KeyBindings.TEL_LUFF_UP.isDown();
		boolean down = mc.screen == null && KeyBindings.TEL_LUFF_DOWN.isDown();
		int dir = up == down ? 0 : up ? 1 : -1;
		if (dir != luffDir) {
			luffDir = dir;
			luffSent = t;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(dir > 0 ? OrdinanceTelGunner.LUFF_UP
					: dir < 0 ? OrdinanceTelGunner.LUFF_DOWN : OrdinanceTelGunner.LUFF_HOLD));
		} else if (dir != 0 && t - luffSent >= BOOM_REFRESH) {
			luffSent = t;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(dir > 0 ? OrdinanceTelGunner.LUFF_UP
					: OrdinanceTelGunner.LUFF_DOWN));
		}
	}

	/** Hold R / L (default): the crane hooks of this turret are hauled in / let down; release: stop. */
	private static void hoist(Minecraft mc, long t) {
		boolean up = mc.screen == null && KeyBindings.TEL_HOIST_UP.isDown();
		boolean down = mc.screen == null && KeyBindings.TEL_HOIST_DOWN.isDown();
		int dir = up == down ? 0 : up ? 1 : -1;
		if (dir != hoistDir) {
			hoistDir = dir;
			hoistSent = t;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(dir > 0 ? OrdinanceTelGunner.HOIST_UP
					: dir < 0 ? OrdinanceTelGunner.HOIST_DOWN : OrdinanceTelGunner.HOIST_HOLD));
		} else if (dir != 0 && t - hoistSent >= BOOM_REFRESH) {
			hoistSent = t;
			ExtNetwork.sendToServer(new TelGunnerActionPacket(dir > 0 ? OrdinanceTelGunner.HOIST_UP
					: OrdinanceTelGunner.HOIST_DOWN));
		}
	}

	private static void hint(Minecraft mc) {
		String key = KeyBindings.TEL_GUNNER.getTranslatedKeyMessage().getString();
		mc.player.displayClientMessage(Component.translatable(active ? "message.radaraddon.tel_gunner.on"
				: "message.radaraddon.tel_gunner.off", key), true);
	}
}
