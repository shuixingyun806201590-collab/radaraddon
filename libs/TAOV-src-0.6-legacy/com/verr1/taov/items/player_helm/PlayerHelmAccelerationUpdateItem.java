package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class PlayerHelmAccelerationUpdateItem extends PlayerHelmUpdateItem {
   public PlayerHelmAccelerationUpdateItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 2.5;
   }

   @Override
   public double getAccelRateModifier() {
      return 2.2;
   }

   @Override
   public double getThrustModifier() {
      return 0.75;
   }
}
