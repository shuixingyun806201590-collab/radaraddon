package com.verr1.taov.experimental_island.events.listeners;

import com.verr1.taov.experimental_island.events.BuildingUpgradedEvent;
import com.verr1.taov.experimental_island.events.IslandEvent;
import com.verr1.taov.experimental_island.events.IslandEventListener;
import com.verr1.taov.experimental_island.events.IslandStatusChangedEvent;
import com.verr1.taov.experimental_island.events.IslandTierChangedEvent;
import com.verr1.taov.experimental_island.notifications.IslandNotification;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class IslandNotificationListener implements IslandEventListener<IslandEvent> {
   @Override
   public Class<IslandEvent> eventType() {
      return IslandEvent.class;
   }

   @Override
   public void onEvent(IslandEvent event, IslandSimulationFrame frame, IslandSimulationContext context) {
      IslandNotification notification;
      if (event instanceof BuildingUpgradedEvent upgraded) {
         notification = new IslandNotification(
            upgraded.islandId(),
            upgraded.gameTime(),
            "Building Upgraded",
            upgraded.definitionId() + " advanced from level " + upgraded.oldLevel() + " to " + upgraded.newLevel() + "."
         );
      } else if (event instanceof IslandTierChangedEvent tierChanged) {
         notification = new IslandNotification(
            tierChanged.islandId(),
            tierChanged.gameTime(),
            "Island Tier Increased",
            "Island tier advanced from " + tierChanged.oldTier() + " to " + tierChanged.newTier() + "."
         );
      } else {
         if (!(event instanceof IslandStatusChangedEvent statusChanged)) {
            return;
         }

         notification = new IslandNotification(
            statusChanged.islandId(),
            statusChanged.gameTime(),
            "Island Status Changed",
            "Island status changed from " + statusChanged.oldStatus() + " to " + statusChanged.newStatus() + "."
         );
      }

      context.notificationService().publish(notification);
   }
}
