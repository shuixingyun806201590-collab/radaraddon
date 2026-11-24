package com.verr1.taov.items;

import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class IslandTradeStockItem extends TradeStockItem {
   public IslandTradeStockItem(Properties props) {
      super(props);
   }

   @Override
   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public void applyEffectToIsland(TaovIslandStatsData island, boolean islandSelling, int count, int price) {
      if (!islandSelling) {
         price *= -1;
      }
   }

   public void applyEffectToFaction(TaovFactionData faction, boolean islandSelling, int count, int price, String teamKey) {
      if (!islandSelling) {
         price *= -1;
      }

      faction.factionProperties.vault += price;
      IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, teamKey);
      relation.friendliness += 0.004;
   }

   public void applyEffectToIsland(TaovIslandStatsData island, boolean islandSelling, int price) {
      this.applyEffectToIsland(island, islandSelling, 1, price);
   }
}
