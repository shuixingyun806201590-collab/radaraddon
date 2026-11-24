package com.verr1.taov.items.stock_item;

import com.verr1.taov.items.TradeStockItem;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class TimedTradeStockItem extends TradeStockItem {
   public static final String K_TIME = "TradeTime";
   private final int maxTime;

   public TimedTradeStockItem(Properties props, int maxTime) {
      super(props);
      this.maxTime = maxTime;
   }

   @Override
   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public void onInventoryTick(ItemStack stack, Level level, @Nullable Player player, int slotIndex, int selectedIndex) {
      super.onInventoryTick(stack, level, player, slotIndex, selectedIndex);
   }

   public long getCurrentTime(ItemStack stack) {
      if (stack.m_41782_()) {
         CompoundTag tag = stack.m_41784_();
         return tag.m_128454_("TradeTime");
      } else {
         return 0L;
      }
   }

   public void setTradeTime(ItemStack stack, int time) {
      CompoundTag tag = stack.m_41784_();
      tag.m_128356_("TradeTime", (long)time);
   }

   public boolean isExpired(ItemStack stack, long levelTime) {
      if (stack.m_41782_()) {
         CompoundTag tag = stack.m_41784_();
         long current = tag.m_128454_("TradeTime");
         return levelTime - current > (long)this.getMaxTime();
      } else {
         return false;
      }
   }

   @Override
   public int getMaxTime() {
      return this.maxTime;
   }
}
