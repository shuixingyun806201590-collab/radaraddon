package com.verr1.taov.blocks.rocket_rack.hellfire;

import com.verr1.taov.index.TaovEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import rbasamoyai.createbigcannons.munitions.big_cannon.SimpleShellBlock;

public class HellFireMissileBlock extends SimpleShellBlock<HellFireProjectile> {
   public static final String ID = "hell_fire";

   public HellFireMissileBlock(Properties properties) {
      super(properties);
   }

   public boolean isBaseFuze() {
      return false;
   }

   public EntityType<? extends HellFireProjectile> getAssociatedEntityType() {
      return (EntityType<? extends HellFireProjectile>)TaovEntities.HELLFIRE.get();
   }
}
