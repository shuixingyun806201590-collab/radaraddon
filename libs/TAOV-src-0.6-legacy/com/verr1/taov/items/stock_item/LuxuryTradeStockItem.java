package com.verr1.taov.items.stock_item;

import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.items.IslandTradeStockItem;
import net.minecraft.world.item.Item.Properties;

public class LuxuryTradeStockItem extends IslandTradeStockItem {
   public LuxuryTradeStockItem(Properties props) {
      super(props);
   }

   @Override
   public void applyEffectToIsland(TaovIslandStatsData island, boolean islandSelling, int count, int price) {
      super.applyEffectToIsland(island, islandSelling, count, price);
      double deltaLuxury = (double)count;
      if (islandSelling) {
         deltaLuxury *= -1.0;
      }

      island.cargo.luxury += deltaLuxury;
   }
}
