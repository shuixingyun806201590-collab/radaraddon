package com.yourname.radaraddon.parachute;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PC-1 server: vanilla dismounts a rider the tick they press sneak - under a canopy that is a fall. A sneak-dismount
 * from a flying parachute goes through only after sneak was held {@link ParachuteEntity#CUT_HOLD} ticks (cut away);
 * every other dismount (landing, death, leaving, a dead or removed rider) is left alone. Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ParachuteEvents {
	private ParachuteEvents() {}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onBoard(EntityMountEvent event) {
		if (event.isMounting() && event.getEntityMounting() instanceof ServerPlayer pilot) {
			EjectionReserve.clear(pilot);
		}
	}

	@SubscribeEvent
	public static void onMount(EntityMountEvent event) {
		if (event.getLevel().isClientSide() || !event.isDismounting()
				|| !(event.getEntityBeingMounted() instanceof ParachuteEntity chute) || chute.state() != ParachuteEntity.FLYING
				|| !(event.getEntityMounting() instanceof Player p) || !p.isAlive() || p.isRemoved() || !p.isShiftKeyDown()) {
			return;
		}
		if (!chute.cutAway(event.getLevel().getGameTime())) {
			event.setCanceled(true);
		}
	}
}
