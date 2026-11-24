package com.yourname.radaraddon.tankgun;

import com.jozufozu.flywheel.backend.instancing.InstancedRenderRegistry;
import com.jozufozu.flywheel.core.PartialModel;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.resources.ResourceLocation;
import rbasamoyai.createbigcannons.cannons.big_cannons.material.BigCannonMaterial;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntityRenderer;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechInstance;
import rbasamoyai.createbigcannons.index.CBCBlockPartials;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer;

/**
 * TKG-1 client wiring, all in one place so no shared client file changes: CBC draws the tank breech's sliding wedge with
 * its own quick-firing renderer / Flywheel instance, which look the wedge model up by material
 * ({@code CBCBlockPartials.breechblockFor}); we add ours for {@link TankGunMaterial} before models are registered. The
 * flying round is drawn by CBC's big-cannon projectile renderer from its block model.
 * <p>Timing: Flywheel takes partial models only until its own {@code RegisterAdditional} listener has run (it runs before
 * ours: Create/Flywheel load first), so the wedge model is made when this class loads (mod construction; it only names a
 * model). The material must not be touched then (GRP-1 review r1 item 21), so it is filed in CBC's material-to-wedge
 * table at client setup. That table is private and CBC's only public way in makes a new partial model, too late by then:
 * reflection, with a logged fallback (CBC draws its cast-iron wedge). Top-level class.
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

	@SuppressWarnings("unchecked")
	private static void fileBreechblock() {
		try {
			java.lang.reflect.Field f = CBCBlockPartials.class.getDeclaredField("BREECHBLOCK_BY_MATERIAL");
			f.setAccessible(true);
			((java.util.Map<BigCannonMaterial, PartialModel>) f.get(null)).put(TankGunMaterial.get(), BREECHBLOCK);
		} catch (ReflectiveOperationException | RuntimeException e) {
			RadarAddonMod.LOGGER.warn("[TKG1] tank gun wedge model not filed with CBC, its cast-iron wedge is drawn instead: {}", e.toString());
		}
	}

	@SubscribeEvent
	public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerBlockEntityRenderer(RadarAddonMod.TANK_GUN_BREECH_BE.get(), QuickfiringBreechBlockEntityRenderer::new);
		event.registerEntityRenderer(RadarAddonMod.TANK_APFSDS_ENTITY.get(), BigCannonProjectileRenderer::new);
	}

	@SubscribeEvent
	public static void onClientSetup(FMLClientSetupEvent event) {
		event.enqueueWork(() -> {
			fileBreechblock();
			InstancedRenderRegistry.configure(RadarAddonMod.TANK_GUN_BREECH_BE.get())
					.factory(QuickfiringBreechInstance::new)
					.apply();
		});
	}
}
