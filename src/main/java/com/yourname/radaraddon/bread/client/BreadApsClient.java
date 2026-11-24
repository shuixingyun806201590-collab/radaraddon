package com.yourname.radaraddon.bread.client;

import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.yourname.radaraddon.bread.client.renderer.BreadApsHeadRenderer;
import com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;

/** B2A-2: the renderer for the bases (green and sand share a type) and the six launchers (client only). */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BreadApsClient {
	private BreadApsClient() {}

	@SubscribeEvent
	public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
		for (BlockEntityType<BreadApsBlockEntity> t : java.util.List.of(MianbaosModernwarfareModBlockEntities.APS_BASIC_GREEN.get(), MianbaosModernwarfareModBlockEntities.APS_TYPE_1_GREEN.get(), MianbaosModernwarfareModBlockEntities.APS_TYPE_1_SAND.get(),
				MianbaosModernwarfareModBlockEntities.APS_TYPE_2_GREEN.get(), MianbaosModernwarfareModBlockEntities.APS_TYPE_2_SAND.get(),
				MianbaosModernwarfareModBlockEntities.APS_TYPE_3_GREEN.get(), MianbaosModernwarfareModBlockEntities.APS_TYPE_3_SAND.get())) {
			event.registerBlockEntityRenderer(t, BreadApsHeadRenderer::new);
		}
	}
}
