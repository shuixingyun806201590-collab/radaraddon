package com.verr1.taov.items.stock_item;

import com.verr1.taov.items.TradeStockItem;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class EffectiveTradeStockItem extends TradeStockItem {
   public EffectiveTradeStockItem(Properties props) {
      super(props);
   }

   @Override
   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public void onRefresh(ServerLevel level) {
   }

   public int getRefreshPeriod() {
      return 200;
   }
}
