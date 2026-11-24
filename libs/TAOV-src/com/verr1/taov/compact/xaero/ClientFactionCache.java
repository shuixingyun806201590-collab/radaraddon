package com.verr1.taov.compact.xaero;

import com.verr1.taov.network.packets.worldmap.FactionRenderEntry;
import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ClientFactionCache {
   private static final ConcurrentHashMap<Long, FactionRenderEntry> factions = new ConcurrentHashMap<>();

   public static void add(FactionRenderEntry entry) {
      factions.put(entry.factionId(), entry);
   }

   public static void remove(long factionId) {
      factions.remove(factionId);
   }

   public static void clear() {
      factions.clear();
   }

   public static Collection<FactionRenderEntry> getAll() {
      return Collections.unmodifiableCollection(factions.values());
   }
}
