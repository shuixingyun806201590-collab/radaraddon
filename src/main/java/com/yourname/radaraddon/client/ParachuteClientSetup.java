package com.yourname.radaraddon.client;

import com.yourname.radaraddon.parachute.AirdropCrateItem;
import com.yourname.radaraddon.parachute.ParachuteRegistry;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PC-1 / PC-2 / PC-4: the canopies' renderers (a tank's too), and the dye tint of the packs (layer 0: the pack / the chute on the crate;
 * layer 1, straps and wood, untinted). Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ParachuteClientSetup {
	private ParachuteClientSetup() {}

	@SubscribeEvent
	public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
		e.registerEntityRenderer(ParachuteRegistry.ESCAPE_SEAT.get(), com.yourname.radaraddon.testflight.craft.client.EscapeSeatRenderer::new);
        e.registerEntityRenderer(ParachuteRegistry.PARACHUTE.get(), ParachuteRenderer::new);
		e.registerEntityRenderer(ParachuteRegistry.AIRDROP.get(), AirdropCrateRenderer::new);
		e.registerEntityRenderer(ParachuteRegistry.RETRO_CANOPY.get(), RetroCanopyRenderer::new);
		e.registerEntityRenderer(ParachuteRegistry.DRAG_CANOPY.get(), DragCanopyRenderer::new);
		e.registerBlockEntityRenderer(ParachuteRegistry.STATIC_LINE_CABLE_BE.get(), StaticLineCableRenderer::new);
	}

	/** PC-6: the T-5 pack worn on a player (T5PackModel), on both skins. */
	@SubscribeEvent
	public static void layerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions e) {
		e.registerLayerDefinition(T5PackModel.LAYER, T5PackModel::createLayer);
	}

	@SubscribeEvent
	public static void layers(EntityRenderersEvent.AddLayers e) {
		for (String skin : e.getSkins()) {
			net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?> lr = e.getSkin(skin);
			if (lr instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer r) {
				r.addLayer(new T5PackLayer(r, e.getEntityModels()));
			}
		}
	}

	/** PC-6: the "pull pack" key (unbound by default). */
	@SubscribeEvent
	public static void keys(net.minecraftforge.client.event.RegisterKeyMappingsEvent e) {
		e.register(ParachuteKeys.PULL);
	}

	/** PC-4 r5: the retro rockets' flame, smoke and dust, each on its bread frames. */
	@SubscribeEvent
	public static void particles(RegisterParticleProvidersEvent e) {
		e.registerSpriteSet(ParachuteRegistry.RETRO_FLAME.get(), s -> RetroPlumeParticle.provider(s, RetroPlumeParticle.FLAME));
		e.registerSpriteSet(ParachuteRegistry.RETRO_SMOKE.get(), s -> RetroPlumeParticle.provider(s, RetroPlumeParticle.SMOKE));
		e.registerSpriteSet(ParachuteRegistry.RETRO_DUST.get(), s -> RetroPlumeParticle.provider(s, RetroPlumeParticle.DUST));
	}

	@SubscribeEvent
	public static void colors(RegisterColorHandlersEvent.Item e) {
		e.register((stack, layer) -> layer == 0 && stack.getItem() instanceof DyeableLeatherItem d ? d.getColor(stack) : -1,
				ParachuteRegistry.PARAGLIDER.get(), ParachuteRegistry.PACK.get(), ParachuteRegistry.CARGO_CHUTE.get(), ParachuteRegistry.HEAVY_CARGO_CHUTE.get());
		e.register((stack, layer) -> layer == 0 ? AirdropCrateItem.color(stack) : -1, ParachuteRegistry.AIRDROP_CRATE.get());
	}
}
