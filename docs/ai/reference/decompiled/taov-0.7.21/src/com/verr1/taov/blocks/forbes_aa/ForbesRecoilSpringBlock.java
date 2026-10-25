package com.verr1.taov.blocks.forbes_aa;

import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannons.autocannon.recoil_spring.AutocannonRecoilSpringBlock;
import rbasamoyai.createbigcannons.cannons.autocannon.recoil_spring.AutocannonRecoilSpringBlockEntity;
import rbasamoyai.createbigcannons.index.CBCAutocannonMaterials;

public class ForbesRecoilSpringBlock extends AutocannonRecoilSpringBlock {
   public static final String ID = "forbes_recoil_spring";

   public ForbesRecoilSpringBlock(Properties properties) {
      super(
         properties,
         CBCAutocannonMaterials.STEEL,
         direction -> (BlockState)((ForbesRecoilSpringBlock)TaovMainBlocks.FORBES_RECOIL_SPRING.get()).m_49966_().m_61124_(f_52588_, direction)
      );
   }

   public Class<AutocannonRecoilSpringBlockEntity> getBlockEntityClass() {
      return ForbesRecoilSpringBlockEntity.class;
   }

   public BlockEntityType<? extends AutocannonRecoilSpringBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AutocannonRecoilSpringBlockEntity>)TaovMainBlockEntities.FORBES_RECOIL_SPRING.get();
   }

   public AbstractMountedCannonContraption getCannonContraption() {
      return new ForbesMountedAutocannonContraption();
   }
}
