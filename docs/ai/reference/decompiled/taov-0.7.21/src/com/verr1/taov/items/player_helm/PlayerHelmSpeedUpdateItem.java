package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class PlayerHelmSpeedUpdateItem extends PlayerHelmUpdateItem {
   public PlayerHelmSpeedUpdateItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelRateModifier() {
      return 0.95;
   }

   @Override
   public double getThrustModifier() {
      return 1.1;
   }

   @Override
   public double getPivotSwitchTimeModifier() {
      return 1.25;
   }
}
