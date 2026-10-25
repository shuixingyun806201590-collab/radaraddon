package com.verr1.taov.compact.xaero;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
   value = {Dist.CLIENT},
   modid = "taov_core"
)
public class ClientWorldMapCacheEvents {
   @SubscribeEvent
   public static void onLoggingOut(LoggingOut event) {
      ClientWorldMapCaches.clearAll();
   }
}
