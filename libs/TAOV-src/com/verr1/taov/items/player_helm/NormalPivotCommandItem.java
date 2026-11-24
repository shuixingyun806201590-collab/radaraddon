package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class NormalPivotCommandItem extends PlayerHelmCommandItem {
   public NormalPivotCommandItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 0.15;
   }

   @Override
   public double getAccelRateModifier() {
      return 0.15;
   }

   @Override
   public double getPivotSwitchTimeModifier() {
      return -0.18;
   }

   @Override
   public int getActivationTime() {
      return 24;
   }

   @Override
   public int getCooldownTime() {
      return 36;
   }
}
