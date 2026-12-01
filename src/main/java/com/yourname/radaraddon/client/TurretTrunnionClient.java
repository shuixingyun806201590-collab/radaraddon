package com.yourname.radaraddon.client;

import com.yourname.radaraddon.turret.TurretRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PL-023 P2b: the client side of the gun trunnion - its cradle model (an extra baked model, no block state uses it) and
 * its block entity renderer. Its own class so the shared client set-up is not touched. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TurretTrunnionClient {
	public static final ResourceLocation CRADLE = new ResourceLocation("radaraddon", "block/turret_trunnion_cradle");

	private TurretTrunnionClient() {}

	@SubscribeEvent
	public static void onRegisterModels(ModelEvent.RegisterAdditional event) {
		event.register(CRADLE);
	}

	@SubscribeEvent
	public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerBlockEntityRenderer(TurretRegistry.TRUNNION_BE.get(), TurretTrunnionRenderer::new);
        event.registerBlockEntityRenderer(TurretRegistry.ELEVATION_BE.get(), OrdinanceTelRenderer::new);
	}
}
