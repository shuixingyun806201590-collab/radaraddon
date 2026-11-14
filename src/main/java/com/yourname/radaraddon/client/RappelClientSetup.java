package com.yourname.radaraddon.client;

import com.yourname.radaraddon.rappel.RappelRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** RP-1: the rappel anchor's renderer (MOD bus, client). Top-level class. */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class RappelClientSetup {
	private RappelClientSetup() {}

	@SubscribeEvent
	public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
		e.registerBlockEntityRenderer(RappelRegistry.ANCHOR_BE.get(), RappelAnchorRenderer::new);
	}
}
