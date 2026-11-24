package com.yourname.radaraddon.tankgun;

import com.jozufozu.flywheel.core.PartialModel;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer;

/**
 * TKG-1 client wiring, all in one place so no shared client file changes: the tank breech's wedge is drawn by
 * {@link TankGunBreechRenderer} (a vertical wedge dropping down, which CBC's quick-firing renderer cannot do; no Flywheel
 * instance is registered, so the renderer also runs inside assembled cannons); the flying round is drawn by CBC's
 * big-cannon projectile renderer from its block model. The wedge is a Flywheel partial model, made when this class loads:
 * Flywheel takes partials only until its own RegisterAdditional listener has run (before ours). Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TankGunClient {
	public static final ResourceLocation BREECHBLOCK_RL = new ResourceLocation(RadarAddonMod.MOD_ID, "block/tank_gun_breechblock");
	public static final PartialModel BREECHBLOCK = new PartialModel(BREECHBLOCK_RL);

	private TankGunClient() {}

	@SubscribeEvent
	public static void onRegisterModels(ModelEvent.RegisterAdditional event) {
		event.register(BREECHBLOCK_RL);
	}

	@SubscribeEvent
	public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerBlockEntityRenderer(RadarAddonMod.TANK_GUN_BREECH_BE.get(), TankGunBreechRenderer::new);
		event.registerEntityRenderer(RadarAddonMod.TANK_APFSDS_ENTITY.get(), BigCannonProjectileRenderer::new);
	}
}
