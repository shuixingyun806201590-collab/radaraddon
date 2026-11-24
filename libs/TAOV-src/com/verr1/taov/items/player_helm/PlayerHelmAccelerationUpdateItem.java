package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class PlayerHelmAccelerationUpdateItem extends PlayerHelmUpdateItem {
   public PlayerHelmAccelerationUpdateItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 1.75;
   }

   @Override
   public double getAccelRateModifier() {
      return 1.6;
   }

   @Override
   public double getThrustModifier() {
      return 0.9;
   }
}
