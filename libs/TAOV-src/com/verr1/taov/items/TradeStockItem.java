package com.verr1.taov.items;

import com.verr1.taov.Config;
import com.verr1.taov.foundation.tooltip.TaovTooltip;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class TradeStockItem extends Item {
   public TradeStockItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      TaovTooltip.appendStockInfo(stack, level, tooltip, flag);
   }

   public int getMaxTime() {
      return (Integer)Config.TRADE_REFRESH_PERIOD.get() * 24000;
   }
}
