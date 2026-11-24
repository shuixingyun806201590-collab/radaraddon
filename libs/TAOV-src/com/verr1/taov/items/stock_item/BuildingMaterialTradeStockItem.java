package com.verr1.taov.items.stock_item;

import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.items.IslandTradeStockItem;
import net.minecraft.world.item.Item.Properties;

public class BuildingMaterialTradeStockItem extends IslandTradeStockItem {
   public BuildingMaterialTradeStockItem(Properties props) {
      super(props);
   }

   @Override
   public void applyEffectToIsland(TaovIslandStatsData island, boolean islandSelling, int count, int price) {
      super.applyEffectToIsland(island, islandSelling, count, price);
      double deltaBM = (double)count;
      if (islandSelling) {
         deltaBM *= -1.0;
      }

      island.cargo.buildingMaterial += deltaBM;
   }
}
