package com.yourname.radaraddon.client;

import com.yourname.radaraddon.parachute.ParachuteItem;
import com.yourname.radaraddon.parachute.ParachuteRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** PC-1: the parachute's renderer and the pack's dye tint (layer 0: the pack; layer 1, straps, untinted). Top-level class. */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ParachuteClientSetup {
	private ParachuteClientSetup() {}

	@SubscribeEvent
	public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
		e.registerEntityRenderer(ParachuteRegistry.PARACHUTE.get(), ParachuteRenderer::new);
	}

	@SubscribeEvent
	public static void colors(RegisterColorHandlersEvent.Item e) {
		e.register((stack, layer) -> layer == 0 && stack.getItem() instanceof ParachuteItem p ? p.getColor(stack) : -1, ParachuteRegistry.PACK.get());
	}
}
