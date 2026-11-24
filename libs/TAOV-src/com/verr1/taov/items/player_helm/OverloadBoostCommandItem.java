package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class OverloadBoostCommandItem extends PlayerHelmCommandItem {
   public OverloadBoostCommandItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 2.25;
   }

   @Override
   public double getAccelRateModifier() {
      return 2.25;
   }

   @Override
   public double getPivotSwitchTimeModifier() {
      return -0.05;
   }

   @Override
   public int getActivationTime() {
      return 10;
   }

   @Override
   public int getCooldownTime() {
      return 36;
   }
}
