package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class OverloadSpeedCommandItem extends PlayerHelmCommandItem {
   public OverloadSpeedCommandItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 0.6;
   }

   @Override
   public double getAccelRateModifier() {
      return 0.6;
   }

   @Override
   public double getThrustModifier() {
      return 0.45;
   }

   @Override
   public int getActivationTime() {
      return 10;
   }

   @Override
   public int getCooldownTime() {
      return 48;
   }
}
