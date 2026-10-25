package com.verr1.taov.items.stock_item;

import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.items.IslandTradeStockItem;
import com.verr1.taov.util.TaovNameUtils;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class DeliveryStockItem extends IslandTradeStockItem {
   public DeliveryStockItem(Properties props) {
      super(props);
   }

   @Override
   public void applyEffectToIsland(TaovIslandStatsData island, boolean islandSelling, int count, int price) {
   }

   @Override
   public void applyEffectToFaction(TaovFactionData faction, boolean islandSelling, int count, int price, String teamKey) {
   }

   @Override
   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      CompoundTag tag = stack.m_41784_();
      if (tag.m_128441_("Destination")) {
         BlockPos dest = BlockPos.m_122022_(tag.m_128454_("Destination"));
         tooltip.add(Component.m_237110_("item.taov_core.stock.tooltip.dest_pos", new Object[]{dest.m_123341_(), dest.m_123343_()}));
      }

      if (tag.m_128441_("name") && tag.m_128441_("second_name")) {
         tooltip.add(
            Component.m_237110_(
               "item.taov_core.stock.tooltip.dest", new Object[]{TaovNameUtils.getDisplayName(tag.m_128461_("name"), tag.m_128461_("second_name"))}
            )
         );
      }
   }
}
