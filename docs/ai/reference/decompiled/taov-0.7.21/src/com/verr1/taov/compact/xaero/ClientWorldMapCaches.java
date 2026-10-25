package com.verr1.taov.compact.xaero;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ClientWorldMapCaches {
   public static void clearAll() {
      ClientFactionCache.clear();
      ClientBattleCache.clear();
      ClientFleetCache.clear();
   }
}
