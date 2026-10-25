package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class EmergentBoostCommandItem extends PlayerHelmCommandItem {
   public EmergentBoostCommandItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 1.6;
   }

   @Override
   public double getAccelRateModifier() {
      return 1.6;
   }

   @Override
   public double getPivotSwitchTimeModifier() {
      return -0.07;
   }

   @Override
   public int getActivationTime() {
      return 15;
   }

   @Override
   public int getCooldownTime() {
      return 24;
   }
}
