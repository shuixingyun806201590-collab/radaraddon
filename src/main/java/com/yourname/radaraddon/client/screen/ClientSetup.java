package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleEngine;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.client.particle.IlluminationFlareParticle;
import com.yourname.radaraddon.client.particle.MissileTrailParticle;
import com.yourname.radaraddon.client.particle.ShellTrailParticle;
import com.yourname.radaraddon.client.particle.ClusterBurstParticle;
import com.yourname.radaraddon.client.particle.EmpBlastParticle;
import com.yourname.radaraddon.client.particle.ExplosionLargeParticle;
import com.yourname.radaraddon.client.particle.ExplosionSmallParticle;
import com.yourname.radaraddon.client.screen.AIArtilleryScreen;
import com.yourname.radaraddon.client.screen.AirborneRadarScreen;
import com.yourname.radaraddon.client.screen.AIESMScreen;
import com.yourname.radaraddon.client.screen.AIMissileScreen;
import com.yourname.radaraddon.client.screen.CoordinateDesignatorScreen;
import com.yourname.radaraddon.client.screen.ESMScreen;
import com.yourname.radaraddon.client.screen.MissileWarningScreen;
import com.yourname.radaraddon.client.screen.SearchRadarScreen;
import com.yourname.radaraddon.client.screen.TrackingRadarScreen;
import com.yourname.radaraddon.client.screen.AirStrikeControllerScreen;
import com.yourname.radaraddon.client.screen.HangarScreen;
import com.yourname.radaraddon.client.screen.CarrierScreen;
import com.yourname.radaraddon.client.screen.AircraftBayScreen;
import com.yourname.radaraddon.client.screen.MagazineScreen;
import com.yourname.radaraddon.client.screen.SubmersibleControllerScreen; // ??????import
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import com.yourname.radaraddon.client.bb.BBModelLoader;
import com.yourname.radaraddon.compat.ia.BundledBbBridge;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.resources.ResourceLocation;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientSetup {

    static {
        RadarPartialModels.ensure();
        NavalCannonCtModels.ensure();
    }

    @SubscribeEvent
    public static void onRegisterModels(ModelEvent.RegisterAdditional event) {
        event.register(new ResourceLocation(RadarAddonMod.MOD_ID, "block/laser_pod_base"));
        event.register(new ResourceLocation(RadarAddonMod.MOD_ID, "block/laser_pod_gimbal"));
        event.register(new ResourceLocation(RadarAddonMod.MOD_ID, "block/electroopticalpod_2"));
        event.register(new ResourceLocation(RadarAddonMod.MOD_ID, "block/ew_pod"));
        event.register(new ResourceLocation(RadarAddonMod.MOD_ID, "block/ground_ew"));
        event.register(new ResourceLocation(RadarAddonMod.MOD_ID, "block/cannon_scope"));
        event.register(new ResourceLocation(RadarAddonMod.MOD_ID, "block/cannon_scope_left"));
        RadarPartialModels.ensure();
        NavalCannonCtModels.ensure();
        event.register(RadarPartialModels.RADAR_TOP_RL);
        event.register(RadarPartialModels.NAVAL_SCREW_LOCK_RL);
        event.register(RadarPartialModels.EMALS_SHUTTLE_RL);
        event.register(RadarPartialModels.TAILHOOK_ROOT_RL);
        event.register(RadarPartialModels.TAILHOOK_ARM_RL);
        event.register(RadarPartialModels.TAILHOOK_HEAD_RL);
    }

    @SubscribeEvent
    public static void onModifyBaking(ModelEvent.ModifyBakingResult event) {
        var map = event.getModels();
        var keys = new java.util.ArrayList<>(map.keySet());
        for (var loc : keys) {
            String p = loc.getPath();
            if (RadarAddonMod.MOD_ID.equals(loc.getNamespace())) {
                if ("sensor_display".equals(p) || "hud_display".equals(p)) {
                    var inner = map.get(loc);
                    if (inner == null || inner instanceof com.yourname.radaraddon.client.display.SensorDisplayInsetModel) {
                        continue;
                    }
                    map.put(loc, new com.yourname.radaraddon.client.display.SensorDisplayInsetModel(inner));
                    continue;
                }
                if ("ordinance_ballistic_pylon".equals(p) || "ordinance_ballistic_pylon_tail".equals(p)) {
                    var inner = map.get(loc);
                    if (inner == null || inner instanceof com.yourname.radaraddon.client.OrdinancePylonRollModel) {
                        continue;
                    }
                    map.put(loc, new com.yourname.radaraddon.client.OrdinancePylonRollModel(inner));
                    continue;
                }
            }
            wrapNavalCannon(map, loc);
            wrapRackShift(map, loc);
        }
    }

    private static void wrapNavalCannon(java.util.Map<net.minecraft.resources.ResourceLocation,
            net.minecraft.client.resources.model.BakedModel> map, net.minecraft.resources.ResourceLocation loc) {
        if (!RadarAddonMod.MOD_ID.equals(loc.getNamespace())) {
            return;
        }
        if (loc instanceof net.minecraft.client.resources.model.ModelResourceLocation mrl
                && "inventory".equals(mrl.getVariant())) {
            return;
        }
        String path = loc.getPath();
        if (path.startsWith("block/") || path.startsWith("item/")) {
            return;
        }
        int hash = path.indexOf('#');
        if (hash >= 0) {
            path = path.substring(0, hash);
        }
        net.minecraft.world.level.block.Block block = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(
                new ResourceLocation(RadarAddonMod.MOD_ID, path));
        if (!(block instanceof com.yourname.radaraddon.cannon.naval.NavalCannonTubeBlock)) {
            return;
        }
        var inner = map.get(loc);
        if (inner == null || inner instanceof com.simibubi.create.foundation.block.connected.CTModel) {
            return;
        }
        map.put(loc, NavalCannonCtModels.wrap(block, inner));
    }

    private static void wrapRackShift(java.util.Map<net.minecraft.resources.ResourceLocation,
            net.minecraft.client.resources.model.BakedModel> map, net.minecraft.resources.ResourceLocation loc) {
        String ns = loc.getNamespace();
        if (!RadarAddonMod.MOD_ID.equals(ns) && !"mianbaos_modernwarfare".equals(ns) && !"ewextra".equals(ns)) {
            return;
        }
        var inner = map.get(loc);
        if (inner == null || inner instanceof com.yourname.radaraddon.client.RackVisualShiftModel) {
            return;
        }
        String path = loc.getPath();
        if (path.startsWith("block/")) {
            path = path.substring(6);
        } else if (path.startsWith("item/")) {
            path = path.substring(5);
        }
        int hash = path.indexOf('#');
        if (hash >= 0) {
            path = path.substring(0, hash);
        }
        net.minecraft.world.level.block.Block block = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(
                new ResourceLocation(ns, path));
        if (block == null || block.defaultBlockState().isAir()) {
            return;
        }
        var mount = com.yourname.radaraddon.aam.RackVisualShift.mount(block.defaultBlockState());
        if (mount == null ? !com.yourname.radaraddon.aam.RackVisualShift.isTunable(block.defaultBlockState()) : mount.syncMuzzle()) {
            return;
        }
        map.put(loc, new com.yourname.radaraddon.client.RackVisualShiftModel(inner, mount != null));
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(RadarAddonMod.PERISCOPE_CAMERA.get(), NoopRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.WARIUM_FRAG_ENTITY.get(),
                ctx -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(ctx, 1.35F, false));
        event.registerEntityRenderer(RadarAddonMod.ORDINANCE_MISSILE.get(),
                com.yourname.radaraddon.client.OrdinanceMissileRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.LOYAL_WINGMAN.get(),
                com.yourname.radaraddon.client.LoyalWingmanRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.CRANE_PART.get(),
                com.yourname.radaraddon.client.CranePartRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.RAIL_CARRIAGE.get(),
                com.yourname.radaraddon.client.RailCarriageRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.PERISCOPE_ENTITY.get(),
                com.yourname.radaraddon.client.PeriscopeBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.LASER_TARGETING_POD_ENTITY.get(),
                com.yourname.radaraddon.client.LaserTargetingPodBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.SENSOR_DISPLAY_ENTITY.get(),
                com.yourname.radaraddon.client.display.SensorDisplayRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.HELI_ROTOR_ENTITY.get(),
                com.yourname.radaraddon.client.HeliRotorGeoRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.ENGINE_TELEGRAPH_ENTITY.get(),
                com.yourname.radaraddon.client.EngineTelegraphGeoRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.LANDING_GEAR_BE.get(),
                com.yourname.radaraddon.client.LandingGearRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.CAR_TIRE_BE.get(),
                com.yourname.radaraddon.client.CarTireRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.TRACK_BE.get(),
                com.yourname.radaraddon.client.TrackRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.TRACK_BIG_END_BE.get(),
                com.yourname.radaraddon.client.TrackBigEndRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.TRACK_GIANT_SPROCKET_BE.get(),
                com.yourname.radaraddon.client.GiantTrackRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.TRACK_GIANT_ROAD_BE.get(),
                com.yourname.radaraddon.client.GiantTrackRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.TRACK_GIANT_PART_BE.get(),
                com.yourname.radaraddon.client.GiantTrackRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.THROWN_TRACK.get(),
                com.yourname.radaraddon.client.ThrownTrackRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.THROWN_WHEEL.get(),
                com.yourname.radaraddon.client.ThrownWheelRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.GIANT_THROWN_TRACK.get(),
                com.yourname.radaraddon.client.GiantThrownTrackRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.EMALS_TRACK_BE.get(),
                com.yourname.radaraddon.client.EmalsTrackRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.ARREST_SHEAVE_BE.get(),
                com.yourname.radaraddon.client.ArrestSheaveRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.TAILHOOK_BE.get(),
                com.yourname.radaraddon.client.TailhookRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.LANDING_LENS_BE.get(),
                com.yourname.radaraddon.client.LandingLensRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.AESA_ARRAY_ENTITY.get(),
                com.yourname.radaraddon.client.AesaArrayGeoRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.STEERING_GEAR_ENTITY.get(),
                com.yourname.radaraddon.client.SteeringGearGeoRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.RADAR_ANTENNA_ENTITY.get(),
                com.yourname.radaraddon.client.RadarAntennaRenderer::new);
        // PL-011: a loose telescopic boom section shows its share of the inner section
        event.registerBlockEntityRenderer(RadarAddonMod.TELESCOPIC_BOOM_BE.get(),
                com.yourname.radaraddon.client.TelescopicBoomBlockRenderer::new);
        // PL-011: a loose luff hinge shows its boom foot (same renderer)
        event.registerBlockEntityRenderer(RadarAddonMod.BOOM_LUFF_HINGE_BE.get(),
                com.yourname.radaraddon.client.TelescopicBoomBlockRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.ORDINANCE_TEL_BE.get(),
                com.yourname.radaraddon.client.OrdinanceTelRenderer::new);
        // KD-1: the drive block's shaft turns (Create's renderer; Flywheel instance below)
        event.registerBlockEntityRenderer(RadarAddonMod.CRANE_DRIVE_BE.get(),
                com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer::new);
        // RIG-6: the crane base's four turning half shafts (own renderer, drawn with and without Flywheel; no instance)
        event.registerBlockEntityRenderer(RadarAddonMod.CRANE_BASE_BE.get(),
                com.yourname.radaraddon.client.CraneBaseRenderer::new);
        // GAN-2: the gantry base, same block entity class - its back / left / right half shafts
        event.registerBlockEntityRenderer(RadarAddonMod.CRANE_GANTRY_BASE_BE.get(),
                com.yourname.radaraddon.client.CraneBaseRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.AIRBORNE_RADAR_ENTITY.get(),
                com.yourname.radaraddon.client.AirborneRadarBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.CIWS_ENTITY.get(),
                com.yourname.radaraddon.client.CiwsBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.AI_CIWS_ENTITY.get(),
                com.yourname.radaraddon.client.AiCiwsBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.CAMPAIGN_VEHICLE_BE.get(),
                com.yourname.radaraddon.campaign.client.CampaignVehicleRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.DUAL_TURRET_BE.get(),
                com.yourname.radaraddon.client.DualTurretRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.QUAD_TURRET_BE.get(),
                com.yourname.radaraddon.client.QuadTurretRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.RCWS_BE.get(),
                com.yourname.radaraddon.client.RcwsStationRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.CANNON_TURRET_BE.get(),
                com.yourname.radaraddon.client.RcwsStationRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.NAVAL_SCREW_BREECH_BE.get(),
                com.yourname.radaraddon.client.NavalScrewBreechRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.NAVAL_FUZED_SHELL_BE.get(),
                rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.NAVAL_LANDING_POD_BE.get(),
                com.yourname.radaraddon.client.NavalLandingPodBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.DS_FIGURINE_BE.get(),
                com.yourname.radaraddon.client.DsFigurineRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(
                com.yourname.radaraddon.client.model.CiwsTurretModel.LAYER_LOCATION,
                com.yourname.radaraddon.client.model.CiwsTurretModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new BBModelLoader());
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                resources -> com.yourname.radaraddon.client.MapLabel.clear());
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                resources -> com.yourname.radaraddon.client.TrackEffects.clear());
        BundledBbBridge.markLoaderRegistered();
    }

    @SubscribeEvent
    public static void onRegisterParticles(RegisterParticleProvidersEvent event) {
        // Must use this event so sprite sheets exist; FMLClientSetup is too late / unreliable.
        event.registerSpriteSet(ModParticles.CLUSTER_BURST.get(), ClusterBurstParticle.Provider::new);
        event.registerSpriteSet(ModParticles.ROTOR_DUST.get(),
                com.yourname.radaraddon.client.particle.RotorDustParticle.Provider::new);
        event.registerSpriteSet(ModParticles.ROTOR_SAND.get(),
                com.yourname.radaraddon.client.particle.RotorDustParticle.Provider::new);
        event.registerSpriteSet(ModParticles.WARIUM_SHOCK_RING.get(),
                com.yourname.radaraddon.client.particle.WariumShockRingParticle.Provider::new);
        event.registerSpriteSet(ModParticles.WARIUM_FRAG.get(),
                com.yourname.radaraddon.client.particle.WariumFragParticle.Provider::new);
        event.registerSpriteSet(ModParticles.WARIUM_SMOKE_SHRAPNEL.get(),
                com.yourname.radaraddon.client.particle.WariumSmokeShrapnelParticle.Provider::new);
        event.registerSpriteSet(ModParticles.WARIUM_FIRE_EXPLOSION.get(),
                sprites -> new com.yourname.radaraddon.client.particle.WariumFireExplosionParticle.Provider(sprites, 20f, 88));
        event.registerSpriteSet(ModParticles.WARIUM_FIRE_EXPLOSION_2.get(),
                sprites -> new com.yourname.radaraddon.client.particle.WariumFireExplosionParticle.Provider(sprites, 60f, 388));
        event.registerSpriteSet(ModParticles.WARIUM_FIRE_EXPLOSION_3.get(),
                sprites -> new com.yourname.radaraddon.client.particle.WariumFireExplosionParticle.Provider(sprites, 80f, 588));
        event.registerSpriteSet(ModParticles.WARIUM_LARGE_SMOKE.get(),
                sprites -> new com.yourname.radaraddon.client.particle.WariumLargeSmokeParticle.Provider(sprites, 20f, 200));
        event.registerSpriteSet(ModParticles.WARIUM_LARGE_SMOKE_2.get(),
                sprites -> new com.yourname.radaraddon.client.particle.WariumLargeSmokeParticle.Provider(sprites, 60f, 350));
        event.registerSpriteSet(ModParticles.WARIUM_LARGE_SMOKE_3.get(),
                sprites -> new com.yourname.radaraddon.client.particle.WariumLargeSmokeParticle.Provider(sprites, 100f, 720));
        event.registerSpriteSet(ModParticles.SONIC_BOOM_VAPOR.get(),
                com.yourname.radaraddon.client.particle.SonicBoomVaporParticle.Provider::new);
        event.registerSpriteSet(ModParticles.BACKFACE_CHIP.get(),
                com.yourname.radaraddon.client.particle.BackfaceChipParticle.Provider::new);
        event.registerSpriteSet(ModParticles.HIT_SPARK.get(),
                com.yourname.radaraddon.client.particle.HitSparkParticleProvider::new);   // VFX-HIT-1
        event.registerSpriteSet(ModParticles.HIT_GLOW.get(),
                com.yourname.radaraddon.client.particle.HitGlowParticleProvider::new);
        event.registerSpriteSet(ModParticles.HIT_DECAL.get(),
                com.yourname.radaraddon.client.particle.HitDecalParticleProvider::new);   // VFX-HIT-2
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(
                    RadarAddonMod.NAVAL_CANNON_BARREL_BLOCK.get(), net.minecraft.client.renderer.RenderType.cutout());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(
                    RadarAddonMod.NAVAL_BUILT_UP_BARREL_BLOCK.get(), net.minecraft.client.renderer.RenderType.cutout());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(
                    RadarAddonMod.NAVAL_BUILT_UP_CHAMBER_BLOCK.get(), net.minecraft.client.renderer.RenderType.cutout());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(
                    RadarAddonMod.NAVAL_SCREW_BREECH_BLOCK.get(), net.minecraft.client.renderer.RenderType.cutout());
            net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(
                    RadarAddonMod.TORPEDO_NET_BLOCK.get(), net.minecraft.client.renderer.RenderType.cutout());
            com.yourname.radaraddon.bread.deco.BreadDecoClient.layers();
            MenuScreens.register(RadarAddonMod.AIRBORNE_RADAR_MENU.get(), AirborneRadarScreen::new);
            MenuScreens.register(RadarAddonMod.AIRBORNE_FCR_MENU.get(), com.yourname.radaraddon.client.screen.AirborneFcrScreen::new);
            MenuScreens.register(RadarAddonMod.SEARCH_RADAR_MENU.get(), SearchRadarScreen::new);
            MenuScreens.register(RadarAddonMod.SONAR_MENU.get(), com.yourname.radaraddon.client.screen.SonarScreen::new);
            MenuScreens.register(RadarAddonMod.TRACKING_RADAR_MENU.get(), TrackingRadarScreen::new);
            MenuScreens.register(RadarAddonMod.NAVAL_FIRE_COMPUTER_MENU.get(),
                    com.yourname.radaraddon.client.screen.NavalFireComputerScreen::new);
            com.yourname.radaraddon.navalfc.NavalFcPlanClick.warm();
            com.yourname.radaraddon.client.screen.NavalFcCicPlot.class.getName();
            MenuScreens.register(RadarAddonMod.COUNTER_BATTERY_RADAR_MENU.get(),
                    com.yourname.radaraddon.client.screen.CounterBatteryRadarScreen::new);
            MenuScreens.register(RadarAddonMod.COORDINATE_DESIGNATOR_MENU.get(), CoordinateDesignatorScreen::new);
            MenuScreens.register(RadarAddonMod.ESM_MENU.get(), ESMScreen::new);
            MenuScreens.register(RadarAddonMod.MISSILE_WARNING_MENU.get(), MissileWarningScreen::new);
            MenuScreens.register(RadarAddonMod.AI_ESM_MENU.get(), AIESMScreen::new);
            MenuScreens.register(RadarAddonMod.AI_MISSILE_MENU.get(), AIMissileScreen::new);
            MenuScreens.register(RadarAddonMod.AI_ARTILLERY_MENU.get(), AIArtilleryScreen::new);
            MenuScreens.register(RadarAddonMod.AI_DENY_ZONE_MENU.get(), com.yourname.radaraddon.client.screen.AiDenyZoneScreen::new);
            // === ?? Provider ?? ===
            ParticleEngine engine = Minecraft.getInstance().particleEngine;
            engine.register(ModParticles.MISSILE_TRAIL.get(), MissileTrailParticle.Provider::new);
            engine.register(ModParticles.SHELL_TRAIL.get(), ShellTrailParticle.Provider::new);
            engine.register(ModParticles.EMP_BLAST.get(), EmpBlastParticle.Provider::new);
            engine.register(ModParticles.EXPLOSION_LARGE.get(), ExplosionLargeParticle.Provider::new);
            engine.register(ModParticles.EXPLOSION_SMALL.get(), ExplosionSmallParticle.Provider::new);
            engine.register(ModParticles.ILLUMINATION_FLARE.get(), IlluminationFlareParticle.Provider::new);
            engine.register(ModParticles.FIRE_SMOKE.get(), net.minecraft.client.particle.SmokeParticle.Provider::new);
            engine.register(ModParticles.FIRE_SPARK.get(), net.minecraft.client.particle.FlameParticle.Provider::new);
            MenuScreens.register(RadarAddonMod.HANGAR_MENU.get(), HangarScreen::new);
            MenuScreens.register(RadarAddonMod.CARRIER_MENU.get(), CarrierScreen::new);
            MenuScreens.register(RadarAddonMod.AIRCRAFT_BAY_MENU.get(), AircraftBayScreen::new);
            MenuScreens.register(RadarAddonMod.DRONE_STATION_MENU.get(),
                    com.yourname.radaraddon.client.screen.DroneStationScreen::new);
            MenuScreens.register(RadarAddonMod.AMMO_MAGAZINE_MENU.get(), MagazineScreen::new);
            MenuScreens.register(RadarAddonMod.CIWS_MENU.get(), com.yourname.radaraddon.client.screen.CiwsScreen::new);
            MenuScreens.register(RadarAddonMod.MISSILE_FUELER_MENU.get(),
                    com.yourname.radaraddon.client.screen.MissileFuelerScreen::new);
            MenuScreens.register(RadarAddonMod.RCWS_MENU.get(),
                    com.yourname.radaraddon.client.screen.RcwsStationScreen::new);
            MenuScreens.register(RadarAddonMod.ORDINANCE_ENGINE_MENU.get(),
                    com.yourname.radaraddon.client.screen.OrdinanceEngineScreen::new);
            MenuScreens.register(RadarAddonMod.ORDINANCE_TANK_MENU.get(),
                    com.yourname.radaraddon.client.screen.OrdinanceTankScreen::new);
            MenuScreens.register(RadarAddonMod.ORDINANCE_TEL_MENU.get(),
                    com.yourname.radaraddon.client.screen.OrdinanceTelScreen::new);
            MenuScreens.register(RadarAddonMod.SHIP_AI_CORE_MENU.get(),
                    com.yourname.radaraddon.client.screen.ShipCoreScreen::new);
            // === ?????Screen?? ===
            MenuScreens.register(RadarAddonMod.SUBMERSIBLE_CONTROLLER_MENU.get(), SubmersibleControllerScreen::new);
            MenuScreens.register(RadarAddonMod.HELI_ROTOR_MENU.get(),
                    com.yourname.radaraddon.client.screen.HeliRotorScreen::new);
            MenuScreens.register(RadarAddonMod.AIRSHIP_HELM_MENU.get(),
                    com.yourname.radaraddon.client.screen.AirshipHelmScreen::new);
            com.jozufozu.flywheel.backend.instancing.InstancedRenderRegistry
                    .configure(RadarAddonMod.NAVAL_SCREW_BREECH_BE.get())
                    .factory(com.yourname.radaraddon.client.NavalScrewBreechInstance::new)
                    .apply();
            // KD-1 drive block: a Create shaft through it (without this the shaft is invisible under Flywheel)
            com.jozufozu.flywheel.backend.instancing.InstancedRenderRegistry
                    .configure(RadarAddonMod.CRANE_DRIVE_BE.get())
                    .factory(com.simibubi.create.content.kinetics.base.ShaftInstance::new)
                    .apply();
        });

        // === Create ???? Create 5 ponder API ??????Create 6 ??????===
        event.enqueueWork(() -> {
            try {
                Class.forName("com.simibubi.create.foundation.ponder.PonderRegistrationHelper");
                Class.forName("com.yourname.radaraddon.client.ponder.RadarAddonPonderIndex")
                        .getMethod("register")
                        .invoke(null);
            } catch (Throwable t) {
                // Create 6 / ??ponder?????? SIDED_SETUP DeferredWork ????
            }
        });

        // === RTS????????????===
        RtsCameraController.registerClientEvents(event);
        // === ?????RTS????????===
        DesignatorRtsController.registerClientEvents(event);
        // === ?????? ===
        com.yourname.radaraddon.client.MissileChaseCamController.registerClientEvents(event);
        // === ?????? ===
        com.yourname.radaraddon.client.CarrierTacticalController.registerClientEvents();
        // === ?????????? ===
        PeriscopeClientController.registerClientEvents(event);
        CannonScopeClientController.registerClientEvents(event);
        BatteryTelescopeClientController.registerClientEvents(event);
        LaserPodClientController.registerClientEvents(event);
    }
}
