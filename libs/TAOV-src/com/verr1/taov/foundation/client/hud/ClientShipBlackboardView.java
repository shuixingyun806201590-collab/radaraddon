package com.verr1.taov.foundation.client.hud;

import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.hud.objects.ShipBlackboardGuiObject;
import java.util.HashMap;
import java.util.Map;

public class ClientShipBlackboardView {
   private static final int TTL_TICKS = 200;
   private final Map<Long, ShipBlackboardGuiObject> objects = new HashMap<>();

   private ShipBlackboardGuiObject getOrCreate(long id) {
      return this.objects.computeIfAbsent(id, ShipBlackboardGuiObject::new);
   }

   public void activate(long id) {
      TaovClient.WORLD_OBJECT_HUD.activateObject("ship_bb_" + id, this.getOrCreate(id), 200);
   }

   public void tick() {
      this.objects.entrySet().removeIf(e -> ClientShipTracker.computeIfAbsent(e.getKey()).removed());
   }
}
