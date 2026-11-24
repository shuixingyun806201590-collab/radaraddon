package com.verr1.taov.experimental_island.runtime;

import com.verr1.taov.TaovMod;
import com.verr1.taov.experimental_island.notifications.IslandNotification;
import com.verr1.taov.experimental_island.notifications.IslandNotificationService;

public final class LoggingIslandNotificationService implements IslandNotificationService {
   @Override
   public void publish(IslandNotification notification) {
      TaovMod.LOGGER.info("[experimental_island] {} {}", notification.title(), notification.message());
   }
}
