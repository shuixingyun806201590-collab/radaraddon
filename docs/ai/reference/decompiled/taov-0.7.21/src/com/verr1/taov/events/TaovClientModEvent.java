package com.verr1.taov.events;

import com.verr1.taov.foundation.client.TaovClientOverlay;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber(
   value = {Dist.CLIENT},
   modid = "taov_core",
   bus = Bus.MOD
)
public class TaovClientModEvent {
   @SubscribeEvent
   public static void registerGuiOverlays(RegisterGuiOverlaysEvent event) {
      event.registerBelow(VanillaGuiOverlay.CROSSHAIR.id(), "projectile_tracker", new TaovClientOverlay());
   }
}
