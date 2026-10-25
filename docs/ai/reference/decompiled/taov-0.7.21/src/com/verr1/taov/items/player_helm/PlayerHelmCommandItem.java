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

public class PlayerHelmCommandItem extends Item {
   public PlayerHelmCommandItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      TaovTooltip.appendHelmCommandInfo(stack, level, tooltip, flag);
   }

   public double getThrustModifier() {
      return 0.0;
   }

   public double getAccelRateModifier() {
      return 0.0;
   }

   public double getAccelModifier() {
      return 0.0;
   }

   public double getPivotSwitchTimeModifier() {
      return 0.0;
   }

   public double getExplosionResistanceModifier() {
      return 1.0;
   }

   public int getActivationTime() {
      return 5;
   }

   public int getCooldownTime() {
      return 5;
   }
}
