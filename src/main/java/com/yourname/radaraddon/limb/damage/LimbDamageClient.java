package com.yourname.radaraddon.limb.damage;

import com.yourname.radaraddon.limb.LimbRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** LIMB-4: client registration of the leg debris renderer (mod bus). Top-level class (EventBus, AGENTS.md). */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LimbDamageClient {
	private LimbDamageClient() {}

	@SubscribeEvent
	public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
		e.registerEntityRenderer(LimbRegistry.DEBRIS.get(), LimbDebrisRenderer::new);
	}
}
