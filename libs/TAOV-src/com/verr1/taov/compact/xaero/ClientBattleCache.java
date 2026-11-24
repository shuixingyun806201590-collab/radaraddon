package com.verr1.taov.compact.xaero;

import com.verr1.taov.network.packets.worldmap.BattleRenderEntry;
import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ClientBattleCache {
   private static final ConcurrentHashMap<Long, BattleRenderEntry> battles = new ConcurrentHashMap<>();

   public static void add(BattleRenderEntry entry) {
      battles.put(entry.key(), entry);
   }

   public static void remove(long key) {
      battles.remove(key);
   }

   public static void clear() {
      battles.clear();
   }

   public static Collection<BattleRenderEntry> getAll() {
      return Collections.unmodifiableCollection(battles.values());
   }
}
