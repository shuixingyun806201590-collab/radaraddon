package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class NormalSpeedCommandItem extends PlayerHelmCommandItem {
   public NormalSpeedCommandItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 0.3;
   }

   @Override
   public double getAccelRateModifier() {
      return 0.3;
   }

   @Override
   public double getThrustModifier() {
      return 0.08;
   }

   @Override
   public int getActivationTime() {
      return 24;
   }

   @Override
   public int getCooldownTime() {
      return 30;
   }
}
