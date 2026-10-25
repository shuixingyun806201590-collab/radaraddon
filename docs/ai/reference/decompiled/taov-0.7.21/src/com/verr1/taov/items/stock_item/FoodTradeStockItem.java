package com.verr1.taov.items.stock_item;

import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.items.IslandTradeStockItem;
import com.verr1.taov.util.TaovIslandUtils;
import net.minecraft.world.item.Item.Properties;

public class FoodTradeStockItem extends IslandTradeStockItem {
   public FoodTradeStockItem(Properties props) {
      super(props);
   }

   @Override
   public void applyEffectToIsland(TaovIslandStatsData island, boolean islandSelling, int count, int price) {
      super.applyEffectToIsland(island, islandSelling, count, price);
      double deltaFood = TaovIslandUtils.FOOD_PER_STOCK * (double)count;
      if (islandSelling) {
         deltaFood *= -1.0;
      }

      island.properties.food += deltaFood;
   }
}
