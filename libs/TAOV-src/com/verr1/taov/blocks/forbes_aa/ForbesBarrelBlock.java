package com.verr1.taov.blocks.forbes_aa;

import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBarrelBlock;
import rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBlockEntity;
import rbasamoyai.createbigcannons.index.CBCAutocannonMaterials;

public class ForbesBarrelBlock extends AutocannonBarrelBlock {
   public static final String ID = "forbes_barrel";

   public ForbesBarrelBlock(Properties properties) {
      super(properties, CBCAutocannonMaterials.STEEL);
   }

   public Class<AutocannonBlockEntity> getBlockEntityClass() {
      return ForbesBarrelBlockEntity.class;
   }

   public BlockEntityType<? extends AutocannonBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AutocannonBlockEntity>)TaovMainBlockEntities.FORBES_BARREL.get();
   }

   public AbstractMountedCannonContraption getCannonContraption() {
      return new ForbesMountedAutocannonContraption();
   }
}
