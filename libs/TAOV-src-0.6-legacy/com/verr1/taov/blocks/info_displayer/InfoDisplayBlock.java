package com.verr1.taov.blocks.info_displayer;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;

public class InfoDisplayBlock extends HorizontalDirectionalBlock implements IBE<InfoDisplayBlockEntity> {
   public static final String ID = "info_display";

   public InfoDisplayBlock(Properties properties) {
      super(properties);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   public Class<InfoDisplayBlockEntity> getBlockEntityClass() {
      return InfoDisplayBlockEntity.class;
   }

   public BlockEntityType<? extends InfoDisplayBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends InfoDisplayBlockEntity>)TaovMainBlockEntities.INFO_DISPLAYER.get();
   }
}
