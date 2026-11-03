package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crane.CraneRopeHolding;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIFT-1, client: while the local player holds a crane sling rope, a block click is the rope's - no local use /
 * placement prediction. The click still reaches the server (1.20.1 sends the use packet even when the client event is
 * cancelled), where CraneRopeOps hooks the rope. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CraneRopeClient {

	private CraneRopeClient() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		Minecraft mc = Minecraft.getInstance();
		if (!event.getLevel().isClientSide() || mc.player == null || event.getEntity() != mc.player) {
			return;
		}
		if (CraneRopeHolding.holds(mc.player.getUUID())) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.SUCCESS);
		}
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		CraneRopeHolding.clear();
	}
}
