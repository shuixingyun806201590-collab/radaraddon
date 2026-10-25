package com.verr1.taov.events;

import com.verr1.taov.entities.npcs.crew.BaseCrewNpcRenderer;
import com.verr1.taov.foundation.client.BallisticInfoDisplay;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions;
import net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber(
   modid = "taov_core",
   value = {Dist.CLIENT},
   bus = Bus.MOD
)
public class TaovDisplayClientEvents {
   @SubscribeEvent
   public static void onRegisterOverlays(RegisterGuiOverlaysEvent e) {
      e.registerAbove(VanillaGuiOverlay.DEBUG_TEXT.id(), "ballistic_overlay", BallisticInfoDisplay.INSTANCE);
   }

   @SubscribeEvent
   public static void onRegisterLayerDefinitions(RegisterLayerDefinitions event) {
      event.registerLayerDefinition(BaseCrewNpcRenderer.LAYER_LOCATION, () -> LayerDefinition.m_171565_(VillagerModel.m_171052_(), 64, 64));
   }

   @SubscribeEvent
   public static void onRegisterRenderers(RegisterRenderers event) {
   }
}
