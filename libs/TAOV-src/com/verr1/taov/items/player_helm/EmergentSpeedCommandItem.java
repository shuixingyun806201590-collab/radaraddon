package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class EmergentSpeedCommandItem extends PlayerHelmCommandItem {
   public EmergentSpeedCommandItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 0.5;
   }

   @Override
   public double getAccelRateModifier() {
      return 0.5;
   }

   @Override
   public double getThrustModifier() {
      return 0.2;
   }

   @Override
   public int getActivationTime() {
      return 18;
   }

   @Override
   public int getCooldownTime() {
      return 48;
   }
}
