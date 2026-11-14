package com.yourname.radaraddon.parachute;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PC-6: the static lines' server events (Forge bus): every hooked jumper's tick (StaticLineHooks.tick, the end of his
 * tick), unhooking on logout, death and a change of dimension, the list cleared when the server stops. Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID)
public final class StaticLineEvents {
	private StaticLineEvents() {}

	@SubscribeEvent
	public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
		if (e.phase == TickEvent.Phase.END && e.player instanceof ServerPlayer p) {
			StaticLineHooks.tick(p);
		}
	}

	@SubscribeEvent
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
		if (e.getEntity() instanceof ServerPlayer p) {
			StaticLineHooks.unhook(p, null);
		}
	}

	@SubscribeEvent
	public static void onDeath(LivingDeathEvent e) {
		if (e.getEntity() instanceof ServerPlayer p) {
			StaticLineHooks.unhook(p, null);
		}
	}

	@SubscribeEvent
	public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
		if (e.getEntity() instanceof ServerPlayer p) {
			StaticLineHooks.unhook(p, null);
		}
	}

	@SubscribeEvent
	public static void onStopping(ServerStoppingEvent e) {
		StaticLineHooks.clear();
	}
}
