package com.verr1.taov.blocks.rocket_rack.hispeed_rocket;

import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.SimpleShellBlock;

public class HiSpeedRocketBlock extends SimpleShellBlock<HiSpeedRocketProjectile> {
   public static final String ID = "hispeed";

   public HiSpeedRocketBlock(Properties properties) {
      super(properties);
   }

   public boolean isBaseFuze() {
      return false;
   }

   public EntityType<? extends HiSpeedRocketProjectile> getAssociatedEntityType() {
      return (EntityType<? extends HiSpeedRocketProjectile>)TaovEntities.HISPEED_ROCKET.get();
   }

   public Class<FuzedBlockEntity> getBlockEntityClass() {
      return FuzedBlockEntity.class;
   }

   public BlockEntityType<? extends FuzedBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends FuzedBlockEntity>)TaovWeaponBlockEntities.FUZED_BLOCK.get();
   }
}
