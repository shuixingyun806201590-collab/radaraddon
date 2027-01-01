package com.yourname.radaraddon.parachute;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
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
			if (EjectionReserve.ready(p)) return;
			StaticLineHooks.tick(p);
			StaticLineHooks.tickFall(p);
		}
	}

	/**
	 * The client pulled the worn pack on a right click on a block (falling down a ship's side) and cancelled it there, but
	 * vanilla still sends the click: in the first ticks under a fresh round canopy the server does not use it either
	 * (no chest opened, no block placed; Fable code r1 #4).
	 */
	@SubscribeEvent
	public static void onBlockClick(PlayerInteractEvent.RightClickBlock e) {
		if (!e.getLevel().isClientSide() && e.getEntity().getVehicle() instanceof ParachuteEntity chute && chute.kind() == ParachuteEntity.ROUND
				&& chute.age() < FRESH) {
			e.setCanceled(true);
		}
	}

	/** Ticks a canopy counts as just pulled (a block click is the pull's own). */
	public static final int FRESH = 10;

	@SubscribeEvent
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
		if (e.getEntity() instanceof ServerPlayer p) {
			EjectionReserve.logout(p);
			StaticLineHooks.unhook(p, null);
			StaticLineHooks.disarm(p);
		}
	}

	@SubscribeEvent
	public static void onDeath(LivingDeathEvent e) {
		if (e.getEntity() instanceof ServerPlayer p) {
			EjectionReserve.clear(p);
			StaticLineHooks.unhook(p, null);
			StaticLineHooks.disarm(p);
		}
	}

	@SubscribeEvent
	public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
		if (e.getEntity() instanceof ServerPlayer p) {
			EjectionReserve.clear(p);
			StaticLineHooks.unhook(p, null);
			StaticLineHooks.disarm(p);
		}
	}

	@SubscribeEvent
	public static void onStopping(ServerStoppingEvent e) {
		EjectionReserve.shutdown();
		StaticLineHooks.clear();
	}
}
