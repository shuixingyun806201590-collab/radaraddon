package com.verr1.controlcraft.content.items;

import javax.annotation.ParametersAreNonnullByDefault;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.Item.Properties;

@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class AweInWandItem extends Item {
   public AweInWandItem(Properties p_41383_) {
      super(p_41383_);
   }

   public UseAnim m_6164_(ItemStack p_41452_) {
      return UseAnim.NONE;
   }
}
