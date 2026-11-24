package com.verr1.taov.compact.xaero;

import com.verr1.taov.network.packets.worldmap.FleetRenderEntry;
import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ClientFleetCache {
   private static final ConcurrentHashMap<Long, FleetRenderEntry> fleets = new ConcurrentHashMap<>();

   public static void add(FleetRenderEntry entry) {
      fleets.put(entry.key(), entry);
   }

   public static void remove(long key) {
      fleets.remove(key);
   }

   public static void clear() {
      fleets.clear();
   }

   public static Collection<FleetRenderEntry> getAll() {
      return Collections.unmodifiableCollection(fleets.values());
   }
}
