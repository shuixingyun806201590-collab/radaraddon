package com.verr1.taov.items;

import com.verr1.taov.foundation.tooltip.TaovTooltip;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

public class TaovGenericBlockItem extends BlockItem {
   public TaovGenericBlockItem(Block block, Properties props) {
      super(block, props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      TaovTooltip.appendGenericInfo(stack, level, tooltip, flag);
   }
}
