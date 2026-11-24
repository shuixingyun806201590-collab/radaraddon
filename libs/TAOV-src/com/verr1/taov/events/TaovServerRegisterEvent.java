package com.verr1.taov.events;

import com.verr1.taov.TaovMod;
import com.verr1.taov.index.TaovEntities;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber(
   modid = "taov_core",
   bus = Bus.MOD
)
public class TaovServerRegisterEvent {
   @SubscribeEvent
   public static void onEntityAttributeCreation(EntityAttributeCreationEvent event) {
      TaovMod.LOGGER.info("registered attributes");
      TaovEntities.registerAttributes(event);
   }
}
