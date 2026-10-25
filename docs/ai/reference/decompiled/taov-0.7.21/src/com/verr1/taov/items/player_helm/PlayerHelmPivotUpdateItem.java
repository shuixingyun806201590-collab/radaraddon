package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class PlayerHelmPivotUpdateItem extends PlayerHelmUpdateItem {
   public PlayerHelmPivotUpdateItem(Properties props) {
      super(props);
   }

   @Override
   public double getAccelModifier() {
      return 0.95;
   }

   @Override
   public double getThrustModifier() {
      return 0.95;
   }

   @Override
   public double getPivotSwitchTimeModifier() {
      return 0.8;
   }
}
