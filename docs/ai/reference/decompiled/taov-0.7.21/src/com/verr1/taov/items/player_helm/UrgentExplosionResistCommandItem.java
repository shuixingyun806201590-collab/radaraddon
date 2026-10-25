package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class UrgentExplosionResistCommandItem extends PlayerHelmCommandItem {
   public UrgentExplosionResistCommandItem(Properties props) {
      super(props);
   }

   @Override
   public double getExplosionResistanceModifier() {
      return 1.75;
   }

   @Override
   public int getActivationTime() {
      return 3;
   }

   @Override
   public int getCooldownTime() {
      return 54;
   }
}
