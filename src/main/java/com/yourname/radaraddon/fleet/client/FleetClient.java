package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class FleetClient {
 @SubscribeEvent public static void particles(net.minecraftforge.client.event.RegisterParticleProvidersEvent e){
  e.registerSpriteSet(FleetRegistry.JET_SMOKE.get(),sprites->(type,level,x,y,z,vx,vy,vz)->new FleetJetParticle(level,x,y,z,vx,vy,vz,sprites,false));
  e.registerSpriteSet(FleetRegistry.JET_FLAME.get(),sprites->(type,level,x,y,z,vx,vy,vz)->new FleetJetParticle(level,x,y,z,vx,vy,vz,sprites,true));
 }
 @SubscribeEvent public static void layers(EntityRenderersEvent.RegisterLayerDefinitions e){for(var v:FleetVisual.values())e.registerLayerDefinition(v.layer,v.definition);}
 @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e){
  e.registerEntityRenderer(FleetRegistry.HARPOON.get(),FleetMissileRenderer::new);e.registerEntityRenderer(FleetRegistry.ONIKS.get(),FleetMissileRenderer::new);e.registerEntityRenderer(FleetRegistry.TERMIT.get(),FleetMissileRenderer::new);e.registerEntityRenderer(FleetRegistry.SPIKE.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.CAP.get(),FleetCapRenderer::new);
  e.registerEntityRenderer(FleetRegistry.S400_40N6.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.S400_48N6.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.S400_9M96E2.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.PAC2.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.PAC3_MSE.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.KH35U.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.AIR_MEDIUM_ANTISHIP.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.KH32.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.VIKHR.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.S25O.get(),FleetMissileRenderer::new);

  e.registerEntityRenderer(FleetRegistry.LD10.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.KH58.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.KH31P.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.AIM54.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.AIM260.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.R37M.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.KH38MT.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.ESSM.get(),FleetMissileRenderer::new);e.registerEntityRenderer(FleetRegistry.SM6.get(),FleetMissileRenderer::new);
  e.registerEntityRenderer(FleetRegistry.CONTACT_MINE.get(),NavalMineRenderer::new);e.registerEntityRenderer(FleetRegistry.MK62.get(),NavalMineRenderer::new);
  e.registerBlockEntityRenderer(FleetRegistry.MINE_RAIL_BE.get(),MineRailRenderer::new);
  e.registerBlockEntityRenderer(com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities.COMBINED_RACK.get(), CombinedRackRenderer::new);
  e.registerBlockEntityRenderer(FleetRegistry.LAUNCHER_BE.get(),FleetLauncherRenderer::new);
 }
 @SubscribeEvent public static void reload(EntityRenderersEvent.AddLayers e){FleetModels.reset();com.yourname.radaraddon.campaign.client.VehicleModels.reset();}
}
