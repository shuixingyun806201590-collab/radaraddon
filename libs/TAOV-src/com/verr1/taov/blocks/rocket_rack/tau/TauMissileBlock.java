package com.verr1.taov.blocks.rocket_rack.tau;

import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.SimpleShellBlock;

public class TauMissileBlock extends SimpleShellBlock<TauProjectile> {
   public static final String ID = "tau";

   public TauMissileBlock(Properties properties) {
      super(properties);
   }

   public boolean isBaseFuze() {
      return false;
   }

   public EntityType<? extends TauProjectile> getAssociatedEntityType() {
      return (EntityType<? extends TauProjectile>)TaovEntities.TAU.get();
   }

   public Class<FuzedBlockEntity> getBlockEntityClass() {
      return FuzedBlockEntity.class;
   }

   public BlockEntityType<? extends FuzedBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends FuzedBlockEntity>)TaovWeaponBlockEntities.FUZED_BLOCK.get();
   }
}
