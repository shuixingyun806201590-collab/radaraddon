package com.yourname.radaraddon.vehicle.tree.client;

import com.yourname.radaraddon.vehicle.tree.FallingTreeEntity;
import com.yourname.radaraddon.vehicle.tree.TreeFallRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** TC-1 倒下的树：渲染器、客户端特效回调。顶层类。 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TreeFallClientSetup {
	private TreeFallClientSetup() {}

	@SubscribeEvent
	public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
		e.registerEntityRenderer(TreeFallRegistry.FALLING_TREE.get(), FallingTreeRenderer::new);
	}

	@SubscribeEvent
	public static void setup(FMLClientSetupEvent e) {
		FallingTreeEntity.clientTick = FallingTreeFx::tick;
	}
}
