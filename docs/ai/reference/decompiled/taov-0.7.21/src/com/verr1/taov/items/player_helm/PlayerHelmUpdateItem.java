package com.verr1.taov.items.player_helm;

import com.verr1.taov.foundation.tooltip.TaovTooltip;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class PlayerHelmUpdateItem extends Item {
   public PlayerHelmUpdateItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      TaovTooltip.appendHelmUpgradeInfo(stack, level, tooltip, flag);
   }

   public double getThrustModifier() {
      return 1.0;
   }

   public double getAccelRateModifier() {
      return 1.0;
   }

   public double getAccelModifier() {
      return 1.0;
   }

   public double getPivotSwitchTimeModifier() {
      return 1.0;
   }
}
