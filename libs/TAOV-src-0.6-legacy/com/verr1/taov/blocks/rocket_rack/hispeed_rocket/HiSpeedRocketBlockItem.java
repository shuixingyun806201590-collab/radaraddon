package com.verr1.taov.blocks.rocket_rack.hispeed_rocket;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.FuzedProjectileBlockItem;

public class HiSpeedRocketBlockItem extends FuzedProjectileBlockItem {
   public HiSpeedRocketBlockItem(Block block, Properties properties) {
      super(block, properties);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }
}
