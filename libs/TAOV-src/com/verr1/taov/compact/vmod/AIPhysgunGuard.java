package com.verr1.taov.compact.vmod;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerPlayer;
import org.valkyrienskies.core.api.ships.Ship;

public final class AIPhysgunGuard {
   private static final AtomicReference<Set<Long>> AI_SHIP_IDS = new AtomicReference<>(Set.of());

   private AIPhysgunGuard() {
   }

   public static void clear() {
      AI_SHIP_IDS.set(Set.of());
   }

   public static void refresh() {
      if (AIServer.MANAGER == null) {
         clear();
      } else {
         Set<Long> aiShipIds = AIServer.MANAGER
            .getAllShips()
            .stream()
            .filter(ship -> ship.getAttachment(AIBlockNetwork.class) != null)
            .<Long>map(Ship::getId)
            .collect(Collectors.toUnmodifiableSet());
         AI_SHIP_IDS.set(aiShipIds);
      }
   }

   public static boolean shouldBlock(long shipId, ServerPlayer player) {
      return player != null && !player.m_7500_() && AI_SHIP_IDS.get().contains(shipId);
   }
}
