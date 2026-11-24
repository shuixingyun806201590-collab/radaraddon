package com.verr1.taov.items.player_helm;

import net.minecraft.world.item.Item.Properties;

public class ExplosionResistCommandItem extends PlayerHelmCommandItem {
   public ExplosionResistCommandItem(Properties props) {
      super(props);
   }

   @Override
   public double getExplosionResistanceModifier() {
      return 1.2;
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
